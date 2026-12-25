package com.sagar.pagetranslator

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Matrix
import android.provider.MediaStore
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.camera.core.Camera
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resumeWithException

/** Live viewfinder plus one still per page. Open only while aiming, to spare the battery. */
class PageCamera(private val activity: ComponentActivity) {
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var capture: ImageCapture? = null

    suspend fun open(view: PreviewView, frame: FrameView, zoom: Float) {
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
        camera = provider.bindToLifecycle(activity, selector, preview, capture)
        preview.surfaceProvider = view.surfaceProvider
        this.capture = capture
        zoomTo(zoom)
        preview.resolutionInfo?.let { info ->
            val sideways = info.rotationDegrees % 180 != 0
            val size = info.resolution
            if (sideways) frame.setPicture(size.height, size.width) else frame.setPicture(size.width, size.height)
        }
    }

    /** Zooms as far as the camera allows and returns the zoom in effect. */
    fun zoomTo(zoom: Float): Float {
        val camera = camera ?: return zoom
        val range = camera.cameraInfo.zoomState.value ?: return zoom
        return zoom.coerceIn(range.minZoomRatio, range.maxZoomRatio).also { camera.cameraControl.setZoomRatio(it) }
    }

    fun close() {
        provider?.unbindAll()
        camera = null
        capture = null
    }

    /** The upright page, cropped to the frame. */
    suspend fun shoot(save: Boolean): Bitmap {
        val capture = capture ?: throw PageException("The camera is not ready yet. Tap again.")
        return capture.await().use {
            if (save) savePhoto(it)
            it.toBitmap().turned(it.imageInfo.rotationDegrees).croppedToPage()
        }
    }

    /** Keeps the untouched JPEG (with its exposure data) in the gallery, to diagnose bad pages. */
    private suspend fun savePhoto(image: ImageProxy) = withContext(Dispatchers.IO) {
        val buffer = image.planes[0].buffer.duplicate().apply { rewind() }
        val jpeg = ByteArray(buffer.remaining()).also(buffer::get)
        val name = "page_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date()) + ".jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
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

internal fun Bitmap.croppedToPage(): Bitmap {
    val page = PageFrame.inside(width, height)
    return Bitmap.createBitmap(this, page.left, page.top, page.width, page.height)
}
