package com.asciiwallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

/**
 * Private storage for the hidden Goon Corner image. The source is stretched,
 * never cropped, into a square 1024x1024 PNG. Nothing is exposed through
 * MediaStore or shared storage, so no storage permission is needed.
 */
object GoonStore {
    private const val FILE_NAME = "goon_corner.png"
    private const val SQUARE_SIZE = 1024

    fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    fun hasImage(context: Context): Boolean {
        val file = file(context)
        return file.isFile && file.length() > 0L
    }

    fun import(context: Context, uri: Uri): Boolean {
        var source: Bitmap? = null
        var square: Bitmap? = null
        return try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false

            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SQUARE_SIZE) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            source = resolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, options)
            } ?: return false

            square = Bitmap.createBitmap(SQUARE_SIZE, SQUARE_SIZE, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(square)
            canvas.drawColor(Color.BLACK)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(source, null, Rect(0, 0, SQUARE_SIZE, SQUARE_SIZE), paint)

            val target = file(context)
            val temporary = File(target.parentFile, "$FILE_NAME.tmp")
            FileOutputStream(temporary).use { output ->
                if (!square.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                    return false
                }
            }
            if (temporary.length() <= 0L) {
                temporary.delete()
                return false
            }
            if (target.exists() && !target.delete()) {
                temporary.delete()
                return false
            }
            if (!temporary.renameTo(target)) {
                temporary.delete()
                return false
            }
            true
        } catch (_: Throwable) {
            false
        } finally {
            square?.recycle()
            source?.recycle()
        }
    }

    fun load(context: Context): Bitmap? {
        return try {
            val file = file(context)
            if (!file.isFile) null else BitmapFactory.decodeFile(file.absolutePath)
        } catch (_: Throwable) {
            null
        }
    }
}
