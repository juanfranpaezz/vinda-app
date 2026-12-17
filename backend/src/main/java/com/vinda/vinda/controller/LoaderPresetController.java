package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.dto.LoaderPresetDTO;
import com.vinda.vinda.service.LoaderPresetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import java.util.List;

/**
 * Controlador REST para gestionar presets del loader VINDA
 */
@RestController
@RequestMapping("/api/loader-presets")
@Tag(name = "Loader Presets", description = "Endpoints para gestionar presets del loader VINDA")
public class LoaderPresetController {

    private static final Logger logger = LoggerFactory.getLogger(LoaderPresetController.class);
    private final LoaderPresetService presetService;

    public LoaderPresetController(LoaderPresetService presetService) {
        this.presetService = presetService;
    }

    /**
     * GET /api/loader-presets
     * Obtener todos los presets (público — demo page y listado sin auth)
     */
    @GetMapping
    @PreAuthorize("permitAll()")
    @Operation(summary = "Obtener todos los presets", description = "Retorna la lista completa de presets guardados")
    public ResponseEntity<List<LoaderPresetDTO>> getAllPresets() {
        logger.info("GET /api/loader-presets - Fetching all presets");
        List<LoaderPresetDTO> presets = presetService.getAllPresets();
        return ResponseEntity.ok(presets);
    }

    /**
     * GET /api/loader-presets/by-name/{name}
     * Obtener un preset por nombre (público — usado por LoadingSpinner en toda la app)
     */
    @GetMapping("/by-name/{name}")
    @PreAuthorize("permitAll()")
    @Operation(summary = "Obtener preset por nombre", description = "Retorna un preset específico por su nombre. Endpoint público usado por el LoadingSpinner.")
    public ResponseEntity<LoaderPresetDTO> getPresetByName(@PathVariable String name) {
        logger.info("GET /api/loader-presets/by-name/{} - Fetching preset by name", name);
        return presetService.getPresetByName(name)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * GET /api/loader-presets/{id}
     * Obtener un preset por ID (público)
     */
    @GetMapping("/{id}")
    @PreAuthorize("permitAll()")
    @Operation(summary = "Obtener preset por ID", description = "Retorna un preset específico por su ID")
    public ResponseEntity<LoaderPresetDTO> getPresetById(@PathVariable String id) {
        logger.info("GET /api/loader-presets/{} - Fetching preset", id);
        return presetService.getPresetById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * POST /api/loader-presets
     * Crear un nuevo preset (solo admin)
     */
    @PostMapping
    @PreAuthorize(SecurityRoles.IS_ADMIN)
    @Operation(summary = "Crear nuevo preset", description = "Guarda un nuevo preset en el sistema")
    public ResponseEntity<LoaderPresetDTO> createPreset(@Valid @RequestBody LoaderPresetDTO preset) {
        logger.info("POST /api/loader-presets - Creating preset: {}", preset.getName());
        try {
            LoaderPresetDTO saved = presetService.savePreset(preset);
            return ResponseEntity.status(HttpStatus.CREATED).body(saved);
        } catch (Exception e) {
            logger.error("Error creating preset", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * PUT /api/loader-presets/{id}
     * Actualizar un preset existente (solo admin)
     */
    @PutMapping("/{id}")
    @PreAuthorize(SecurityRoles.IS_ADMIN)
    @Operation(summary = "Actualizar preset", description = "Actualiza un preset existente")
    public ResponseEntity<LoaderPresetDTO> updatePreset(
            @PathVariable String id,
            @Valid @RequestBody LoaderPresetDTO preset) {
        logger.info("PUT /api/loader-presets/{} - Updating preset", id);
        try {
            LoaderPresetDTO updated = presetService.updatePreset(id, preset);
            return ResponseEntity.ok(updated);
        } catch (RuntimeException e) {
            logger.error("Error updating preset", e);
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * DELETE /api/loader-presets/{id}
     * Eliminar un preset (solo admin)
     */
    @DeleteMapping("/{id}")
    @PreAuthorize(SecurityRoles.IS_ADMIN)
    @Operation(summary = "Eliminar preset", description = "Elimina un preset específico")
    public ResponseEntity<Void> deletePreset(@PathVariable String id) {
        logger.info("DELETE /api/loader-presets/{} - Deleting preset", id);
        try {
            presetService.deletePreset(id);
            return ResponseEntity.noContent().build();
        } catch (IllegalStateException e) {
            logger.warn("Cannot delete canonical preset {}: {}", id, e.getMessage());
            return ResponseEntity.badRequest().build();
        } catch (RuntimeException e) {
            logger.error("Error deleting preset", e);
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * DELETE /api/loader-presets
     * Eliminar todos los presets (solo admin)
     */
    @DeleteMapping
    @PreAuthorize(SecurityRoles.IS_ADMIN)
    @Operation(summary = "Eliminar todos los presets", description = "Elimina todos los presets del sistema")
    public ResponseEntity<Void> deleteAllPresets() {
        logger.info("DELETE /api/loader-presets - Deleting all presets");
        try {
            presetService.deleteAllPresets();
            return ResponseEntity.noContent().build();
        } catch (Exception e) {
            logger.error("Error deleting all presets", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }
}


