package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.professional.ClientListItemDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ProfessionalClientLink;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.enums.LinkStatus;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ProfessionalClientLinkRepository;
import com.vinda.vinda.service.ProfessionalClientLinkService;
// ❌ ELIMINADO: AppointmentParticipantService (deprecado)
import com.vinda.vinda.service.adapter.ProfileAdapter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProfessionalClientLinkServiceImpl implements ProfessionalClientLinkService {

    private final ProfessionalClientLinkRepository linkRepository;
    private final AppointmentRepository appointmentRepository;
    // ❌ ELIMINADO: appointmentParticipantService (deprecado)
    // ❌ ELIMINADO: profileAdapter (ya no se usa)

    @Override
    @Transactional
    public ProfessionalClientLink createOrReactivate(ProfessionalProfile professional,
                                                      ClientProfile client,
                                                      String internalNotes) {
        log.debug("Creating or reactivating link between professional {} and client {}", 
                  professional.getId(), client.getId());
        
        ProfessionalClientLink existingLink = linkRepository
                .findByProfessionalAndClient(professional, client)
                .orElse(null);
        
        if (existingLink != null) {
            existingLink.setStatus(LinkStatus.ACTIVE);
            if (internalNotes != null) {
                existingLink.setInternalNotes(internalNotes);
            }
            existingLink = linkRepository.save(existingLink);
            log.info("Link reactivated with id: {}", existingLink.getId());
            return existingLink;
        }
        
        ProfessionalClientLink newLink = ProfessionalClientLink.builder()
                .professional(professional)
                .client(client)
                .status(LinkStatus.ACTIVE)
                .internalNotes(internalNotes)
                .build();
        
        newLink = linkRepository.save(newLink);
        log.info("New link created with id: {}", newLink.getId());
        
        return newLink;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClientListItemDTO> getClientsByProfessional(ProfessionalProfile professional) {
        // 1 query: links + client + userAccount (via @EntityGraph)
        List<ProfessionalClientLink> links = linkRepository
                .findWithClientByProfessionalAndStatus(professional, LinkStatus.ACTIVE);

        if (links.isEmpty()) {
            return List.of();
        }

        // 1 query: ALL future appointments for this professional (instead of N identical queries)
        LocalDateTime now = com.vinda.vinda.utils.TimezoneUtils.nowDateTimeFallback();
        List<Appointment> allFutureAppointments = appointmentRepository
                .findByProfessionalAndDateBetween(professional, now.toLocalDate(), now.toLocalDate().plusMonths(12));

        // Build map: clientId → next appointment datetime
        java.util.Map<Long, LocalDateTime> nextAppointmentByClient = allFutureAppointments.stream()
                .filter(apt -> apt.getClient() != null && apt.getStartAt() != null && apt.getStartAt().isAfter(now))
                .collect(java.util.stream.Collectors.groupingBy(
                        apt -> apt.getClient().getId(),
                        java.util.stream.Collectors.collectingAndThen(
                                java.util.stream.Collectors.minBy(
                                        java.util.Comparator.comparing(Appointment::getStartAt)),
                                opt -> opt.map(Appointment::getStartAt).orElse(null)
                        )
                ));

        return links.stream()
                .map(link -> {
                    ClientProfile client = link.getClient();
                    return ClientListItemDTO.builder()
                            .clientId(client.getId())
                            .fullName(client.getFullName())
                            .email(client.getUserAccount().getEmail())
                            .phone(client.getPhone())
                            .nextAppointmentDate(nextAppointmentByClient.get(client.getId()))
                            .internalNotes(link.getInternalNotes())
                            .build();
                })
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ClientListItemDTO> getClientsByProfessional(
            ProfessionalProfile professional, Pageable pageable) {
        log.debug("Getting paginated clients for professional id: {}", professional.getId());
        
        // Get all clients (same logic as non-paginated version)
        List<ClientListItemDTO> allClients = getClientsByProfessional(professional);
        
        // Manual pagination
        int start = (int) pageable.getOffset();
        int end = Math.min((start + pageable.getPageSize()), allClients.size());
        List<ClientListItemDTO> pageContent = start < allClients.size() 
                ? allClients.subList(start, end) 
                : List.of();
        
        return new PageImpl<>(pageContent, pageable, allClients.size());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ClientListItemDTO> getClientsByProfessional(
            ProfessionalProfile professional, Pageable pageable, String search) {
        log.debug("Getting paginated clients for professional id: {} with search={}", professional.getId(), search);

        List<ClientListItemDTO> allClients = getClientsByProfessional(professional);

        // N-34: Optional server-side search filter (name or email, case-insensitive)
        if (search != null && !search.isBlank()) {
            String lower = search.toLowerCase();
            allClients = allClients.stream()
                    .filter(c -> (c.getFullName() != null && c.getFullName().toLowerCase().contains(lower))
                            || (c.getEmail() != null && c.getEmail().toLowerCase().contains(lower)))
                    .collect(Collectors.toList());
        }

        // Manual pagination
        int start = (int) pageable.getOffset();
        int end = Math.min((start + pageable.getPageSize()), allClients.size());
        List<ClientListItemDTO> pageContent = start < allClients.size()
                ? allClients.subList(start, end)
                : List.of();

        return new PageImpl<>(pageContent, pageable, allClients.size());
    }

    @Override
    @Transactional(readOnly = true)
    public ProfessionalClientLink findByProfessionalAndClient(ProfessionalProfile professional,
                                                                ClientProfile client) {
        return linkRepository.findByProfessionalAndClient(professional, client)
                .orElse(null);
    }

    @Override
    @Transactional
    public void updateInternalNotes(Long linkId, String internalNotes) {
        log.debug("Updating internal notes for link id: {}", linkId);
        
        ProfessionalClientLink link = linkRepository.findById(linkId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException(
                        "ProfessionalClientLink", linkId));
        
        link.setInternalNotes(internalNotes);
        linkRepository.save(link);
        log.info("Internal notes updated for link id: {}", linkId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isClientLinked(ProfessionalProfile professional, ClientProfile client) {
        return linkRepository.existsByProfessionalAndClientAndStatus(
                professional, client, LinkStatus.ACTIVE);
    }
    
    // Métodos deprecated para compatibilidad
    @Override
    @Deprecated
    public List<ClientListItemDTO> getPatientsByProfessional(ProfessionalProfile professional) {
        return getClientsByProfessional(professional);
    }
    
    @Override
    @Deprecated
    public Page<ClientListItemDTO> getPatientsByProfessional(ProfessionalProfile professional, Pageable pageable) {
        return getClientsByProfessional(professional, pageable);
    }
    
    @Override
    @Deprecated
    public ProfessionalClientLink findByProfessionalAndPatient(ProfessionalProfile professional, ClientProfile client) {
        return findByProfessionalAndClient(professional, client);
    }
    
    @Override
    @Deprecated
    public boolean isPatientLinked(ProfessionalProfile professional, ClientProfile client) {
        return isClientLinked(professional, client);
    }
}

