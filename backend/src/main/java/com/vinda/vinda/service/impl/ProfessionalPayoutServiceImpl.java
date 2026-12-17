package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.professional.ProfessionalPayoutRowDTO;
import com.vinda.vinda.model.dto.professional.ProfessionalPayoutSummaryDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.OnlinePaymentStatus;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.MpMarketplaceSplitService;
import com.vinda.vinda.service.ProfessionalPayoutService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Implementación del dashboard "Mis cobros" del profesional empleado.
 *
 * <p>LF-7 Q4=A (2026-05-16): bajo modelo Laura el profesional empleado quiere ver:
 * <ul>
 *   <li>Turnos donde fue profesional asignado en el periodo.</li>
 *   <li>Quién cobró la seña (típicamente OWNER bajo modelo Laura).</li>
 *   <li>Quién cobró/cobrará el resto (típicamente PROFESSIONAL bajo modelo Laura).</li>
 *   <li>Estados y montos.</li>
 * </ul>
 *
 * <p>NO mostramos el revenue del owner (privacidad — el profesional solo ve sus propios cobros).
 *
 * <p>Resolución de "recipient" por fila: usa {@link MpMarketplaceSplitService#resolvePayoutProfessional}
 * y {@link MpMarketplaceSplitService#isProfessionalSameAsOwner} para determinar a quién fue el resto
 * (modelo Laura: profesional, EXCEPTO bypass Q2=A).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProfessionalPayoutServiceImpl implements ProfessionalPayoutService {

    private final AppointmentRepository appointmentRepository;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final MpMarketplaceSplitService mpMarketplaceSplitService;

    @Override
    @Transactional(readOnly = true)
    public ProfessionalPayoutSummaryDTO getMyPayouts(UserAccount professionalUserAccount, LocalDate from, LocalDate to) {
        if (professionalUserAccount == null) {
            throw new IllegalArgumentException("Usuario no autenticado");
        }
        ProfessionalProfile professional = professionalProfileRepository
                .findByUserAccount(professionalUserAccount)
                .orElseThrow(() -> new EntityNotFoundException(
                        "No se encontró perfil profesional para el usuario " + professionalUserAccount.getId()));

        // Default range: últimos 30 días si no se envía. Usamos LocalDate.now() del sistema —
        // la query de appointments filtra por date.isBetween() en JPQL.
        LocalDate effectiveFrom = from != null ? from : LocalDate.now().minusDays(30);
        LocalDate effectiveTo = to != null ? to : LocalDate.now();
        if (effectiveFrom.isAfter(effectiveTo)) {
            // Defensive: si vienen invertidos, los swapeamos en silencio (mejor UX que 400).
            LocalDate tmp = effectiveFrom;
            effectiveFrom = effectiveTo;
            effectiveTo = tmp;
        }

        // Cargamos appointments del profesional en el rango. Usamos el query existente del repo.
        // Si Laura tiene 1000+ turnos en 30 días el resultado es grande pero aceptable para V1.0
        // (CEO observó <50 turnos/mes en alpha). Pagination diferida a V1.1.
        List<Appointment> appointments = appointmentRepository
                .findByProfessionalAndDateBetween(professional, effectiveFrom, effectiveTo);

        // Estados considerados "en disputa" para la KPI card. Lista chica para no perder de vista
        // ningún caso problemático que requiera revisión manual del owner.
        Set<OnlinePaymentStatus> disputaStatuses = Set.of(
                OnlinePaymentStatus.REFUNDED,
                OnlinePaymentStatus.IN_MEDIATION,
                OnlinePaymentStatus.CHARGED_BACK);

        BigDecimal totalCobrado = BigDecimal.ZERO;
        BigDecimal totalPendiente = BigDecimal.ZERO;
        BigDecimal totalDisputa = BigDecimal.ZERO;
        int cantCobrados = 0;
        int cantPendientes = 0;
        List<ProfessionalPayoutRowDTO> rows = new ArrayList<>(appointments.size());

        for (Appointment appt : appointments) {
            Company company = appt.getCompany();

            // Recipient del resto: bajo modelo Laura usamos resolvePayoutProfessional.
            // Si retorna empty → "OWNER" (Camino A / bypass Q2=A / sin split). Sino → "PROFESSIONAL".
            String remainingRecipient = mpMarketplaceSplitService
                    .resolvePayoutProfessional(appt, company)
                    .map(p -> "PROFESSIONAL")
                    .orElse("OWNER");

            // Recipient de la seña: bajo modelo Laura Q1=A invertido es SIEMPRE "OWNER".
            // Histórico: si en pre-LF-7 quedó alguna seña que fue al profesional, el dashboard
            // mostraría OWNER falsamente. Esto solo afecta a turnos previos a LF-7 — riesgo bajo
            // porque el flag global vinda.marketplace.split.enabled era false en pre-LF-7.
            String depositRecipient = appt.getOnlinePaymentAmount() != null ? "OWNER" : null;

            // KPIs: solo contamos el RESTO (lo que cobra el profesional).
            BigDecimal remaining = appt.getRemainingAmount();
            OnlinePaymentStatus remainingStatus = appt.getRemainingPaymentStatus();
            if (remaining != null && remaining.compareTo(BigDecimal.ZERO) > 0
                    && "PROFESSIONAL".equals(remainingRecipient)) {
                if (remainingStatus == OnlinePaymentStatus.APPROVED) {
                    totalCobrado = totalCobrado.add(remaining);
                    cantCobrados++;
                } else if (remainingStatus == OnlinePaymentStatus.PENDING || remainingStatus == null) {
                    // PENDING o nunca generado (todavía no llegó el preCharge window) cuentan como pendiente.
                    totalPendiente = totalPendiente.add(remaining);
                    cantPendientes++;
                } else if (disputaStatuses.contains(remainingStatus)) {
                    totalDisputa = totalDisputa.add(remaining);
                }
            }

            rows.add(ProfessionalPayoutRowDTO.builder()
                    .appointmentId(appt.getId())
                    .date(appt.getDate())
                    .startTime(appt.getStartTime())
                    .clientName(appt.getClientName())
                    .serviceName(appt.getService() != null ? appt.getService().getName() : null)
                    .depositAmount(appt.getOnlinePaymentAmount())
                    .depositStatus(appt.getOnlinePaymentStatus())
                    .depositRecipient(depositRecipient)
                    .depositApprovedAt(appt.getOnlinePaymentApprovedAt())
                    .remainingAmount(remaining)
                    .remainingStatus(remainingStatus)
                    .remainingRecipient(remainingRecipient)
                    .remainingApprovedAt(appt.getRemainingPaymentApprovedAt())
                    .remainingDeadline(appt.getRemainingPaymentDeadline())
                    .build());
        }

        return ProfessionalPayoutSummaryDTO.builder()
                .totalCobradoEnPeriodo(totalCobrado)
                .totalPendiente(totalPendiente)
                .totalEnDisputa(totalDisputa)
                .cantidadTurnosCobrados(cantCobrados)
                .cantidadTurnosPendientes(cantPendientes)
                .rows(rows)
                .build();
    }
}
