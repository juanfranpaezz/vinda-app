package com.vinda.vinda.model.enums;

/**
 * Enum para días de la semana.
 * Estandarizado en inglés para evitar confusiones entre capas.
 * 
 * IMPORTANTE: El orden es Monday=1, Sunday=7 (ISO 8601 standard)
 */
public enum Weekday {
    MONDAY(1, "Lunes", "Monday"),
    TUESDAY(2, "Martes", "Tuesday"),
    WEDNESDAY(3, "Miércoles", "Wednesday"),
    THURSDAY(4, "Jueves", "Thursday"),
    FRIDAY(5, "Viernes", "Friday"),
    SATURDAY(6, "Sábado", "Saturday"),
    SUNDAY(7, "Domingo", "Sunday");

    private final int value;
    private final String spanishName;
    private final String englishName;

    Weekday(int value, String spanishName, String englishName) {
        this.value = value;
        this.spanishName = spanishName;
        this.englishName = englishName;
    }

    public int getValue() {
        return value;
    }

    public String getSpanishName() {
        return spanishName;
    }

    public String getEnglishName() {
        return englishName;
    }

    /**
     * Retorna el nombre de display (español) del día.
     */
    public String getDisplayName() {
        return spanishName;
    }

    /**
     * Obtiene el Weekday desde un valor numérico (1-7).
     */
    public static Weekday fromValue(int value) {
        for (Weekday day : values()) {
            if (day.value == value) {
                return day;
            }
        }
        throw new IllegalArgumentException("Invalid weekday value: " + value + ". Must be 1-7.");
    }

    /**
     * Alias para fromValue(), para compatibilidad con otros códigos.
     */
    public static Weekday fromDayNumber(int dayNumber) {
        return fromValue(dayNumber);
    }

    /**
     * Obtiene el Weekday desde el nombre en inglés.
     */
    public static Weekday fromName(String name) {
        for (Weekday day : values()) {
            if (day.name().equalsIgnoreCase(name) || 
                day.englishName.equalsIgnoreCase(name) ||
                day.spanishName.equalsIgnoreCase(name)) {
                return day;
            }
        }
        throw new IllegalArgumentException("Invalid weekday name: " + name);
    }
}

