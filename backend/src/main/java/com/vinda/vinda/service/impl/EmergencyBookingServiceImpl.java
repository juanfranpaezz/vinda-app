package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.StrikePolicy;
import com.vinda.vinda.repository.StrikePolicyRepository;
import com.vinda.vinda.service.EmergencyBookingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Implementación del servicio de turnos de emergencia.
 *
 * Lógica central:
 * - La ventana de emergencia se determina por StrikePolicy.minHoursBeforeCancel de la empresa.
 * - Si la empresa no tiene StrikePolicy (o minHoursBeforeCancel = 0), no hay emergencia posible.
 *
 * @author VINDA Team
 * @since V1.1 (2026-02)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmergencyBookingServiceImpl implements EmergencyBookingService {

    private final StrikePolicyRepository strikePolicyRepository;

    @Override
    public boolean isEmergencyBooking(Appointment appointment, Company company) {
        if (company == null) {
            return false;
        }

        LocalDateTime startAt = appointment.getStartAt();
        if (startAt == null) {
            return false;
        }

        // Obtener política de la empresa
        Optional<StrikePolicy> policyOpt = strikePolicyRepository.findByCompany(company);
        if (policyOpt.isEmpty()) {
            return false;
        }

        StrikePolicy policy = policyOpt.get();
        int minHours = policy.getMinHoursBeforeCancel();

        if (minHours <= 0) {
            // Sin plazo mínimo → ninguna reserva es emergencia
            return false;
        }

        long hoursUntilAppointment = Duration.between(
                com.vinda.vinda.utils.TimezoneUtils.nowDateTimeFallback(), startAt).toHours();

        boolean isEmergency = hoursUntilAppointment < minHours;
        log.debug("Emergency check: hoursUntilAppointment={}, minRequired={}, isEmergency={}",
                hoursUntilAppointment, minHours, isEmergency);

        return isEmergency;
    }

    @Override
    public void applyEmergencyToAppointment(Appointment appointment, Company company) {
        if (!Boolean.TRUE.equals(company.getAllowEmergencyBooking())) {
            log.warn("Company {} does not allow emergency bookings. Rejecting.", company.getId());
            throw new IllegalStateException(
                    "Esta empresa no permite reservas de última hora (fuera del plazo mínimo).");
        }

        // Marcar como emergencia
        appointment.setIsEmergency(true);

        // Registrar sobrecosto en el momento de la reserva (snapshot del valor actual)
        BigDecimal surcharge = company.getEmergencySurcharge();
        if (surcharge != null && surcharge.compareTo(BigDecimal.ZERO) > 0) {
            appointment.setEmergencySurchargeApplied(surcharge);
        }

        log.info("Emergency applied to appointment {} — surcharge: {}", appointment.getId(), surcharge);
    }
}

