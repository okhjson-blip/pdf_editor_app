package com.simplepdf.editor.data.pdf

import android.content.Context
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Generates a built-in Korean sample PDF in app cacheDir so first-time users
 * can immediately try editing, deleting, and saving text lines without hunting for a file.
 */
object SamplePdfGenerator {

    private const val SAMPLES_DIR = "samples"
    private const val SAMPLE_FILE_NAME = "간편PDF편집기_체험문서.pdf"

    suspend fun createSamplePdf(context: Context): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val samplesDir = File(context.cacheDir, SAMPLES_DIR).apply { mkdirs() }
            val target = File(samplesDir, SAMPLE_FILE_NAME)

            PDDocument().use { doc ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                val font = context.assets.open(PdfTextWriter.FONT_ASSET_PATH).use { stream ->
                    PDType0Font.load(doc, stream, true)
                }

                PDPageContentStream(doc, page).use { cs ->
                    drawLine(cs, font, "간편 PDF 편집기 체험 문서", 18f, 56f, 760f)
                    drawLine(cs, font, "파란 점선으로 표시된 문장을 탭하면 내용을 바로 수정할 수 있습니다.", 12f, 56f, 720f)
                    drawLine(cs, font, "작성자: 홍길동 (여기를 탭해 내 이름으로 바꿔 보세요)", 13f, 56f, 675f)
                    drawLine(cs, font, "예상 금액: 10,000원 (숫자나 글자 크기·색상을 변경해 보세요)", 13f, 56f, 640f)
                    drawLine(cs, font, "메모: 필요 없는 줄은 편집 창에서 '줄 삭제' 버튼으로 지울 수 있습니다.", 12f, 56f, 605f)
                    drawLine(cs, font, "수정이 끝나면 우측 하단 '저장하기' 버튼으로 사본 저장이나 공유를 해보세요.", 11f, 56f, 560f)
                }

                doc.save(target)
            }
            target
        }
    }

    private fun drawLine(
        cs: PDPageContentStream,
        font: PDType0Font,
        text: String,
        fontSizePt: Float,
        x: Float,
        y: Float
    ) {
        cs.beginText()
        cs.setFont(font, fontSizePt)
        cs.newLineAtOffset(x, y)
        cs.showText(text)
        cs.endText()
    }
}
