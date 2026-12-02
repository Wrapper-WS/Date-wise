package com.example

import com.example.data.local.PlaceFrequency
import com.example.data.local.PlaceReminderEntity
import com.example.data.local.PlaceStatus
import com.example.data.prefs.UserPreferences
import com.example.places.GoogleMapsLinkParser
import com.example.places.PlaceRuleEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class PlaceRemindersLogicTest {

    private val lagosZone: ZoneId = ZoneId.of("Africa/Lagos")

    private fun baseReminder(
        status: PlaceStatus = PlaceStatus.WAITING,
        frequency: PlaceFrequency = PlaceFrequency.JUST_ONCE,
        restrictHours: Boolean = false,
        startHour: Int = 8,
        endHour: Int = 18,
        allowedDaysCsv: String = "1,2,3,4,5,6,7",
        lastRangAt: Long? = null,
        isTestReminder: Boolean = false,
    ) = PlaceReminderEntity(
        id = 1L,
        name = "Computer Village, Ikeja",
        note = "Buy phone charger",
        latitude = 6.5951,
        longitude = 3.3411,
        radiusMeters = 300,
        frequency = frequency.name,
        restrictHours = restrictHours,
        startHour = startHour,
        startMinute = 0,
        endHour = endHour,
        endMinute = 0,
        allowedDaysCsv = allowedDaysCsv,
        status = status.name,
        lastRangAt = lastRangAt,
        isTestReminder = isTestReminder,
    )

    @Test
    fun activeLimitStopsAtNinety() {
        assertTrue(PlaceRuleEvaluator.canAddAnotherActive(0))
        assertTrue(PlaceRuleEvaluator.canAddAnotherActive(89))
        assertFalse(PlaceRuleEvaluator.canAddAnotherActive(90))
        assertFalse(PlaceRuleEvaluator.canAddAnotherActive(95))
    }

    @Test
    fun pausedOrDoneOrGlobalOffNeverRings() {
        val now = LocalDateTime.of(2026, 6, 15, 11, 0)
        val prefs = UserPreferences(placeRemindersEnabled = true, placeQuietHoursEnabled = false)

        assertFalse(PlaceRuleEvaluator.shouldRingNow(baseReminder(status = PlaceStatus.PAUSED), prefs, now, lagosZone))
        assertFalse(PlaceRuleEvaluator.shouldRingNow(baseReminder(status = PlaceStatus.DONE), prefs, now, lagosZone))
        assertFalse(
            PlaceRuleEvaluator.shouldRingNow(
                baseReminder(status = PlaceStatus.WAITING),
                prefs.copy(placeRemindersEnabled = false),
                now,
                lagosZone,
            ),
        )
    }

    @Test
    fun overnightQuietHoursBlocksLateNightAndEarlyMorning() {
        val prefs = UserPreferences(
            placeRemindersEnabled = true,
            placeQuietHoursEnabled = true,
            placeQuietStartHour = 22,
            placeQuietEndHour = 7,
        )
        val reminder = baseReminder()

        val lateNight = LocalDateTime.of(2026, 6, 15, 23, 30)
        val earlyMorning = LocalDateTime.of(2026, 6, 16, 6, 15)
        val daytime = LocalDateTime.of(2026, 6, 16, 9, 0)

        assertFalse(PlaceRuleEvaluator.shouldRingNow(reminder, prefs, lateNight, lagosZone))
        assertFalse(PlaceRuleEvaluator.shouldRingNow(reminder, prefs, earlyMorning, lagosZone))
        assertTrue(PlaceRuleEvaluator.shouldRingNow(reminder, prefs, daytime, lagosZone))

        // Test reminders bypass quiet hours so "Try it now" always rings immediately
        val testReminder = baseReminder(isTestReminder = true)
        assertTrue(PlaceRuleEvaluator.shouldRingNow(testReminder, prefs, lateNight, lagosZone))
    }

    @Test
    fun restrictedHoursAndDaysAreEnforced() {
        val prefs = UserPreferences(placeRemindersEnabled = true, placeQuietHoursEnabled = false)
        // Monday to Friday, 9:00 to 17:00
        val reminder = baseReminder(
            restrictHours = true,
            startHour = 9,
            endHour = 17,
            allowedDaysCsv = "1,2,3,4,5",
        )

        // Monday 2026-06-15 at 10:30 -> allowed
        assertTrue(
            PlaceRuleEvaluator.shouldRingNow(
                reminder,
                prefs,
                LocalDateTime.of(2026, 6, 15, 10, 30),
                lagosZone,
            ),
        )
        // Monday 2026-06-15 at 19:00 -> outside hours
        assertFalse(
            PlaceRuleEvaluator.shouldRingNow(
                reminder,
                prefs,
                LocalDateTime.of(2026, 6, 15, 19, 0),
                lagosZone,
            ),
        )
        // Sunday 2026-06-14 at 11:00 -> outside days
        assertFalse(
            PlaceRuleEvaluator.shouldRingNow(
                reminder,
                prefs,
                LocalDateTime.of(2026, 6, 14, 11, 0),
                lagosZone,
            ),
        )
    }

    @Test
    fun everyTimeRespectsCooldownAndOnceADayBlocksSameDay() {
        val prefs = UserPreferences(
            placeRemindersEnabled = true,
            placeQuietHoursEnabled = false,
            placeCooldownHours = 2,
        )
        val firstRing = LocalDateTime.of(2026, 6, 15, 10, 0)
        val firstRingMs = firstRing.atZone(lagosZone).toInstant().toEpochMilli()

        val everyTime = baseReminder(frequency = PlaceFrequency.EVERY_TIME, lastRangAt = firstRingMs)
        // 45 minutes later -> blocked by 2-hour cooldown
        assertFalse(PlaceRuleEvaluator.shouldRingNow(everyTime, prefs, firstRing.plusMinutes(45), lagosZone))
        // 2 hours 5 minutes later -> allowed
        assertTrue(PlaceRuleEvaluator.shouldRingNow(everyTime, prefs, firstRing.plusHours(2).plusMinutes(5), lagosZone))

        val onceADay = baseReminder(frequency = PlaceFrequency.ONCE_A_DAY, lastRangAt = firstRingMs)
        // 5 hours later same day -> blocked
        assertFalse(PlaceRuleEvaluator.shouldRingNow(onceADay, prefs, firstRing.plusHours(5), lagosZone))
        // Next day -> allowed
        assertTrue(PlaceRuleEvaluator.shouldRingNow(onceADay, prefs, firstRing.plusDays(1), lagosZone))
    }

    @Test
    fun googleMapsLinkParserExtractsCoordinatesAndNames() {
        assertTrue(GoogleMapsLinkParser.looksLikeGoogleMapsShare("https://maps.app.goo.gl/abc123"))
        assertTrue(GoogleMapsLinkParser.looksLikeGoogleMapsShare("https://www.google.com/maps/place/Ikeja/@6.6018,3.3515,15z"))
        assertFalse(GoogleMapsLinkParser.looksLikeGoogleMapsShare("Meet me at Ikeja tomorrow at 4pm"))

        val atShare = "Ikeja City Mall\nhttps://www.google.com/maps/place/Ikeja+City+Mall/@6.6143,3.3581,17z"
        val parsedAt = GoogleMapsLinkParser.parseDirect(atShare)
        assertNotNull(parsedAt)
        assertEquals("Ikeja City Mall", parsedAt!!.name)
        assertEquals(6.6143, parsedAt.latitude!!, 0.0001)
        assertEquals(3.3581, parsedAt.longitude!!, 0.0001)

        val dataShare = "https://www.google.com/maps/place/Lekki+Phase+1/data=!3d6.4474!4d3.4723"
        val parsedData = GoogleMapsLinkParser.parseDirect(dataShare)
        assertNotNull(parsedData)
        assertEquals("Lekki Phase 1", parsedData!!.name)
        assertEquals(6.4474, parsedData.latitude!!, 0.0001)
        assertEquals(3.4723, parsedData.longitude!!, 0.0001)

        val queryShare = "https://maps.google.com/?q=9.0579,7.4951"
        val parsedQuery = GoogleMapsLinkParser.parseDirect(queryShare)
        assertNotNull(parsedQuery)
        assertEquals(9.0579, parsedQuery!!.latitude!!, 0.0001)
        assertEquals(7.4951, parsedQuery.longitude!!, 0.0001)

        val geoShare = "Wuse Market\ngeo:9.0697,7.4659"
        val parsedGeo = GoogleMapsLinkParser.parseDirect(geoShare)
        assertNotNull(parsedGeo)
        assertEquals("Wuse Market", parsedGeo!!.name)
        assertEquals(9.0697, parsedGeo.latitude!!, 0.0001)
        assertEquals(7.4659, parsedGeo.longitude!!, 0.0001)

        val shortShare = "Shoprite Ikeja\nhttps://maps.app.goo.gl/xyz987"
        val parsedShort = GoogleMapsLinkParser.parseDirect(shortShare)
        assertNotNull(parsedShort)
        assertEquals("Shoprite Ikeja", parsedShort!!.name)
        assertNull(parsedShort.latitude)
        assertNull(parsedShort.longitude)
    }
}
