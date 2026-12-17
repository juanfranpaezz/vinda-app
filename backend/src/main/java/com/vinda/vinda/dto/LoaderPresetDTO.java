package com.vinda.vinda.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * DTO para representar un preset del loader VINDA
 */
public class LoaderPresetDTO {
    private String id;

    @NotBlank(message = "El nombre del preset es requerido")
    @Size(max = 100, message = "El nombre no puede superar 100 caracteres")
    private String name;

    private Map<String, Object> config;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    // Constructor vacío
    public LoaderPresetDTO() {
    }

    // Constructor con parámetros
    public LoaderPresetDTO(String id, String name, Map<String, Object> config) {
        this.id = id;
        this.name = name;
        this.config = config;
    }

    // Getters y Setters
    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Map<String, Object> getConfig() {
        return config;
    }

    public void setConfig(Map<String, Object> config) {
        this.config = config;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    @Override
    public String toString() {
        return "LoaderPresetDTO{" +
                "id='" + id + '\'' +
                ", name='" + name + '\'' +
                ", config=" + config +
                '}';
    }
}


