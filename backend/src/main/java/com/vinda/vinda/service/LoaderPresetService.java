package com.vinda.vinda.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.dto.LoaderPresetDTO;
import com.vinda.vinda.model.entity.LoaderPreset;
import com.vinda.vinda.repository.LoaderPresetRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class LoaderPresetService {

    /** Nombres canónicos de marca — no se pueden eliminar desde el panel admin */
    private static final Set<String> CANONICAL_NAMES = Set.of("VINDA DEFINITIVO", "VINDA LOGO NUEVO");

    private final LoaderPresetRepository repository;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public boolean hasAnyPresets() {
        return repository.count() > 0;
    }

    @Transactional(readOnly = true)
    public List<LoaderPresetDTO> getAllPresets() {
        // INTENTIONALLY CROSS-TENANT: LoaderPresets are global brand/animation presets shared
        // across all companies. They have no companyId column — this is by design, not a bug.
        // Only ADMINISTRATOR role can create/update/delete presets via LoaderPresetController.
        return repository.findAll().stream()
                .map(this::toDTO)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<LoaderPresetDTO> getPresetByName(String name) {
        return repository.findByName(name).map(this::toDTO);
    }

    @Transactional(readOnly = true)
    public Optional<LoaderPresetDTO> getPresetById(String id) {
        try {
            Long numericId = Long.parseLong(id);
            return repository.findById(numericId).map(this::toDTO);
        } catch (NumberFormatException e) {
            log.warn("Invalid preset ID format: {}", id);
            return Optional.empty();
        }
    }

    @Transactional
    public LoaderPresetDTO savePreset(LoaderPresetDTO dto) {
        LoaderPreset entity = toEntity(dto);
        LoaderPreset saved = repository.save(entity);
        log.info("Preset saved: {} (ID: {})", saved.getName(), saved.getId());
        return toDTO(saved);
    }

    @Transactional
    public LoaderPresetDTO updatePreset(String id, LoaderPresetDTO dto) {
        Long numericId = Long.parseLong(id);
        LoaderPreset existing = repository.findById(numericId)
                .orElseThrow(() -> new RuntimeException("Preset no encontrado: " + id));

        existing.setName(dto.getName());
        existing.setConfigJson(serializeConfig(dto.getConfig()));

        LoaderPreset saved = repository.save(existing);
        log.info("Preset updated: {} (ID: {})", saved.getName(), saved.getId());
        return toDTO(saved);
    }

    @Transactional
    public void deletePreset(String id) {
        Long numericId = Long.parseLong(id);
        LoaderPreset preset = repository.findById(numericId)
                .orElseThrow(() -> new RuntimeException("Preset no encontrado: " + id));
        if (CANONICAL_NAMES.contains(preset.getName())) {
            throw new IllegalStateException("El preset '" + preset.getName() + "' es un preset canónico de marca y no se puede eliminar.");
        }
        repository.deleteById(numericId);
        log.info("Preset deleted: {}", id);
    }

    @Transactional
    public void deleteAllPresets() {
        repository.deleteAll();
        log.info("All presets deleted");
    }

    @Transactional
    public LoaderPresetDTO saveIfNotExists(String name, Map<String, Object> config) {
        if (repository.existsByName(name)) {
            log.debug("Preset '{}' already exists, skipping", name);
            return repository.findByName(name).map(this::toDTO).orElse(null);
        }
        LoaderPreset entity = LoaderPreset.builder()
                .name(name)
                .configJson(serializeConfig(config))
                .build();
        LoaderPreset saved = repository.save(entity);
        log.info("Preset seeded: {} (ID: {})", saved.getName(), saved.getId());
        return toDTO(saved);
    }

    /**
     * Creates the preset if it doesn't exist; updates its config if it does.
     * Used for canonical brand presets whose config must match the frontend fallback exactly.
     */
    @Transactional
    public LoaderPresetDTO saveOrUpdate(String name, Map<String, Object> config) {
        Optional<LoaderPreset> existing = repository.findByName(name);
        if (existing.isPresent()) {
            LoaderPreset entity = existing.get();
            entity.setConfigJson(serializeConfig(config));
            LoaderPreset saved = repository.save(entity);
            log.info("Preset updated (saveOrUpdate): {} (ID: {})", saved.getName(), saved.getId());
            return toDTO(saved);
        }
        LoaderPreset entity = LoaderPreset.builder()
                .name(name)
                .configJson(serializeConfig(config))
                .build();
        LoaderPreset saved = repository.save(entity);
        log.info("Preset seeded (saveOrUpdate): {} (ID: {})", saved.getName(), saved.getId());
        return toDTO(saved);
    }

    private LoaderPresetDTO toDTO(LoaderPreset entity) {
        LoaderPresetDTO dto = new LoaderPresetDTO();
        dto.setId(String.valueOf(entity.getId()));
        dto.setName(entity.getName());
        dto.setConfig(deserializeConfig(entity.getConfigJson()));
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUpdatedAt(entity.getUpdatedAt());
        return dto;
    }

    private LoaderPreset toEntity(LoaderPresetDTO dto) {
        return LoaderPreset.builder()
                .name(dto.getName())
                .configJson(serializeConfig(dto.getConfig()))
                .build();
    }

    private String serializeConfig(Map<String, Object> config) {
        try {
            return objectMapper.writeValueAsString(config);
        } catch (Exception e) {
            throw new RuntimeException("Error serializing config", e);
        }
    }

    private Map<String, Object> deserializeConfig(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            log.error("Error deserializing config JSON: {}", json, e);
            return Map.of();
        }
    }
}
