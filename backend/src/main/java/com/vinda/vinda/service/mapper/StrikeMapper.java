package com.vinda.vinda.service.mapper;

import com.vinda.vinda.model.dto.strike.ClientStrikeResponseDTO;
import com.vinda.vinda.model.dto.strike.StrikeEventDTO;
import com.vinda.vinda.model.dto.strike.StrikePolicyResponseDTO;
import com.vinda.vinda.model.entity.ClientStrike;
import com.vinda.vinda.model.entity.StrikeEvent;
import com.vinda.vinda.model.entity.StrikePolicy;
import com.vinda.vinda.repository.StrikeEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class StrikeMapper {

    private final StrikeEventRepository strikeEventRepository;

    public ClientStrikeResponseDTO toDTO(ClientStrike clientStrike) {
        return toDTO(clientStrike, false);
    }

    public ClientStrikeResponseDTO toDTO(ClientStrike clientStrike, boolean includeEvents) {
        if (clientStrike == null) {
            return null;
        }

        ClientStrikeResponseDTO.ClientStrikeResponseDTOBuilder builder = ClientStrikeResponseDTO.builder()
                .id(clientStrike.getId())
                .clientId(clientStrike.getClient() != null ? clientStrike.getClient().getId() : null)
                .clientName(clientStrike.getClient() != null ? clientStrike.getClient().getFullName() : null)
                .clientEmail(clientStrike.getClient() != null && clientStrike.getClient().getUserAccount() != null
                        ? clientStrike.getClient().getUserAccount().getEmail() : null)
                .companyId(clientStrike.getCompany() != null ? clientStrike.getCompany().getId() : null)
                .companyName(clientStrike.getCompany() != null ? clientStrike.getCompany().getName() : null)
                .strikeCount(clientStrike.getStrikeCount())
                .noShowCount(clientStrike.getNoShowCount() != null ? clientStrike.getNoShowCount() : 0)
                .lastStrikeAt(clientStrike.getLastStrikeAt())
                .lastStrikeReason(clientStrike.getLastStrikeReason())
                .notes(clientStrike.getNotes())
                .createdAt(clientStrike.getCreatedAt())
                .updatedAt(clientStrike.getUpdatedAt());

        if (includeEvents) {
            List<StrikeEvent> events = strikeEventRepository.findByClientStrikeOrderByCreatedAtDesc(clientStrike);
            builder.events(events.stream().map(this::toEventDTO).collect(Collectors.toList()));
        }

        return builder.build();
    }

    public StrikeEventDTO toEventDTO(StrikeEvent event) {
        if (event == null) return null;
        return StrikeEventDTO.builder()
                .id(event.getId())
                .type(event.getType())
                .reason(event.getReason())
                .active(Boolean.TRUE.equals(event.getActive()))
                .createdAt(event.getCreatedAt())
                .annulledAt(event.getAnnulledAt())
                .annulledReason(event.getAnnulledReason())
                .build();
    }

    public StrikePolicyResponseDTO toDTO(StrikePolicy policy) {
        if (policy == null) {
            return null;
        }

        return StrikePolicyResponseDTO.builder()
                .id(policy.getId())
                .companyId(policy.getCompany() != null ? policy.getCompany().getId() : null)
                .maxStrikes(policy.getMaxStrikes())
                .minHoursBeforeCancel(policy.getMinHoursBeforeCancel())
                .autoPendingApproval(policy.getAutoPendingApproval())
                .resetStrikesAfterDays(policy.getResetStrikesAfterDays())
                .useBusinessDays(Boolean.TRUE.equals(policy.getUseBusinessDays()))
                .timezone(policy.getTimezone())
                .maxChangesBeforeStrike(policy.getMaxChangesBeforeStrike())
                .absenceResponseHours(policy.getAbsenceResponseHours() != null ? policy.getAbsenceResponseHours() : 24)
                .membershipCancellationCausesStrike(Boolean.TRUE.equals(policy.getMembershipCancellationCausesStrike()))
                .createdAt(policy.getCreatedAt())
                .updatedAt(policy.getUpdatedAt())
                .build();
    }
}

