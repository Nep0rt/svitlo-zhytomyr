package ua.zt.svitlo.util

import okhttp3.HttpUrl
import okhttp3.Interceptor
import java.io.IOException

/**
 * Засоби санітизації зовнішніх даних і суворої перевірки дозволених HTTPS URL (хост + префікс шляху).
 * Захищає від:
 * - downgrade на незахищений HTTP;
 * - редіректів / SSRF на сторонні хости чи чужі GitHub-репозиторії;
 * - підміни тексту керівними або BiDi-override символами (\u202E тощо);
 * - переповнення UI, сповіщень та параметрів POST-форм.
 */
object SecuritySanitizer {
    private val NUMERIC_ID_REGEX = Regex("""^\d{1,12}$""")

    // Точний allowlist дозволених (хост -> дозволені префікси шляху)
    private val ALLOWED_ENDPOINTS: Map<String, List<String>> = mapOf(
        "www.ztoe.com.ua" to listOf("/unhooking-search.php"),
        "ztoe.com.ua" to listOf("/unhooking-search.php"),
        "raw.githubusercontent.com" to listOf("/uapowerguardkit/outage-data-ua/"),
        "api-ztoe-poweron.inneti.net" to listOf("/api/")
    )

    /**
     * Перевіряє, чи дозволений запит за HTTPS, хостом і префіксом шляху.
     */
    fun isAllowedUrl(url: HttpUrl): Boolean {
        if (!url.isHttps) return false
        val host = url.host.lowercase()
        val allowedPrefixes = ALLOWED_ENDPOINTS[host] ?: return false
        val path = url.encodedPath
        // Забороняємо path traversal у шляху
        if (path.contains("..")) return false
        return allowedPrefixes.any { prefix -> path.startsWith(prefix) }
    }

    /**
     * Очищає текст, отриманий із зовнішніх сайтів або користувацьких полів:
     * видаляє керівні символи, BiDi-override символи та обмежує довжину.
     */
    fun cleanText(raw: String?, maxLength: Int = 160): String {
        if (raw.isNullOrEmpty() || maxLength <= 0) return ""
        val sb = StringBuilder(minOf(raw.length, maxLength))
        for (ch in raw) {
            if (sb.length >= maxLength) break
            val code = ch.code
            val isControl = code < 0x20 || code == 0x7F || (code in 0x80..0x9F)
            val isBidiOverride = code in 0x202A..0x202E || code in 0x2066..0x2069 || code == 0x200E || code == 0x200F
            if (isControl) {
                if (ch == '\n' || ch == '\r' || ch == '\t') sb.append(' ')
            } else if (!isBidiOverride) {
                sb.append(ch)
            }
        }
        return sb.toString().replace(Regex("""\s{2,}"""), " ").trim()
    }

    /**
     * Перевіряє, що ідентифікатор форми ztoe.com.ua складається лише з цифр (1..12 символів).
     */
    fun requireNumericId(value: String, fieldName: String): String {
        val trimmed = value.trim()
        require(NUMERIC_ID_REGEX.matches(trimmed)) {
            "Некоректний ідентифікатор поля $fieldName"
        }
        return trimmed
    }

    /**
     * OkHttp-інтерцептор: блокує будь-які запити або редіректи за межі дозволених HTTPS-ендпоінтів.
     */
    fun hostAllowlistInterceptor(): Interceptor = Interceptor { chain ->
        val request = chain.request()
        if (!isAllowedUrl(request.url)) {
            throw IOException("Заблоковано звернення до недовіреної адреси")
        }
        chain.proceed(request)
    }
}
