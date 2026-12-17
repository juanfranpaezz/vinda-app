package com.vinda.vinda.utils;

import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Centralized timezone resolution for appointment-related logic.
 *
 * The canonical timezone source is {@code Branch.timezone} (e.g. "America/Argentina/Buenos_Aires").
 * Server-local {@code LocalDate.now()} can differ from the branch's "today" when deployed in
 * a cloud region with a different timezone (e.g. us-east-1 = UTC).
 *
 * Usage: Replace every business-critical {@code LocalDate.now()} / {@code LocalDateTime.now()}
 * with {@code TimezoneUtils.nowDate(branch)} / {@code TimezoneUtils.nowDateTime(branch)}.
 * Audit timestamps (createdAt, readAt, etc.) can continue using server time.
 */
public final class TimezoneUtils {

    public static final ZoneId FALLBACK_ZONE = ZoneId.of("America/Argentina/Buenos_Aires");

    private TimezoneUtils() {}

    /**
     * Resolves the ZoneId from a branch, falling back to Argentina Buenos Aires.
     */
    public static ZoneId zoneOf(Branch branch) {
        if (branch == null || branch.getTimezone() == null || branch.getTimezone().isBlank()) {
            return FALLBACK_ZONE;
        }
        try {
            return ZoneId.of(branch.getTimezone());
        } catch (Exception e) {
            return FALLBACK_ZONE;
        }
    }

    /**
     * Resolves the ZoneId from a branch timezone string, falling back to Argentina Buenos Aires.
     */
    public static ZoneId zoneOf(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return FALLBACK_ZONE;
        }
        try {
            return ZoneId.of(timezone);
        } catch (Exception e) {
            return FALLBACK_ZONE;
        }
    }

    /**
     * Returns "today" in the branch's timezone.
     */
    public static LocalDate nowDate(Branch branch) {
        return LocalDate.now(zoneOf(branch));
    }

    /**
     * Returns "now" in the branch's timezone.
     */
    public static LocalDateTime nowDateTime(Branch branch) {
        return LocalDateTime.now(zoneOf(branch));
    }

    /**
     * Returns "today" in the given timezone string.
     */
    public static LocalDate nowDate(String timezone) {
        return LocalDate.now(zoneOf(timezone));
    }

    /**
     * Returns "now" in the given timezone string.
     */
    public static LocalDateTime nowDateTime(String timezone) {
        return LocalDateTime.now(zoneOf(timezone));
    }

    /**
     * Returns "today" using the fallback timezone.
     * Use when no branch context is available.
     */
    public static LocalDate nowDateFallback() {
        return LocalDate.now(FALLBACK_ZONE);
    }

    /**
     * Returns "now" using the fallback timezone.
     * Use when no branch context is available.
     */
    public static LocalDateTime nowDateTimeFallback() {
        return LocalDateTime.now(FALLBACK_ZONE);
    }

    /**
     * Returns current time using the fallback timezone.
     * Use when no branch context is available.
     */
    public static java.time.LocalTime nowTimeFallback() {
        return java.time.LocalTime.now(FALLBACK_ZONE);
    }
}
