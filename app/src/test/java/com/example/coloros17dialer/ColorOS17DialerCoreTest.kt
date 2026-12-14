package com.example.coloros17dialer

import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.model.ShieldProfile
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier.ConfigSnapshot
import com.example.coloros17dialer.core.t9.VietnameseT9Matcher
import com.example.coloros17dialer.core.update.InAppUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorOS17DialerCoreTest {

    @Test
    fun normalizesAndFormatsVietnameseNumbers() {
        assertEquals("0987654321", VietnamesePhoneClassifier.normalizeNumber("+84 987 654 321"))
        assertEquals("0987 654 321", VietnamesePhoneClassifier.formatDisplayNumber("+84987654321"))
        assertEquals("Viettel", VietnamesePhoneClassifier.detectVietnameseCarrier("0987654321"))
        assertEquals("MobiFone", VietnamesePhoneClassifier.detectVietnameseCarrier("0901234567"))
        assertEquals("VinaPhone", VietnamesePhoneClassifier.detectVietnameseCarrier("0912345678"))
    }

    @Test
    fun detectsSpamVerifiedLogisticsAndInternationalScams() {
        val cfg = ConfigSnapshot()

        // Verified Shipper
        val ghn = VietnamesePhoneClassifier.classify("1900636677", cfg)
        assertEquals(CallerTrustLevel.VERIFIED_UTILITY, ghn.trustLevel)
        assertFalse(ghn.shouldDisallow)

        // Custom Blocked Wildcard Prefix
        val blockedAuto = VietnamesePhoneClassifier.classify("02488891024", cfg)
        assertEquals(CallerTrustLevel.SCAM_BLOCKED, blockedAuto.trustLevel)
        assertTrue(blockedAuto.shouldDisallow)

        // International Wangiri Scam Prefix
        val wangiri = VietnamesePhoneClassifier.classify("+22499812345", cfg)
        assertEquals(CallerTrustLevel.SCAM_BLOCKED, wangiri.trustLevel)
        assertTrue(wangiri.shouldDisallow)

        // Focus/Night Profile with Emergency 2nd Call Bypass
        val focusCfg = cfg.copy(profile = ShieldProfile.FOCUS_NIGHT, isEmergencyRepeatCall = false)
        assertTrue(VietnamesePhoneClassifier.classify("0912345678", focusCfg).shouldDisallow)

        val emergencyCfg = focusCfg.copy(isEmergencyRepeatCall = true)
        assertFalse(VietnamesePhoneClassifier.classify("0912345678", emergencyCfg).shouldDisallow)
    }

    @Test
    fun matchesVietnameseT9AccentedAndUnaccentedNames() {
        val t9 = VietnameseT9Matcher.nameToT9Digits("Nguyễn Văn An")
        assertTrue(VietnameseT9Matcher.matches("26", "0987654321", t9)) // AN = 26
        assertTrue(VietnameseT9Matcher.matches("648936", "0987654321", t9)) // NGUYEN = 648936
        assertTrue(VietnameseT9Matcher.matches("0987", "0987654321", t9))
    }

    @Test
    fun updaterParsesVersionTagsProperly() {
        assertEquals(10000, InAppUpdateManager.parseVersionCodeFromTag("v1.0.0"))
        assertEquals(10205, InAppUpdateManager.parseVersionCodeFromTag("v1.2.5"))
    }
}
