package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.professional.ProfessionalPayoutSummaryDTO;
import com.vinda.vinda.model.entity.UserAccount;

import java.time.LocalDate;

/**
 * Servicio del dashboard "Mis cobros" para el profesional empleado.
 *
 * <p>LF-7 Q4=A (2026-05-16): bajo modelo Laura el profesional empleado quiere ver qué cobros recibió
 * en su cuenta (la dueña Laura ve el resto vía /admin/finance, pero las profesionales empleadas necesitan
 * su propio tablero porque no tienen acceso al panel admin).
 */
public interface ProfessionalPayoutService {

    /**
     * Resumen de cobros del profesional autenticado en el rango dado.
     *
     * <p>Solo cuenta appointments donde el profesional es el {@code Appointment.professional}.
     * Filtros opcionales: {@code from}/{@code to} acotan por {@code Appointment.date}.
     * Si ambos son null, default es últimos 30 días.
     *
     * @param professionalUserAccount UserAccount del profesional autenticado (no admin externo)
     * @param from                    fecha desde (inclusive). Null = hoy - 30 días.
     * @param to                      fecha hasta (inclusive). Null = hoy.
     * @return resumen con KPIs + filas detalladas
     */
    ProfessionalPayoutSummaryDTO getMyPayouts(UserAccount professionalUserAccount, LocalDate from, LocalDate to);
}
