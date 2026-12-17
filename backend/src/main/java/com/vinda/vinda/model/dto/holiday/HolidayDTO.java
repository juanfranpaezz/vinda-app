package com.vinda.vinda.model.dto.holiday;

import java.time.LocalDate;

/** DTO de respuesta con fecha y nombre de un feriado. */
public record HolidayDTO(LocalDate date, String name) {}
