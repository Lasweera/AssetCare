package com.assetcare.assetcare

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.concurrent.thread

class MainActivity : FlutterActivity() {
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "assetcare/pdf").setMethodCallHandler { call, result ->
            if (call.method != "render") return@setMethodCallHandler result.notImplemented()
            val bytes = call.arguments as ByteArray
            thread {
                try {
                    val pages = render(bytes)
                    runOnUiThread { result.success(pages) }
                } catch (e: Exception) {
                    runOnUiThread { result.error("pdf", "The file could not be read", null) }
                }
            }
        }
    }

    /** The first pages as pictures. The private copy needed to read them is deleted straight away. */
    private fun render(bytes: ByteArray): List<ByteArray> {
        val file = File.createTempFile("preview", ".pdf", cacheDir)
        try {
            file.writeBytes(bytes)
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
                return (0 until minOf(pdf.pageCount, 20)).map { index ->
                    pdf.openPage(index).use { page ->
                        val width = 1200
                        val height = width * page.height / page.width
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val out = ByteArrayOutputStream()
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                        bitmap.recycle()
                        out.toByteArray()
                    }
                }
            }
        } finally {
            file.delete()
        }
    }
}
