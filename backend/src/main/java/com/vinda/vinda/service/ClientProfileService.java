package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.client.CalendarColorSettingsDTO;
import com.vinda.vinda.model.dto.client.ClientResponseDTO;
import com.vinda.vinda.model.dto.client.ClientUpdateDTO;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.UserAccount;

import java.time.LocalDate;
import java.util.Optional;

public interface ClientProfileService {
    
    ClientProfile create(UserAccount userAccount, String fullName, String phone, LocalDate birthDate);
    
    ClientProfile findByUserAccount(UserAccount userAccount);

    /** Devuelve el ClientProfile del usuario si existe (para lógica de strikes por familiar con cuenta). */
    Optional<ClientProfile> findByUserAccountOptional(UserAccount userAccount);
    
    ClientProfile findById(Long id);
    
    ClientResponseDTO getProfile(Long clientId);
    
    ClientResponseDTO updateProfile(Long clientId, ClientUpdateDTO updateDTO);

    CalendarColorSettingsDTO getCalendarColorSettings(Long clientId);

    CalendarColorSettingsDTO updateCalendarColorSettings(Long clientId, CalendarColorSettingsDTO dto);
}
