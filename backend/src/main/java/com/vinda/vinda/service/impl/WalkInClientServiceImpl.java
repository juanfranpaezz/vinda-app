package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.utils.InputSanitizer;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.walkin.*;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.model.enums.WalkInMatchStatus;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.service.WalkInClientService;
import com.vinda.vinda.service.mapper.AppointmentMapper;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class WalkInClientServiceImpl implements WalkInClientService {

    private final WalkInClientRepository walkInClientRepository;
    private final AppointmentRepository appointmentRepository;
    private final AppointmentClientRepository appointmentClientRepository;
    private final AppointmentMapper appointmentMapper;
    private final CompanyRepository companyRepository;
    private final UserAccountRepository userAccountRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final EmailNotificationService emailNotificationService;

    @Override
    @Transactional
    public WalkInClientResponseDTO create(WalkInClientCreateDTO dto, Long companyId, Long createdByUserId) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));
        UserAccount createdBy = userAccountRepository.findById(createdByUserId)
                .orElseThrow(() -> new EntityNotFoundException("UserAccount", createdByUserId));

        WalkInClient walkIn = WalkInClient.builder()
                .company(company)
                .fullName(dto.getFullName().trim())
                .phone(dto.getPhone() != null ? dto.getPhone().trim() : null)
                .email(dto.getEmail() != null ? dto.getEmail().trim().toLowerCase() : null)
                .notes(InputSanitizer.sanitizeOrNull(dto.getNotes()))
                .createdBy(createdBy)
                .build();

        WalkInClient saved = walkInClientRepository.save(walkIn);
        log.info("Walk-in client created: id={}, name={}, company={}", saved.getId(), saved.getFullName(), companyId);
        return toDTO(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public WalkInClientResponseDTO getById(Long id, Long companyId) {
        WalkInClient walkIn = walkInClientRepository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new EntityNotFoundException("WalkInClient", id));
        return toDTO(walkIn);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WalkInClientResponseDTO> search(Long companyId, String query) {
        if (query == null || query.trim().isEmpty()) {
            return listAll(companyId);
        }
        return walkInClientRepository.searchByCompany(companyId, query.trim())
                .stream().map(this::toDTO).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<WalkInClientResponseDTO> listAll(Long companyId) {
        return walkInClientRepository.findByCompanyIdOrderByFullNameAsc(companyId)
                .stream()
                .filter(w -> w.getMatchStatus() != WalkInMatchStatus.LINKED)
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public WalkInClientResponseDTO update(Long id, Long companyId, WalkInClientCreateDTO dto) {
        WalkInClient walkIn = walkInClientRepository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new EntityNotFoundException("WalkInClient", id));

        if (walkIn.isLinked()) {
            throw new BadRequestException("No se puede editar un cliente walk-in que ya fue vinculado a una cuenta VINDA.");
        }

        walkIn.setFullName(dto.getFullName().trim());
        walkIn.setPhone(dto.getPhone() != null ? dto.getPhone().trim() : null);
        walkIn.setEmail(dto.getEmail() != null ? dto.getEmail().trim().toLowerCase() : null);
        walkIn.setNotes(InputSanitizer.sanitizeOrNull(dto.getNotes()));

        return toDTO(walkInClientRepository.save(walkIn));
    }

    @Override
    @Transactional
    public AppointmentResponseDTO bookAppointment(WalkInBookingRequestDTO dto, Long companyId, Long bookedByUserId) {
        WalkInClient walkIn;

        if (dto.getWalkInClientId() != null) {
            walkIn = walkInClientRepository.findByIdAndCompanyId(dto.getWalkInClientId(), companyId)
                    .orElseThrow(() -> new EntityNotFoundException("WalkInClient", dto.getWalkInClientId()));
            if (walkIn.isLinked()) {
                throw new BadRequestException(
                        "Este cliente ya tiene cuenta en VINDA. Debe reservar el turno desde su propia cuenta.");
            }
        } else if (dto.getNewWalkInClient() != null) {
            WalkInClientResponseDTO created = create(dto.getNewWalkInClient(), companyId, bookedByUserId);
            walkIn = walkInClientRepository.findById(created.getId())
                    .orElseThrow(() -> new EntityNotFoundException("WalkInClient", created.getId()));
        } else {
            throw new BadRequestException("Debe indicar un cliente walk-in existente o crear uno nuevo.");
        }

        Appointment appointment = appointmentRepository.findByIdForUpdate(dto.getAppointmentId())
                .orElseThrow(() -> new EntityNotFoundException("Appointment", dto.getAppointmentId()));

        if (appointment.getCompany() == null || !appointment.getCompany().getId().equals(companyId)) {
            throw new BadRequestException("El turno no pertenece a esta empresa.");
        }

        if (!appointment.hasAvailableCapacity()) {
            throw new BadRequestException("El turno no tiene vacantes disponibles.");
        }

        if (appointment.getStatus() != AppointmentStatus.AVAILABLE
                && appointment.getStatus() != AppointmentStatus.CONFIRMED) {
            throw new BadRequestException("El turno no está disponible para reservar (estado: " + appointment.getStatus() + ").");
        }

        AppointmentClient ac = AppointmentClient.builder()
                .appointment(appointment)
                .walkInClient(walkIn)
                .notes(dto.getNotes())
                .build();

        appointmentClientRepository.save(ac);

        appointment.setCurrentParticipants(appointment.getCurrentParticipants() + 1);

        if (appointment.getStatus() == AppointmentStatus.AVAILABLE) {
            appointment.setStatus(AppointmentStatus.CONFIRMED);
        }

        // Refactor 2026-04-27 (Fase 7): Appointment.createdByRole es ahora AppointmentActor.
        appointment.setCreatedByRole(com.vinda.vinda.model.enums.AppointmentActor.OWNER);
        appointment.setClientName(walkIn.getFullName());

        Appointment saved = appointmentRepository.save(appointment);
        appointmentRepository.flush();

        log.info("Walk-in booking: appointment={}, walkIn={}, name={}, participants={}",
                saved.getId(), walkIn.getId(), walkIn.getFullName(), saved.getCurrentParticipants());

        if (Boolean.TRUE.equals(dto.getSendEmailConfirmation()) && walkIn.getEmail() != null) {
            log.info("Email confirmation requested for walk-in {} ({})", walkIn.getFullName(), PiiMaskUtil.maskEmail(walkIn.getEmail()));
            emailNotificationService.sendWalkInConfirmation(walkIn.getEmail(), saved);
        }

        return appointmentMapper.toDTO(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WalkInClientResponseDTO> findMatchesForRegistration(String email, String phone) {
        List<WalkInClient> matches = new ArrayList<>();

        if (email != null && !email.isBlank()) {
            matches.addAll(walkInClientRepository.findUnresolvedByEmail(email.trim().toLowerCase()));
        }
        if (phone != null && !phone.isBlank()) {
            List<WalkInClient> phoneMatches = walkInClientRepository.findUnresolvedByPhone(phone.trim());
            for (WalkInClient pm : phoneMatches) {
                if (matches.stream().noneMatch(m -> m.getId().equals(pm.getId()))) {
                    matches.add(pm);
                }
            }
        }

        return matches.stream().map(this::toDTO).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void linkWalkIns(WalkInLinkRequestDTO dto, Long clientProfileId) {
        ClientProfile profile = clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new EntityNotFoundException("ClientProfile", clientProfileId));

        if (dto.getLinkWalkInClientIds() != null) {
            for (Long walkInId : dto.getLinkWalkInClientIds()) {
                walkInClientRepository.findById(walkInId).ifPresent(w -> {
                    if (w.getMatchStatus() == WalkInMatchStatus.UNRESOLVED) {
                        w.setLinkedClientProfile(profile);
                        w.setMatchStatus(WalkInMatchStatus.LINKED);
                        walkInClientRepository.save(w);
                        log.info("Walk-in {} linked to client profile {}", walkInId, clientProfileId);
                    }
                });
            }
        }

        if (dto.getDeclineWalkInClientIds() != null) {
            for (Long walkInId : dto.getDeclineWalkInClientIds()) {
                walkInClientRepository.findById(walkInId).ifPresent(w -> {
                    if (w.getMatchStatus() == WalkInMatchStatus.UNRESOLVED) {
                        w.setMatchStatus(WalkInMatchStatus.DECLINED);
                        walkInClientRepository.save(w);
                        log.info("Walk-in {} declined by client profile {}", walkInId, clientProfileId);
                    }
                });
            }
        }
    }

    private WalkInClientResponseDTO toDTO(WalkInClient entity) {
        return WalkInClientResponseDTO.builder()
                .id(entity.getId())
                .companyId(entity.getCompany() != null ? entity.getCompany().getId() : null)
                .fullName(entity.getFullName())
                .phone(entity.getPhone())
                .email(entity.getEmail())
                .notes(entity.getNotes())
                .matchStatus(entity.getMatchStatus())
                .createdByUserId(entity.getCreatedBy() != null ? entity.getCreatedBy().getId() : null)
                .createdByUserName(entity.getCreatedBy() != null ? entity.getCreatedBy().getFullName() : null)
                .linkedClientProfileId(entity.getLinkedClientProfile() != null ? entity.getLinkedClientProfile().getId() : null)
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}
