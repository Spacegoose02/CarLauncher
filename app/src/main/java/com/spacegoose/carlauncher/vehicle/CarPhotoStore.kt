package com.spacegoose.carlauncher.vehicle

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.exifinterface.media.ExifInterface
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** How the car photo's background was taken out. */
enum class CutOut(val message: String) {
    MODEL("Background removed."),
    SIMPLE("Background removed with the simple method. A plain backdrop works best."),
    NONE("Couldn't find the background, so the whole photo is used."),
    ORIGINAL("Using the whole photo."),
}

/**
 * The photo of the car for the My car card: the picked photo with its background cut out, kept as a PNG in the
 * app's files. Google's on-device subject segmentation does the cut-out when Play services can provide it (it
 * downloads a small model the first time); otherwise [BackgroundRemoval] flood-fills a plain background away.
 */
class CarPhotoStore(context: Context) {
    private val app = context.applicationContext
    private val file = File(app.filesDir, "car_photo.png")
    private val _photo = MutableStateFlow<ImageBitmap?>(null)
    val photo: StateFlow<ImageBitmap?> = _photo.asStateFlow()

    suspend fun load() {
        _photo.value = withContext(Dispatchers.IO) {
            if (!file.exists()) null else runCatching { BitmapFactory.decodeFile(file.path)?.asImageBitmap() }.getOrNull()
        }
    }

    /** Takes in a picked photo; [removeBackground] false keeps it whole. Returns how it went, or null on failure. */
    suspend fun save(uri: Uri, removeBackground: Boolean): CutOut? = withContext(Dispatchers.IO) {
        val source = decode(uri) ?: return@withContext null
        var how = CutOut.ORIGINAL
        val result = if (!removeBackground) source else {
            val model = runCatching { segment(source) }.getOrNull()
            if (model != null) {
                how = CutOut.MODEL
                model
            } else {
                val simple = simpleCutOut(source)
                how = if (simple != null) CutOut.SIMPLE else CutOut.NONE
                simple ?: source
            }
        }
        val trimmed = if (how == CutOut.MODEL || how == CutOut.SIMPLE) trim(result) else result
        runCatching { file.outputStream().use { trimmed.compress(Bitmap.CompressFormat.PNG, 100, it) } }.getOrNull() ?: return@withContext null
        _photo.value = trimmed.asImageBitmap()
        how
    }

    fun clear() {
        file.delete()
        _photo.value = null
    }

    /** The photo, upright and no bigger than [MAX_SIDE]. */
    private fun decode(uri: Uri): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val bitmap = app.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val rotation = app.contentResolver.openInputStream(uri)?.use {
            ExifInterface(it).rotationDegrees
        } ?: 0
        if (rotation == 0) bitmap
        else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
    }.getOrNull()

    /** Google's subject segmentation, or null when Play services or its model can't be had within a minute. */
    private suspend fun segment(bitmap: Bitmap): Bitmap? {
        val segmenter = SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableForegroundBitmap().build())
        try {
            // Sideloaded apps don't get the model at install time: ask Play services for it now.
            val installed = withTimeoutOrNull(MODEL_WAIT_MS) {
                ModuleInstall.getClient(app).installModules(ModuleInstallRequest.newBuilder().addApi(segmenter).build()).await()
                true
            } ?: return null
            if (!installed) return null
            return segmenter.process(InputImage.fromBitmap(bitmap, 0)).await().foregroundBitmap
        } finally {
            segmenter.close()
        }
    }

    private fun simpleCutOut(bitmap: Bitmap): Bitmap? {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        val argb = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false)
        argb.getPixels(pixels, 0, w, 0, 0, w, h)
        val cut = BackgroundRemoval.cutOut(pixels, w, h) ?: return null
        return Bitmap.createBitmap(cut, w, h, Bitmap.Config.ARGB_8888)
    }

    /** Crops away the transparent margin, so the car fills the card. */
    private fun trim(bitmap: Bitmap): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        var left = w
        var right = -1
        var top = h
        var bottom = -1
        for (y in 0 until h) for (x in 0 until w) {
            if ((pixels[y * w + x] ushr 24) > 16) {
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                if (y > bottom) bottom = y
            }
        }
        if (right < left || bottom < top) return bitmap
        return Bitmap.createBitmap(bitmap, left, top, right - left + 1, bottom - top + 1)
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
        addOnCanceledListener { cont.cancel() }
    }

    private companion object {
        const val MAX_SIDE = 1280
        const val MODEL_WAIT_MS = 60_000L
    }
}
