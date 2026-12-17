package com.vinda.vinda.model.dto.availability;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para representar tarjetas de búsqueda en "Nuevo Turno".
 * Puede ser una empresa, profesional o sucursal.
 * 
 * @author VINDA Team
 * @since V1.1 (2026-01-18)
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchResultCardDTO {
    
    /**
     * Tipo de resultado: COMPANY, PROFESSIONAL, BRANCH
     */
    private String type;
    
    /**
     * ID de la entidad (companyId, professionalId o branchId)
     */
    private Long id;
    
    /**
     * Nombre principal a mostrar
     */
    private String name;
    
    /**
     * Descripción o información adicional
     */
    private String description;
    
    /**
     * Dirección (para branches y companies)
     */
    private String address;
    
    /**
     * Nombre de la empresa (para professionals y branches)
     */
    private String companyName;
    
    /**
     * ID de la empresa (para professionals y branches)
     */
    private Long companyId;
    
    /**
     * Especialidad (para professionals)
     */
    private String specialty;
    
    /**
     * URL de imagen/avatar (opcional, para futuro)
     */
    private String imageUrl;

    /**
     * Modo de presentación pública. Ver SearchResultDTO.presentationMode.
     */
    private String presentationMode;

    /**
     * ID de la única sucursal (solo para presentationMode=INDEPENDENT).
     * Permite al frontend abrir el modal de reserva con la sucursal pre-seleccionada.
     */
    private Long branchId;

    /**
     * ID de la única sala (solo para presentationMode=INDEPENDENT).
     */
    private Long roomId;

    /**
     * Dirección de la única sucursal (solo para presentationMode=INDEPENDENT).
     * Para mostrar ubicación directamente en la tarjeta sin pasos extra.
     */
    private String branchAddress;

    /**
     * Categoría de la empresa (SALUD_GENERAL, FITNESS, BELLEZA, etc.).
     * Se usa para filtrar tarjetas por chips de categoría en la búsqueda.
     */
    private String category;
}

