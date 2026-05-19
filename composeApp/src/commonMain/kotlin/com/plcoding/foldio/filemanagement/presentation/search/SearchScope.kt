package com.plcoding.foldio.filemanagement.presentation.search

/**
 * Scope of a search request (AC-W6-011 / AC-W6-030).
 *
 *   - [Current] — search recursively inside the user's current folder.
 *     The VM forwards `currentFolderId` as `parentId` to the API; the
 *     folder itself is excluded by the server.
 *   - [Everywhere] — search the user's entire item tree; the `parentId`
 *     query parameter is omitted.
 *
 * When the user is at root (no current folder), [Current] is hidden from
 * the chips strip and the screen behaves as [Everywhere] only — the VM
 * picks the effective scope accordingly.
 */
enum class SearchScope { Current, Everywhere }
