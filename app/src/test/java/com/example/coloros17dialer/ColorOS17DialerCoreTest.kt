package com.example.coloros17dialer

import com.example.coloros17dialer.core.audio.LiquidKeyAudioEngine
import com.example.coloros17dialer.core.data.CallLogGrouper
import com.example.coloros17dialer.core.data.ContactMaintenanceEngine
import com.example.coloros17dialer.core.glass.EcosystemGlassBridge
import com.example.coloros17dialer.core.model.CallerAssessment
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.model.ContactItem
import com.example.coloros17dialer.core.model.GlassThemeMode
import com.example.coloros17dialer.core.model.RecentCallItem
import com.example.coloros17dialer.core.model.ShieldProfile
import com.example.coloros17dialer.core.model.SwipeActionOption
import com.example.coloros17dialer.core.spam.CommunitySpamDbManager
import com.example.coloros17dialer.core.record.RecordingNames
import com.example.coloros17dialer.core.record.RecordingStore
import com.example.coloros17dialer.core.record.SilenceWatch
import com.example.coloros17dialer.core.record.VoiceLeveler
import com.example.coloros17dialer.core.reminder.CallBackReminderScheduler
import com.example.coloros17dialer.core.spam.ShieldScheduleEvaluator
import com.example.coloros17dialer.core.spam.SpamRiskScoringEngine
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier.ConfigSnapshot
import com.example.coloros17dialer.core.t9.VietnameseT9Matcher
import com.example.coloros17dialer.core.update.InAppUpdateManager
import com.example.coloros17dialer.core.util.AppIconStyle
import com.example.coloros17dialer.core.util.MultiMessengerLauncher
import com.example.coloros17dialer.core.util.ContactMerger
import com.example.coloros17dialer.core.util.ContactSection
import com.example.coloros17dialer.core.util.DayLabel
import com.example.coloros17dialer.core.util.DialCodes
import com.example.coloros17dialer.core.util.formatCallDuration
import com.example.coloros17dialer.core.util.ZaloLauncher
import com.example.coloros17dialer.core.voice.CallerVoiceAnnouncer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

        val ghn = VietnamesePhoneClassifier.classify("1900636677", cfg)
        assertEquals(CallerTrustLevel.VERIFIED_UTILITY, ghn.trustLevel)
        assertFalse(ghn.shouldDisallow)

        val blockedAuto = VietnamesePhoneClassifier.classify("02488891024", cfg)
        assertEquals(CallerTrustLevel.SCAM_BLOCKED, blockedAuto.trustLevel)
        assertTrue(blockedAuto.shouldDisallow)

        val wangiri = VietnamesePhoneClassifier.classify("+22499812345", cfg)
        assertEquals(CallerTrustLevel.SCAM_BLOCKED, wangiri.trustLevel)
        assertTrue(wangiri.shouldDisallow)

        val focusCfg = cfg.copy(profile = ShieldProfile.FOCUS_NIGHT, isEmergencyRepeatCall = false)
        assertTrue(VietnamesePhoneClassifier.classify("0912345678", focusCfg).shouldDisallow)

        val emergencyCfg = focusCfg.copy(isEmergencyRepeatCall = true)
        assertFalse(VietnamesePhoneClassifier.classify("0912345678", emergencyCfg).shouldDisallow)
    }

    @Test
    fun matchesVietnameseT9AccentedAndUnaccentedNames() {
        val t9 = VietnameseT9Matcher.nameToT9Digits("Nguyễn Văn An")
        assertTrue(VietnameseT9Matcher.matches("26", "0987654321", t9))
        assertTrue(VietnameseT9Matcher.matches("648936", "0987654321", t9))
        assertTrue(VietnameseT9Matcher.matches("0987", "0987654321", t9))
    }

    @Test
    fun updaterParsesVersionTagsProperly() {
        assertEquals(10000, InAppUpdateManager.parseVersionCodeFromTag("v1.0.0"))
        assertEquals(20305, InAppUpdateManager.parseVersionCodeFromTag("v2.3.5"))
    }

    @Test
    fun groupsConsecutiveCallsWithoutMergingNonAdjacentOnes() {
        fun mkCall(id: Long, num: String): RecentCallItem {
            val assess = CallerAssessment(num, num, CallerTrustLevel.CONTACT, "Vợ", "", "Viettel", false, false)
            return RecentCallItem(id, num, "Vợ", 1, id * 1000L, 12L, "SIM 1", assess)
        }
        val list = listOf(
            mkCall(1, "0969167198"),
            mkCall(2, "0969167198"),
            mkCall(3, "0969167198"),
            mkCall(4, "0987654321"),
            mkCall(5, "0969167198")
        )
        val grouped = CallLogGrouper.groupConsecutive(list, enabled = true)
        assertEquals(3, grouped.size)
        assertEquals(3, grouped[0].count)
        assertEquals(1, grouped[1].count)
        assertEquals(1, grouped[2].count)

        val ungrouped = CallLogGrouper.groupConsecutive(list, enabled = false)
        assertEquals(5, ungrouped.size)
    }

    @Test
    fun evaluatesScheduledShieldOvernightAndNoonRest() {
        val cfg = ShieldScheduleEvaluator.ScheduleConfig(
            enabled = true,
            nightStartHour = 22,
            nightStartMinute = 0,
            nightEndHour = 7,
            nightEndMinute = 0,
            noonRestEnabled = true
        )
        assertEquals(ShieldProfile.FOCUS_NIGHT, ShieldScheduleEvaluator.resolveEffectiveProfile(ShieldProfile.STANDARD, cfg, 23, 15))
        assertEquals(ShieldProfile.FOCUS_NIGHT, ShieldScheduleEvaluator.resolveEffectiveProfile(ShieldProfile.STANDARD, cfg, 6, 30))
        assertEquals(ShieldProfile.FOCUS_NIGHT, ShieldScheduleEvaluator.resolveEffectiveProfile(ShieldProfile.STANDARD, cfg, 12, 45))
        assertEquals(ShieldProfile.STANDARD, ShieldScheduleEvaluator.resolveEffectiveProfile(ShieldProfile.STANDARD, cfg, 10, 0))
        assertEquals(ShieldProfile.STANDARD, ShieldScheduleEvaluator.resolveEffectiveProfile(ShieldProfile.STANDARD, cfg, 15, 0))
        assertEquals(ShieldProfile.STRICT_BLOCK, ShieldScheduleEvaluator.resolveEffectiveProfile(ShieldProfile.STRICT_BLOCK, cfg, 10, 0))
    }

    @Test
    fun buildsValidZaloUrlAndVietnameseVoiceAnnouncements() {
        assertEquals("https://zalo.me/0987654321", ZaloLauncher.buildZaloUrl("+84 987 654 321"))
        assertNull(ZaloLauncher.buildZaloUrl("900"))

        val contactAssess = CallerAssessment("0969167198", "0969 167 198", CallerTrustLevel.CONTACT, "Vợ", "", "Viettel", false, false)
        assertEquals("Vợ đang gọi đến", CallerVoiceAnnouncer.buildAnnouncementText(contactAssess))

        val spamAssess = CallerAssessment("02873001234", "028 7300 1234", CallerTrustLevel.SUSPICIOUS_ANNOY, "Telesales", "", "TP.HCM", false, false)
        assertTrue(CallerVoiceAnnouncer.buildAnnouncementText(spamAssess).contains("nghi ngờ làm phiền"))
    }

    @Test
    fun expandedVietnamShippersBanksAndWhitelistBeatGenericPrefixes() {
        val cfg = ConfigSnapshot()
        // Exact Grab support number starts with 028710 (a telesales prefix) -> MUST be VERIFIED_UTILITY!
        val grab = VietnamesePhoneClassifier.classify("02871087108", cfg)
        assertEquals(CallerTrustLevel.VERIFIED_UTILITY, grab.trustLevel)
        assertFalse(grab.shouldDisallow)

        // Expanded Vietnamese utilities
        assertEquals(CallerTrustLevel.VERIFIED_UTILITY, VietnamesePhoneClassifier.classify("1900886877", cfg).trustLevel) // Ninja Van
        assertEquals(CallerTrustLevel.VERIFIED_UTILITY, VietnamesePhoneClassifier.classify("1900545441", cfg).trustLevel) // MoMo
        assertEquals(CallerTrustLevel.VERIFIED_UTILITY, VietnamesePhoneClassifier.classify("19001288", cfg).trustLevel)   // EVN Ha Noi

        // Generic 028710 telesales number (not Grab) -> SUSPICIOUS_ANNOY
        val telesales = VietnamesePhoneClassifier.classify("02871099999", cfg)
        assertEquals(CallerTrustLevel.SUSPICIOUS_ANNOY, telesales.trustLevel)
    }

    @Test
    fun communityJsonDbParsesAndClassifiesHardBlockAndVerifiedEntries() {
        val sampleJson = """
            {
              "version": "2026.12.15",
              "updated_at": "2026-12-15",
              "verified_utilities": [
                {"prefix": "02439991111", "label": "Bệnh viện Bạch Mai · Đặt lịch"}
              ],
              "spam_prefixes": [
                {"prefix": "028668", "label": "Chứng khoán quốc tế", "severity": "block"}
              ],
              "spam_numbers": [
                {"number": "+84 911 222 333", "label": "Giả danh công an · Lừa đảo", "severity": "block", "reports": 512}
              ]
            }
        """.trimIndent()

        val db = CommunitySpamDbManager.parseDatabaseJson(sampleJson)
        assertEquals("2026.12.15", db.version)
        assertEquals(1, db.verifiedUtilities.size)
        assertEquals(2, db.totalSpamRules)

        val cfg = ConfigSnapshot(communityDb = db)
        val scam = VietnamesePhoneClassifier.classify("0911222333", cfg)
        assertEquals(CallerTrustLevel.SCAM_BLOCKED, scam.trustLevel)
        assertTrue(scam.shouldDisallow)
        assertEquals(512, scam.reportCount)

        val pfxSpam = VietnamesePhoneClassifier.classify("02866812345", cfg)
        assertEquals(CallerTrustLevel.SCAM_BLOCKED, pfxSpam.trustLevel)
        assertTrue(pfxSpam.shouldDisallow)

        val verified = VietnamesePhoneClassifier.classify("02439991111", cfg)
        assertEquals(CallerTrustLevel.VERIFIED_UTILITY, verified.trustLevel)
        assertFalse(verified.shouldDisallow)
    }

    @Test
    fun systemSyncedBlockedNumberBlocksEvenWhenNotInCustomPrefixes() {
        val cfg = ConfigSnapshot(blockedNumbers = setOf("0909123456"))
        val res = VietnamesePhoneClassifier.classify("+84 909 123 456", cfg)
        assertEquals(CallerTrustLevel.SCAM_BLOCKED, res.trustLevel)
        assertTrue(res.shouldDisallow)
    }

    @Test
    fun respectsVerifiedUtilityToggleAndV3VersionParsing() {
        assertEquals(30000, InAppUpdateManager.parseVersionCodeFromTag("v3.0.0"))
        val enabledCfg = ConfigSnapshot(verifiedUtilityIdEnabled = true)
        assertEquals(CallerTrustLevel.VERIFIED_UTILITY, VietnamesePhoneClassifier.classify("1900636677", enabledCfg).trustLevel)

        val disabledCfg = ConfigSnapshot(verifiedUtilityIdEnabled = false)
        assertEquals(CallerTrustLevel.NEUTRAL_UNKNOWN, VietnamesePhoneClassifier.classify("1900636677", disabledCfg).trustLevel)
    }

    @Test
    fun resolvesAllThreeLiquidGlassAppIconStyles() {
        assertEquals(AppIconStyle.SLATE, AppIconStyle.fromId(null))
        assertEquals(AppIconStyle.SLATE, AppIconStyle.fromId("slate"))
        assertEquals(AppIconStyle.EMERALD, AppIconStyle.fromId("emerald"))
        assertEquals(AppIconStyle.CRYSTAL, AppIconStyle.fromId("crystal"))
        assertEquals(3, AppIconStyle.entries.size)
    }

    @Test
    fun parsesAndNormalizesEcosystemGlassBridgePayload() {
        assertEquals(30200, InAppUpdateManager.parseVersionCodeFromTag("v3.2.0"))
        val payload = """
            {
              "themeId": "smoked_slate",
              "panelOpacityPct": 120,
              "glassBlurRadius": 54,
              "borderGlowPct": 85,
              "accentHex": "#1ED396"
            }
        """.trimIndent()
        val snap = EcosystemGlassBridge.parseSharedGlassJson(payload)
        assertTrue(snap != null)
        assertEquals(GlassThemeMode.SMOKED_SLATE, snap!!.themeMode)
        assertEquals(95, snap.panelOpacityPct) // clamped to 20..95
        assertEquals(54, snap.glassBlurRadius)
        assertEquals(85, snap.borderGlowPct)
        assertEquals("#1ED396", snap.accentHex)
        assertTrue(EcosystemGlassBridge.parseSharedGlassJson("not-json") == null)
    }

    @Test
    fun behavioralRiskEngineScoresContactsSafeAndScamHigh() {
        val contactRisk = SpamRiskScoringEngine.evaluate(
            SpamRiskScoringEngine.RiskInput("0969167198", CallerTrustLevel.CONTACT)
        )
        assertEquals(2, contactRisk.riskScore)
        assertEquals(98, contactRisk.safetyScore)

        val scamNightRisk = SpamRiskScoringEngine.evaluate(
            SpamRiskScoringEngine.RiskInput(
                normalizedNumber = "+22499812345",
                trustLevel = CallerTrustLevel.SCAM_BLOCKED,
                reportCount = 920,
                shortRingsCount = 2,
                hourOfDay24 = 23,
                burstCalls10Min = 3
            )
        )
        assertEquals(100, scamNightRisk.riskScore)
        assertTrue(scamNightRisk.reasons.size >= 4)
    }

    @Test
    fun classifierPopulatesBehavioralRiskScoreAutomatically() {
        val cfg = ConfigSnapshot(hourOfDay24 = 23, recentShortRingsCount = 2)
        val suspicious = VietnamesePhoneClassifier.classify("02873001234", cfg)
        assertTrue("Expected high risk >= 75, got ${suspicious.riskScore}", suspicious.riskScore >= 75)

        val verified = VietnamesePhoneClassifier.classify("1900636677", cfg)
        assertEquals(5, verified.riskScore)
    }

    @Test
    fun callBackReminderSchedulerComputesAccurateFutureTimestamp() {
        val now = 1_700_000_000_000L
        assertEquals(now + 15L * 60_000L, CallBackReminderScheduler.computeTriggerTimeMs(now, 15))
        assertEquals(now + 60L * 60_000L, CallBackReminderScheduler.computeTriggerTimeMs(now, 60))
        // Clamps invalid 0 or negative minutes safely to 1 minute
        assertEquals(now + 60_000L, CallBackReminderScheduler.computeTriggerTimeMs(now, 0))
    }

    @Test
    fun updaterParsesV4VersionTagsAccurately() {
        assertEquals(40000, InAppUpdateManager.parseVersionCodeFromTag("v4.0.0"))
        assertEquals(40105, InAppUpdateManager.parseVersionCodeFromTag("v4.1.5"))
    }

    @Test
    fun ecosystemGlassBridgeValidatesHexColorsPureKotlin() {
        assertTrue(EcosystemGlassBridge.isValidHexColor("#1ED396"))
        assertTrue(EcosystemGlassBridge.isValidHexColor("#CC3B82F6"))
        assertFalse(EcosystemGlassBridge.isValidHexColor("not-a-color"))
        assertFalse(EcosystemGlassBridge.isValidHexColor("#12345"))
    }

    @Test
    fun vipWhitelistAlwaysBypassesStrictBlockAndFocusProfiles() {
        val strictCfg = ConfigSnapshot(
            profile = ShieldProfile.STRICT_BLOCK,
            vipWhitelistNumbers = setOf("0969167198")
        )
        val vipRes = VietnamesePhoneClassifier.classify("+84 969 167 198", strictCfg)
        assertFalse(vipRes.shouldDisallow)
        assertFalse(vipRes.shouldSilence)
        assertEquals(CallerTrustLevel.CONTACT, vipRes.trustLevel)

        val strangerRes = VietnamesePhoneClassifier.classify("0912345678", strictCfg)
        assertTrue(strangerRes.shouldDisallow)
    }

    @Test
    fun convertsLegacyVietnamese11DigitNumbersTo10DigitAccurately() {
        assertEquals("0381234567", ContactMaintenanceEngine.convertLegacy11To10("01681234567"))
        assertEquals("0791234567", ContactMaintenanceEngine.convertLegacy11To10("+84 121 123 4567"))
        assertEquals("0839876543", ContactMaintenanceEngine.convertLegacy11To10("01239876543"))
        assertEquals("0581112222", ContactMaintenanceEngine.convertLegacy11To10("01881112222"))
        assertEquals("0593334444", ContactMaintenanceEngine.convertLegacy11To10("01993334444"))
        assertNull(ContactMaintenanceEngine.convertLegacy11To10("0987654321"))
    }

    @Test
    fun detectsDuplicateContactsByNormalizedNumber() {
        val list = listOf(
            ContactItem(1L, "Mẹ", "0967188338", "0967188338", "63", true),
            ContactItem(2L, "MaMa", "+84 967 188 338", "0967188338", "6262", false),
            ContactItem(3L, "Bố", "0977748833", "0977748833", "26", true)
        )
        val dupes = ContactMaintenanceEngine.findDuplicateContacts(list)
        assertEquals(1, dupes.size)
        assertEquals("0967188338", dupes[0].normalizedNumber)
        assertEquals(2, dupes[0].contacts.size)
    }

    @Test
    fun buildsMultiMessengerDeepLinksAndValidVCard() {
        assertEquals("https://zalo.me/0987654321", MultiMessengerLauncher.buildChatUrl(MultiMessengerLauncher.Platform.ZALO, "+84 987 654 321"))
        assertEquals("https://t.me/+84987654321", MultiMessengerLauncher.buildChatUrl(MultiMessengerLauncher.Platform.TELEGRAM, "0987 654 321"))
        assertEquals("https://wa.me/84987654321", MultiMessengerLauncher.buildChatUrl(MultiMessengerLauncher.Platform.WHATSAPP, "0987654321"))

        val vcf = MultiMessengerLauncher.buildVCardContent("A Bách", "0989529926", "Đối tác")
        assertTrue(vcf.contains("BEGIN:VCARD"))
        assertTrue(vcf.contains("FN:A Bách"))
        assertTrue(vcf.contains("TEL;TYPE=CELL:0989529926"))
        assertTrue(vcf.contains("NOTE:Đối tác"))
        assertTrue(vcf.contains("END:VCARD"))
    }

    @Test
    fun resolvesKeyAudioModesAndV5VersionTags() {
        assertEquals(LiquidKeyAudioEngine.KeyAudioMode.GLASS_DROP, LiquidKeyAudioEngine.KeyAudioMode.fromId(null))
        assertEquals(LiquidKeyAudioEngine.KeyAudioMode.CLASSIC_DTMF, LiquidKeyAudioEngine.KeyAudioMode.fromId("dtmf"))
        assertEquals(LiquidKeyAudioEngine.KeyAudioMode.SILENT_HAPTIC, LiquidKeyAudioEngine.KeyAudioMode.fromId("silent"))
        assertEquals(50000, InAppUpdateManager.parseVersionCodeFromTag("v5.0.0"))
    }

    @Test
    fun resolvesAllNineConfigurableSwipeActionsAndV51VersionTag() {
        assertEquals(10, SwipeActionOption.entries.size)
        assertEquals(SwipeActionOption.CALL, SwipeActionOption.fromId(null, SwipeActionOption.CALL))
        assertEquals(SwipeActionOption.SMS, SwipeActionOption.fromId("unknown_id", SwipeActionOption.SMS))
        assertEquals(SwipeActionOption.ZALO, SwipeActionOption.fromId("zalo", SwipeActionOption.CALL))
        assertEquals(SwipeActionOption.MULTI_CHAT, SwipeActionOption.fromId("multi_chat", SwipeActionOption.CALL))
        assertEquals(SwipeActionOption.DELETE_OPTIONS, SwipeActionOption.fromId("delete_options", SwipeActionOption.CALL))
        assertEquals(SwipeActionOption.BLOCK_NOW, SwipeActionOption.fromId("block_now", SwipeActionOption.CALL))
        assertEquals(SwipeActionOption.CALLBACK_REMINDER, SwipeActionOption.fromId("callback_reminder", SwipeActionOption.CALL))
        assertEquals(SwipeActionOption.NOTE_OR_TAG, SwipeActionOption.fromId("note_or_tag", SwipeActionOption.CALL))
        assertEquals(SwipeActionOption.NONE, SwipeActionOption.fromId("none", SwipeActionOption.CALL))
        assertEquals(50100, InAppUpdateManager.parseVersionCodeFromTag("v5.1.0"))
    }

    @Test
    fun supportsCopyNumberSwipeOptionAndVietnameseDurationFormatting() {
        assertEquals(SwipeActionOption.COPY_NUMBER, SwipeActionOption.fromId("copy_number", SwipeActionOption.CALL))
        assertEquals("Không kết nối", ContactMaintenanceEngine.formatDurationVi(0L))
        assertEquals("45s", ContactMaintenanceEngine.formatDurationVi(45L))
        assertEquals("2p 15s", ContactMaintenanceEngine.formatDurationVi(135L))
        assertEquals("1g 5p", ContactMaintenanceEngine.formatDurationVi(3900L))
        assertEquals(50200, InAppUpdateManager.parseVersionCodeFromTag("v5.2.0"))
    }

    @Test
    fun comparesReleaseVersionsComponentWiseWithoutOverflow() {
        assertTrue(InAppUpdateManager.isNewerVersion("v5.3.108", "5.3.107"))
        assertFalse(InAppUpdateManager.isNewerVersion("v5.3.107", "5.3.107"))
        assertFalse(InAppUpdateManager.isNewerVersion("v5.3.106", "5.3.107"))
        assertTrue(InAppUpdateManager.isNewerVersion("v5.4.0", "5.3.107"))
        assertTrue(InAppUpdateManager.isNewerVersion("v6.0", "5.3.107"))
        assertFalse(InAppUpdateManager.isNewerVersion("v5.3", "5.3.4"))
    }

    @Test
    fun labelsCallLogDaysRelativeToNow() {
        val now = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 21, 12, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val hour = 3_600_000L
        val day = 24 * hour
        assertEquals("Hôm nay", DayLabel.label(now - 3 * hour, now))
        assertEquals("Hôm qua", DayLabel.label(now - day, now))
        val older = DayLabel.label(now - 4 * day, now)
        assertTrue(older.contains("17/12"))
        assertFalse(older.startsWith("Hôm"))
        assertTrue(DayLabel.label(now - 400 * day, now).contains("/20"))
    }

    @Test
    fun groupsContactsIntoFavoritesAndVietnameseLetters() {
        fun contact(name: String, starred: Boolean = false) =
            ContactItem(1L, name, "0900000000", "0900000000", "", starred)
        assertEquals("Yêu thích", ContactSection.label(contact("Mẹ", starred = true)))
        assertEquals("A", ContactSection.label(contact("Ánh")))
        assertEquals("B", ContactSection.label(contact("bách")))
        assertEquals("Đ", ContactSection.label(contact("Đạt")))
        assertEquals("#", ContactSection.label(contact("*101#")))
        assertEquals("#", ContactSection.label(contact("")))
    }

    @Test
    fun mergesContactsWithTheSameName() {
        fun c(id: Long, name: String, num: String, starred: Boolean = false) =
            ContactItem(id, name, num, num, "", starred)
        val merged = ContactMerger.merge(
            listOf(
                c(1, "PaPa", "0333867822", true),
                c(2, "Mẹ", "0967188938", true),
                c(3, "papa ", "0977748833", false),
                c(4, "PaPa", "0333867822", false),
                c(5, "", "111"),
                c(6, "", "222")
            )
        )
        assertEquals(4, merged.size.toLong())
        val papa = merged.first { it.name == "PaPa" }
        assertEquals(1, papa.extraNumbers.size.toLong())
        assertEquals("0977748833", papa.extraNumbers[0].normalizedNumber)
        assertTrue(papa.isStarred)
        assertEquals(listOf(1L, 3L), ContactMerger.allIds(papa))
    }

    @Test
    fun keepsStarAndHashInDialCodes() {
        assertEquals("*101#", VietnamesePhoneClassifier.normalizeNumber("*101#"))
        assertEquals("*#06#", VietnamesePhoneClassifier.formatDisplayNumber("*#06#"))
        assertEquals("*", VietnamesePhoneClassifier.formatDisplayNumber("*"))
        assertEquals("0912345678", VietnamesePhoneClassifier.normalizeNumber("+84 912 345 678"))
    }

    @Test
    fun recognisesDialCodes() {
        assertTrue(DialCodes.isHiddenAppsCode("#1590#"))
        assertFalse(DialCodes.isHiddenAppsCode("#1590"))
        assertFalse(DialCodes.isHiddenAppsCode("#002#"))
        assertFalse(DialCodes.isHiddenAppsCode("*101#"))
        assertTrue(DialCodes.isCompleteCarrierCode("*101#"))
        assertTrue(DialCodes.isCompleteCarrierCode("*100*123456789012345#"))
        assertFalse(DialCodes.isCompleteCarrierCode("#15"))
        assertFalse(DialCodes.isCompleteCarrierCode("#"))
        assertFalse(DialCodes.isCompleteCarrierCode("*#"))
        assertEquals("4636", DialCodes.secretCode("*#*#4636#*#*"))
        assertNull(DialCodes.secretCode("*#*#4636#*#"))
        assertEquals("800", DialCodes.shortSecretCode("*#800#"))
        assertNull(DialCodes.shortSecretCode("*#*#4636#*#*"))
        assertEquals("19001234", DialCodes.withoutPostDial("19001234,5;9"))
        assertEquals("*101#", DialCodes.withoutPostDial("*101#"))
    }

    @Test
    fun recordingFileNameKeepsCallDetails() {
        val name = RecordingNames.build(1766800000123L, incoming = true, twoWay = false, durationMs = 65_000L, number = "+84 912-345*#")
        val r = RecordingNames.parse(java.io.File("/data/recordings/$name"))!!
        assertEquals(1766800000123L, r.startedAtMs)
        assertTrue(r.incoming)
        assertFalse(r.twoWay)
        assertEquals(65_000L, r.durationMs)
        assertEquals("+84912345*#", r.number)
        val hidden = RecordingNames.parse(java.io.File(RecordingNames.build(1L, false, true, 2_000L, "")))!!
        assertEquals("", hidden.number)
        assertTrue(hidden.twoWay)
        assertFalse(hidden.incoming)
        assertNull(RecordingNames.parse(java.io.File("tmp_1766800000123.part")))
        assertNull(RecordingNames.parse(java.io.File("rec_1_x_t_2_090.m4a")))
    }

    @Test
    fun cleansUpOnlyExpiredRecordings() {
        val dir = java.io.File.createTempFile("rec", "dir").apply { delete(); mkdirs() }
        val part = java.io.File(dir, "tmp_5.part").apply { writeText("x") }
        val saved = RecordingStore.commit(part, 5L, true, true, 3_000L, "0912345678")!!
        assertTrue(saved.file.exists())
        assertFalse(part.exists())
        assertEquals("0912345678", saved.number)
        assertTrue(RecordingStore.delete(saved))
        dir.delete()
    }

    @Test
    fun levelerRaisesQuietVoiceWithoutClipping() {
        val leveler = VoiceLeveler(maxGain = 8f)
        var last = ShortArray(640)
        repeat(200) {
            last = ShortArray(640) { i -> if (i % 2 == 0) 1500 else -1500 }
            leveler.process(last, last.size)
        }
        val raised = last.maxOf { it.toInt() }
        assertTrue("raised=$raised", raised in 9_000..18_500)
        // Tiếng to đột ngột ngay sau tiếng nhỏ vẫn không bị vỡ.
        val loud = ShortArray(640) { i -> if (i % 2 == 0) 20_000 else -20_000 }
        leveler.process(loud, loud.size)
        assertTrue(loud.maxOf { it.toInt() } <= 30_001)
        // Tiếng nền rất nhỏ không làm tăng mức nâng.
        val fresh = VoiceLeveler(maxGain = 8f)
        val hiss = ShortArray(640) { 60 }
        repeat(100) { fresh.process(hiss, hiss.size) }
        assertEquals(60, hiss[0].toInt())
    }

    @Test
    fun silenceWatchDetectsBlockedCapture() {
        val watch = SilenceWatch(sampleRate = 16_000)
        repeat(125) { watch.add(ShortArray(640), 640) }
        assertFalse(watch.heardAnything)
        assertEquals(5_000L, watch.elapsedMs)
        watch.add(ShortArray(640).also { it[639] = 3 }, 640)
        assertTrue(watch.heardAnything)
        watch.reset()
        assertFalse(watch.heardAnything)
        assertEquals(0L, watch.elapsedMs)
    }

    @Test
    fun formatsCallDuration() {
        assertEquals("00:00", formatCallDuration(-5L))
        assertEquals("01:05", formatCallDuration(65_900L))
        assertEquals("1:02:07", formatCallDuration(3_727_000L))
    }

    @Test
    fun callScreenTitleNeverShowsALabelInsteadOfTheNumber() {
        fun title(number: String, cfg: ConfigSnapshot) = VietnamesePhoneClassifier.classify(number, cfg).titleText
        assertEquals("0912 345 678", title("0912345678", ConfigSnapshot(vipWhitelistNumbers = setOf("0912345678"))))
        assertEquals(
            "0912 345 678",
            title("0912345678", ConfigSnapshot(userTagLabel = "Số an toàn", userTagTrust = CallerTrustLevel.CONTACT))
        )
        assertEquals("Mẹ", title("0912345678", ConfigSnapshot(isSavedContact = true, contactName = "Mẹ")))
        assertEquals(
            "Mẹ",
            title("0912345678", ConfigSnapshot(isSavedContact = true, contactName = "Mẹ", blockedNumbers = setOf("0912345678")))
        )
        assertEquals("Số ẩn danh", title("", ConfigSnapshot()))
    }
}
