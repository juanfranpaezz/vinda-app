package com.vinda.vinda.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.model.dto.company.PresetFAQDTO;
import com.vinda.vinda.model.dto.company.PresetFAQPublicDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CompanyFAQ;
import com.vinda.vinda.model.entity.CompanyFAQPresetConfig;
import com.vinda.vinda.model.entity.StrikePolicy;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.CompanyFAQRepository;
import com.vinda.vinda.repository.CompanyFAQPresetConfigRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.CreditPackageRepository;
import com.vinda.vinda.repository.ScheduleSetRepository;
import com.vinda.vinda.repository.StrikePolicyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Genera FAQs sugeridas según la configuración real de cada empresa y persiste visibilidad / vistas.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CompanyFAQPresetService {

    public static final int MAX_CUSTOM_FAQS_PER_COMPANY = 20;

    private final CompanyRepository companyRepository;
    private final CompanyFAQPresetConfigRepository presetConfigRepository;
    private final CompanyFAQRepository companyFAQRepository;
    private final StrikePolicyRepository strikePolicyRepository;
    private final CreditPackageRepository creditPackageRepository;
    private final BranchRepository branchRepository;
    private final ScheduleSetRepository scheduleSetRepository;
    private final ObjectMapper objectMapper;

    private static final DateTimeFormatter REOPEN_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Transactional(readOnly = true)
    public List<PresetFAQDTO> listPresetsForOwner(Long companyId) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new IllegalArgumentException("Empresa no encontrada"));
        Map<String, CompanyFAQPresetConfig> byKey = loadConfigMap(companyId);
        return buildGeneratedPresets(company).stream()
                .map(g -> {
                    CompanyFAQPresetConfig cfg = byKey.get(g.key());
                    boolean hidden = cfg != null && Boolean.TRUE.equals(cfg.getHidden());
                    long views = cfg != null && cfg.getViewCount() != null ? cfg.getViewCount() : 0L;
                    return PresetFAQDTO.builder()
                            .presetKey(g.key())
                            .question(g.question())
                            .answer(g.answer())
                            .hidden(hidden)
                            .viewCount(views)
                            .build();
                })
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<PresetFAQPublicDTO> listVisiblePresetsForPublic(Long companyId) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new IllegalArgumentException("Empresa no encontrada"));
        Map<String, CompanyFAQPresetConfig> byKey = loadConfigMap(companyId);
        return buildGeneratedPresets(company).stream()
                .map(g -> {
                    CompanyFAQPresetConfig cfg = byKey.get(g.key());
                    boolean hidden = cfg != null && Boolean.TRUE.equals(cfg.getHidden());
                    if (hidden) return null;
                    long views = cfg != null && cfg.getViewCount() != null ? cfg.getViewCount() : 0L;
                    return PresetFAQPublicDTO.builder()
                            .presetKey(g.key())
                            .question(g.question())
                            .answer(g.answer())
                            .viewCount(views)
                            .build();
                })
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toList());
    }

    @Transactional
    public void togglePresetVisibility(Long companyId, String presetKey, boolean hidden) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new IllegalArgumentException("Empresa no encontrada"));
        CompanyFAQPresetConfig cfg = presetConfigRepository.findByCompanyAndPresetKey(company, presetKey)
                .orElseGet(() -> CompanyFAQPresetConfig.builder()
                        .company(company)
                        .presetKey(presetKey)
                        .hidden(false)
                        .viewCount(0L)
                        .build());
        cfg.setHidden(hidden);
        presetConfigRepository.save(cfg);
    }

    @Transactional
    public void incrementPresetView(Long companyId, String presetKey) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new IllegalArgumentException("Empresa no encontrada"));
        CompanyFAQPresetConfig cfg = presetConfigRepository.findByCompanyAndPresetKey(company, presetKey)
                .orElseGet(() -> CompanyFAQPresetConfig.builder()
                        .company(company)
                        .presetKey(presetKey)
                        .hidden(false)
                        .viewCount(0L)
                        .build());
        cfg.setViewCount((cfg.getViewCount() == null ? 0L : cfg.getViewCount()) + 1);
        presetConfigRepository.save(cfg);
    }

    @Transactional
    public void incrementCustomFaqView(Long companyId, Long faqId) {
        CompanyFAQ faq = companyFAQRepository.findById(faqId)
                .orElseThrow(() -> new IllegalArgumentException("FAQ no encontrada"));
        if (!faq.getCompany().getId().equals(companyId)) {
            throw new IllegalArgumentException("FAQ no pertenece a esta empresa");
        }
        faq.setViewCount((faq.getViewCount() == null ? 0L : faq.getViewCount()) + 1);
        companyFAQRepository.save(faq);
    }

    private Map<String, CompanyFAQPresetConfig> loadConfigMap(Long companyId) {
        Map<String, CompanyFAQPresetConfig> map = new HashMap<>();
        for (CompanyFAQPresetConfig c : presetConfigRepository.findByCompanyId(companyId)) {
            map.put(c.getPresetKey(), c);
        }
        return map;
    }

    private List<GeneratedPreset> buildGeneratedPresets(Company c) {
        Optional<StrikePolicy> policyOpt = strikePolicyRepository.findByCompanyId(c.getId());
        StrikePolicy sp = policyOpt.orElse(null);

        List<GeneratedPreset> out = new ArrayList<>();

        // 1 CANCELLATION_POLICY — siempre (PO: minHoursBeforeBooking null o 0 → mensaje flexible;
        //    si StrikePolicy define minHoursBeforeCancel, tiene prioridad sobre la empresa)
        int cancelHours;
        if (sp != null && sp.getMinHoursBeforeCancel() != null) {
            cancelHours = sp.getMinHoursBeforeCancel();
        } else if (c.getMinHoursBeforeBooking() != null) {
            cancelHours = c.getMinHoursBeforeBooking();
        } else {
            cancelHours = 0;
        }
        if (cancelHours > 0) {
            out.add(new GeneratedPreset("CANCELLATION_POLICY",
                    "¿Con cuánta anticipación puedo cancelar mi turno?",
                    "Debés cancelar con al menos " + cancelHours + " horas de anticipación para evitar penalizaciones."));
        } else {
            out.add(new GeneratedPreset("CANCELLATION_POLICY",
                    "¿Con cuánta anticipación puedo cancelar mi turno?",
                    "Podés cancelar tu turno en cualquier momento antes de la hora programada."));
        }

        // 2 BOOKING_WINDOW
        if (c.getMaxDaysBeforeBooking() != null) {
            out.add(new GeneratedPreset("BOOKING_WINDOW",
                    "¿Con cuánta anticipación puedo reservar un turno?",
                    "Podés reservar con hasta " + c.getMaxDaysBeforeBooking() + " días de anticipación."));
        }

        // 3 EMERGENCY_BOOKING — siempre
        StringBuilder em = new StringBuilder();
        if (Boolean.TRUE.equals(c.getAllowEmergencyBooking())) {
            em.append("Sí, aceptamos turnos de última hora.");
            BigDecimal sur = c.getEmergencySurcharge();
            if (sur != null && sur.compareTo(BigDecimal.ZERO) > 0) {
                em.append(" Pueden tener un cargo adicional.");
            }
            if (!Boolean.TRUE.equals(c.getEmergencyAutoApprove())) {
                em.append(" Requieren confirmación del profesional.");
            }
        } else {
            em.append("No, los turnos deben reservarse con anticipación según nuestros horarios disponibles.");
        }
        out.add(new GeneratedPreset("EMERGENCY_BOOKING", "¿Puedo sacar un turno de última hora?", em.toString()));

        // 4 STRIKES_POLICY
        if (sp != null && sp.getMaxStrikes() != null && sp.getMaxStrikes() > 0) {
            StringBuilder sb = new StringBuilder();
            sb.append("Si no asistís, se te registra una inasistencia. Después de ")
                    .append(sp.getMaxStrikes())
                    .append(" inasistencias podrías ser bloqueado temporalmente.");
            if (sp.getResetStrikesAfterDays() != null) {
                sb.append(" Las inasistencias se reinician después de ")
                        .append(sp.getResetStrikesAfterDays())
                        .append(" días.");
            }
            out.add(new GeneratedPreset("STRIKES_POLICY", "¿Qué pasa si no asisto a mi turno?", sb.toString()));
        }

        // 5 CREDIT_PACKAGES
        if (!creditPackageRepository.findByCompanyIdAndIsActive(c.getId(), true).isEmpty()) {
            out.add(new GeneratedPreset("CREDIT_PACKAGES",
                    "¿Cómo funcionan los paquetes de créditos?",
                    "Ofrecemos paquetes prepagos con créditos que podés usar para reservar turnos. Consultá la pestaña «Planes» en nuestro perfil para ver las opciones disponibles."));
        }

        // 6 FIXED_CLASSES
        if (!scheduleSetRepository.findByCompanyIdAndAllowFixedClassTrueAndIsActiveTrue(c.getId()).isEmpty()) {
            out.add(new GeneratedPreset("FIXED_CLASSES",
                    "¿Cómo me inscribo a una clase fija?",
                    "Podés inscribirte a clases con horario fijo semanal desde la pestaña «Servicios». La inscripción es mensual y tu lugar queda reservado automáticamente cada semana."));
        }

        // 7 MULTIPLE_BRANCHES
        long branchCount = branchRepository.countByCompany_IdAndIsActiveTrue(c.getId());
        if (branchCount > 1) {
            out.add(new GeneratedPreset("MULTIPLE_BRANCHES",
                    "¿Cuántas sucursales tienen?",
                    "Tenemos " + branchCount + " sucursales. Podés ver las ubicaciones y horarios de cada una en la pestaña «Ubicaciones»."));
        }

        // 8 WAITLIST — siempre
        out.add(new GeneratedPreset("WAITLIST",
                "¿Qué hago si no hay horarios disponibles?",
                "Podés anotarte en nuestra lista de espera. Cuando se libere un turno, te avisamos para que lo reserves."));

        // 9 DUPLICATE_BOOKING — siempre
        if (Boolean.TRUE.equals(c.getAllowDuplicateBooking())) {
            out.add(new GeneratedPreset("DUPLICATE_BOOKING",
                    "¿Puedo tener más de un turno reservado a la vez?",
                    "Sí, podés tener múltiples turnos activos simultáneamente."));
        } else {
            out.add(new GeneratedPreset("DUPLICATE_BOOKING",
                    "¿Puedo tener más de un turno reservado a la vez?",
                    "No, solo podés tener un turno activo a la vez en esta empresa."));
        }

        // 10 FAMILY_BOOKING — siempre
        out.add(new GeneratedPreset("FAMILY_BOOKING",
                "¿Puedo reservar un turno para un familiar?",
                "Sí, podés reservar turnos para familiares registrados en tu perfil. Al confirmar el turno, elegí para quién es la reserva."));

        // 11 TEMPORARILY_CLOSED
        if (Boolean.TRUE.equals(c.getIsTemporarilyClosed())) {
            StringBuilder cl = new StringBuilder("Estamos temporalmente cerrados.");
            if (c.getClosureMessage() != null && !c.getClosureMessage().isBlank()) {
                cl.append(" ").append(c.getClosureMessage().trim());
            }
            if (c.getReopensAt() != null) {
                cl.append(" Volvemos el ").append(c.getReopensAt().format(REOPEN_FMT)).append(".");
            }
            out.add(new GeneratedPreset("TEMPORARILY_CLOSED",
                    "¿La empresa está abierta actualmente?",
                    cl.toString()));
        }

        // 12 MAX_CHANGES
        if (sp != null && sp.getMaxChangesBeforeStrike() != null) {
            StringBuilder mc = new StringBuilder();
            mc.append("Sí, podés reprogramar tu turno hasta ")
                    .append(sp.getMaxChangesBeforeStrike())
                    .append(" veces.");
            Integer mh = c.getMinHoursBeforeBooking();
            if (mh != null && mh > 0) {
                mc.append(" Recordá hacerlo con al menos ").append(mh).append(" horas de anticipación.");
            }
            out.add(new GeneratedPreset("MAX_CHANGES",
                    "¿Puedo reprogramar mi turno?",
                    mc.toString()));
        }

        // 13 SPACE_RENTAL
        boolean spaceRental = c.getMinProfessionalsRequired() != null && c.getMinProfessionalsRequired() == 0;
        if (!spaceRental && c.getConfigurationPreset() != null && !c.getConfigurationPreset().isBlank()) {
            try {
                JsonNode root = objectMapper.readTree(c.getConfigurationPreset());
                JsonNode ot = root.get("ownerType");
                if (ot != null && "SPACE_RENTAL".equalsIgnoreCase(ot.asText())) {
                    spaceRental = true;
                }
            } catch (Exception e) {
                log.debug("Could not parse configurationPreset for company {}: {}", c.getId(), e.getMessage());
            }
        }
        if (spaceRental) {
            out.add(new GeneratedPreset("SPACE_RENTAL",
                    "¿Cómo funciona el alquiler de espacios?",
                    "Ofrecemos espacios para alquilar por turno. Elegí el espacio que necesitás, seleccioná el horario disponible y confirmá tu reserva."));
        }

        // 14 PAYMENT_INFO — siempre
        out.add(new GeneratedPreset("PAYMENT_INFO",
                "¿Qué métodos de pago aceptan?",
                "El pago se coordina directamente con la empresa al momento de tu visita. Consultanos por los métodos de pago disponibles."));

        return out;
    }

    private record GeneratedPreset(String key, String question, String answer) {}
}
