package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.LoaderPreset;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface LoaderPresetRepository extends JpaRepository<LoaderPreset, Long> {
    Optional<LoaderPreset> findByName(String name);
    boolean existsByName(String name);
}
