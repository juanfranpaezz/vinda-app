package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.model.dto.professional.ProfessionalPublicDTO;
import com.vinda.vinda.service.ProfessionalProfileService;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import com.vinda.vinda.model.dto.common.PageResponseDTO;

import java.util.List;

/**
 * Controlador público para operaciones relacionadas con profesionales.
 * No requiere autenticación.
 * 
 * Aplica Single Responsibility Principle (SOLID) - este controlador
 * solo maneja operaciones públicas de profesionales.
 * 
 * Aplica Separation of Concerns (GRASP) - separa las operaciones
 * públicas de las operaciones autenticadas.
 */
@Slf4j
@RestController
@RequestMapping("/api/professionals")
@RequiredArgsConstructor
@Validated
public class PublicProfessionalController {

    private final ProfessionalProfileService professionalProfileService;

    /**
     * Obtiene la lista de todos los profesionales disponibles.
     * Endpoint público, no requiere autenticación.
     * 
     * @return Lista de profesionales con información pública
     */
    @GetMapping
    public ResponseEntity<PageResponseDTO<ProfessionalPublicDTO>> getAllProfessionals(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        log.info("Getting paginated public professionals");
        
        // Validate pagination parameters
        if (page < 0) page = 0;
        if (size < 1) size = 20;
        if (size > 100) size = 100; // Max 100 items per page
        
        Pageable pageable = PageRequest.of(page, size, Sort.by("fullName").ascending());
        Page<ProfessionalPublicDTO> professionalsPage = professionalProfileService.getAllPublicProfessionals(pageable);
        
        PageResponseDTO<ProfessionalPublicDTO> response = PageResponseDTO.<ProfessionalPublicDTO>builder()
                .content(professionalsPage.getContent())
                .page(professionalsPage.getNumber())
                .size(professionalsPage.getSize())
                .totalElements(professionalsPage.getTotalElements())
                .totalPages(professionalsPage.getTotalPages())
                .first(professionalsPage.isFirst())
                .last(professionalsPage.isLast())
                .hasNext(professionalsPage.hasNext())
                .hasPrevious(professionalsPage.hasPrevious())
                .build();
        
        log.debug("Found {} public professionals (page {} of {})", 
                professionalsPage.getContent().size(), page, professionalsPage.getTotalPages());
        return ResponseEntity.ok(response);
    }

    /**
     * Obtiene el perfil público de un profesional específico.
     * Endpoint público, no requiere autenticación.
     * 
     * @param id ID del profesional (debe ser positivo)
     * @return Perfil público del profesional con horarios incluidos
     */
    @GetMapping("/{id}")
    public ResponseEntity<ProfessionalPublicDTO> getProfessionalById(
            @PathVariable @Positive(message = "El ID del profesional debe ser positivo") Long id) {
        log.info("Getting public profile for professional id: {}", id);
        ProfessionalPublicDTO professional = professionalProfileService.getPublicProfile(id);
        log.debug("Public profile retrieved for professional id: {}", id);
        return ResponseEntity.ok(professional);
    }
}

