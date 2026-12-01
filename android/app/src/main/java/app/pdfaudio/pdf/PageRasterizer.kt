package app.pdfaudio.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri

class PageRasterizer(private val context: Context) {
    /** Renders one page on white, scaled so its long edge is [longEdgePx]. Caller recycles the bitmap. */
    fun render(uri: Uri, pageIndex: Int, longEdgePx: Int = 2000): Bitmap {
        val fd = context.contentResolver.openFileDescriptor(uri, "r") ?: throw PdfUnreadable()
        // shortcut: PdfRenderer can't open password-protected files below API 35; scanned + encrypted pages stay unread.
        return PdfRenderer(fd).use { renderer ->
            renderer.openPage(pageIndex).use { page ->
                val scale = longEdgePx.toFloat() / maxOf(page.width, page.height)
                val bmp = Bitmap.createBitmap((page.width * scale).toInt(), (page.height * scale).toInt(), Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp
            }
        }
    }
}
