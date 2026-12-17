package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.chat.ChatConfigResponseDTO;
import com.vinda.vinda.model.dto.chat.UpdateChatConfigRequestDTO;
import com.vinda.vinda.model.entity.ChatConfig;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.repository.ChatConfigRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.ChatConfigService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatConfigServiceImpl implements ChatConfigService {

    private final ChatConfigRepository chatConfigRepository;
    private final CompanyRepository companyRepository;

    @Override
    @Transactional
    public ChatConfig getOrCreate(Company company) {
        return chatConfigRepository.findByCompany(company)
                .orElseGet(() -> {
                    log.info("[ChatConfig] Creando config por defecto para company={}", company.getId());
                    return chatConfigRepository.save(ChatConfig.builder()
                            .company(company)
                            .build());
                });
    }

    @Override
    @Transactional
    public ChatConfig getOrCreateByCompanyId(Long companyId) {
        return chatConfigRepository.findByCompanyId(companyId)
                .orElseGet(() -> {
                    Company company = companyRepository.findById(companyId)
                            .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Company", companyId));
                    return getOrCreate(company);
                });
    }

    @Override
    @Transactional
    public ChatConfigResponseDTO getConfigDTO(Company company) {
        ChatConfig config = getOrCreate(company);
        return toDTO(config);
    }

    @Override
    @Transactional
    public ChatConfigResponseDTO updateConfig(Company company, UpdateChatConfigRequestDTO dto) {
        ChatConfig config = getOrCreate(company);

        if (dto.getChatEnabled() != null)            config.setChatEnabled(dto.getChatEnabled());
        if (dto.getProfessionalChatAccess() != null)  config.setProfessionalChatAccess(dto.getProfessionalChatAccess());
        if (dto.getAnonymousMode() != null)           config.setAnonymousMode(dto.getAnonymousMode());
        if (dto.getBusinessHoursOnly() != null)       config.setBusinessHoursOnly(dto.getBusinessHoursOnly());
        if (dto.getBusinessHoursStart() != null)      config.setBusinessHoursStart(dto.getBusinessHoursStart());
        if (dto.getBusinessHoursEnd() != null)        config.setBusinessHoursEnd(dto.getBusinessHoursEnd());

        config = chatConfigRepository.save(config);
        log.info("[ChatConfig] Actualizada config para company={}: chatEnabled={}, profAccess={}, anon={}, hours={}-{}",
                company.getId(), config.getChatEnabled(), config.getProfessionalChatAccess(),
                config.getAnonymousMode(), config.getBusinessHoursStart(), config.getBusinessHoursEnd());

        return toDTO(config);
    }

    private ChatConfigResponseDTO toDTO(ChatConfig c) {
        return ChatConfigResponseDTO.builder()
                .id(c.getId())
                .companyId(c.getCompany().getId())
                .chatEnabled(Boolean.TRUE.equals(c.getChatEnabled()))
                .professionalChatAccess(Boolean.TRUE.equals(c.getProfessionalChatAccess()))
                .anonymousMode(Boolean.TRUE.equals(c.getAnonymousMode()))
                .businessHoursOnly(Boolean.TRUE.equals(c.getBusinessHoursOnly()))
                .businessHoursStart(c.getBusinessHoursStart())
                .businessHoursEnd(c.getBusinessHoursEnd())
                .build();
    }
}
