package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.professional.ProfessionalResponseDTO;
import com.vinda.vinda.model.dto.professional.ProfessionalUpdateDTO;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

public interface ProfessionalProfileService {
    
    ProfessionalProfile create(UserAccount userAccount, String fullName, String phone, 
                               String bio, Integer defaultSlotMinutes, String timezone);
    
    ProfessionalProfile update(ProfessionalProfile professionalProfile);
    
    ProfessionalProfile findByUserAccount(UserAccount userAccount);

    /** Finds by user account without throwing if not found. */
    Optional<ProfessionalProfile> findByUserAccountOptional(UserAccount userAccount);
    
    ProfessionalProfile findById(Long id);
    
    ProfessionalResponseDTO getProfile(Long professionalId);
    
    ProfessionalResponseDTO updateProfile(Long professionalId, ProfessionalUpdateDTO updateDTO);
    
    ProfessionalResponseDTO updateMinHoursBeforeChangeOrCancel(Long professionalId, Integer minHours);
    
    // Método para obtener lista pública de profesionales
    List<com.vinda.vinda.model.dto.professional.ProfessionalPublicDTO> getAllPublicProfessionals();
    
    // Método paginado para obtener lista pública de profesionales
    Page<com.vinda.vinda.model.dto.professional.ProfessionalPublicDTO> getAllPublicProfessionals(Pageable pageable);
    
    // Método para obtener perfil público de un profesional específico (con horarios)
    com.vinda.vinda.model.dto.professional.ProfessionalPublicDTO getPublicProfile(Long professionalId);
}

