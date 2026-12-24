# Безпека (Security Policy)

«Світло Житомир» працює повністю автономно на пристрої користувача без власного сервера, аналітики та сторонніх SDK.

## Підтримувані версії

| Версія | Статус підтримки |
| :--- | :--- |
| `1.1.x` | Підтримується |
| `< 1.1.0` | Не підтримується (оновіться до останнього релізу) |

## Архітектура безпеки

- **Мережева ізоляція (Allowlist):** `SecuritySanitizer.hostAllowlistInterceptor()` жорстко обмежує всі HTTPS-запити виключно дозволеними парами (хост + префікс шляху):
  - `https://www.ztoe.com.ua/unhooking-search.php`
  - `https://ztoe.com.ua/unhooking-search.php`
  - `https://raw.githubusercontent.com/uapowerguardkit/outage-data-ua/...`
  - `https://api-ztoe-poweron.inneti.net/api/...`
- **Захист з’єднання:** `network_security_config.xml` забороняє незахищений HTTP (`cleartextTrafficPermitted="false"`), довіряє лише системним кореневим сертифікатам (`<certificates src="system" />`), OkHttp примусово використовує `ConnectionSpec.MODERN_TLS` і блокує downgrade-редіректи (`followSslRedirects(false)`).
- **Санітизація зовнішніх даних:** усі рядки з HTML/JSON очищаються від керівних символів і BiDi-override (`\u202E` тощо) та обмежуються за довжиною; ідентифікатори POST-форми перевіряються як строго цифрові (`^\d{1,12}$`).
- **Захист від DoS / роздування кешу:** обмеження розміру відповідей (2–3 МБ), обмеження кількості днів у графіку (`MAX_DAYS = 14`), cooldown 15 секунд на ручне оновлення віджета, `callTimeout(25 с)` та `Mutex` на паралельні оновлення.
- **Локальні дані без витоків:** `allowBackup="false"` + правила `backup_rules.xml` та `data_extraction_rules.xml` забороняють вивантаження локальної БД із адресами через ADB або хмарний бекап.
- **Мінімальна поверхня атаки:**
  - `PowerAlertReceiver` має `exported="false"` (сторонні застосунки не можуть надіслати туди інтент).
  - `WidgetConfigActivity` перевіряє через `AppWidgetManager`, що `EXTRA_APPWIDGET_ID` справді належить `SvitloWidgetProvider` цього пакета.
  - Усі `PendingIntent` створюються з `FLAG_IMMUTABLE`.
  - У застосунку немає `WebView`, реклами, трекерів і системного логування (`Log.*`).

## Повідомити про вразливість

Якщо ви знайшли потенційну проблему безпеки, будь ласка, **не публікуйте її у відкритих Issues**. Напишіть напряму розробнику в Telegram: [@Nep0rt](https://t.me/Nep0rt).
