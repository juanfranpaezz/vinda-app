package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.VindaFAQCategory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface VindaFAQCategoryRepository extends JpaRepository<VindaFAQCategory, Long> {

    List<VindaFAQCategory> findByIsActiveTrueOrderByDisplayOrderAsc();

    List<VindaFAQCategory> findAllByOrderByDisplayOrderAsc();

    Optional<VindaFAQCategory> findBySlug(String slug);
}
