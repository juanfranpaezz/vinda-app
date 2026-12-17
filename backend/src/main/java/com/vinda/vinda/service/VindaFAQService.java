package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.help.*;
import com.vinda.vinda.model.entity.VindaFAQ;
import com.vinda.vinda.model.entity.VindaFAQCategory;
import com.vinda.vinda.repository.VindaFAQCategoryRepository;
import com.vinda.vinda.repository.VindaFAQRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Transactional
public class VindaFAQService {

    private final VindaFAQCategoryRepository categoryRepository;
    private final VindaFAQRepository faqRepository;

    @Transactional(readOnly = true)
    public List<VindaFAQCategoryPublicDTO> getPublicFAQs(String localeRaw) {
        String locale = normalizeLocale(localeRaw);
        List<VindaFAQ> rows = faqRepository.findPublicByLocale(locale);
        if (rows.isEmpty()) {
            return List.of();
        }
        List<VindaFAQCategoryPublicDTO> out = new ArrayList<>();
        Long currentCatId = null;
        String currentSlug = null;
        String currentName = null;
        List<VindaFAQPublicDTO> bucket = new ArrayList<>();

        for (VindaFAQ f : rows) {
            VindaFAQCategory cat = f.getCategory();
            if (currentCatId == null || !currentCatId.equals(cat.getId())) {
                if (currentCatId != null) {
                    out.add(new VindaFAQCategoryPublicDTO(currentSlug, currentName, List.copyOf(bucket)));
                }
                currentCatId = cat.getId();
                currentSlug = cat.getSlug();
                currentName = "en".equals(locale) ? cat.getNameEn() : cat.getNameEs();
                bucket = new ArrayList<>();
            }
            bucket.add(new VindaFAQPublicDTO(f.getTranslationKey(), f.getQuestion(), f.getAnswer()));
        }
        out.add(new VindaFAQCategoryPublicDTO(currentSlug, currentName, List.copyOf(bucket)));
        return out;
    }

    @Transactional(readOnly = true)
    public List<VindaFAQCategoryDTO> getAllCategories() {
        return categoryRepository.findAllByOrderByDisplayOrderAsc().stream()
                .map(this::toCategoryDto)
                .toList();
    }

    public VindaFAQCategoryDTO createCategory(VindaFAQCategoryDTO dto) {
        VindaFAQCategory c = VindaFAQCategory.builder()
                .slug(dto.slug())
                .nameEs(dto.nameEs())
                .nameEn(dto.nameEn())
                .displayOrder(dto.displayOrder())
                .isActive(dto.isActive())
                .build();
        return toCategoryDto(categoryRepository.save(c));
    }

    public VindaFAQCategoryDTO updateCategory(Long id, VindaFAQCategoryDTO dto) {
        VindaFAQCategory c = categoryRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Categoría no encontrada: " + id));
        if (dto.slug() != null) c.setSlug(dto.slug());
        if (dto.nameEs() != null) c.setNameEs(dto.nameEs());
        if (dto.nameEn() != null) c.setNameEn(dto.nameEn());
        c.setDisplayOrder(dto.displayOrder());
        c.setIsActive(dto.isActive());
        return toCategoryDto(categoryRepository.save(c));
    }

    public void deleteCategory(Long id) {
        if (!categoryRepository.existsById(id)) {
            throw new IllegalArgumentException("Categoría no encontrada: " + id);
        }
        faqRepository.deleteByCategory_Id(id);
        categoryRepository.deleteById(id);
    }

    @Transactional(readOnly = true)
    public List<VindaFAQDTO> getAllFAQs() {
        return faqRepository.findAllForAdminOrdered().stream()
                .map(this::toFaqDto)
                .toList();
    }

    public VindaFAQDTO createFAQ(VindaFAQDTO dto) {
        VindaFAQCategory cat = categoryRepository.findById(dto.categoryId())
                .orElseThrow(() -> new IllegalArgumentException("Categoría no encontrada: " + dto.categoryId()));
        VindaFAQ f = VindaFAQ.builder()
                .category(cat)
                .translationKey(dto.translationKey())
                .locale(dto.locale())
                .question(dto.question())
                .answer(dto.answer())
                .displayOrder(dto.displayOrder())
                .isActive(dto.isActive())
                .build();
        return toFaqDto(faqRepository.save(f));
    }

    public VindaFAQDTO updateFAQ(Long id, VindaFAQDTO dto) {
        VindaFAQ f = faqRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("FAQ no encontrada: " + id));
        if (dto.categoryId() != null) {
            VindaFAQCategory cat = categoryRepository.findById(dto.categoryId())
                    .orElseThrow(() -> new IllegalArgumentException("Categoría no encontrada: " + dto.categoryId()));
            f.setCategory(cat);
        }
        if (dto.translationKey() != null) f.setTranslationKey(dto.translationKey());
        if (dto.locale() != null) f.setLocale(dto.locale());
        if (dto.question() != null) f.setQuestion(dto.question());
        if (dto.answer() != null) f.setAnswer(dto.answer());
        f.setDisplayOrder(dto.displayOrder());
        f.setIsActive(dto.isActive());
        return toFaqDto(faqRepository.save(f));
    }

    public void deleteFAQ(Long id) {
        VindaFAQ f = faqRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("FAQ no encontrada: " + id));
        String key = f.getTranslationKey();
        faqRepository.deleteByTranslationKey(key);
    }

    private static String normalizeLocale(String localeRaw) {
        if (localeRaw == null || localeRaw.isBlank()) {
            return "es";
        }
        String low = localeRaw.trim().toLowerCase(Locale.ROOT);
        return "en".equals(low) ? "en" : "es";
    }

    private VindaFAQCategoryDTO toCategoryDto(VindaFAQCategory c) {
        return new VindaFAQCategoryDTO(
                c.getId(), c.getSlug(), c.getNameEs(), c.getNameEn(),
                c.getDisplayOrder(), Boolean.TRUE.equals(c.getIsActive()));
    }

    private VindaFAQDTO toFaqDto(VindaFAQ f) {
        return new VindaFAQDTO(
                f.getId(),
                f.getCategory().getId(),
                f.getTranslationKey(),
                f.getLocale(),
                f.getQuestion(),
                f.getAnswer(),
                f.getDisplayOrder(),
                Boolean.TRUE.equals(f.getIsActive()));
    }
}
