package com.vinda.vinda.model.dto.client;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO para la respuesta de la agenda del cliente.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientAgendaResponseDTO {
    
    /**
     * Lista de eventos en la agenda
     */
    private List<ClientAgendaEventDTO> events;
}

