package io.github.barista9409.meishi.print

import android.content.Context
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import java.io.FileOutputStream
import java.io.OutputStream

/** 宛名を PDF にする・印刷する（Android の印刷。プリンターのほか「PDF で保存」も選べる） */
object PrintDoc {
    /** 1mm を PDF の点（1/72 インチ）に */
    private const val PT = 72f / 25.4f

    /** はがき1枚1ページの PDF を書く */
    fun write(context: Context, list: List<Atena>, sender: Sender, offsetX: Float, offsetY: Float, out: OutputStream, font: String = Postcard.DEFAULT_FONT, zoom: Float = 1f) {
        val tf = Postcard.typeface(context, font)
        val doc = PdfDocument()
        try {
            list.forEachIndexed { i, a ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder((Postcard.W * PT).toInt(), (Postcard.H * PT).toInt(), i + 1).create())
                Postcard.draw(page.canvas, a, sender, tf, PT, offsetX, offsetY, zoom = zoom)
                doc.finishPage(page)
            }
            doc.writeTo(out)
        } finally { doc.close() }
    }

    /** 印刷の画面を開く（用紙ははがきを選んでおく） */
    fun print(context: Context, list: List<Atena>, sender: Sender, offsetX: Float, offsetY: Float, title: String, font: String = Postcard.DEFAULT_FONT, zoom: Float = 1f) {
        val pm = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
        val attrs = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.JPN_HAGAKI)
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS).setColorMode(PrintAttributes.COLOR_MODE_MONOCHROME).build()
        pm.print(title, object : PrintDocumentAdapter() {
            override fun onLayout(old: PrintAttributes?, new: PrintAttributes, cancel: CancellationSignal, cb: LayoutResultCallback, extras: Bundle?) {
                if (cancel.isCanceled) { cb.onLayoutCancelled(); return }
                cb.onLayoutFinished(PrintDocumentInfo.Builder("$title.pdf").setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(list.size).build(), true)
            }

            override fun onWrite(pages: Array<out PageRange>, dest: ParcelFileDescriptor, cancel: CancellationSignal, cb: WriteResultCallback) {
                runCatching { FileOutputStream(dest.fileDescriptor).use { write(context, list, sender, offsetX, offsetY, it, font, zoom) } }
                    .onSuccess { cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) }
                    .onFailure { cb.onWriteFailed(it.message) }
            }
        }, attrs)
    }
}
