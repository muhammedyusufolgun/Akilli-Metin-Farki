package com.olgun.metinfarki

import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.graphics.Typeface
import android.util.Xml
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry

object ReportStyle {
    fun fg(k: Kind) = Color.parseColor(when(k) {
        Kind.SAME -> "#475569"; Kind.ADD -> "#166534"; Kind.DELETE -> "#B91C1C"
        Kind.CHANGE -> "#854D0E"; Kind.MOVE -> "#1D4ED8"
    })
    fun bg(k: Kind) = Color.parseColor(when(k) {
        Kind.SAME -> "#FFFFFF"; Kind.ADD -> "#DCFCE7"; Kind.DELETE -> "#FEE2E2"
        Kind.CHANGE -> "#FEF3C7"; Kind.MOVE -> "#DBEAFE"
    })
    fun append(target: SpannableStringBuilder, raw: String, kind: Kind, old: Boolean = false) {
        if (raw.isEmpty()) return
        val start = target.length
        target.append(raw)
        target.setSpan(ForegroundColorSpan(fg(kind)),start,target.length,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (kind != Kind.SAME) {
            target.setSpan(BackgroundColorSpan(bg(kind)),start,target.length,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (old && (kind == Kind.DELETE || kind == Kind.CHANGE)) target.setSpan(StrikethroughSpan(),start,target.length,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
    fun summary(r: Result): String = "Benzerlik: %${r.similarity}   |   Eklenen: ${r.count(Kind.ADD)}   |   Silinen: ${r.count(Kind.DELETE)}   |   Değişen: ${r.count(Kind.CHANGE)}   |   Taşınan blok ucu: ${r.count(Kind.MOVE)}" +
        if (r.approximate) "\nBüyük metin: yaklaşık eşleştirme." else ""
}

object Documents {
    private const val MAX_FILE = 20 * 1024 * 1024
    private const val MAX_XML = 8 * 1024 * 1024
    private fun readBounded(input: InputStream, max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            require(total <= max) { "Dosya boyutu desteklenen sınırı aşıyor." }
            out.write(buf,0,n)
        }
        return out.toByteArray()
    }
    fun readDocument(input: InputStream, name: String): String {
        val bytes = readBounded(input, MAX_FILE)
        val lower = name.lowercase()
        val result = when {
            lower.endsWith(".docx") || (bytes.size >= 4 && bytes[0] == 80.toByte() && bytes[1] == 75.toByte()) -> docx(bytes)
            lower.endsWith(".pdf") || bytes.take(5).toByteArray().toString(Charsets.US_ASCII) == "%PDF-" -> {
                PDDocument.load(bytes).use { doc ->
                    require(doc.numberOfPages <= 500) { "PDF en fazla 500 sayfa olabilir." }
                    val stripper = PDFTextStripper()
                    stripper.sortByPosition = true
                    stripper.getText(doc).also { require(it.isNotBlank()) { "PDF metin içermiyor; taranmış PDF için OCR gerekir." } }
                }
            }
            lower.endsWith(".doc") -> error("Eski .doc biçimi desteklenmiyor. Word'de .docx olarak kaydedin.")
            else -> {
                when {
                    bytes.size >= 2 && bytes[0] == 0xff.toByte() && bytes[1] == 0xfe.toByte() -> bytes.copyOfRange(2,bytes.size).toString(Charsets.UTF_16LE)
                    bytes.size >= 2 && bytes[0] == 0xfe.toByte() && bytes[1] == 0xff.toByte() -> bytes.copyOfRange(2,bytes.size).toString(Charsets.UTF_16BE)
                    else -> {
                        val utf = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
                        if (utf.contains('\uFFFD')) bytes.toString(CharsetTurkish) else utf
                    }
                }.also { require(!it.contains('\u0000')) { "Desteklenmeyen ikili dosya biçimi." } }
            }
        }
        require(result.length <= DiffEngine.MAX_TEXT) { "Metin 250.000 karakter sınırını aşıyor." }
        return result
    }
    private val CharsetTurkish = java.nio.charset.Charset.forName("windows-1254")

    private fun docx(bytes: ByteArray): String {
        var xml: ByteArray? = null
        ZipInputStream(bytes.inputStream()).use { zip ->
            var e = zip.nextEntry
            var count = 0
            var total = 0
            while (e != null) {
                require(++count <= 2000) { "Çok fazla arşiv girdisi." }
                // Read bounded entries, including non-document entries, to constrain decompression.
                val entry = readBounded(zip,MAX_XML)
                total += entry.size
                require(total <= MAX_FILE) { "Word arşivi fazla büyük." }
                if (e.name == "word/document.xml") { xml = entry; break }
                zip.closeEntry(); e = zip.nextEntry
            }
        }
        val content = xml ?: error("Geçerli bir DOCX belgesi bulunamadı.")
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES,true)
        p.setInput(content.inputStream(),null)
        val out = StringBuilder()
        var inText = false
        while (p.eventType != XmlPullParser.END_DOCUMENT) {
            when(p.eventType) {
                XmlPullParser.DOCDECL -> error("DTD içeren XML kabul edilmez.")
                XmlPullParser.START_TAG -> when(p.name) { "t" -> inText = true; "tab" -> out.append('\t'); "br","cr" -> out.append('\n') }
                XmlPullParser.TEXT -> if (inText) out.append(p.text)
                XmlPullParser.END_TAG -> when(p.name) { "t" -> inText = false; "p" -> out.append('\n') }
            }
            require(out.length <= DiffEngine.MAX_TEXT) { "Word belgesi çok uzun." }
            p.nextToken()
        }
        return out.toString().removeSuffix("\n")
    }
    private fun esc(s: String): String = buildString {
        for(c in s) when(c) {
            '&' -> append("&amp;"); '<' -> append("&lt;"); '>' -> append("&gt;"); '"' -> append("&quot;"); '\'' -> append("&apos;")
            else -> if (c >= ' ' || c == '\n' || c == '\r' || c == '\t') append(c)
        }
    }
    private fun ZipOutputStream.entry(name: String, body: String) {
        putNextEntry(ZipEntry(name)); write(body.toByteArray(Charsets.UTF_8)); closeEntry()
    }
    private const val XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
    private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/"
    private const val PKG = "http://schemas.openxmlformats.org/package/2006/relationships"
    private const val CT = "http://schemas.openxmlformats.org/package/2006/content-types"
    private fun rel(target: String) = "$XML<Relationships xmlns=\"$PKG\"><Relationship Id=\"rId1\" Type=\"${REL}officeDocument\" Target=\"$target\"/></Relationships>"
    private fun color(k: Kind) = "%06X".format(ReportStyle.fg(k) and 0xFFFFFF)
    private fun background(k: Kind) = "%06X".format(ReportStyle.bg(k) and 0xFFFFFF)
    fun writeWord(out: OutputStream, reports: List<LevelResult>) {
        val document = buildString {
            append("$XML<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>")
            fun paragraph(s: String) { append("<w:p><w:r><w:t xml:space=\"preserve\">${esc(s)}</w:t></w:r></w:p>") }
            paragraph("Akıllı Metin Farkı - Karşılaştırma Raporu")
            fun block(r: Result, old: Boolean) {
                paragraph(if(old) "ORİJİNAL METİN" else "YENİ METİN")
                append("<w:p>")
                for (c in r.chunks) {
                    val t = if(old) c.old else c.new
                    if (t.isEmpty()) continue
                    append("<w:r><w:rPr><w:color w:val=\"${color(c.kind)}\"/><w:shd w:val=\"clear\" w:fill=\"${background(c.kind)}\"/>")
                    if(old && c.kind in listOf(Kind.DELETE,Kind.CHANGE)) append("<w:strike/>")
                    append("</w:rPr>")
                    val parts = t.replace("\r\n","\n").replace('\r','\n').split('\n')
                    parts.forEachIndexed { i, s ->
                        if (i > 0) append("<w:br/>")
                        append("<w:t xml:space=\"preserve\">${esc(s)}</w:t>")
                    }
                    append("</w:r>")
                }
                append("</w:p>")
            }
            for ((index, entry) in reports.withIndex()) {
                if (index>0) append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
                paragraph("Analiz: ${entry.level.label}")
                paragraph(ReportStyle.summary(entry.result))
                block(entry.result,true); block(entry.result,false)
            }
            append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"900\" w:right=\"900\" w:bottom=\"900\" w:left=\"900\"/></w:sectPr></w:body></w:document>")
        }
        ZipOutputStream(out).use { z ->
            z.entry("[Content_Types].xml","$XML<Types xmlns=\"$CT\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>")
            z.entry("_rels/.rels",rel("word/document.xml")); z.entry("word/document.xml",document)
        }
    }
    private fun slices(s: String): List<String> {
        if(s.isEmpty()) return listOf("")
        val list = mutableListOf<String>(); var i=0
        while(i<s.length) {
            var end=(i+30000).coerceAtMost(s.length)
            if(end<s.length && Character.isHighSurrogate(s[end-1])) end--
            list.add(s.substring(i,end)); i=end
        }
        return list
    }
    fun writeExcel(out: OutputStream, reports: List<LevelResult>) {
        fun sheet(entry: LevelResult) = buildString {
            val r=entry.result
            append("$XML<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><cols><col min=\"1\" max=\"1\" width=\"25\" customWidth=\"1\"/><col min=\"2\" max=\"3\" width=\"65\" customWidth=\"1\"/></cols><sheetData>")
            var row=0
            fun line(a: String,b: String,c: String, style: Int) {
                row++
                append("<row r=\"$row\">")
                listOf(a,b,c).forEachIndexed { i, v -> append("<c r=\"${'A'+i}$row\" s=\"$style\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(v)}</t></is></c>") }
                append("</row>")
            }
            line("Benzerlik: %${r.similarity}",entry.level.label,if(r.approximate) "Yaklaşık eşleştirme" else "Normal eşleştirme",0)
            line("Fark blokları",ReportStyle.summary(r),"",0)
            line("Durum","Orijinal metin","Yeni metin",0)
            for (chunk in r.chunks) {
                val a=slices(chunk.old); val b=slices(chunk.new)
                repeat(maxOf(a.size,b.size)) { idx -> line(chunk.kind.label,a.getOrElse(idx){""},b.getOrElse(idx){""},chunk.kind.ordinal+1) }
            }
            append("</sheetData></worksheet>")
        }
        val styles = buildString {
            append("$XML<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><fonts count=\"6\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font>")
            Kind.entries.forEach { append("<font><sz val=\"11\"/><color rgb=\"FF${color(it)}\"/><name val=\"Calibri\"/></font>") }
            append("</fonts><fills count=\"7\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill>")
            Kind.entries.forEach { append("<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF${background(it)}\"/><bgColor indexed=\"64\"/></patternFill></fill>") }
            append("</fills><borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs><cellXfs count=\"6\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>")
            Kind.entries.forEach { append("<xf numFmtId=\"0\" fontId=\"${it.ordinal+1}\" fillId=\"${it.ordinal+2}\" borderId=\"0\" xfId=\"0\" applyFill=\"1\" applyFont=\"1\" applyAlignment=\"1\"><alignment wrapText=\"1\" vertical=\"top\"/></xf>") }
            append("</cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>")
        }
        ZipOutputStream(out).use { z ->
            val sheets=reports.indices.joinToString("") { i -> "<Override PartName=\"/xl/worksheets/sheet${i+1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" }
            val typeXml="$XML<Types xmlns=\"$CT\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>$sheets<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/></Types>"
            z.entry("[Content_Types].xml",typeXml)
            z.entry("_rels/.rels",rel("xl/workbook.xml"))
            val sheetTags=reports.mapIndexed { i,entry -> "<sheet name=\"${esc(entry.level.label)}\" sheetId=\"${i+1}\" r:id=\"rId${i+1}\"/>" }.joinToString("")
            z.entry("xl/workbook.xml","$XML<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>$sheetTags</sheets></workbook>")
            val sheetRels=reports.indices.joinToString("") { i -> "<Relationship Id=\"rId${i+1}\" Type=\"${REL}worksheet\" Target=\"worksheets/sheet${i+1}.xml\"/>" }
            z.entry("xl/_rels/workbook.xml.rels","$XML<Relationships xmlns=\"$PKG\">$sheetRels<Relationship Id=\"rId${reports.size+1}\" Type=\"${REL}styles\" Target=\"styles.xml\"/></Relationships>")
            reports.forEachIndexed { i,entry -> z.entry("xl/worksheets/sheet${i+1}.xml",sheet(entry)) }
            z.entry("xl/styles.xml",styles)
        }
    }
    fun writePdf(out: OutputStream, reports: List<LevelResult>) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize=11f; color=Color.BLACK }
        val pdf=PdfDocument()
        try {
            var number=1
            for (entry in reports) {
                val r=entry.result
                val text=SpannableStringBuilder()
                fun heading(s: String) {
                    val start=text.length; text.append(s).append("\n")
                    text.setSpan(StyleSpan(Typeface.BOLD),start,text.length,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                heading("Akıllı Metin Farkı - Karşılaştırma Raporu")
                heading("Analiz: ${entry.level.label}")
                text.append(ReportStyle.summary(r)).append("\n\n")
                heading("ORİJİNAL METİN")
                r.chunks.forEach { ReportStyle.append(text,it.old,it.kind,true) }
                text.append("\n\n"); heading("YENİ METİN")
                r.chunks.forEach { ReportStyle.append(text,it.new,it.kind,false) }
                val layout=StaticLayout.Builder.obtain(text,0,text.length,paint,515).setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build()
                var line=0
                while(line<layout.lineCount) {
                    val top=layout.getLineTop(line)
                    var end=line+1
                    while(end<layout.lineCount && layout.getLineBottom(end)-top <= 750) end++
                    val bottom=layout.getLineBottom(end-1)
                    val p=pdf.startPage(PdfDocument.PageInfo.Builder(595,842,number).create())
                    val canvas=p.canvas
                    canvas.save(); canvas.clipRect(40f,40f,555f,40f+(bottom-top)); canvas.translate(40f,40f-top); layout.draw(canvas); canvas.restore()
                    canvas.drawText("${entry.level.label} analizi • Sayfa $number",40f,815f,paint)
                    pdf.finishPage(p)
                    number++; line=end
                }
            }
            pdf.writeTo(out)
        } finally { pdf.close() }
    }
}
