package com.vinda.vinda.mapper;

import com.vinda.vinda.model.dto.credit.*;
import com.vinda.vinda.model.entity.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class CreditMapper {

    public CreditPackageResponseDTO toDTO(CreditPackage entity) {
        return CreditPackageResponseDTO.builder()
                .id(entity.getId())
                .companyId(entity.getCompany() != null ? entity.getCompany().getId() : null)
                .name(entity.getName())
                .description(entity.getDescription())
                .totalCredits(entity.getTotalCredits())
                .price(entity.getPrice())
                .currency(entity.getCurrency())
                .validityDays(entity.getValidityDays())
                .isActive(entity.getIsActive())
                .coveredServices(entity.getCoveredServices() != null
                        ? entity.getCoveredServices().stream().map(this::toServiceItemDTO).toList()
                        : List.of())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    public CreditPackageSummaryDTO toSummaryDTO(CreditPackage entity) {
        return CreditPackageSummaryDTO.builder()
                .id(entity.getId())
                .name(entity.getName())
                .description(entity.getDescription())
                .totalCredits(entity.getTotalCredits())
                .price(entity.getPrice())
                .currency(entity.getCurrency())
                .validityDays(entity.getValidityDays())
                .coveredServicesCount(entity.getCoveredServices() != null
                        ? entity.getCoveredServices().size() : 0)
                .build();
    }

    public CreditPackageServiceItemDTO toServiceItemDTO(CreditPackageService entity) {
        return CreditPackageServiceItemDTO.builder()
                .id(entity.getId())
                .serviceId(entity.getService() != null ? entity.getService().getId() : null)
                .serviceName(entity.getService() != null ? entity.getService().getName() : null)
                .creditCost(entity.getCreditCost())
                .build();
    }

    public ClientCreditPackageResponseDTO toDTO(ClientCreditPackage entity) {
        return ClientCreditPackageResponseDTO.builder()
                .id(entity.getId())
                .clientId(entity.getClient() != null ? entity.getClient().getId() : null)
                .clientName(entity.getClient() != null ? entity.getClient().getFullName() : null)
                .companyId(entity.getCompany() != null ? entity.getCompany().getId() : null)
                .creditPackageId(entity.getCreditPackage() != null ? entity.getCreditPackage().getId() : null)
                .creditPackageName(entity.getCreditPackage() != null ? entity.getCreditPackage().getName() : null)
                .totalCredits(entity.getTotalCredits())
                .usedCredits(entity.getUsedCredits())
                .remainingCredits(entity.getRemainingCredits())
                .purchaseDate(entity.getPurchaseDate())
                .expirationDate(entity.getExpirationDate())
                .isPaid(entity.getIsPaid())
                .isActive(entity.getIsActive())
                .autoRenew(entity.getAutoRenew())
                .isExpired(entity.isExpired())
                .isUsable(entity.isUsable())
                .createdAt(entity.getCreatedAt())
                .build();
    }

    public CreditTransactionResponseDTO toDTO(CreditTransaction entity) {
        return CreditTransactionResponseDTO.builder()
                .id(entity.getId())
                .clientCreditPackageId(entity.getClientCreditPackage() != null
                        ? entity.getClientCreditPackage().getId() : null)
                .type(entity.getType())
                .creditsAmount(entity.getCreditsAmount())
                .balanceAfter(entity.getBalanceAfter())
                .appointmentId(entity.getAppointment() != null ? entity.getAppointment().getId() : null)
                .description(entity.getDescription())
                .createdAt(entity.getCreatedAt())
                .build();
    }
}
