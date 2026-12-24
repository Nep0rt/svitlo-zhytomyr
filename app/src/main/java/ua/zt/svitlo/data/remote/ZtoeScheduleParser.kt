package ua.zt.svitlo.data.remote

import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import ua.zt.svitlo.data.model.ALL_SUBQUEUES
import ua.zt.svitlo.data.model.ScheduleSnapshot
import ua.zt.svitlo.data.model.ScheduleSource
import ua.zt.svitlo.data.model.SlotState
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/**
 * Парсер графіків погодинних відключень (ГПВ) з офіційного сайту АТ «Житомиробленерго».
 * Працює напряму з https://www.ztoe.com.ua/unhooking-search.php (кодування windows-1251).
 */
class ZtoeScheduleParser(
    private val client: OkHttpClient
) {
    companion object {
        const val ZTOE_URL = "https://www.ztoe.com.ua/unhooking-search.php"
        private const val MAX_HTML_BYTES = 2 * 1024 * 1024 // Ліміт 2 МБ
        private const val MAX_DAYS = 14                    // Захист від роздування кешу фейковими датами
        private val CP1251: Charset = Charset.forName("windows-1251")

        private val UPDATED_REGEX = Regex(
            """Дата оновлення інформації\s*[-–—]\s*(\d{2}:\d{2}\s+\d{2}\.\d{2}\.\d{4})"""
        )
        private val DATE_REGEX = Regex("""\b(\d{2}\.\d{2}\.\d{4})\b""")
        private val PIDCHERGA_REGEX = Regex("""pidcherga_id=\d+""")
        private val BG_COLOR_REGEX = Regex("""background(?:-color)?:([^;]+)""")
        private val SUBQUEUE_SET = ALL_SUBQUEUES.toSet()

        /**
         * Перевіряє за CSS-стилем комірки, чи заплановане відключення.
         * Білий (#ffffff / white) — світло є; червоний (#ff3333 / #ff0000) — відключення.
         */
        internal fun isOffCell(style: String): Boolean {
            val normalized = style.lowercase().replace(" ", "")
            val match = BG_COLOR_REGEX.find(normalized) ?: return false
            val color = match.groupValues[1].substringBefore("!important").trim()
            return color !in setOf("#ffffff", "#fff", "white", "rgb(255,255,255)", "transparent")
        }

        /**
         * Парсить готовий HTML-рядок у [ScheduleSnapshot]. Винесено для зручного юніт-тестування.
         */
        fun parseHtml(html: String, fetchedAtMillis: Long = System.currentTimeMillis()): ScheduleSnapshot {
            val doc = Jsoup.parse(html)

            // 1. Мітка останнього оновлення на сайті
            val updatedAt = UPDATED_REGEX.find(html)?.groupValues?.get(1)?.trim() ?: "невідомо"

            // 2. Таблиця графіків: шукаємо дати та 12 підчерг під кожною датою
            val days = linkedMapOf<String, MutableMap<String, List<SlotState>>>()
            var currentDate: String? = null

            for (tr in doc.select("tr")) {
                if (days.size >= MAX_DAYS) break
                val trText = tr.text().trim()
                val hasSubqueueLink = tr.selectFirst("a[href*=pidcherga_id=]") != null

                // Шукаємо рядок-заголовок із датою (ігноруємо "Дата оновлення інформації")
                // Не викликаємо tr.outerHtml(), щоб уникнути O(N^2) алокацій на вкладених таблицях
                if (!trText.contains("Дата оновлення") && !hasSubqueueLink) {
                    val dateMatch = DATE_REGEX.find(trText)
                    if (dateMatch != null) {
                        val isHeader = trText.contains("00:00-00:30") ||
                            trText.contains("Черга") ||
                            trText.length <= 40
                        if (isHeader) {
                            currentDate = dateMatch.groupValues[1]
                            days.getOrPut(currentDate) { linkedMapOf() }
                            continue
                        }
                    }
                }

                if (!hasSubqueueLink) continue

                // Шукаємо рядок підчерги (1.1 .. 6.2) серед прямих дочірніх <td>
                val tds = tr.children().filter { it.tagName().equals("td", ignoreCase = true) }
                if (tds.isEmpty()) continue

                var subqueue: String? = null
                val slotCells = mutableListOf<org.jsoup.nodes.Element>()

                for (td in tds) {
                    val link = td.selectFirst("a[href]") ?: continue
                    val href = link.attr("href")
                    if (!PIDCHERGA_REGEX.containsMatchIn(href)) continue

                    val linkText = link.text().trim()
                    if (linkText in SUBQUEUE_SET && subqueue == null) {
                        subqueue = linkText
                    } else if (td.attr("style").lowercase().contains("background")) {
                        slotCells.add(td)
                    }
                }

                // Коректний рядок містить назву підчерги та рівно 48 півгодинних слотів
                if (subqueue != null && slotCells.size == 48) {
                    val targetDate = currentDate ?: run {
                        val fallback = DATE_REGEX.find(updatedAt)?.groupValues?.get(1) ?: "сьогодні"
                        currentDate = fallback
                        days.getOrPut(fallback) { linkedMapOf() }
                        fallback
                    }

                    val slots = slotCells.map { td ->
                        if (isOffCell(td.attr("style"))) SlotState.OFF else SlotState.ON
                    }
                    days.getOrPut(targetDate) { linkedMapOf() }[subqueue] = slots
                }
            }

            if (days.isEmpty() || days.values.all { it.isEmpty() }) {
                throw IllegalStateException(
                    "Не вдалося знайти таблицю графіків на ztoe.com.ua (можливо, змінилася верстка)."
                )
            }

            return ScheduleSnapshot(
                updatedAt = updatedAt,
                fetchedAtMillis = fetchedAtMillis,
                source = ScheduleSource.ZTOE_SITE,
                days = days
            )
        }
    }

    /**
     * Завантажує сторінку ztoe.com.ua та парсить графіки.
     */
    fun fetchSchedule(): ScheduleSnapshot {
        val request = Request.Builder()
            .url(ZTOE_URL)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            )
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Сайт ztoe.com.ua повернув HTTP ${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("Порожня відповідь від ztoe.com.ua")
            val rawBytes = readLimitedBytes(body.byteStream(), MAX_HTML_BYTES)
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            val charset = if (contentType.contains("utf-8")) Charsets.UTF_8 else CP1251
            val html = String(rawBytes, charset)
            return parseHtml(html)
        }
    }
}

/**
 * Безпечно читає потік байтів із жорстким обмеженням максимального розміру.
 */
internal fun readLimitedBytes(stream: java.io.InputStream, maxBytes: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    var total = 0
    while (true) {
        val read = stream.read(buffer)
        if (read == -1) break
        total += read
        if (total > maxBytes) {
            throw IllegalStateException("Відповідь сервера перевищує безпечний ліміт розміру.")
        }
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}
