package info.piepgras.mandelbrotviewer

import android.content.Context
import info.piepgras.mandelbrotviewer.resources.*
import org.jetbrains.compose.resources.StringResource

/**
 * The export labels' strings as Android resources, for VideoExportService: its first
 * notification is built synchronously, before startForeground's deadline, and a service
 * has no composition. Each entry is the Android twin of a Compose resource;
 * AndroidStringsTest holds the texts equal in every language, and
 * AndroidLabelStringsTest that every string the notification's labels can ask for is here.
 */
val ANDROID_LABEL_STRINGS: Map<StringResource, Int> = mapOf(
    Res.string.job_kind_video to R.string.job_kind_video,
    Res.string.job_kind_image to R.string.job_kind_image,
    Res.string.export_size_screen to R.string.export_size_screen,
    Res.string.export_dimensions to R.string.export_dimensions,
    Res.string.animation_preparing_percent to R.string.animation_preparing_percent,
    Res.string.animation_rendering to R.string.animation_rendering,
    Res.string.time_left_under_minute to R.string.time_left_under_minute,
    Res.string.time_left_minutes to R.string.time_left_minutes,
    Res.string.time_left_hours to R.string.time_left_hours,
)

fun Context.androidLabelString(resource: StringResource, args: Array<out Any>): String {
    val id = ANDROID_LABEL_STRINGS[resource] ?: error("no Android twin for the string ${resource.key}")
    return getString(id, *args)
}
