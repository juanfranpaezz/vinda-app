package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.dto.clientblock.ClientBlockResponseDTO;
import com.vinda.vinda.model.dto.clientblock.CreateClientBlockRequestDTO;
import com.vinda.vinda.model.dto.clientblock.UnblockRequestDTO;
import com.vinda.vinda.model.entity.ClientBlock;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.ClientBlockRepository;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.ClientBlockService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ClientBlockServiceImpl implements ClientBlockService {

    private final ClientBlockRepository blockRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final CompanyRepository companyRepository;
    private final AccessControlService accessControlService;

    @Override
    @Transactional(readOnly = true)
    public boolean isClientBlocked(Long clientId, Long companyId) {
        return blockRepository.isClientBlocked(clientId, companyId);
    }

    @Override
    @Transactional
    public ClientBlockResponseDTO block(UserAccount blockedByUser, Long companyId, CreateClientBlockRequestDTO dto) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));
        accessControlService.validateOwnership(blockedByUser, company);

        ClientProfile client = clientProfileRepository.findById(dto.getClientId())
                .orElseThrow(() -> new EntityNotFoundException("ClientProfile", dto.getClientId()));

        if (blockRepository.existsByClientAndCompanyAndIsActiveTrue(client, company)) {
            throw new BadRequestException("El cliente ya está bloqueado en esta empresa.");
        }

        ClientBlock.BlockReason reason = ClientBlock.BlockReason.MANUAL;
        if (dto.getReason() != null && "STRIKES".equalsIgnoreCase(dto.getReason())) {
            reason = ClientBlock.BlockReason.STRIKES;
        }

        ClientBlock block = ClientBlock.builder()
                .client(client)
                .company(company)
                .reason(reason)
                .blockedByUser(blockedByUser)
                .isActive(true)
                .build();
        block = blockRepository.save(block);
        log.info("Client {} blocked in company {} by user {}", client.getId(), companyId, blockedByUser.getId());
        return toDTO(block);
    }

    @Override
    @Transactional
    public void unblock(UserAccount owner, Long companyId, Long blockId) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));
        accessControlService.validateOwnership(owner, company);

        ClientBlock block = blockRepository.findById(blockId)
                .orElseThrow(() -> new EntityNotFoundException("ClientBlock", blockId));
        if (!block.getCompany().getId().equals(companyId)) {
            throw new UnauthorizedException("El bloqueo no pertenece a esta empresa.");
        }
        if (!block.getIsActive()) {
            throw new BadRequestException("El bloqueo ya está inactivo.");
        }
        block.setIsActive(false);
        blockRepository.save(block);
        log.info("Client block {} unblocked by owner {}", blockId, owner.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClientBlockResponseDTO> listByCompany(UserAccount owner, Long companyId) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));
        accessControlService.validateOwnership(owner, company);

        return blockRepository.findByCompanyIdAndIsActiveTrueOrderByBlockedAtDesc(companyId).stream()
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void requestUnblock(ClientProfile client, Long companyId, UnblockRequestDTO dto) {
        ClientBlock block = blockRepository.findByClientIdAndCompanyIdAndIsActiveTrue(client.getId(), companyId)
                .orElseThrow(() -> new EntityNotFoundException("ClientBlock for client " + client.getId() + " and company " + companyId));

        if (block.getUnblockRequestedAt() != null) {
            throw new BadRequestException("Ya enviaste una solicitud de desbloqueo. Esperá la respuesta del establecimiento.");
        }

        block.setUnblockRequestedAt(TimezoneUtils.nowDateTimeFallback());
        block.setUnblockMessage(dto != null && dto.getMessage() != null ? dto.getMessage().trim() : null);
        blockRepository.save(block);
        log.info("Unblock requested for client {} in company {}", client.getId(), companyId);
    }

    @Override
    @Transactional(readOnly = true)
    public ClientBlockResponseDTO getBlockForClient(Long clientId, Long companyId) {
        return blockRepository.findByClientIdAndCompanyIdAndIsActiveTrue(clientId, companyId)
                .map(this::toDTO)
                .orElse(null);
    }

    private ClientBlockResponseDTO toDTO(ClientBlock b) {
        return ClientBlockResponseDTO.builder()
                .id(b.getId())
                .clientId(b.getClient().getId())
                .clientName(b.getClient().getFullName())
                .companyId(b.getCompany().getId())
                .reason(b.getReason().name())
                .blockedByUserId(b.getBlockedByUser().getId())
                .active(Boolean.TRUE.equals(b.getIsActive()))
                .blockedAt(b.getBlockedAt())
                .unblockRequestedAt(b.getUnblockRequestedAt())
                .unblockMessage(b.getUnblockMessage())
                .build();
    }
}
