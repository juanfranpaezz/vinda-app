package com.vinda.vinda.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.dto.LoaderPresetDTO;
import com.vinda.vinda.model.entity.LoaderPreset;
import com.vinda.vinda.repository.LoaderPresetRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LoaderPresetServiceTest {

    @Mock
    private LoaderPresetRepository repository;

    private LoaderPresetService service;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        service = new LoaderPresetService(repository, objectMapper);
    }

    // -------------------------------------------------------------------------
    // deletePreset — canonical protection
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("deletePreset: VINDA DEFINITIVO (canonical) throws IllegalStateException")
    void deletePreset_canonicalVindaDefinitivo_throws() {
        LoaderPreset canonical = preset(1L, "VINDA DEFINITIVO");
        when(repository.findById(1L)).thenReturn(Optional.of(canonical));

        assertThatThrownBy(() -> service.deletePreset("1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("VINDA DEFINITIVO")
                .hasMessageContaining("canónico");

        verify(repository, never()).deleteById(any());
    }

    @Test
    @DisplayName("deletePreset: VINDA LOGO NUEVO (canonical) throws IllegalStateException")
    void deletePreset_canonicalVindaLogoNuevo_throws() {
        LoaderPreset canonical = preset(2L, "VINDA LOGO NUEVO");
        when(repository.findById(2L)).thenReturn(Optional.of(canonical));

        assertThatThrownBy(() -> service.deletePreset("2"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("VINDA LOGO NUEVO");

        verify(repository, never()).deleteById(any());
    }

    @Test
    @DisplayName("deletePreset: non-canonical preset is deleted successfully")
    void deletePreset_nonCanonical_deletesSuccessfully() {
        LoaderPreset nonCanonical = preset(10L, "MY CUSTOM PRESET");
        when(repository.findById(10L)).thenReturn(Optional.of(nonCanonical));

        service.deletePreset("10");

        verify(repository).deleteById(10L);
    }

    @Test
    @DisplayName("deletePreset: preset not found throws RuntimeException")
    void deletePreset_notFound_throws() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deletePreset("99"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("99");
    }

    // -------------------------------------------------------------------------
    // saveOrUpdate
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("saveOrUpdate: creates new preset when name does not exist")
    void saveOrUpdate_newName_createsPreset() throws Exception {
        Map<String, Object> config = Map.of("color", "blue");
        String configJson = objectMapper.writeValueAsString(config);

        when(repository.findByName("NEW PRESET")).thenReturn(Optional.empty());

        LoaderPreset saved = preset(5L, "NEW PRESET");
        saved.setConfigJson(configJson);
        when(repository.save(any(LoaderPreset.class))).thenReturn(saved);

        LoaderPresetDTO result = service.saveOrUpdate("NEW PRESET", config);

        assertThat(result).isNotNull();
        assertThat(result.getName()).isEqualTo("NEW PRESET");
        assertThat(result.getId()).isEqualTo("5");
        verify(repository).save(any(LoaderPreset.class));
    }

    @Test
    @DisplayName("saveOrUpdate: updates config when preset already exists")
    void saveOrUpdate_existingName_updatesConfig() throws Exception {
        Map<String, Object> updatedConfig = Map.of("color", "red");
        String updatedJson = objectMapper.writeValueAsString(updatedConfig);

        LoaderPreset existing = preset(3L, "EXISTING PRESET");
        existing.setConfigJson("{\"color\":\"blue\"}");

        when(repository.findByName("EXISTING PRESET")).thenReturn(Optional.of(existing));

        LoaderPreset afterSave = preset(3L, "EXISTING PRESET");
        afterSave.setConfigJson(updatedJson);
        when(repository.save(existing)).thenReturn(afterSave);

        LoaderPresetDTO result = service.saveOrUpdate("EXISTING PRESET", updatedConfig);

        assertThat(result).isNotNull();
        assertThat(result.getName()).isEqualTo("EXISTING PRESET");
        // Config was updated on the entity before save
        assertThat(existing.getConfigJson()).isEqualTo(updatedJson);
        verify(repository).save(existing);
    }

    // -------------------------------------------------------------------------
    // hasAnyPresets
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("hasAnyPresets: returns true when repository count > 0")
    void hasAnyPresets_withRecords_returnsTrue() {
        when(repository.count()).thenReturn(3L);

        assertThat(service.hasAnyPresets()).isTrue();
    }

    @Test
    @DisplayName("hasAnyPresets: returns false when repository is empty")
    void hasAnyPresets_empty_returnsFalse() {
        when(repository.count()).thenReturn(0L);

        assertThat(service.hasAnyPresets()).isFalse();
    }

    // -------------------------------------------------------------------------
    // getAllPresets
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("getAllPresets: returns all presets as DTOs")
    void getAllPresets_returnsMappedList() throws Exception {
        Map<String, Object> config = Map.of("speed", 2);
        String configJson = objectMapper.writeValueAsString(config);

        LoaderPreset p1 = preset(1L, "PRESET A");
        p1.setConfigJson(configJson);
        LoaderPreset p2 = preset(2L, "PRESET B");
        p2.setConfigJson(configJson);

        when(repository.findAll()).thenReturn(List.of(p1, p2));

        List<LoaderPresetDTO> result = service.getAllPresets();

        assertThat(result).hasSize(2);
        assertThat(result).extracting(LoaderPresetDTO::getName)
                .containsExactlyInAnyOrder("PRESET A", "PRESET B");
    }

    @Test
    @DisplayName("getAllPresets: returns empty list when no presets exist")
    void getAllPresets_empty_returnsEmptyList() {
        when(repository.findAll()).thenReturn(List.of());

        List<LoaderPresetDTO> result = service.getAllPresets();

        assertThat(result).isEmpty();
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private LoaderPreset preset(Long id, String name) {
        LoaderPreset p = new LoaderPreset();
        p.setId(id);
        p.setName(name);
        p.setConfigJson("{}");
        return p;
    }
}
