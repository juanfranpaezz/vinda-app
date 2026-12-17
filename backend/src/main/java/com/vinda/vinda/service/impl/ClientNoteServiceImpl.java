package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.company.CompanyNotePolicyDTO;
import com.vinda.vinda.model.dto.owner.OwnerClientNotesSummaryDTO;
import com.vinda.vinda.model.dto.professional.ClientNoteDTO;
import com.vinda.vinda.model.dto.professional.CreateClientNoteDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.NoteType;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ClientNoteRepository;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.ClientNoteService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ClientNoteServiceImpl implements ClientNoteService {

    private final ClientNoteRepository noteRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final CompanyRepository companyRepository;
    private final AppointmentRepository appointmentRepository;

    @Override
    @Transactional
    public ClientNoteDTO createNote(ProfessionalProfile professional, Long companyId, CreateClientNoteDTO dto) {
        ClientProfile client = clientProfileRepository.findById(dto.getClientId())
                .orElseThrow(() -> new EntityNotFoundException("ClientProfile", dto.getClientId()));

        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));

        // F2-2: Infer noteType if not provided
        NoteType noteType = dto.getNoteType();
        if (noteType == null) {
            noteType = (dto.getAppointmentId() != null) ? NoteType.SESSION : NoteType.STICKY;
        }

        ClientNote note = ClientNote.builder()
                .professional(professional)
                .client(client)
                .company(company)
                .content(dto.getContent())
                .noteType(noteType)
                .isConfidential(true)
                .build();

        if (dto.getAppointmentId() != null) {
            Appointment apt = appointmentRepository.findById(dto.getAppointmentId())
                    .orElseThrow(() -> new EntityNotFoundException("Appointment", dto.getAppointmentId()));
            if (!apt.getCompany().getId().equals(companyId)) {
                throw new com.vinda.vinda.exception.UnauthorizedException(
                        "El turno no pertenece a esta empresa");
            }
            note.setAppointment(apt);
        }

        note = noteRepository.save(note);
        log.info("Note created id={} type={} for professional={} client={}",
                note.getId(), noteType, professional.getId(), dto.getClientId());
        return toDTO(note);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClientNoteDTO> getNotesByClient(ProfessionalProfile professional, Long clientId, Long companyId) {
        ClientProfile client = clientProfileRepository.findById(clientId)
                .orElseThrow(() -> new EntityNotFoundException("ClientProfile", clientId));

        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));

        // F2-2 SECURITY FIX: filter by company to prevent cross-tenant data leak
        return noteRepository.findByProfessionalAndClientAndCompany(professional, client, company).stream()
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public ClientNoteDTO updateNote(ProfessionalProfile professional, Long noteId, Long companyId, String content) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));

        // F2-2 SECURITY FIX: verify note belongs to current company context
        ClientNote note = noteRepository.findByIdAndProfessionalAndCompany(noteId, professional, company)
                .orElseThrow(() -> new EntityNotFoundException("ClientNote", noteId));

        note.setContent(content);
        note = noteRepository.save(note);
        log.info("Note updated id={}", noteId);
        return toDTO(note);
    }

    @Override
    @Transactional
    public void deleteNote(ProfessionalProfile professional, Long noteId, Long companyId) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));

        // F2-2 SECURITY FIX: verify note belongs to current company context
        ClientNote note = noteRepository.findByIdAndProfessionalAndCompany(noteId, professional, company)
                .orElseThrow(() -> new EntityNotFoundException("ClientNote", noteId));

        noteRepository.delete(note);
        log.info("Note deleted id={}", noteId);
    }

    @Override
    @Transactional(readOnly = true)
    public CompanyNotePolicyDTO getNotePolicyForProfessional(Long companyId) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));
        boolean canRead = Boolean.TRUE.equals(company.getOwnerCanReadNotes());
        String label = canRead
                ? "El dueño de esta empresa puede ver tus notas"
                : "Solo vos podés ver tus notas";
        return CompanyNotePolicyDTO.builder()
                .companyId(companyId)
                .ownerCanReadNotes(canRead)
                .visibilityLabel(label)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public OwnerClientNotesSummaryDTO getOwnerClientNotes(Long clientId, Long companyId) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));

        ClientProfile client = clientProfileRepository.findById(clientId)
                .orElseThrow(() -> new EntityNotFoundException("ClientProfile", clientId));

        List<ClientNote> notes = noteRepository.findByClientIdAndCompanyId(clientId, companyId);
        boolean canRead = Boolean.TRUE.equals(company.getOwnerCanReadNotes());

        List<OwnerClientNotesSummaryDTO.NoteItem> noteItems = null;
        if (canRead) {
            noteItems = notes.stream()
                    .map(n -> OwnerClientNotesSummaryDTO.NoteItem.builder()
                            .noteId(n.getId())
                            .professionalName(n.getProfessional().getFullName())
                            .content(n.getContent())
                            .createdAt(n.getCreatedAt())
                            .noteType(n.getNoteType().name())
                            .build())
                    .collect(Collectors.toList());
        }

        return OwnerClientNotesSummaryDTO.builder()
                .clientId(clientId)
                .clientName(client.getFullName())
                .totalNotesCount(notes.size())
                .notes(noteItems)
                .build();
    }

    private ClientNoteDTO toDTO(ClientNote note) {
        return ClientNoteDTO.builder()
                .id(note.getId())
                .clientId(note.getClient().getId())
                .clientName(note.getClient().getFullName())
                .appointmentId(note.getAppointment() != null ? note.getAppointment().getId() : null)
                .content(note.getContent())
                .noteType(note.getNoteType())
                .confidential(note.isConfidential())
                .createdAt(note.getCreatedAt())
                .updatedAt(note.getUpdatedAt())
                .build();
    }
}
