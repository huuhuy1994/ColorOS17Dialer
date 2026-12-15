package com.example.coloros17dialer.core.spam

import com.example.coloros17dialer.core.model.ShieldProfile
import java.util.Calendar

/**
 * Pure-Kotlin Scheduled Shield AI Evaluator.
 * Automatically activates FOCUS_NIGHT during configured night hours (supports midnight wrap-around
 * like 22:00 -> 07:00) and optional midday rest (12:00 -> 13:30), while respecting STRICT_BLOCK.
 */
object ShieldScheduleEvaluator {

    data class ScheduleConfig(
        val enabled: Boolean = false,
        val nightStartHour: Int = 22,
        val nightStartMinute: Int = 0,
        val nightEndHour: Int = 7,
        val nightEndMinute: Int = 0,
        val noonRestEnabled: Boolean = false
    )

    fun isWithinTimeWindow(
        currentMinuteOfDay: Int,
        startMinuteOfDay: Int,
        endMinuteOfDay: Int
    ): Boolean {
        if (startMinuteOfDay == endMinuteOfDay) return false
        return if (startMinuteOfDay < endMinuteOfDay) {
            currentMinuteOfDay in startMinuteOfDay until endMinuteOfDay
        } else {
            // Wraps across midnight (e.g. 22:00 -> 07:00)
            currentMinuteOfDay >= startMinuteOfDay || currentMinuteOfDay < endMinuteOfDay
        }
    }

    fun isScheduleActiveAt(config: ScheduleConfig, hour24: Int, minute: Int): Boolean {
        if (!config.enabled) return false
        val nowMin = hour24.coerceIn(0, 23) * 60 + minute.coerceIn(0, 59)
        val nightStart = config.nightStartHour.coerceIn(0, 23) * 60 + config.nightStartMinute.coerceIn(0, 59)
        val nightEnd = config.nightEndHour.coerceIn(0, 23) * 60 + config.nightEndMinute.coerceIn(0, 59)
        if (isWithinTimeWindow(nowMin, nightStart, nightEnd)) return true

        if (config.noonRestEnabled) {
            // Midday rest window: 12:00 -> 13:30
            if (isWithinTimeWindow(nowMin, 12 * 60, 13 * 60 + 30)) return true
        }
        return false
    }

    fun resolveEffectiveProfile(
        manualProfile: ShieldProfile,
        config: ScheduleConfig,
        hour24: Int,
        minute: Int
    ): ShieldProfile {
        if (manualProfile == ShieldProfile.STRICT_BLOCK) return ShieldProfile.STRICT_BLOCK
        return if (isScheduleActiveAt(config, hour24, minute)) {
            ShieldProfile.FOCUS_NIGHT
        } else {
            manualProfile
        }
    }

    fun resolveEffectiveProfileNow(manualProfile: ShieldProfile, config: ScheduleConfig): ShieldProfile {
        val cal = Calendar.getInstance()
        return resolveEffectiveProfile(
            manualProfile = manualProfile,
            config = config,
            hour24 = cal.get(Calendar.HOUR_OF_DAY),
            minute = cal.get(Calendar.MINUTE)
        )
    }

    fun isScheduleActiveNow(config: ScheduleConfig): Boolean {
        val cal = Calendar.getInstance()
        return isScheduleActiveAt(config, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
    }

    fun formatWindowLabel(config: ScheduleConfig): String {
        val night = String.format(
            "%02d:%02d – %02d:%02d",
            config.nightStartHour, config.nightStartMinute,
            config.nightEndHour, config.nightEndMinute
        )
        return if (config.noonRestEnabled) "$night · Trưa 12:00–13:30" else night
    }
}
