package ntmt.schedule.data

import java.time.LocalDate

object Nti {
    const val PREFIX = "НТИ · "
    val bells = mapOf(1 to "9:00–10:20", 2 to "10:30–11:50", 3 to "12:30–13:50",
        4 to "14:00–15:20", 5 to "15:30–16:50", 6 to "17:00–18:20")
    val evening = mapOf(1 to "18:00–19:20", 2 to "19:30–20:50")
    private val datePattern = Regex("""(\d{1,2})\.(\d{1,2})\.(\d{4})""")
    private val clock = Regex("""(\d{1,2})[.:](\d{2})""")
    fun owns(group: String?) = group?.startsWith(PREFIX) == true
    fun label(group: String) = group.removePrefix(PREFIX)
    fun day(raw: String): String {
        val match = datePattern.find(raw) ?: return raw.trim().uppercase()
        val (d, m, y) = match.destructured
        return runCatching { LocalDate.of(y.toInt(), m.toInt(), d.toInt()).toString() }.getOrDefault(raw)
    }
    private fun slotNumber(key: String) = NtmtApi.PAIRS.indexOf(key.substringBefore('-').trim()) + 1

    // На сессии вместо номера приходит время. Считаем слоты дня, а не подгруппы.
    fun pairNumber(key: String, index: Int) = slotNumber(key).takeIf { it > 0 } ?: (index + 1)

    fun time(key: String): String {
        val number = slotNumber(key)
        if (number > 0) return (if ('-' in key) evening else bells)[number].orEmpty()
        return clock.replace(key) { "${it.groupValues[1]}:${it.groupValues[2]}" }
    }
    fun start(key: String): Int {
        val match = clock.find(time(key)) ?: return Int.MAX_VALUE
        return match.groupValues[1].toInt() * 60 + match.groupValues[2].toInt()
    }
    fun documents(html: String): List<Pair<String, String>> {
        val links = Regex("""<a\b[^>]*?href=["'](/data/pages/[^"'?#]+\.(?:xlsx?|pdf|docx?))["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        return links.findAll(html.substringBefore("<footer")).map { match ->
            val title = match.groupValues[2].replace(Regex("<[^>]+>"), "").replace("&quot;", "\"")
                .replace("&amp;", "&").replace("&nbsp;", " ").replace(' ', ' ').trim()
            title to "https://nti.urfu.ru${match.groupValues[1]}"
        }.distinctBy { it.second }.toList()
    }
}
