package app.pdfaudio.pdf

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File

/** Builds test PDFs in code: each entry is a page's text, or null for a page with only a drawn shape. */
object PdfFixtures {
    fun write(file: File, pages: List<String?>, userPassword: String? = null): File {
        PDDocument().use { doc ->
            for (text in pages) {
                val page = PDPage()
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    if (text == null) {
                        cs.addRect(100f, 100f, 300f, 300f)
                        cs.fill()
                    } else {
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, 12f)
                        cs.newLineAtOffset(72f, 700f)
                        cs.showText(text)
                        cs.endText()
                    }
                }
            }
            if (userPassword != null) {
                doc.protect(StandardProtectionPolicy("owner", userPassword, AccessPermission()).apply { encryptionKeyLength = 128 })
            }
            doc.save(file)
        }
        return file
    }
}
