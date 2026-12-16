package com.example.coloros17dialer.core.poster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import java.io.File
import java.io.FileOutputStream

/**
 * Local full-screen Contact Poster store (`filesDir/posters/<normalized>.jpg`).
 * Automatically downscales selected photos to <= 900x1600 JPEG (~85KB) for instant 120Hz display
 * behind Smoked Liquid Glass on InCallActivity without any external storage permissions.
 */
object ContactPosterStore {

    private fun posterFile(context: Context, rawNumber: String?): File? {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber)
            .filter { it.isDigit() }
        if (norm.length < 3) return null
        val dir = File(context.filesDir, "posters")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "poster_$norm.jpg")
    }

    fun hasPoster(context: Context, rawNumber: String?): Boolean {
        val f = posterFile(context, rawNumber) ?: return false
        return f.exists() && f.length() > 0L
    }

    fun savePosterFromUri(context: Context, rawNumber: String?, sourceUri: Uri): Boolean {
        val outFile = posterFile(context, rawNumber) ?: return false
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false

            var sample = 1
            while (bounds.outWidth / sample > 1080 || bounds.outHeight / sample > 1920) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return false

            FileOutputStream(outFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 86, fos)
            }
            bmp.recycle()
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun loadPosterBitmap(context: Context, rawNumber: String?): Bitmap? {
        val f = posterFile(context, rawNumber) ?: return null
        if (!f.exists()) return null
        return try {
            BitmapFactory.decodeFile(f.absolutePath)
        } catch (_: Throwable) {
            null
        }
    }

    fun removePoster(context: Context, rawNumber: String?): Boolean {
        val f = posterFile(context, rawNumber) ?: return false
        return if (f.exists()) f.delete() else false
    }
}
