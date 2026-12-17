package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.owner.OwnerDayAgendaDTO;

import java.time.LocalDate;

/**
 * Provides the owner-level day agenda: all booked appointments for a company
 * on a given date, grouped by professional (MIS-003).
 */
public interface OwnerDayAgendaService {

    /**
     * Returns the day agenda for the given company and date.
     *
     * @param companyId company identifier (multi-tenant)
     * @param date      the date to retrieve (required — no default to "today")
     * @return grouped agenda DTO
     */
    OwnerDayAgendaDTO getAgenda(Long companyId, LocalDate date);
}
