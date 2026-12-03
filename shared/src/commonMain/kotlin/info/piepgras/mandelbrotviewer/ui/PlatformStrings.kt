package info.piepgras.mandelbrotviewer.ui

import org.jetbrains.compose.resources.StringResource

/**
 * Strings whose truth depends on the platform. Android's says a notification shows an
 * export's progress; the iPhone has no such notification, and what it does instead
 * depends on the iOS version (see IosBackgroundExports).
 */
expect fun animationCostHint(): StringResource

/**
 * The About screen's promise that nothing leaves the device. Android's rests on the missing
 * internet permission; iOS has no such permission, so the iPhone's says what is true there:
 * the app contains no networking code.
 */
expect fun aboutOfflineText(): StringResource

/**
 * Where the exports are, as a person would go and find them: the path on Android, where
 * a file manager shows exactly that; on the iPhone, the Files app's own route to the
 * folder, because a path into an app container means nothing to anyone.
 */
@androidx.compose.runtime.Composable
expect fun exportsLocationText(directory: String): String
