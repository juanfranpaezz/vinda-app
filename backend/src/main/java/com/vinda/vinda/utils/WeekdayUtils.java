package com.vinda.vinda.utils;

import com.vinda.vinda.model.enums.Weekday;

import java.time.DayOfWeek;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Utilidades para conversión de días de la semana.
 * Maneja la conversión entre Integer (1-7), Weekday enum y DayOfWeek de Java.
 */
public class WeekdayUtils {

    /**
     * Convierte una lista de integers (1-7) a lista de Weekday enums.
     */
    public static List<Weekday> fromIntegerList(List<Integer> integers) {
        if (integers == null) return List.of();
        return integers.stream()
                .map(Weekday::fromValue)
                .collect(Collectors.toList());
    }

    /**
     * Convierte una lista de Weekday enums a lista de integers (1-7).
     */
    public static List<Integer> toIntegerList(List<Weekday> weekdays) {
        if (weekdays == null) return List.of();
        return weekdays.stream()
                .map(Weekday::getValue)
                .collect(Collectors.toList());
    }

    /**
     * Convierte Integer (1-7) a DayOfWeek de Java.
     */
    public static DayOfWeek toDayOfWeek(Integer weekdayInt) {
        if (weekdayInt == null) return null;
        Weekday weekday = Weekday.fromValue(weekdayInt);
        return DayOfWeek.of(weekday.getValue());
    }

    /**
     * Convierte DayOfWeek de Java a Integer (1-7).
     */
    public static Integer fromDayOfWeek(DayOfWeek dayOfWeek) {
        if (dayOfWeek == null) return null;
        return dayOfWeek.getValue(); // DayOfWeek.MONDAY.getValue() = 1
    }

    /**
     * Convierte Weekday enum a DayOfWeek de Java.
     */
    public static DayOfWeek weekdayToDayOfWeek(Weekday weekday) {
        if (weekday == null) return null;
        return DayOfWeek.of(weekday.getValue());
    }

    /**
     * Convierte DayOfWeek de Java a Weekday enum.
     */
    public static Weekday dayOfWeekToWeekday(DayOfWeek dayOfWeek) {
        if (dayOfWeek == null) return null;
        return Weekday.fromValue(dayOfWeek.getValue());
    }

    /**
     * Valida que un integer esté en el rango válido (1-7).
     */
    public static boolean isValidWeekday(Integer weekday) {
        return weekday != null && weekday >= 1 && weekday <= 7;
    }

    /**
     * Obtiene el nombre en español del día.
     */
    public static String getSpanishName(Integer weekday) {
        if (!isValidWeekday(weekday)) return "Desconocido";
        return Weekday.fromValue(weekday).getSpanishName();
    }

    /**
     * Obtiene el nombre en inglés del día.
     */
    public static String getEnglishName(Integer weekday) {
        if (!isValidWeekday(weekday)) return "Unknown";
        return Weekday.fromValue(weekday).getEnglishName();
    }
}

