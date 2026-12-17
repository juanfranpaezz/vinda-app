package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.professional.ProfessionalPublicDTO;
import com.vinda.vinda.model.dto.professional.ProfessionalResponseDTO;
import com.vinda.vinda.model.dto.professional.ProfessionalUpdateDTO;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.ProfessionalScheduleService;
import com.vinda.vinda.utils.InputSanitizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProfessionalProfileServiceImpl implements ProfessionalProfileService {

    private final ProfessionalProfileRepository professionalProfileRepository;
    private final ProfessionalCompanyAssignmentRepository companyAssignmentRepository;
    private final ProfessionalScheduleService scheduleService;

    @Override
    @Transactional
    public ProfessionalProfile create(UserAccount userAccount, String fullName, String phone,
                                      String bio, Integer defaultSlotMinutes, String timezone) {
        log.debug("Creating professional profile for userAccount id: {}", userAccount.getId());
        
        ProfessionalProfile profile = ProfessionalProfile.builder()
                .userAccount(userAccount)
                .fullName(fullName)
                .phone(phone)
                .bio(bio)
                .isIndependent(true) // Por defecto, profesionales son independientes
                .defaultSlotMinutes(defaultSlotMinutes != null ? defaultSlotMinutes : 45)
                .timezone(timezone != null ? timezone : "America/Argentina/Buenos_Aires")
                .build();
        
        profile = professionalProfileRepository.save(profile);
        log.info("Professional profile created with id: {}", profile.getId());
        
        return profile;
    }

    @Override
    @Transactional
    public ProfessionalProfile update(ProfessionalProfile professionalProfile) {
        log.debug("Updating professional profile id: {}", professionalProfile.getId());
        professionalProfile = professionalProfileRepository.save(professionalProfile);
        log.info("Professional profile updated with id: {}", professionalProfile.getId());
        return professionalProfile;
    }

    @Override
    @Transactional(readOnly = true)
    public ProfessionalProfile findByUserAccount(UserAccount userAccount) {
        return professionalProfileRepository.findByUserAccount(userAccount)
                .orElseThrow(() -> new EntityNotFoundException("ProfessionalProfile", "userAccount", userAccount.getEmail()));
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Optional<ProfessionalProfile> findByUserAccountOptional(UserAccount userAccount) {
        return professionalProfileRepository.findByUserAccount(userAccount);
    }

    @Override
    @Transactional(readOnly = true)
    public ProfessionalProfile findById(Long id) {
        return professionalProfileRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("ProfessionalProfile", id));
    }

    @Override
    @Transactional(readOnly = true)
    public ProfessionalResponseDTO getProfile(Long professionalId) {
        ProfessionalProfile profile = findById(professionalId);
        return mapToDTO(profile);
    }

    @Override
    @Transactional
    public ProfessionalResponseDTO updateProfile(Long professionalId, ProfessionalUpdateDTO updateDTO) {
        log.debug("Updating professional profile id: {}", professionalId);
        
        ProfessionalProfile profile = findById(professionalId);
        
        if (updateDTO.getFullName() != null) {
            profile.setFullName(updateDTO.getFullName());
        }
        if (updateDTO.getPhone() != null) {
            profile.setPhone(updateDTO.getPhone());
        }
        if (updateDTO.getBio() != null) {
            profile.setBio(InputSanitizer.sanitizeOrNull(updateDTO.getBio()));
        }
        if (updateDTO.getDefaultSlotMinutes() != null) {
            profile.setDefaultSlotMinutes(updateDTO.getDefaultSlotMinutes());
        }
        if (updateDTO.getTimezone() != null) {
            profile.setTimezone(updateDTO.getTimezone());
        }
        if (updateDTO.getMinHoursBeforeChangeOrCancel() != null) {
            profile.setMinHoursBeforeChangeOrCancel(updateDTO.getMinHoursBeforeChangeOrCancel());
        }
        
        profile = professionalProfileRepository.save(profile);
        log.info("Professional profile updated with id: {}", profile.getId());
        
        return mapToDTO(profile);
    }

    @Override
    @Transactional
    public ProfessionalResponseDTO updateMinHoursBeforeChangeOrCancel(Long professionalId, Integer minHours) {
        log.debug("Updating min hours before change/cancel for professional id: {}", professionalId);
        
        ProfessionalProfile profile = findById(professionalId);
        profile.setMinHoursBeforeChangeOrCancel(minHours != null ? minHours : 24);
        
        profile = professionalProfileRepository.save(profile);
        log.info("Min hours updated for professional id: {}", professionalId);
        
        return mapToDTO(profile);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProfessionalPublicDTO> getAllPublicProfessionals() {
        log.debug("Getting all public professionals (active accounts only)");
        List<ProfessionalProfile> profiles = professionalProfileRepository
                .findAllWithActiveAccount(org.springframework.data.domain.Pageable.unpaged());
        return profiles.stream()
                .map(profile -> mapToPublicDTO(profile, false))
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<ProfessionalPublicDTO> getAllPublicProfessionals(
            org.springframework.data.domain.Pageable pageable) {
        log.debug("Getting paginated public professionals (active accounts only)");
        List<ProfessionalProfile> profiles = professionalProfileRepository
                .findAllWithActiveAccount(pageable);
        return new org.springframework.data.domain.PageImpl<>(
                profiles.stream().map(profile -> mapToPublicDTO(profile, false)).collect(Collectors.toList()),
                pageable,
                profiles.size());
    }

    @Override
    @Transactional(readOnly = true)
    public ProfessionalPublicDTO getPublicProfile(Long professionalId) {
        log.debug("Getting public profile for professional id: {}", professionalId);
        ProfessionalProfile profile = findById(professionalId);
        return mapToPublicDTO(profile, true); // Con horarios en detalle
    }

    private ProfessionalResponseDTO mapToDTO(ProfessionalProfile profile) {
        // BUG FIX 2026-05-30: `userAccountId` agregado al DTO para consistencia
        // cross-endpoint. `id` siempre es ProfessionalProfile.id (canónico V1.0+).
        return ProfessionalResponseDTO.builder()
                .id(profile.getId())
                .userAccountId(profile.getUserAccount() != null ? profile.getUserAccount().getId() : null)
                .fullName(profile.getFullName())
                .phone(profile.getPhone())
                .bio(profile.getBio())
                .avatarUrl(profile.getAvatarUrl())
                .defaultSlotMinutes(profile.getDefaultSlotMinutes())
                .timezone(profile.getTimezone())
                .minHoursBeforeChangeOrCancel(profile.getMinHoursBeforeChangeOrCancel())
                .createdAt(profile.getCreatedAt())
                .updatedAt(profile.getUpdatedAt())
                .build();
    }

    private ProfessionalPublicDTO mapToPublicDTO(ProfessionalProfile profile, boolean includeSchedule) {
        Long companyId = companyAssignmentRepository.findByProfessionalAndIsActiveTrue(profile)
                .stream().findFirst()
                .map(a -> a.getCompany().getId())
                .orElse(null);

        ProfessionalPublicDTO.ProfessionalPublicDTOBuilder builder = ProfessionalPublicDTO.builder()
                .id(profile.getId())
                .companyId(companyId)
                .fullName(profile.getFullName())
                .bio(profile.getBio())
                .avatarUrl(profile.getAvatarUrl());
        
        if (includeSchedule) {
            // Incluir horarios solo si se solicita (en el detalle)
            List<com.vinda.vinda.model.dto.schedule.ScheduleResponseDTO> schedule = 
                    scheduleService.getScheduleByProfessional(profile);
            builder.schedule(schedule);
        } else {
            // En la lista, no incluir horarios para optimizar
            builder.schedule(Collections.emptyList());
        }
        
        return builder.build();
    }
}

