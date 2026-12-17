package com.vinda.vinda.model.dto.company;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para los enlaces de redes sociales de una empresa.
 * Cada campo es opcional (null = plataforma no configurada).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CompanySocialLinksDTO {

    private String instagram;
    private String facebook;
    private String twitter;
    private String tiktok;
    private String youtube;
    private String linkedin;
    private String whatsapp;
    private String pinterest;
    private String threads;
}
