package ua.zt.svitlo.data.remote

import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import ua.zt.svitlo.data.model.ALL_SUBQUEUES
import ua.zt.svitlo.data.model.AddressQueueResult
import ua.zt.svitlo.util.SecuritySanitizer
import java.nio.charset.Charset

/**
 * Пошук черги та підчерги за адресою через POST-форму ztoe.com.ua (кодування cp1251).
 * Каскад: rem_id -> naspunkt_id -> vulica_id.
 */
class ZtoeAddressLookup(
    private val client: OkHttpClient
) {
    companion object {
        private const val MAX_RESPONSE_BYTES = 3 * 1024 * 1024
        private val CP1251: Charset = Charset.forName("windows-1251")
        private val SUBQUEUE_SET = ALL_SUBQUEUES.toSet()
        private val FULL_SQ_REGEX = Regex("""\b([1-6]\.[12])\b""")
        private val QUEUE_NUM_REGEX = Regex("""\b([1-6])\b""")
        private val SUB_NUM_REGEX = Regex("""\b([12])\b""")

        /**
         * Список РЕМ на ztoe.com.ua (Житомирський перший для зручності).
         */
        val REMS: List<Pair<String, String>> = listOf(
            "7" to "Житомирський",
            "3" to "Бердичівський",
            "16" to "Звягельський",
            "9" to "Коростенський",
            "11" to "Коростишівський",
            "14" to "Малинський",
            "1" to "Андрушівський",
            "2" to "Баранівський",
            "4" to "Брусилівський",
            "13" to "Любарський",
            "17" to "Овруцький",
            "18" to "Олевський",
            "19" to "Попільнянський",
            "23" to "Пулинський",
            "20" to "Радомишльський",
            "21" to "Романівський",
            "5" to "Хорошівський",
            "24" to "Черняхівський",
            "25" to "Чуднівський"
        )
    }

    private fun postForm(fields: Map<String, String>): Document {
        val formBuilder = FormBody.Builder(CP1251)
        fields.forEach { (k, v) -> formBuilder.add(k, v) }

        val request = Request.Builder()
            .url(ZtoeScheduleParser.ZTOE_URL)
            .post(formBuilder.build())
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            )
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Помилка запиту до ztoe.com.ua: HTTP ${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("Порожня відповідь від ztoe.com.ua")
            val bytes = readLimitedBytes(body.byteStream(), MAX_RESPONSE_BYTES)
            return Jsoup.parse(String(bytes, CP1251))
        }
    }

    /**
     * Повертає список населених пунктів (id to назва) для обраного РЕМ.
     */
    fun getSettlements(remId: String): List<Pair<String, String>> {
        val safeRem = SecuritySanitizer.requireNumericId(remId, "rem_id")
        val doc = postForm(mapOf("rem_id" to safeRem))
        return doc.select("select[name='naspunkt_id'] option")
            .mapNotNull { opt ->
                val value = opt.attr("value").trim()
                val text = SecuritySanitizer.cleanText(opt.text(), 80)
                if (value.isNotEmpty() && value != "0" && text.isNotEmpty()) value to text else null
            }
    }

    /**
     * Повертає список вулиць (id to назва) для обраного населеного пункту.
     */
    fun getStreets(remId: String, naspunktId: String): List<Pair<String, String>> {
        val safeRem = SecuritySanitizer.requireNumericId(remId, "rem_id")
        val safeNp = SecuritySanitizer.requireNumericId(naspunktId, "naspunkt_id")
        val doc = postForm(mapOf("rem_id" to safeRem, "naspunkt_id" to safeNp))
        return doc.select("select[name='vulica_id'] option")
            .mapNotNull { opt ->
                val value = opt.attr("value").trim()
                val text = SecuritySanitizer.cleanText(opt.text(), 100)
                if (value.isNotEmpty() && value != "0" && text.isNotEmpty()) value to text else null
            }
    }

    /**
     * Повертає знайдені записи по будинках і підчергах для обраної вулиці.
     */
    fun lookupStreetQueues(
        remId: String,
        naspunktId: String,
        vulicaId: String
    ): List<AddressQueueResult> {
        val safeRem = SecuritySanitizer.requireNumericId(remId, "rem_id")
        val safeNp = SecuritySanitizer.requireNumericId(naspunktId, "naspunkt_id")
        val safeVul = SecuritySanitizer.requireNumericId(vulicaId, "vulica_id")
        val doc = postForm(
            mapOf(
                "rem_id" to safeRem,
                "naspunkt_id" to safeNp,
                "vulica_id" to safeVul
            )
        )

        val results = mutableListOf<AddressQueueResult>()
        for (table in doc.select("table")) {
            val rows = table.select("tr")
            if (rows.isEmpty()) continue
            val headerText = rows.first()!!.text()
            if (!headerText.contains("Будинки") || !headerText.contains("Підчерга")) continue

            for (tr in rows.drop(1)) {
                val cells = tr.select("td").map { it.text().trim() }
                if (cells.size < 6) continue

                val rawQueue = cells[4]
                val rawSubqueue = cells[5]
                val note = if (cells.size > 6) cells[6] else ""

                // Витягуємо чистий код підчерги типу "3.1"
                val subqueue = FULL_SQ_REGEX.find(rawSubqueue)?.groupValues?.get(1)
                    ?: FULL_SQ_REGEX.find(rawQueue)?.groupValues?.get(1)
                    ?: run {
                        val q = QUEUE_NUM_REGEX.find(rawQueue)?.groupValues?.get(1)
                        val s = SUB_NUM_REGEX.find(rawSubqueue)?.groupValues?.get(1)
                        if (q != null && s != null) {
                            val candidate = "$q.$s"
                            if (candidate in SUBQUEUE_SET) candidate else null
                        } else {
                            null
                        }
                    }

                results.add(
                    AddressQueueResult(
                        rem = SecuritySanitizer.cleanText(cells[0], 60),
                        settlement = SecuritySanitizer.cleanText(cells[1], 80),
                        street = SecuritySanitizer.cleanText(cells[2], 100),
                        buildings = SecuritySanitizer.cleanText(cells[3], 180),
                        queue = SecuritySanitizer.cleanText(rawQueue, 20),
                        subqueue = subqueue,
                        rawSubqueue = SecuritySanitizer.cleanText(rawSubqueue, 40),
                        note = SecuritySanitizer.cleanText(note, 160)
                    )
                )
            }
            break
        }
        return results
    }
}
