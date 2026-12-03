package info.piepgras.mandelbrotviewer.legal

import org.jetbrains.compose.resources.StringResource
import info.piepgras.mandelbrotviewer.resources.*

/** What the device has decided about a permission - never what the manifest asks for. */
enum class PermissionStatus { GRANTED, DENIED, NOT_REQUESTED }

/**
 * How a permission is granted, which decides how its status is read and whether the user can
 * still change it:
 *
 * - [INSTALL_TIME] - normal or signature permissions, granted when the app is installed. Android
 *   does not list them among the switches, so the item is not tappable.
 * - [RUNTIME] - dangerous permissions the user is asked for. Read with `checkSelfPermission`,
 *   changed on the app's details page in Android settings.
 * - [NOTIFICATIONS] - `POST_NOTIFICATIONS`, read through `areNotificationsEnabled()` because that
 *   is the switch the user actually sees, on every Android version, including the ones without
 *   the permission.
 * - [EXACT_ALARM] - `SCHEDULE_EXACT_ALARM`, a special-access permission with its own settings page.
 * - [OVERLAY] - `SYSTEM_ALERT_WINDOW`, likewise.
 * - [APP_MANAGED] - a grant that lives outside Android's permission system (Health Connect is
 *   the known case). The screen asks an [AppManagedPermission] supplied by the app.
 */
enum class PermissionKind { INSTALL_TIME, RUNTIME, NOTIFICATIONS, EXACT_ALARM, OVERLAY, APP_MANAGED }

/**
 * One item on the Permissions screen: one permission, or one group of permissions that are
 * granted and explained together (fine + coarse location, the foreground-service types).
 *
 * This list, the manifest, `legal/permissions.md` and the Play Data safety form are four faces
 * of one fact. `AppPermissionsTest` holds this list to the manifest; the rest is a release check.
 *
 * @param key the string-resource and test-tag suffix (`permission_<key>_title`, `_body`).
 * @param manifestNames the full constant(s), e.g. `android.permission.RECORD_AUDIO`. Shown to the
 *   user as the part after the last dot.
 * @param grantedRes a statement for the granted state that says more than the generic one, e.g.
 *   which library added an install-time permission. Null uses the generic per-kind statement.
 * @param deniedRes likewise for the denied state.
 * @param anyOf for a group: granted when any member is (location, where approximate-only counts).
 *   Default: granted only when every member is.
 * @param minSdk / [maxSdk] the Android versions on which this entry exists at all. The screen
 *   hides entries outside the device's version; the test checks all of them.
 */
data class AppPermission(
    val key: String,
    val manifestNames: List<String>,
    val kind: PermissionKind,
    val titleRes: StringResource,
    val bodyRes: StringResource,
    val grantedRes: StringResource? = null,
    val deniedRes: StringResource? = null,
    val anyOf: Boolean = false,
    val minSdk: Int = 1,
    val maxSdk: Int = Int.MAX_VALUE,
)

/**
 * A permission the app deliberately does not declare, as its own item. "This app cannot see
 * your location" is only reassuring if it is said; absence from a manifest is invisible.
 */
data class NeverRequested(
    val key: String,
    val titleRes: StringResource,
    val bodyRes: StringResource,
)

/** The answer of an [AppManagedPermission], with an optional statement replacing the generic one. */
data class AppManagedStatus(
    val status: PermissionStatus,
    val statementRes: StringResource? = null,
)

/** Supplied by the app for every [PermissionKind.APP_MANAGED] entry, keyed by [AppPermission.key]. */
interface AppManagedPermission {
    suspend fun status(context: android.content.Context): AppManagedStatus
    fun open(context: android.content.Context)
}

object AppPermissions {

    /**
     * Every permission the shipped APK declares - the hand-written ones and the ones libraries
     * merge in at build time - in the order the screen shows them: the ones the user decides
     * first, then the install-time ones.
     *
     * Each entry's facts are `legal/permissions.md` verbatim; the two move in the same commit.
     */
    val DECLARED: List<AppPermission> = listOf(
        AppPermission(
            key = "notifications",
            manifestNames = listOf("android.permission.POST_NOTIFICATIONS"),
            kind = PermissionKind.NOTIFICATIONS,
            titleRes = Res.string.permission_notifications_title,
            bodyRes = Res.string.permission_notifications_body,
            grantedRes = Res.string.permission_notifications_granted,
            deniedRes = Res.string.permission_notifications_denied,
        ),
        AppPermission(
            key = "foreground_service",
            manifestNames = listOf(
                "android.permission.FOREGROUND_SERVICE",
                "android.permission.FOREGROUND_SERVICE_DATA_SYNC",
                "android.permission.FOREGROUND_SERVICE_MEDIA_PROCESSING",
            ),
            kind = PermissionKind.INSTALL_TIME,
            titleRes = Res.string.permission_foreground_service_title,
            bodyRes = Res.string.permission_foreground_service_body,
            grantedRes = Res.string.permission_foreground_service_granted,
        ),
        AppPermission(
            key = "internal_receiver",
            manifestNames = listOf(
                "info.piepgras.mandelbrotviewer.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
            ),
            kind = PermissionKind.INSTALL_TIME,
            titleRes = Res.string.permission_internal_receiver_title,
            bodyRes = Res.string.permission_internal_receiver_body,
            grantedRes = Res.string.permission_internal_receiver_granted,
        ),
    )

    /** From the most asked-about downwards. For this app that is the internet, first of all. */
    val NEVER_REQUESTED: List<NeverRequested> = listOf(
        NeverRequested(
            key = "internet",
            titleRes = Res.string.permission_internet_title,
            bodyRes = Res.string.permission_internet_body,
        ),
        NeverRequested(
            key = "location",
            titleRes = Res.string.permission_location_title,
            bodyRes = Res.string.permission_location_body,
        ),
        NeverRequested(
            key = "camera",
            titleRes = Res.string.permission_camera_title,
            bodyRes = Res.string.permission_camera_body,
        ),
        NeverRequested(
            key = "microphone",
            titleRes = Res.string.permission_microphone_title,
            bodyRes = Res.string.permission_microphone_body,
        ),
        NeverRequested(
            key = "contacts",
            titleRes = Res.string.permission_contacts_title,
            bodyRes = Res.string.permission_contacts_body,
        ),
        NeverRequested(
            key = "files",
            titleRes = Res.string.permission_files_title,
            bodyRes = Res.string.permission_files_body,
        ),
        NeverRequested(
            key = "advertising_id",
            titleRes = Res.string.permission_advertising_id_title,
            bodyRes = Res.string.permission_advertising_id_body,
        ),
    )
}
