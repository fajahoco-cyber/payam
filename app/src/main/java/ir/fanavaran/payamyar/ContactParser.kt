package ir.fanavaran.payamyar

/** تشخیص «نام و نام خانوادگی» و «شماره تلفن» از سطرهای خوانده‌شده، با هر ترتیبی. */
object ContactParser {
    class Item(val name: String, val phone: String)
    class Result(val items: List<Item>, val repeated: Int, val invalid: List<String>)

    private val MOBILE = Regex("09\\d{9}")
    private val IN_LINE = Regex("(?<![\\d])(\\+|00)?[\\d][\\d \\-()]{8,}\\d(?![\\d])")

    fun mobile(raw: String): String? {
        val text = latinDigits(raw).trim()
        if (text.any { it.isLetter() }) return null
        return cleanNumber(text).takeIf { MOBILE.matches(it) }
    }

    private fun cleanName(s: String) = s.replace(Regex("\\s+"), " ").trim(' ', '-', ':', '|', ',', '،', ';')

    fun fromRows(rows: List<List<String>>): Result {
        val found = LinkedHashMap<String, Item>()
        val invalid = mutableListOf<String>()
        var repeated = 0
        rows.forEachIndexed { index, row ->
            var phone: String? = null
            var phoneCell = -1
            for ((i, cell) in row.withIndex()) {
                val m = mobile(cell) ?: continue
                phone = m
                phoneCell = i
                break
            }
            var name = row.filterIndexed { i, cell -> i != phoneCell && cell.any { it.isLetter() } }
                .joinToString(" ")
            // سطرهایی مثل «علی رضایی 09123456789» که جداکننده ندارند
            if (phone == null) {
                for ((i, cell) in row.withIndex()) {
                    val match = IN_LINE.find(latinDigits(cell)) ?: continue
                    val m = mobile(match.value) ?: continue
                    phone = m
                    val rest = latinDigits(cell).removeRange(match.range)
                    name = (row.filterIndexed { j, c -> j != i && c.any { it.isLetter() } } + rest).joinToString(" ")
                    break
                }
            }
            if (phone == null) {
                val line = row.joinToString(" | ")
                val header = index == 0 && latinDigits(line).none { it.isDigit() }
                if (!header) invalid.add("سطر ${index + 1}: $line")
            } else if (found.containsKey(phone)) {
                repeated++
            } else {
                found[phone] = Item(cleanName(name), phone)
            }
        }
        return Result(found.values.toList(), repeated, invalid)
    }
}
