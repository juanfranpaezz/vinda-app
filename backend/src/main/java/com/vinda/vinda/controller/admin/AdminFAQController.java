package com.vinda.vinda.controller.admin;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.help.VindaFAQCategoryDTO;
import com.vinda.vinda.model.dto.help.VindaFAQDTO;
import com.vinda.vinda.service.VindaFAQService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/faqs")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_ADMIN)
public class AdminFAQController {

    private final VindaFAQService vindaFAQService;

    @GetMapping("/categories")
    public List<VindaFAQCategoryDTO> listCategories() {
        return vindaFAQService.getAllCategories();
    }

    @PostMapping("/categories")
    public ResponseEntity<VindaFAQCategoryDTO> createCategory(@Valid @RequestBody VindaFAQCategoryDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(vindaFAQService.createCategory(dto));
    }

    @PutMapping("/categories/{id}")
    public VindaFAQCategoryDTO updateCategory(@PathVariable Long id, @Valid @RequestBody VindaFAQCategoryDTO dto) {
        return vindaFAQService.updateCategory(id, dto);
    }

    @DeleteMapping("/categories/{id}")
    public ResponseEntity<Void> deleteCategory(@PathVariable Long id) {
        vindaFAQService.deleteCategory(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    public List<VindaFAQDTO> listFaqs() {
        return vindaFAQService.getAllFAQs();
    }

    @PostMapping
    public ResponseEntity<VindaFAQDTO> createFaq(@Valid @RequestBody VindaFAQDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(vindaFAQService.createFAQ(dto));
    }

    @PutMapping("/{id}")
    public VindaFAQDTO updateFaq(@PathVariable Long id, @Valid @RequestBody VindaFAQDTO dto) {
        return vindaFAQService.updateFAQ(id, dto);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteFaq(@PathVariable Long id) {
        vindaFAQService.deleteFAQ(id);
        return ResponseEntity.noContent().build();
    }
}
