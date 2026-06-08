package com.plcoding.foldio.core.domain

/**
 * Build-target platform identifier — a closed set of values that uniquely
 * describes which app variant is running on the device.
 *
 * Two consumers today:
 *  1. **Network header** — [com.plcoding.foldio.core.data.network.HttpClientFactory]
 *     emits [wireValue] in the `X-App-Platform` header so the backend can
 *     correlate per-device log lines. See [DeviceIdProvider] for the read path.
 *  2. **D2 conflict synthesis** — `ConflictRepositoryImpl.synthesizeDeletedElsewhere`
 *     persists this enum on the locally-generated `ConflictRecord` so the
 *     presentation layer can resolve a localized device label via
 *     `Res.string.device_label_*` instead of receiving a hardcoded English
 *     string from the data layer (EXT-014 / `kmp-architecture` data-layer
 *     constraints).
 *
 * [UNKNOWN] exists as a defensive forward-compat slot: if a future build
 * adds a third platform target (web / desktop), older persisted rows that
 * round-trip through [valueOfOrUnknown] keep parsing cleanly instead of
 * crashing the dispatcher loop.
 *
 * Promoted to `core/domain` in EXT-014 (was previously in
 * `core/data/network`) so the conflicts/domain layer can reference it
 * without the soft data-layer dependency.
 */
enum class DevicePlatform(val wireValue: String) {
    ANDROID("android"),
    IOS("ios"),
    UNKNOWN("unknown");

    companion object {

        /**
         * Lenient parse from a persisted enum name. Returns [UNKNOWN] for any
         * value the current build doesn't recognize — used by the conflicts
         * Room mapper to absorb forward-compat values without crashing.
         */
        fun valueOfOrUnknown(name: String?): DevicePlatform {
            if (name.isNullOrBlank()) return UNKNOWN
            return entries.firstOrNull { it.name == name } ?: UNKNOWN
        }
    }
}
