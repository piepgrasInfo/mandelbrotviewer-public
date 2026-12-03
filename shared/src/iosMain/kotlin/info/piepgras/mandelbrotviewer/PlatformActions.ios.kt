package info.piepgras.mandelbrotviewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import platform.AVFoundation.AVAssetImageGenerator
import platform.AVFoundation.AVURLAsset
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.CoreMedia.CMTimeMake
import platform.Foundation.NSBundle
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSURL
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.QuickLook.QLPreviewController
import platform.QuickLook.QLPreviewControllerDataSourceProtocol
import platform.QuickLook.QLPreviewItemProtocol
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIImage
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.popoverPresentationController
import platform.darwin.NSInteger
import platform.darwin.NSObject

/** [PlatformActions] through UIKit: the share sheet, Quick Look, the Files export picker. */
class IosPlatformActions : PlatformActions {

    override val appVersion: AppVersion = run {
        val info = NSBundle.mainBundle.infoDictionary
        AppVersion(
            name = info?.get("CFBundleShortVersionString") as? String ?: "",
            code = (info?.get("CFBundleVersion") as? String)?.toLongOrNull() ?: 0L,
        )
    }

    @OptIn(ExperimentalForeignApi::class)
    override fun share(path: String, mimeType: String): Boolean {
        val presenter = topViewController() ?: return false
        val sheet = UIActivityViewController(listOf(NSURL.fileURLWithPath(path)), null)
        // On iPad the sheet is a popover and needs an anchor, or UIKit ends the app.
        sheet.popoverPresentationController?.let { popover ->
            popover.sourceView = presenter.view
            presenter.view.bounds.useContents {
                popover.sourceRect = CGRectMake(size.width / 2, size.height / 2, 1.0, 1.0)
            }
        }
        presenter.presentViewController(sheet, animated = true, completion = null)
        return true
    }

    override fun view(path: String, mimeType: String): Boolean {
        val presenter = topViewController() ?: return false
        val source = PreviewSource(NSURL.fileURLWithPath(path))
        retained = source // the data source is a weak reference in UIKit
        val preview = QLPreviewController()
        preview.dataSource = source
        presenter.presentViewController(preview, animated = true, completion = null)
        return true
    }

    private companion object {
        var retained: Any? = null
    }
}

private class PreviewItem(private val url: NSURL) : NSObject(), QLPreviewItemProtocol {
    override fun previewItemURL(): NSURL = url
}

private class PreviewSource(url: NSURL) : NSObject(), QLPreviewControllerDataSourceProtocol {
    private val item = PreviewItem(url)
    override fun numberOfPreviewItemsInPreviewController(controller: QLPreviewController): NSInteger = 1
    override fun previewController(controller: QLPreviewController, previewItemAtIndex: NSInteger): QLPreviewItemProtocol = item
}

/** The view controller everything is presented from: the key window's, or whatever it is showing. */
internal fun topViewController(): UIViewController? {
    val window = UIApplication.sharedApplication.connectedScenes
        .mapNotNull { it as? UIWindowScene }
        .flatMap { scene -> scene.windows.mapNotNull { it as? UIWindow } }
        .let { windows -> windows.firstOrNull { it.isKeyWindow() } ?: windows.firstOrNull() }
    var controller = window?.rootViewController
    while (controller?.presentedViewController != null) controller = controller.presentedViewController
    return controller
}

/** The Files export picker for [paths]; [onPicked] gets how many were saved, or null if cancelled. */
private fun presentExportPicker(paths: List<String>, onPicked: (Int?) -> Unit) {
    val presenter = topViewController() ?: return onPicked(null)
    val picker = UIDocumentPickerViewController(forExportingURLs = paths.map { NSURL.fileURLWithPath(it) }, asCopy = true)
    val delegate = PickerDelegate(onPicked)
    currentPickerDelegate = delegate
    picker.delegate = delegate
    presenter.presentViewController(picker, animated = true, completion = null)
}

/** UIKit holds a picker's delegate weakly; this holds the one on screen. */
private var currentPickerDelegate: PickerDelegate? = null

private class PickerDelegate(private val onPicked: (Int?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        currentPickerDelegate = null
        onPicked(didPickDocumentsAtURLs.size)
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        currentPickerDelegate = null
        onPicked(null)
    }
}

@Composable
actual fun rememberSaveFileLauncher(mimeType: String, onResult: (Boolean?) -> Unit): (path: String, suggestedName: String) -> Unit {
    val callback by rememberUpdatedState(onResult)
    // The file keeps its own name: an export picker saves files, it does not rename them,
    // and the app's names already say what and when.
    return remember { { path: String, _: String -> presentExportPicker(listOf(path)) { count -> callback(count?.let { it > 0 }) } } }
}

@Composable
actual fun rememberSaveAllLauncher(onResult: (Result<Int>?) -> Unit): (entries: List<ExportEntry>) -> Unit {
    val callback by rememberUpdatedState(onResult)
    return remember { { entries: List<ExportEntry> -> presentExportPicker(entries.map { it.path }) { count -> callback(count?.let { Result.success(it) }) } } }
}

/** Nothing to ask on iOS: an export's progress shows in the app, and in the system's indicator on iOS 26. */
@Composable
actual fun rememberBeforeVideoExport(then: () -> Unit): () -> Unit {
    val action by rememberUpdatedState(then)
    return remember { { action() } }
}

@OptIn(ExperimentalForeignApi::class)
actual suspend fun loadExportThumbnail(entry: ExportEntry, sizePx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
    runCatching {
        val image: CGImageRef? = if (entry.isVideo) {
            val generator = AVAssetImageGenerator(AVURLAsset(NSURL.fileURLWithPath(entry.path), null))
            generator.appliesPreferredTrackTransform = true
            generator.maximumSize = CGSizeMake(sizePx.toDouble(), sizePx.toDouble())
            @Suppress("DEPRECATION")
            generator.copyCGImageAtTime(CMTimeMake(0, 1), null, null)
        } else {
            val full = UIImage.imageWithContentsOfFile(entry.path) ?: return@runCatching null
            val scale = sizePx / minOf(full.size.useContents { width }, full.size.useContents { height })
            val target = full.size.useContents { CGSizeMake(width * scale, height * scale) }
            (full.imageByPreparingThumbnailOfSize(target) ?: full).CGImage
        }
        image?.let { cgImageToImageBitmap(it) }
    }.getOrNull()
}

/** Draws a Core Graphics image into BGRA bytes and hands them to Skia. */
@OptIn(ExperimentalForeignApi::class)
internal fun cgImageToImageBitmap(image: CGImageRef): ImageBitmap {
    val width = CGImageGetWidth(image).toInt()
    val height = CGImageGetHeight(image).toInt()
    val bytes = ByteArray(width * height * 4)
    bytes.usePinned { pinned ->
        val context = CGBitmapContextCreate(
            pinned.addressOf(0), width.toULong(), height.toULong(), 8u, (width * 4).toULong(),
            CGColorSpaceCreateDeviceRGB(),
            CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst.value or kCGBitmapByteOrder32Little,
        )
        CGContextDrawImage(context, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), image)
    }
    return Image.makeRaster(ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.PREMUL), bytes, width * 4)
        .toComposeImageBitmap()
}

actual fun formatDateTime(millis: Long): String {
    val formatter = NSDateFormatter()
    formatter.dateStyle = NSDateFormatterMediumStyle
    formatter.timeStyle = NSDateFormatterShortStyle
    return formatter.stringFromDate(NSDate.dateWithTimeIntervalSince1970(millis / 1000.0))
}
