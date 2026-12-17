package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.appointment.RecurringBookingCreateRequestDTO;
import com.vinda.vinda.model.dto.appointment.RecurringBookingPreviewDTO;
import com.vinda.vinda.model.dto.appointment.RecurringBookingResponseDTO;
import com.vinda.vinda.model.entity.ClientProfile;

/**
 * Servicio para series de turnos 1:1 recurrentes (V1.0 — GAP #9).
 *
 * <p>Wrapper sobre {@link AppointmentService}: cada ocurrencia de la serie se
 * crea reusando el flujo existente (createDynamicAppointment / joinAppointment según
 * el modo del profesional). La serie no reimplementa la lógica de capacidad / strikes
 * / billing — solo orquesta N invocaciones dentro de una transacción.</p>
 *
 * <p>Diseño conservador V1.0: si CUALQUIER ocurrencia falla durante create(), toda la
 * transacción hace rollback (no se crea ningún appointment ni la serie). El cliente
 * obtiene un preview ANTES vía {@link #preview} y decide si seguir adelante.</p>
 */
public interface RecurringBookingService {

    /**
     * Calcula las N fechas de la serie y verifica disponibilidad de cada una contra
     * la BD actual. NO crea nada — solo lee. Útil para mostrar al cliente preview
     * antes de confirmar.
     *
     * <p>Importante: el preview es informativo. Entre preview y create(), otro cliente
     * puede tomar uno de los slots. El create() valida de vuelta dentro de transacción.</p>
     *
     * @param request datos de la serie a previsualizar
     * @param client  cliente que solicita el preview (para validaciones de strikes)
     * @return preview con cada ocurrencia marcada available=true/false + razón si falla
     */
    RecurringBookingPreviewDTO preview(RecurringBookingCreateRequestDTO request,
                                       ClientProfile client);

    /**
     * Crea la serie completa: N appointments todos con FK a la misma RecurringBooking.
     *
     * <p>Atómico: si UNO falla, rollback de todos. Lanza IllegalStateException con
     * mensaje en castellano apto para mostrar al cliente si la serie no puede crearse.</p>
     *
     * @param request datos de la serie
     * @param client  cliente que crea la serie
     * @return respuesta con IDs de los appointments generados
     * @throws IllegalStateException si alguna ocurrencia no se puede crear (capacity,
     *                               overlap, profesional ausente, feriado, etc.)
     */
    RecurringBookingResponseDTO create(RecurringBookingCreateRequestDTO request,
                                        ClientProfile client);

    /**
     * Cancela la serie completa: marca isActive=false en la serie y cancela TODOS los
     * appointments futuros (status != COMPLETED, NO_SHOW, CANCELLED). Los appointments
     * pasados o ya cerrados quedan intactos para audit trail.
     *
     * @param recurringBookingId ID de la serie
     * @param client             cliente que cancela (debe coincidir con el dueño de la serie)
     * @param reason             razón de la cancelación
     */
    void cancelSeries(Long recurringBookingId, ClientProfile client, String reason);
}
