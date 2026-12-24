package ua.zt.svitlo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.zt.svitlo.background.ScheduleCheckWorker
import ua.zt.svitlo.data.model.AppSettings
import ua.zt.svitlo.data.model.OutageItem
import ua.zt.svitlo.data.model.OutageKind
import ua.zt.svitlo.data.model.ScheduleSnapshot
import ua.zt.svitlo.data.model.ScheduleSource
import ua.zt.svitlo.data.model.SlotState
import ua.zt.svitlo.data.remote.FallbackScheduleParser
import ua.zt.svitlo.data.remote.PoweronApiClient
import ua.zt.svitlo.data.remote.ZtoeScheduleParser
import ua.zt.svitlo.domain.ScheduleCalculator
import ua.zt.svitlo.domain.ScheduleDiffEngine
import ua.zt.svitlo.util.SecuritySanitizer
import java.time.LocalDate
import java.time.ZonedDateTime

class ScheduleLogicTest {

    @Test
    fun `ztoe html parser parses 48 slots and update timestamp`() {
        val cellsHtml = buildString {
            for (i in 0 until 48) {
                val bg = if (i in 16..21) "#ff3333" else "#ffffff" // 08:00 - 11:00
                append("""<td style="background-color: $bg"><a href="?pidcherga_id=1">&nbsp;</a></td>""")
            }
        }
        val html = """
            <html><body>
            <div>Дата оновлення інформації - 13:00 24.12.2026</div>
            <table>
                <tr><td>24.12.2026</td><td>Черга</td></tr>
                <tr>
                    <td><a href="?pidcherga_id=1">1.1</a></td>
                    $cellsHtml
                </tr>
            </table>
            </body></html>
        """.trimIndent()

        val snapshot = ZtoeScheduleParser.parseHtml(html, fetchedAtMillis = 1000L)
        assertEquals("13:00 24.12.2026", snapshot.updatedAt)
        val slots = snapshot.days["24.12.2026"]?.get("1.1")
        assertEquals(48, slots?.size)
        val intervals = ScheduleCalculator.slotsToIntervals(slots!!)
        assertEquals(1, intervals.size)
        assertEquals("08:00", intervals[0].start)
        assertEquals("11:00", intervals[0].end)
    }

    @Test
    fun `fallback json parser handles yes no first second maybe`() {
        val rawJson = """
            {
              "fact": {
                "update": "24.12.2026 13:00",
                "data": {
                  "1798063200": {
                    "GPV2.1": {
                      "1": "yes",
                      "2": "no",
                      "3": "first",
                      "4": "second",
                      "5": "maybe"
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val snapshot = FallbackScheduleParser.parseJson(rawJson, fetchedAtMillis = 2000L)
        assertEquals("24.12.2026 13:00", snapshot.updatedAt)
        val slots = snapshot.days["24.12.2026"]?.get("2.1")!!
        assertEquals(SlotState.ON, slots[0])
        assertEquals(SlotState.OFF, slots[2])
        assertEquals(SlotState.OFF, slots[3])
        assertEquals(SlotState.OFF, slots[4])
        assertEquals(SlotState.ON, slots[5])
        assertEquals(SlotState.ON, slots[6])
        assertEquals(SlotState.OFF, slots[7])
        assertEquals(SlotState.MAYBE, slots[8])
        assertEquals(SlotState.MAYBE, slots[9])
    }

    @Test
    fun `diff engine ignores disappearance of yesterday after midnight`() {
        val allOn = List(48) { SlotState.ON }
        val prev = ScheduleSnapshot(
            updatedAt = "23:00 23.12.2026",
            fetchedAtMillis = 1L,
            source = ScheduleSource.ZTOE_SITE,
            days = mapOf(
                "23.12.2026" to mapOf("3.1" to allOn),
                "24.12.2026" to mapOf("3.1" to allOn)
            )
        )
        val curr = ScheduleSnapshot(
            updatedAt = "00:15 24.12.2026",
            fetchedAtMillis = 2L,
            source = ScheduleSource.ZTOE_SITE,
            days = mapOf(
                "24.12.2026" to mapOf("3.1" to allOn)
            )
        )

        val diff = ScheduleDiffEngine.computeDiff(
            previous = prev,
            current = curr,
            subqueue = "3.1",
            today = LocalDate.of(2026, 12, 24)
        )

        assertFalse(diff.hasChanges)
        assertFalse(diff.hasNewTomorrow)
    }

    @Test
    fun `diff engine detects real change and new tomorrow schedule`() {
        val allOn = List(48) { SlotState.ON }
        val changed = allOn.toMutableList().apply { this[20] = SlotState.OFF }

        val prev = ScheduleSnapshot(
            updatedAt = "12:00 24.12.2026",
            fetchedAtMillis = 1L,
            source = ScheduleSource.ZTOE_SITE,
            days = mapOf("24.12.2026" to mapOf("3.1" to allOn))
        )
        val curr = ScheduleSnapshot(
            updatedAt = "18:00 24.12.2026",
            fetchedAtMillis = 2L,
            source = ScheduleSource.ZTOE_SITE,
            days = mapOf(
                "24.12.2026" to mapOf("3.1" to changed),
                "25.12.2026" to mapOf("3.1" to allOn)
            )
        )

        val diff = ScheduleDiffEngine.computeDiff(
            previous = prev,
            current = curr,
            subqueue = "3.1",
            today = LocalDate.of(2026, 12, 24)
        )

        assertTrue(diff.hasChanges)
        assertEquals(listOf("24.12.2026"), diff.changedDates)
        assertTrue(diff.hasNewTomorrow)
        assertEquals(listOf("25.12.2026"), diff.newlyAddedFutureDates)
    }

    @Test
    fun `quiet hours handles midnight wrap around`() {
        val settings = AppSettings(
            quietHoursEnabled = true,
            quietStartHour = 23,
            quietStartMinute = 0,
            quietEndHour = 7,
            quietEndMinute = 0
        )

        val lateNight = ZonedDateTime.of(2026, 12, 24, 23, 30, 0, 0, ScheduleCalculator.KYIV_ZONE)
        val earlyMorning = ZonedDateTime.of(2026, 12, 25, 6, 45, 0, 0, ScheduleCalculator.KYIV_ZONE)
        val dayTime = ZonedDateTime.of(2026, 12, 24, 14, 0, 0, 0, ScheduleCalculator.KYIV_ZONE)

        assertTrue(ScheduleCalculator.isInQuietHours(settings, lateNight))
        assertTrue(ScheduleCalculator.isInQuietHours(settings, earlyMorning))
        assertFalse(ScheduleCalculator.isInQuietHours(settings, dayTime))
    }

    @Test
    fun `ztoe css parser handles important and transparent styles`() {
        assertFalse(ZtoeScheduleParser.isOffCell("background-color: #ffffff !important;"))
        assertFalse(ZtoeScheduleParser.isOffCell("background: white !important"))
        assertFalse(ZtoeScheduleParser.isOffCell("background-color: transparent"))
        assertTrue(ZtoeScheduleParser.isOffCell("background-color: #ff3333 !important;"))
    }

    @Test
    fun `poweron date formatter handles iso with and without offset`() {
        assertEquals("24.12 14:30", PoweronApiClient.formatApiDate("2026-12-24T14:30:00+02:00"))
        assertEquals("24.12 14:30", PoweronApiClient.formatApiDate("2026-12-24T14:30:00"))
        assertEquals("невідомо", PoweronApiClient.formatApiDate(null))
    }

    @Test
    fun `calculator collects upcoming reminders and interval progress`() {
        val slots = MutableList(48) { SlotState.ON }.apply {
            // Відключення 14:00 - 16:00 (слоти 28..31)
            for (i in 28..31) this[i] = SlotState.OFF
        }
        val snapshot = ScheduleSnapshot(
            updatedAt = "12:00 24.12.2026",
            fetchedAtMillis = 1L,
            source = ScheduleSource.ZTOE_SITE,
            days = mapOf("24.12.2026" to mapOf("1.1" to slots))
        )
        val now = ZonedDateTime.of(2026, 12, 24, 13, 0, 0, 0, ScheduleCalculator.KYIV_ZONE)

        val status = ScheduleCalculator.calculateCurrentStatus(snapshot, "1.1", now)!!
        assertEquals(SlotState.ON, status.state)
        assertEquals(60L, status.minutesUntilChange)
        assertTrue((status.intervalProgress ?: 0f) > 0.9f)

        val events = ScheduleCalculator.collectUpcomingEvents(
            snapshot = snapshot,
            subqueue = "1.1",
            remindBeforeOffMinutes = 30,
            notifyOnPowerReturn = true,
            now = now
        )
        assertEquals(2, events.size)
        assertEquals("14:00", events[0].eventTimeFormatted)
        assertFalse(events[0].isPowerReturn)
        assertEquals("16:00", events[1].eventTimeFormatted)
        assertTrue(events[1].isPowerReturn)
    }

    @Test
    fun `security sanitizer strips control and bidi characters and validates ids`() {
        val dirty = "вул.\u202E Тестова\u0000\t\n   12"
        assertEquals("вул. Тестова 12", SecuritySanitizer.cleanText(dirty, 50))
        assertEquals("18831", SecuritySanitizer.requireNumericId(" 18831 ", "naspunkt_id"))

        val invalidThrown = runCatching {
            SecuritySanitizer.requireNumericId("18831&evil=1", "naspunkt_id")
        }.isFailure
        assertTrue(invalidThrown)
    }

    @Test
    fun `share text formats intervals and no-outage day cleanly`() {
        val allOn = List(48) { SlotState.ON }
        val cleanText = ScheduleCalculator.formatShareText(
            subqueue = "2.1",
            dateStr = "24.12.2026",
            slots = allOn,
            locationName = "Дім",
            updatedAt = "13:00 24.12.2026"
        )
        assertTrue(cleanText.contains("Дім (підчерга 2.1)"))
        assertTrue(cleanText.contains("Відключень не заплановано"))

        val withOutage = allOn.toMutableList().apply {
            for (i in 16..22) this[i] = SlotState.OFF // 08:00 - 11:30 (3 год 30 хв)
        }
        val outageText = ScheduleCalculator.formatShareText(
            subqueue = "3.1",
            dateStr = "24.12.2026",
            slots = withOutage
        )
        assertTrue(outageText.contains("08:00 – 11:30 (3 год 30 хв)"))
        assertTrue(outageText.contains("Загалом без світла: 3 год 30 хв"))
    }

    @Test
    fun `outage dedup key distinguishes locations and outage details`() {
        val item = OutageItem(
            kind = OutageKind.ACCIDENT,
            street = "вул. Чуднівська",
            buildings = "103",
            start = "24.12 14:00",
            end = "24.12 17:00",
            comment = "Ремонт"
        )
        val k1 = ScheduleCheckWorker.buildOutageKey(1L, item)
        val k2 = ScheduleCheckWorker.buildOutageKey(2L, item)
        assertFalse(k1 == k2)
        assertTrue(k1.contains("чуднівська"))
    }
}
