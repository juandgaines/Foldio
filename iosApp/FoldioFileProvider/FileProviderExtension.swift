import FileProvider
import UniformTypeIdentifiers

// MARK: - Shared App-Group layout (MUST match Kotlin EditExchangePaths)
//
// <appGroup>/Documents/edit_exchange/<itemId>/{payload.bin, meta.json}
//
// The main app stages a decrypted doc here (state=CLEAN); this extension serves
// it for in-place editing and, on save, writes the edited bytes back to
// payload.bin and flips meta.state to DIRTY. The Kotlin IosEditCaptureReconciler
// then mints a new Foldio version from the DIRTY payload. ADR-030 Track B.

enum Exchange {
    static let groupId = "group.com.plcoding.foldio"
    static let exchangeDir = "edit_exchange"
    static let payloadFile = "payload.bin"
    static let metaFile = "meta.json"
    static let stateClean = "CLEAN"
    static let stateDirty = "DIRTY"

    static func root() -> URL? {
        FileManager.default
            .containerURL(forSecurityApplicationGroupIdentifier: groupId)?
            .appendingPathComponent("Documents/\(exchangeDir)", isDirectory: true)
    }
    static func itemDir(_ id: String) -> URL? { root()?.appendingPathComponent(id, isDirectory: true) }
    static func payload(_ id: String) -> URL? { itemDir(id)?.appendingPathComponent(payloadFile) }
    static func meta(_ id: String) -> URL? { itemDir(id)?.appendingPathComponent(metaFile) }
}

struct EditExchangeMeta: Codable {
    let itemId: String
    let fileId: String
    let baseVersionId: String
    let displayName: String
    let mimeType: String
    var parentId: String?
    var state: String

    static func read(_ id: String) -> EditExchangeMeta? {
        guard let url = Exchange.meta(id), let data = try? Data(contentsOf: url) else { return nil }
        return try? JSONDecoder().decode(EditExchangeMeta.self, from: data)
    }
    func write() {
        guard let url = Exchange.meta(itemId), let data = try? JSONEncoder().encode(self) else { return }
        try? data.write(to: url, options: .atomic)
    }
}

// MARK: - NSFileProviderItem

final class FoldioItem: NSObject, NSFileProviderItem {
    private let meta: EditExchangeMeta
    private let size: NSNumber
    private let contentVersionData: Data

    init(meta: EditExchangeMeta) {
        self.meta = meta
        let payloadURL = Exchange.payload(meta.itemId)
        let attrs = payloadURL.flatMap { try? FileManager.default.attributesOfItem(atPath: $0.path) }
        let bytes = (attrs?[.size] as? NSNumber)?.int64Value ?? 0
        self.size = NSNumber(value: bytes)
        // Version must change whenever the bytes change so the system re-fetches.
        let mtime = (attrs?[.modificationDate] as? Date)?.timeIntervalSince1970 ?? 0
        self.contentVersionData = "\(meta.state)-\(bytes)-\(mtime)".data(using: .utf8)!
    }

    var itemIdentifier: NSFileProviderItemIdentifier { NSFileProviderItemIdentifier(meta.itemId) }
    var parentItemIdentifier: NSFileProviderItemIdentifier { .rootContainer }
    var filename: String { meta.displayName }
    var documentSize: NSNumber? { size }
    var childItemCount: NSNumber? { 0 }

    var contentType: UTType {
        UTType(mimeType: meta.mimeType)
            ?? UTType(filenameExtension: (meta.displayName as NSString).pathExtension)
            ?? .data
    }

    // Reading + in-place writing — this is what lets a 3rd-party editor's save
    // route back through modifyItem(.contents).
    var capabilities: NSFileProviderItemCapabilities { [.allowsReading, .allowsWriting] }

    var itemVersion: NSFileProviderItemVersion {
        NSFileProviderItemVersion(contentVersion: contentVersionData, metadataVersion: contentVersionData)
    }
}

// MARK: - Enumerator (lists staged items under the root container)

final class FoldioEnumerator: NSObject, NSFileProviderEnumerator {
    private let identifier: NSFileProviderItemIdentifier
    init(identifier: NSFileProviderItemIdentifier) { self.identifier = identifier }
    func invalidate() {}

    func enumerateItems(for observer: NSFileProviderEnumerationObserver, startingAt page: NSFileProviderPage) {
        // Only the root/working set enumerates our flat list of staged items.
        var items: [NSFileProviderItem] = []
        if let root = Exchange.root(),
           let entries = try? FileManager.default.contentsOfDirectory(atPath: root.path) {
            for id in entries {
                if let meta = EditExchangeMeta.read(id) { items.append(FoldioItem(meta: meta)) }
            }
        }
        observer.didEnumerate(items)
        observer.finishEnumerating(upTo: nil)
    }

    func enumerateChanges(for observer: NSFileProviderChangeObserver, from anchor: NSFileProviderSyncAnchor) {
        observer.finishEnumeratingChanges(upTo: anchor, moreComing: false)
    }

    func currentSyncAnchor(completionHandler: @escaping (NSFileProviderSyncAnchor?) -> Void) {
        completionHandler(NSFileProviderSyncAnchor(Data()))
    }
}

// MARK: - Replicated extension

final class FileProviderExtension: NSObject, NSFileProviderReplicatedExtension {

    required init(domain: NSFileProviderDomain) { super.init() }

    func invalidate() {}

    func item(
        for identifier: NSFileProviderItemIdentifier,
        request: NSFileProviderRequest,
        completionHandler: @escaping (NSFileProviderItem?, Error?) -> Void
    ) -> Progress {
        if identifier == .rootContainer || identifier == .workingSet || identifier == .trashContainer {
            completionHandler(RootItem(identifier: identifier), nil)
            return Progress()
        }
        if let meta = EditExchangeMeta.read(identifier.rawValue) {
            completionHandler(FoldioItem(meta: meta), nil)
        } else {
            completionHandler(nil, NSFileProviderError(.noSuchItem))
        }
        return Progress()
    }

    func fetchContents(
        for itemIdentifier: NSFileProviderItemIdentifier,
        version requestedVersion: NSFileProviderItemVersion?,
        request: NSFileProviderRequest,
        completionHandler: @escaping (URL?, NSFileProviderItem?, Error?) -> Void
    ) -> Progress {
        guard let meta = EditExchangeMeta.read(itemIdentifier.rawValue),
              let payload = Exchange.payload(itemIdentifier.rawValue),
              FileManager.default.fileExists(atPath: payload.path) else {
            completionHandler(nil, nil, NSFileProviderError(.noSuchItem))
            return Progress()
        }
        // Hand the system a temp copy it can take ownership of.
        let tmp = FileManager.default.temporaryDirectory
            .appendingPathComponent(UUID().uuidString)
            .appendingPathComponent(meta.displayName)
        do {
            try FileManager.default.createDirectory(at: tmp.deletingLastPathComponent(), withIntermediateDirectories: true)
            try FileManager.default.copyItem(at: payload, to: tmp)
            completionHandler(tmp, FoldioItem(meta: meta), nil)
        } catch {
            completionHandler(nil, nil, error)
        }
        return Progress()
    }

    func modifyItem(
        _ item: NSFileProviderItem,
        baseVersion version: NSFileProviderItemVersion,
        changedFields: NSFileProviderItemFields,
        contents newContents: URL?,
        options: NSFileProviderModifyItemOptions = [],
        request: NSFileProviderRequest,
        completionHandler: @escaping (NSFileProviderItem?, NSFileProviderItemFields, Bool, Error?) -> Void
    ) -> Progress {
        let id = item.itemIdentifier.rawValue
        guard var meta = EditExchangeMeta.read(id) else {
            completionHandler(nil, [], false, NSFileProviderError(.noSuchItem))
            return Progress()
        }
        // The write-back we care about: editor saved new bytes.
        if changedFields.contains(.contents), let src = newContents, let dst = Exchange.payload(id) {
            do {
                if FileManager.default.fileExists(atPath: dst.path) {
                    try FileManager.default.removeItem(at: dst)
                }
                try FileManager.default.copyItem(at: src, to: dst)
                meta.state = Exchange.stateDirty   // ← main app drains this
                meta.write()
            } catch {
                completionHandler(nil, [], false, error)
                return Progress()
            }
        }
        completionHandler(FoldioItem(meta: meta), [], false, nil)
        return Progress()
    }

    // Edit-in-place only — create/delete aren't part of this flow.
    func createItem(
        basedOn itemTemplate: NSFileProviderItem,
        fields: NSFileProviderItemFields,
        contents url: URL?,
        options: NSFileProviderCreateItemOptions = [],
        request: NSFileProviderRequest,
        completionHandler: @escaping (NSFileProviderItem?, NSFileProviderItemFields, Bool, Error?) -> Void
    ) -> Progress {
        completionHandler(nil, [], false, NSFileProviderError(.noSuchItem))
        return Progress()
    }

    func deleteItem(
        identifier: NSFileProviderItemIdentifier,
        baseVersion version: NSFileProviderItemVersion,
        options: NSFileProviderDeleteItemOptions = [],
        request: NSFileProviderRequest,
        completionHandler: @escaping (Error?) -> Void
    ) -> Progress {
        completionHandler(nil)
        return Progress()
    }

    func enumerator(
        for containerItemIdentifier: NSFileProviderItemIdentifier,
        request: NSFileProviderRequest
    ) throws -> NSFileProviderEnumerator {
        FoldioEnumerator(identifier: containerItemIdentifier)
    }
}

// MARK: - Root container placeholder item

final class RootItem: NSObject, NSFileProviderItem {
    private let id: NSFileProviderItemIdentifier
    init(identifier: NSFileProviderItemIdentifier) { self.id = identifier }
    var itemIdentifier: NSFileProviderItemIdentifier { id }
    var parentItemIdentifier: NSFileProviderItemIdentifier { id }
    var filename: String { "Foldio" }
    var contentType: UTType { .folder }
    var capabilities: NSFileProviderItemCapabilities { [.allowsReading] }
}
