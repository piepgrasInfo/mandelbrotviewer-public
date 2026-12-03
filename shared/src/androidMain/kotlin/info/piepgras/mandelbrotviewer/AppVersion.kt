package info.piepgras.mandelbrotviewer

import android.content.Context
import androidx.core.content.pm.PackageInfoCompat

/**
 * The installed app's version, read from the package rather than from BuildConfig: the code
 * lives in :shared, and BuildConfig is generated in :app, which :shared cannot see.
 */
fun appVersion(context: Context): AppVersion {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    return AppVersion(info.versionName.orEmpty(), PackageInfoCompat.getLongVersionCode(info))
}
