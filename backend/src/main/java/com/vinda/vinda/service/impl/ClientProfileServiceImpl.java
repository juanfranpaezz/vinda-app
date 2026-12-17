package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.client.CalendarColorSettingsDTO;
import com.vinda.vinda.model.dto.client.ClientResponseDTO;
import com.vinda.vinda.model.dto.client.ClientUpdateDTO;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.service.ClientProfileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ClientProfileServiceImpl implements ClientProfileService {

    private final ClientProfileRepository clientProfileRepository;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public ClientProfile create(UserAccount userAccount, String fullName, String phone, 
                                 LocalDate birthDate) {
        log.debug("Creating client profile for userAccount id: {}", userAccount.getId());
        
        ClientProfile profile = ClientProfile.builder()
                .userAccount(userAccount)
                .fullName(fullName)
                .phone(phone)
                .birthDate(birthDate)
                .build();
        
        profile = clientProfileRepository.save(profile);
        log.info("Client profile created with id: {}", profile.getId());
        
        return profile;
    }

    @Override
    @Transactional(readOnly = true)
    public ClientProfile findByUserAccount(UserAccount userAccount) {
        return clientProfileRepository.findByUserAccount(userAccount)
                .orElseThrow(() -> new EntityNotFoundException("ClientProfile", "userAccount", userAccount.getEmail()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ClientProfile> findByUserAccountOptional(UserAccount userAccount) {
        return clientProfileRepository.findByUserAccount(userAccount);
    }

    @Override
    @Transactional(readOnly = true)
    public ClientProfile findById(Long id) {
        return clientProfileRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("ClientProfile", id));
    }

    @Override
    @Transactional(readOnly = true)
    public ClientResponseDTO getProfile(Long clientId) {
        ClientProfile profile = findById(clientId);
        return mapToDTO(profile);
    }

    @Override
    @Transactional
    public ClientResponseDTO updateProfile(Long clientId, ClientUpdateDTO updateDTO) {
        log.debug("Updating client profile id: {}", clientId);
        
        ClientProfile profile = findById(clientId);
        
        if (updateDTO.getFullName() != null) {
            profile.setFullName(updateDTO.getFullName());
        }
        if (updateDTO.getPhone() != null) {
            profile.setPhone(updateDTO.getPhone());
        }
        if (updateDTO.getBirthDate() != null) {
            profile.setBirthDate(updateDTO.getBirthDate());
        }
        
        profile = clientProfileRepository.save(profile);
        log.info("Client profile updated with id: {}", profile.getId());
        
        return mapToDTO(profile);
    }

    @Override
    @Transactional(readOnly = true)
    public CalendarColorSettingsDTO getCalendarColorSettings(Long clientId) {
        ClientProfile profile = findById(clientId);
        return mergeCalendarPrefs(profile.getCalendarColorPrefs());
    }

    @Override
    @Transactional
    public CalendarColorSettingsDTO updateCalendarColorSettings(Long clientId, CalendarColorSettingsDTO dto) {
        ClientProfile profile = findById(clientId);
        CalendarColorSettingsDTO merged = mergeCalendarPrefs(profile.getCalendarColorPrefs());
        if (dto.getUnifyBusiness() != null) {
            merged.setUnifyBusiness(dto.getUnifyBusiness());
        }
        if (dto.getAppointment() != null) {
            merged.setAppointment(dto.getAppointment());
        }
        if (dto.getFixedClass() != null) {
            merged.setFixedClass(dto.getFixedClass());
        }
        if (dto.getMembership() != null) {
            merged.setMembership(dto.getMembership());
        }
        if (dto.getPersonalFixed() != null) {
            merged.setPersonalFixed(dto.getPersonalFixed());
        }
        if (dto.getPersonalFlexible() != null) {
            merged.setPersonalFlexible(dto.getPersonalFlexible());
        }
        try {
            profile.setCalendarColorPrefs(objectMapper.writeValueAsString(merged));
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo guardar preferencias de color", e);
        }
        clientProfileRepository.save(profile);
        log.info("Calendar color prefs updated for clientProfile id {}", clientId);
        return merged;
    }

    private CalendarColorSettingsDTO defaultCalendarColors() {
        return CalendarColorSettingsDTO.builder()
                .unifyBusiness(false)
                .appointment("#1a73e8")
                .fixedClass("#0d9488")
                .membership("#c026d3")
                .personalFixed("#4f46e5")
                .personalFlexible("#a5b4fc")
                .build();
    }

    private CalendarColorSettingsDTO mergeCalendarPrefs(String json) {
        CalendarColorSettingsDTO base = defaultCalendarColors();
        if (json == null || json.isBlank()) {
            return base;
        }
        try {
            CalendarColorSettingsDTO parsed = objectMapper.readValue(json, CalendarColorSettingsDTO.class);
            return CalendarColorSettingsDTO.builder()
                    .unifyBusiness(parsed.getUnifyBusiness() != null ? parsed.getUnifyBusiness() : base.getUnifyBusiness())
                    .appointment(parsed.getAppointment() != null ? parsed.getAppointment() : base.getAppointment())
                    .fixedClass(parsed.getFixedClass() != null ? parsed.getFixedClass() : base.getFixedClass())
                    .membership(parsed.getMembership() != null ? parsed.getMembership() : base.getMembership())
                    .personalFixed(parsed.getPersonalFixed() != null ? parsed.getPersonalFixed() : base.getPersonalFixed())
                    .personalFlexible(parsed.getPersonalFlexible() != null ? parsed.getPersonalFlexible() : base.getPersonalFlexible())
                    .build();
        } catch (Exception e) {
            log.warn("calendar_color_prefs inválido para merge, usando defaults: {}", e.getMessage());
            return base;
        }
    }

    private ClientResponseDTO mapToDTO(ClientProfile profile) {
        String email = profile.getUserAccount() != null ? profile.getUserAccount().getEmail() : null;
        Boolean phoneVerified = profile.getUserAccount() != null
                ? profile.getUserAccount().getPhoneVerified() : false;
        return ClientResponseDTO.builder()
                .id(profile.getId())
                .fullName(profile.getFullName())
                .email(email)
                .phone(profile.getPhone())
                .phoneVerified(phoneVerified)
                .avatarUrl(profile.getAvatarUrl())
                .birthDate(profile.getBirthDate())
                .createdAt(profile.getCreatedAt())
                .updatedAt(profile.getUpdatedAt())
                .build();
    }
}
