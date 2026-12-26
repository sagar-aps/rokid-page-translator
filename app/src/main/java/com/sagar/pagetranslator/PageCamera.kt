package com.sagar.pagetranslator

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapRegionDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.provider.MediaStore
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.coroutines.resumeWithException

/** Live viewfinder plus one still per page. Open only while aiming, to spare the battery. */
class PageCamera(private val activity: ComponentActivity) {
    private var provider: ProcessCameraProvider? = null
    private var capture: ImageCapture? = null

    suspend fun open(view: PreviewView, frame: FrameView) {
        val provider = ProcessCameraProvider.awaitInstance(activity).also { provider = it }
        val selector = provider.availableCameraInfos.firstOrNull()?.cameraSelector
            ?: throw PageException("No camera available.")
        // Same 4:3 shape for both, so the frame on screen and the crop of the photo agree.
        val preview = Preview.Builder().setResolutionSelector(
            ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build(),
        ).build()
        val capture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setFlashMode(ImageCapture.FLASH_MODE_OFF)
            .setResolutionSelector(
                // Book print is small in a wide-angle shot: ask for all 12 MP.
                ResolutionSelector.Builder().setResolutionStrategy(
                    ResolutionStrategy(Size(4032, 3024), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER),
                ).build(),
            )
            .build()
        provider.unbindAll()
        provider.bindToLifecycle(activity, selector, preview, capture)
        preview.surfaceProvider = view.surfaceProvider
        this.capture = capture
        preview.resolutionInfo?.let { info ->
            val sideways = info.rotationDegrees % 180 != 0
            val size = info.resolution
            if (sideways) frame.setPicture(size.height, size.width) else frame.setPicture(size.width, size.height)
        }
    }

    /** What the hardware can do about blur, for the page record. */
    @OptIn(ExperimentalCamera2Interop::class)
    fun limits(): String {
        val info = provider?.availableCameraInfos?.firstOrNull()?.let(Camera2CameraInfo::from) ?: return "camera unknown"
        return "camera exposure=${info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)}ns " +
            "iso=${info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)} " +
            "compensation=${info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)} " +
            "nearestFocus=${info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE)} " +
            "level=${info.getCameraCharacteristic(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)} " +
            "capabilities=${info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toList()}"
    }

    fun close() {
        provider?.unbindAll()
        capture = null
    }

    /**
     * The photo as a JPEG, still packed. It is always the full sensor picture: the camera's own zoom
     * adds noise and smears small print.
     */
    suspend fun shoot(saveAs: String?): Photo {
        val capture = capture ?: throw PageException("The camera is not ready yet. Tap again.")
        return capture.await().use { image ->
            val buffer = image.planes[0].buffer.duplicate().apply { rewind() }
            val jpeg = ByteArray(buffer.remaining()).also(buffer::get)
            if (saveAs != null) savePhoto(jpeg, saveAs)
            Photo(jpeg, image.imageInfo.rotationDegrees)
        }
    }

    /** Keeps the untouched JPEG (with its exposure data) in the gallery, to diagnose bad pages. */
    private suspend fun savePhoto(jpeg: ByteArray, name: String) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/Camera")
        }
        val resolver = activity.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Could not save the photo")
        resolver.openOutputStream(uri)!!.use { it.write(jpeg) }
    }

    private suspend fun ImageCapture.await(): ImageProxy = suspendCancellableCoroutine { cont ->
        takePicture(
            ContextCompat.getMainExecutor(activity),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) = cont.resume(image) { _, _, _ -> image.close() }
                override fun onError(e: ImageCaptureException) = cont.resumeWithException(e)
            },
        )
    }
}

internal fun Bitmap.turned(degrees: Int): Bitmap =
    if (degrees == 0) this
    else Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { postRotate(degrees.toFloat()) }, true)

/** A photo as the camera packed it, with the clockwise rotation that makes it upright. */
class Photo(private val jpeg: ByteArray, private val rotation: Int) {
    /**
     * The upright page inside the frame. Only that part is unpacked: the whole photo takes 48 MB, and
     * the glasses closed the app for lack of memory when it was unpacked twice (2026-12-26).
     * [zoom] is the viewfinder's, and decides how much around the page is left out.
     */
    fun page(zoom: Float): Bitmap {
        val decoder = BitmapRegionDecoder.newInstance(jpeg, 0, jpeg.size, false)
            ?: throw IOException("Unreadable photo")
        try {
            val sideways = rotation % 180 != 0
            val upright = if (sideways) PageFrame.inside(decoder.height, decoder.width, zoom)
            else PageFrame.inside(decoder.width, decoder.height, zoom)
            val stored = PageFrame.beforeRotation(upright, decoder.width, decoder.height, rotation)
            val part = decoder.decodeRegion(
                Rect(stored.left, stored.top, stored.left + stored.width, stored.top + stored.height), null,
            )
            return part.turned(rotation).also { if (it !== part) part.recycle() }
        } finally {
            decoder.recycle()
        }
    }
}
