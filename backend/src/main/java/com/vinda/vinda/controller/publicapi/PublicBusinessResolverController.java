package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.publicapi.PublicBusinessResolveDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.repository.CompanyRepository;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * Controlador público para resolución de negocios por @username.
 *
 * Endpoint público (no requiere autenticación). Permite a clientes resolver el nombre
 * de usuario público (@username o slug) de un negocio a su companyId + datos públicos.
 *
 * Casos de uso:
 * - Deep-link mobile: vinda://business/@palermo_pilates → resuelve companyId para mostrar perfil
 * - URL compartida: compartir "vinda.com.ar/@palermo_pilates" en RRSS
 * - QR code físico en local del negocio apuntando a su perfil público
 *
 * MF-4 2026-04-19: Security review findings aplicados:
 * - Reserved usernames list expandida (health, actuator, webhook, oauth, vindaoficial, etc.)
 * - Leading underscore stripped en migration runner (previene squatting en rutas internas)
 * - Case-insensitive lookup (robustez ante URLs manuales)
 *
 * D_IMPLEMENTATION_PLAN C.4: Public business resolver (permitAll, rate-limited via searchBucket).
 */
@Slf4j
@RestController
@RequestMapping("/api/public/businesses")
@RequiredArgsConstructor
@Validated
public class PublicBusinessResolverController {

    private final CompanyRepository companyRepository;

    /**
     * Resuelve un negocio por su @username público.
     *
     * El parámetro {slug} puede incluir o no el @ inicial — se stripea automáticamente:
     * - GET /api/public/businesses/by-username/@palermo_pilates → same as below
     * - GET /api/public/businesses/by-username/palermo_pilates
     *
     * Lookup case-insensitive: "PalermoFit", "palermofit", "PALERMOFIT" resuelven al mismo negocio.
     * Esto previene errores cuando usuarios tipean URLs manualmente o las comparten vía voz/mensaje.
     *
     * Solo retorna negocios activos (isActive=true). Si un negocio fue desactivado o suspendido,
     * retorna 404 (no exponer que el negocio existe pero está inactivo — privacy).
     *
     * @param slug username del negocio (con o sin @ inicial)
     * @return DTO con datos públicos del negocio
     */
    @GetMapping("/by-username/{slug}")
    public ResponseEntity<PublicBusinessResolveDTO> resolveByUsername(
            @PathVariable
            // MF-4: accept both lowercase and uppercase + optional leading @ (stripped below)
            // Pattern allows [a-zA-Z0-9_] to handle uppercase URLs from RRSS/QR codes;
            // lowercase enforcement happens in DB via findByUsernameIgnoreCase
            @Pattern(regexp = "^@?[a-zA-Z0-9_]{3,31}$",
                     message = "Username inválido. Debe contener letras, números y guión bajo (3-30 caracteres).")
            String slug) {

        // MF-4: Strip leading @ for user convenience (mobile deep-links often include it)
        // Lowercase for consistent lookup — usernames stored lowercase per migration runner
        String cleanedSlug = (slug.startsWith("@") ? slug.substring(1) : slug).toLowerCase();

        log.debug("Resolving business by username: '{}' (cleaned from '{}')", cleanedSlug, slug);

        // Case-insensitive lookup + isActive filter
        // Inactive companies return 404 — don't reveal that the business exists (privacy)
        Company company = companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue(cleanedSlug)
                .orElseThrow(() -> {
                    log.info("Business with username '{}' not found or inactive", cleanedSlug);
                    return new EntityNotFoundException(
                            "No se encontró un negocio con el username '" + cleanedSlug + "'"
                    );
                });

        // Map to public DTO — only expose fields safe for unauthenticated access
        PublicBusinessResolveDTO dto = PublicBusinessResolveDTO.builder()
                .id(company.getId())
                .name(company.getName())
                .username(company.getUsername())
                .profilePictureUrl(company.getProfilePictureUrl())
                .description(company.getDescription())
                .isActive(company.getIsActive())
                .build();

        log.info("Resolved business id={} name='{}' for username '{}'",
                 company.getId(), company.getName(), cleanedSlug);

        return ResponseEntity.ok(dto);
    }
}
