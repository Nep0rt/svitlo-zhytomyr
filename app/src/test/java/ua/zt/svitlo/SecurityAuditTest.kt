package ua.zt.svitlo

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.zt.svitlo.data.remote.FallbackScheduleParser
import ua.zt.svitlo.data.remote.ZtoeScheduleParser
import ua.zt.svitlo.data.remote.readLimitedBytes
import ua.zt.svitlo.util.SecuritySanitizer
import java.io.ByteArrayInputStream

/**
 * Автоматичні security / adversarial тести:
 * перевіряють стійкість додатку до атак підміни URL, SSRF, DoS (бомби даних),
 * BiDi-підміни тексту та ін'єкцій параметрів.
 */
class SecurityAuditTest {

    @Test
    fun `allowlist blocks http downgrade, foreign repos, lookalike domains, ssrf and traversal`() {
        val blockedUrls = listOf(
            "http://www.ztoe.com.ua/unhooking-search.php",                         // HTTP downgrade
            "https://www.ztoe.com.ua.evil.com/unhooking-search.php",               // Домен-двійник
            "https://www.ztoe.com.ua/admin/login",                                 // Недозволений шлях
            "https://raw.githubusercontent.com/attacker/malware/main/data.json",   // Чужий GitHub-репозиторій
            "https://raw.githubusercontent.com/uapowerguardkit/outage-data-ua/../../attacker/evil.json", // Traversal
            "https://api-ztoe-poweron.inneti.net/other/endpoint",                  // Шлях поза /api/
            "https://127.0.0.1/api/pw_cities",                                     // SSRF localhost
            "https://evil.example/unhooking-search.php"                            // Сторонній хост
        )

        for (raw in blockedUrls) {
            assertFalse("Має бути заблоковано: $raw", SecuritySanitizer.isAllowedUrl(raw.toHttpUrl()))
        }
    }

    @Test
    fun `allowlist permits exact legitimate endpoints`() {
        val allowedUrls = listOf(
            "https://www.ztoe.com.ua/unhooking-search.php",
            "https://ztoe.com.ua/unhooking-search.php",
            "https://raw.githubusercontent.com/uapowerguardkit/outage-data-ua/main/data/zhytomyr.json",
            "https://api-ztoe-poweron.inneti.net/api/pw_cities?pagination=false&name=Житомир",
            "https://api-ztoe-poweron.inneti.net/api/pw_accidents?page=1&city.id=10"
        )

        for (raw in allowedUrls) {
            assertTrue("Має бути дозволено: $raw", SecuritySanitizer.isAllowedUrl(raw.toHttpUrl()))
        }
    }

    @Test
    fun `readLimitedBytes stops oversized payload simulating gzip bomb`() {
        val oversized = ByteArray(1024 * 120) { 0x41 } // 120 КБ
        val failed = runCatching {
            readLimitedBytes(ByteArrayInputStream(oversized), maxBytes = 64 * 1024)
        }.isFailure
        assertTrue("Потік понад ліміт має бути негайно обірваний", failed)
    }

    @Test
    fun `fallback json parser resists massive day flooding and bidi spoofing`() {
        val fakeDays = (0 until 60).joinToString(",") { i ->
            val epoch = 1798063200L + i * 86400L
            """"$epoch": {"GPV1.1": {"1": "no", "2": "yes"}}"""
        }
        val maliciousUpdate = "\u202E" + "A".repeat(2000) + "\u0000\u0007"
        val json = """
            {
              "fact": {
                "update": "$maliciousUpdate",
                "data": { $fakeDays }
              }
            }
        """.trimIndent()

        val snapshot = FallbackScheduleParser.parseJson(json, fetchedAtMillis = 1L)
        assertTrue("Кількість днів має бути обмежена (<= 14)", snapshot.days.size <= 14)
        assertTrue("updatedAt має бути обрізаний (<= 40)", snapshot.updatedAt.length <= 40)
        assertFalse("BiDi-символи мають бути видалені", snapshot.updatedAt.contains('\u202E'))
    }

    @Test
    fun `ztoe html parser limits excessive days and handles large nested rows fast`() {
        val cellsHtml = (0 until 48).joinToString("") {
            """<td style="background-color: #ffffff"><a href="?pidcherga_id=1">&nbsp;</a></td>"""
        }
        val manyDaysHtml = buildString {
            append("<html><body><div>Дата оновлення інформації - 13:00 24.12.2026</div><table>")
            for (d in 1..25) {
                val dayStr = "%02d.12.2026".format(d)
                append("<tr><td>$dayStr</td><td>Черга</td></tr>")
                append("""<tr><td><a href="?pidcherga_id=1">1.1</a></td>$cellsHtml</tr>""")
            }
            append("</table></body></html>")
        }

        val startMs = System.currentTimeMillis()
        val snapshot = ZtoeScheduleParser.parseHtml(manyDaysHtml, fetchedAtMillis = 1L)
        val elapsedMs = System.currentTimeMillis() - startMs

        assertTrue("Кількість днів має бути обмежена (<= 14)", snapshot.days.size <= 14)
        assertTrue("Парсинг має бути швидким (< 2000 мс), було $elapsedMs мс", elapsedMs < 2000)
    }

    @Test
    fun `numeric id validator rejects injection payloads`() {
        val attacks = listOf(
            "",
            "   ",
            "7&rem_id=1",
            "18831; DROP TABLE locations;",
            "../etc/passwd",
            "12345678901234567890",
            "-1"
        )
        for (payload in attacks) {
            val rejected = runCatching {
                SecuritySanitizer.requireNumericId(payload, "test")
            }.isFailure
            assertTrue("Має відхилити ін'єкцію: '$payload'", rejected)
        }
        assertEquals("7", SecuritySanitizer.requireNumericId("7", "rem_id"))
    }
}
