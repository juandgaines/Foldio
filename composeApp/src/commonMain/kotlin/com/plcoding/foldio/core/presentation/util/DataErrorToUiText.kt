package com.plcoding.foldio.core.presentation.util

import com.plcoding.foldio.core.domain.util.DataError
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.error_bad_request
import foldio.composeapp.generated.resources.error_conflict
import foldio.composeapp.generated.resources.error_disk_full
import foldio.composeapp.generated.resources.error_forbidden
import foldio.composeapp.generated.resources.error_local_not_found
import foldio.composeapp.generated.resources.error_local_unknown
import foldio.composeapp.generated.resources.error_message_send_failed
import foldio.composeapp.generated.resources.error_no_internet
import foldio.composeapp.generated.resources.error_not_connected
import foldio.composeapp.generated.resources.error_not_found
import foldio.composeapp.generated.resources.error_payload_too_large
import foldio.composeapp.generated.resources.error_request_timeout
import foldio.composeapp.generated.resources.error_serialization
import foldio.composeapp.generated.resources.error_server
import foldio.composeapp.generated.resources.error_service_unavailable
import foldio.composeapp.generated.resources.error_too_many_requests
import foldio.composeapp.generated.resources.error_unauthorized
import foldio.composeapp.generated.resources.error_active_upload
import foldio.composeapp.generated.resources.error_circular_move
import foldio.composeapp.generated.resources.error_duplicate_name
import foldio.composeapp.generated.resources.error_unknown
import foldio.composeapp.generated.resources.error_version_conflict

fun DataError.toUiText(): UiText {
    return when (this) {
        DataError.Remote.BAD_REQUEST -> UiText.Resource(Res.string.error_bad_request)
        DataError.Remote.UNAUTHORIZED -> UiText.Resource(Res.string.error_unauthorized)
        DataError.Remote.FORBIDDEN -> UiText.Resource(Res.string.error_forbidden)
        DataError.Remote.NOT_FOUND -> UiText.Resource(Res.string.error_not_found)
        DataError.Remote.REQUEST_TIMEOUT -> UiText.Resource(Res.string.error_request_timeout)
        DataError.Remote.CONFLICT -> UiText.Resource(Res.string.error_conflict)
        DataError.Remote.TOO_MANY_REQUESTS -> UiText.Resource(Res.string.error_too_many_requests)
        DataError.Remote.PAYLOAD_TOO_LARGE -> UiText.Resource(Res.string.error_payload_too_large)
        DataError.Remote.SERVER_ERROR -> UiText.Resource(Res.string.error_server)
        DataError.Remote.SERVICE_UNAVAILABLE -> UiText.Resource(Res.string.error_service_unavailable)
        DataError.Remote.NO_INTERNET -> UiText.Resource(Res.string.error_no_internet)
        DataError.Remote.SERIALIZATION -> UiText.Resource(Res.string.error_serialization)
        DataError.Remote.UNKNOWN -> UiText.Resource(Res.string.error_unknown)
        DataError.Local.DISK_FULL -> UiText.Resource(Res.string.error_disk_full)
        DataError.Local.NOT_FOUND -> UiText.Resource(Res.string.error_local_not_found)
        DataError.Local.UNKNOWN -> UiText.Resource(Res.string.error_local_unknown)
        DataError.Connection.NOT_CONNECTED -> UiText.Resource(Res.string.error_not_connected)
        DataError.Connection.MESSAGE_SEND_FAILED -> UiText.Resource(Res.string.error_message_send_failed)
        DataError.ItemConflict.DuplicateName -> UiText.Resource(Res.string.error_duplicate_name)
        DataError.ItemConflict.CircularMove -> UiText.Resource(Res.string.error_circular_move)
        is DataError.ItemConflict.VersionConflict -> UiText.Resource(Res.string.error_version_conflict)
        DataError.ItemConflict.ActiveUpload -> UiText.Resource(Res.string.error_active_upload)
    }
}
