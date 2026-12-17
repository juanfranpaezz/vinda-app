package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.VindaFAQ;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface VindaFAQRepository extends JpaRepository<VindaFAQ, Long> {

    @Query("SELECT f FROM VindaFAQ f JOIN FETCH f.category c WHERE f.locale = :locale AND f.isActive = true AND c.isActive = true ORDER BY c.displayOrder ASC, f.displayOrder ASC")
    List<VindaFAQ> findPublicByLocale(@Param("locale") String locale);

    @Query("SELECT f FROM VindaFAQ f JOIN FETCH f.category ORDER BY f.category.displayOrder ASC, f.translationKey ASC, f.locale ASC")
    List<VindaFAQ> findAllForAdminOrdered();

    List<VindaFAQ> findByTranslationKey(String translationKey);

    void deleteByTranslationKey(String translationKey);

    void deleteByCategory_Id(Long categoryId);
}
