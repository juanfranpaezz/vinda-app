package com.vinda.vinda.model.dto.holiday;

/**
 * Información de un día bloqueado para mostrar en el calendario de reserva (Fase 7A).
 * - type "holiday" → Feriado oficial (mostrar name, ej. "Día del trabajador")
 * - type "company_closure" → La empresa no atiende (sin motivo al cliente)
 */
public record CalendarDayInfoDTO(String type, String name) {}
