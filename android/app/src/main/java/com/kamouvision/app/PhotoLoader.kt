package com.kamouvision.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.ImageView
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Lightweight photo loader for the home carousel.
 * Downloads only HTTPS Pexels image URLs and keeps a small disk cache.
 */
internal object PhotoLoader {
    private val executor = Executors.newFixedThreadPool(2)
    private val memory = object : android.util.LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun load(context: Context, imageUrl: String, target: ImageView) {
        if (!imageUrl.startsWith("https://images.pexels.com/")) return
        target.tag = imageUrl
        memory.get(imageUrl)?.let {
            target.setImageBitmap(it)
            return
        }
        executor.execute {
            try {
                val cacheDir = File(context.cacheDir, "kamou-home-photos").apply { mkdirs() }
                val file = File(cacheDir, imageUrl.hashCode().toUInt().toString(16) + ".jpg")
                if (!file.exists() || file.length() == 0L) {
                    val connection = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 10000
                        readTimeout = 12000
                        instanceFollowRedirects = false
                        setRequestProperty("User-Agent", "KAMOU-VISION-Android")
                    }
                    try {
                        connection.connect()
                        if (connection.responseCode != HttpURLConnection.HTTP_OK) return@execute
                        val input = connection.inputStream
                        try {
                            file.outputStream().use { output ->
                                val buffer = ByteArray(8192)
                                var total = 0
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    total += count
                                    if (total > 4 * 1024 * 1024) throw IllegalStateException("Photo too large")
                                    output.write(buffer, 0, count)
                                }
                            }
                        } finally {
                            input.close()
                        }
                    } finally {
                        connection.disconnect()
                    }
                }
                val decodeOptions = BitmapFactory.Options().apply { inSampleSize = 2 }
                val bitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOptions) ?: return@execute
                memory.put(imageUrl, bitmap)
                target.post {
                    if (target.tag == imageUrl) target.setImageBitmap(bitmap)
                }
            } catch (_: Exception) {
                // Keep the local vector fallback visible when offline or when a photo is unavailable.
            }
        }
    }
}
