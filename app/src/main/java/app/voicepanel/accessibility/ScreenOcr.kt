package app.voicepanel.accessibility

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.view.Display
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume

/** Last-resort "find this label on screen" when the accessibility tree has nothing usable. */
interface ScreenOcr {
    val isSupported: Boolean
    /** Screen-coordinate bounds of the first text block/line/word containing [label], or null. */
    suspend fun findText(label: String): Rect?
}

/**
 * ML Kit on-device text recognition over an accessibility screenshot.
 * Needs Android 11+ (takeScreenshot). On Android 10 [isSupported] is false.
 * The recognizer is created lazily so it costs nothing until used.
 */
class MlKitScreenOcr(private val service: AccessibilityService) : ScreenOcr {
    override val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    override suspend fun findText(label: String): Rect? {
        if (!isSupported) return null
        val bitmap = screenshot() ?: return null
        try {
            val result = suspendCancellableCoroutine<com.google.mlkit.vision.text.Text?> { cont ->
                recognizer.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                    .addOnFailureListener { if (cont.isActive) cont.resume(null) }
            } ?: return null
            val w = label.trim().lowercase(Locale.ROOT)
            // Prefer the smallest element that contains the label (most precise tap).
            for (block in result.textBlocks) for (line in block.lines) {
                line.elements.firstOrNull { it.text.lowercase(Locale.ROOT) == w }?.boundingBox?.let { return it }
                if (line.text.lowercase(Locale.ROOT).contains(w)) return line.boundingBox
            }
            return null
        } finally {
            bitmap.recycle()
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun screenshot(): Bitmap? = suspendCancellableCoroutine { cont ->
        service.takeScreenshot(
            Display.DEFAULT_DISPLAY,
            ContextCompat.getMainExecutor(service),
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(shot: AccessibilityService.ScreenshotResult) {
                    val hw = Bitmap.wrapHardwareBuffer(shot.hardwareBuffer, shot.colorSpace)
                    val soft = hw?.copy(Bitmap.Config.ARGB_8888, false)
                    hw?.recycle()
                    shot.hardwareBuffer.close()
                    if (cont.isActive) cont.resume(soft)
                }

                override fun onFailure(errorCode: Int) {
                    if (cont.isActive) cont.resume(null)
                }
            },
        )
    }
}
