package ir.fanavaran.payamyar

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

/** خواندن و ساختن فایل‌های xlsx و csv بدون کتابخانه اضافه. */
object Tables {
    private const val MAX_BYTES = 8 * 1024 * 1024

    fun read(input: InputStream): List<List<String>> {
        val bytes = readLimited(input)
        val isZip = bytes.size > 3 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        if (isZip) return readXlsx(bytes)
        if (bytes.size > 1 && bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte()) {
            throw IllegalArgumentException("فایل xls قدیمی پشتیبانی نمی‌شود. آن را با قالب xlsx ذخیره کنید.")
        }
        return parseText(decode(bytes))
    }

    private fun readLimited(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            require(out.size() <= MAX_BYTES * 4) { "فایل خیلی بزرگ است" }
        }
        return out.toByteArray()
    }

    private fun decode(bytes: ByteArray): String {
        if (bytes.size > 1 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, Charsets.UTF_16).removePrefix("﻿")
        }
        return try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: Exception) {
            String(bytes, Charset.forName("windows-1256"))
        }.removePrefix("﻿")
    }

    /** متن csv یا متن چسبانده‌شده. جداکننده: تب، ویرگول، نقطه‌ویرگول یا «،». */
    fun parseText(text: String): List<List<String>> {
        val first = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val delimiter = listOf('\t', ';', ',', '،').maxByOrNull { d -> first.count { it == d } }
            ?.takeIf { d -> first.contains(d) } ?: ','
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        fun endCell() {
            row.add(cell.toString().trim())
            cell.setLength(0)
        }
        fun endRow() {
            endCell()
            if (row.any { it.isNotEmpty() }) rows.add(row)
            row = mutableListOf()
        }
        while (i < text.length) {
            val ch = text[i]
            if (quoted) {
                if (ch == '"' && text.getOrNull(i + 1) == '"') {
                    cell.append('"')
                    i++
                } else if (ch == '"') quoted = false
                else cell.append(ch)
            } else when (ch) {
                '"' -> if (cell.isBlank()) quoted = true else cell.append(ch)
                delimiter -> endCell()
                '\n' -> endRow()
                '\r' -> {}
                else -> cell.append(ch)
            }
            i++
        }
        endRow()
        return rows
    }

    private fun readXlsx(bytes: ByteArray): List<List<String>> {
        val parts = HashMap<String, ByteArray>()
        var total = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (name == "xl/sharedStrings.xml" || (name.startsWith("xl/worksheets/") && name.endsWith(".xml"))) {
                    val data = readLimited(zip)
                    total += data.size
                    require(total <= MAX_BYTES * 4) { "فایل خیلی بزرگ است" }
                    parts[name] = data
                }
            }
        }
        val shared = parts["xl/sharedStrings.xml"]?.let { sharedStrings(it) } ?: emptyList()
        val sheet = parts.keys.filter { it.startsWith("xl/worksheets/") }
            .minByOrNull { it.filter(Char::isDigit).toIntOrNull() ?: Int.MAX_VALUE }
            ?: throw IllegalArgumentException("برگه‌ای در فایل Excel پیدا نشد")
        return sheetRows(parts.getValue(sheet), shared)
    }

    private fun parse(data: ByteArray, handler: DefaultHandler) {
        SAXParserFactory.newInstance().newSAXParser().parse(ByteArrayInputStream(data), handler)
    }

    private fun tag(localName: String?, qName: String?) =
        (qName?.ifEmpty { localName } ?: localName.orEmpty()).substringAfter(':')

    private fun sharedStrings(data: ByteArray): List<String> {
        val list = mutableListOf<String>()
        parse(data, object : DefaultHandler() {
            val text = StringBuilder()
            var inText = false
            var phonetic = false
            override fun startElement(uri: String?, localName: String?, qName: String?, a: Attributes?) {
                when (tag(localName, qName)) {
                    "si" -> text.setLength(0)
                    "rPh" -> phonetic = true
                    "t" -> inText = !phonetic
                }
            }
            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inText) text.append(ch, start, length)
            }
            override fun endElement(uri: String?, localName: String?, qName: String?) {
                when (tag(localName, qName)) {
                    "t" -> inText = false
                    "rPh" -> phonetic = false
                    "si" -> list.add(text.toString())
                }
            }
        })
        return list
    }

    private fun sheetRows(data: ByteArray, shared: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        parse(data, object : DefaultHandler() {
            var row = mutableListOf<String>()
            var type = ""
            var column = 0
            var inValue = false
            val value = StringBuilder()
            override fun startElement(uri: String?, localName: String?, qName: String?, a: Attributes?) {
                when (tag(localName, qName)) {
                    "row" -> row = mutableListOf()
                    "c" -> {
                        type = a?.getValue("t").orEmpty()
                        val ref = a?.getValue("r").orEmpty().takeWhile { it.isLetter() }
                        column = if (ref.isEmpty()) row.size
                        else ref.fold(0) { n, ch -> n * 26 + (ch.uppercaseChar() - 'A' + 1) } - 1
                        value.setLength(0)
                    }
                    "v", "t" -> inValue = true
                }
            }
            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inValue) value.append(ch, start, length)
            }
            override fun endElement(uri: String?, localName: String?, qName: String?) {
                when (tag(localName, qName)) {
                    "v", "t" -> inValue = false
                    "c" -> if (column in 0..200) {
                        while (row.size <= column) row.add("")
                        val raw = value.toString()
                        row[column] = when (type) {
                            "s" -> raw.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
                            "", "n" -> plainNumber(raw)
                            else -> raw
                        }.trim()
                    }
                    "row" -> if (row.any { it.isNotEmpty() }) rows.add(row)
                }
            }
        })
        return rows
    }

    /** Excel شماره‌ها را گاهی به شکل 9.12E9 یا 912.0 ذخیره می‌کند. */
    private fun plainNumber(s: String): String =
        if (s.isEmpty()) s else s.toBigDecimalOrNull()?.stripTrailingZeros()?.toPlainString() ?: s

    private fun escape(s: String) = buildString {
        for (ch in s) when {
            ch == '&' -> append("&amp;")
            ch == '<' -> append("&lt;")
            ch == '>' -> append("&gt;")
            ch == '"' -> append("&quot;")
            ch < ' ' && ch != '\n' && ch != '\t' -> {}
            else -> append(ch)
        }
    }

    class Sheet(val name: String, val header: List<String>, val rows: List<List<String>>)

    fun xlsx(header: List<String>, rows: List<List<String>>) = workbook(listOf(Sheet("Sheet1", header, rows)))

    private fun sheetXml(header: List<String>, rows: List<List<String>>): String {
        val sheet = StringBuilder()
        sheet.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
        sheet.append("<sheetViews><sheetView workbookViewId=\"0\" rightToLeft=\"1\"/></sheetViews>")
        sheet.append("<cols><col min=\"1\" max=\"${header.size}\" width=\"24\" customWidth=\"1\"/></cols><sheetData>")
        (listOf(header) + rows).forEachIndexed { i, row ->
            sheet.append("<row>")
            for (cell in row) {
                sheet.append("<c t=\"inlineStr\" s=\"${if (i == 0) 1 else 0}\"><is><t xml:space=\"preserve\">")
                    .append(escape(cell)).append("</t></is></c>")
            }
            sheet.append("</row>")
        }
        sheet.append("</sheetData></worksheet>")
        return sheet.toString()
    }

    /** همه خانه‌ها متنی ذخیره می‌شوند تا صفر اول شماره حفظ شود. */
    fun workbook(sheets: List<Sheet>): ByteArray {
        val main = "http://schemas.openxmlformats.org"
        val type = "application/vnd.openxmlformats-officedocument.spreadsheetml"
        val files = listOf(
            "[Content_Types].xml" to "<Types xmlns=\"$main/package/2006/content-types\">" +
                "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                "<Override PartName=\"/xl/workbook.xml\" ContentType=\"$type.sheet.main+xml\"/>" +
                sheets.indices.joinToString("") { "<Override PartName=\"/xl/worksheets/sheet${it + 1}.xml\" ContentType=\"$type.worksheet+xml\"/>" } +
                "<Override PartName=\"/xl/styles.xml\" ContentType=\"$type.styles+xml\"/></Types>",
            "_rels/.rels" to "<Relationships xmlns=\"$main/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"$main/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>",
            "xl/workbook.xml" to "<workbook xmlns=\"$main/spreadsheetml/2006/main\" xmlns:r=\"$main/officeDocument/2006/relationships\">" +
                "<sheets>" + sheets.mapIndexed { i, s -> "<sheet name=\"${escape(s.name)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>" }
                    .joinToString("") + "</sheets></workbook>",
            "xl/_rels/workbook.xml.rels" to "<Relationships xmlns=\"$main/package/2006/relationships\">" +
                sheets.indices.joinToString("") { "<Relationship Id=\"rId${it + 1}\" Type=\"$main/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${it + 1}.xml\"/>" } +
                "<Relationship Id=\"rId${sheets.size + 1}\" Type=\"$main/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>",
            "xl/styles.xml" to "<styleSheet xmlns=\"$main/spreadsheetml/2006/main\">" +
                "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Tahoma\"/></font><font><b/><sz val=\"11\"/><name val=\"Tahoma\"/></font></fonts>" +
                "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>" +
                "<borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf/></cellStyleXfs>" +
                "<cellXfs count=\"2\"><xf/><xf fontId=\"1\" applyFont=\"1\"/></cellXfs></styleSheet>"
        ) + sheets.mapIndexed { i, s -> "xl/worksheets/sheet${i + 1}.xml" to sheetXml(s.header, s.rows) }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, body) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(("<?xml version=\"1.0\" encoding=\"UTF-8\"?>$body").toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    fun csv(header: List<String>, rows: List<List<String>>): ByteArray {
        fun cell(s: String): String {
            // جلوگیری از اجرای متن به‌عنوان فرمول در Excel
            val safe = if (s.isNotEmpty() && s[0] in "=+-@") "'$s" else s
            return "\"" + safe.replace("\"", "\"\"") + "\""
        }
        val text = (listOf(header) + rows).joinToString("\r\n") { r -> r.joinToString(",") { cell(it) } }
        return ("﻿$text\r\n").toByteArray()
    }
}
