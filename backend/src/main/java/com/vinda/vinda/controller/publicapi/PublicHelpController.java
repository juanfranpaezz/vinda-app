package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.model.dto.help.VindaFAQCategoryPublicDTO;
import com.vinda.vinda.service.VindaFAQService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/public/help")
@RequiredArgsConstructor
public class PublicHelpController {

    private final VindaFAQService vindaFAQService;

    @GetMapping("/faqs")
    public List<VindaFAQCategoryPublicDTO> getFaqs(@RequestParam(required = false) String locale) {
        return vindaFAQService.getPublicFAQs(locale);
    }
}
