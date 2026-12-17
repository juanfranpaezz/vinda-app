package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.chat.ChatConfigResponseDTO;
import com.vinda.vinda.model.dto.chat.UpdateChatConfigRequestDTO;
import com.vinda.vinda.model.entity.ChatConfig;
import com.vinda.vinda.model.entity.Company;

public interface ChatConfigService {

    ChatConfig getOrCreate(Company company);

    ChatConfigResponseDTO getConfigDTO(Company company);

    ChatConfigResponseDTO updateConfig(Company company, UpdateChatConfigRequestDTO dto);

    /**
     * Devuelve la config por companyId, creándola si no existe.
     * Útil para el ChatController y ChatMapper al resolver modo anónimo en runtime.
     */
    ChatConfig getOrCreateByCompanyId(Long companyId);
}
