package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.company.CompanyNotePolicyDTO;
import com.vinda.vinda.model.dto.owner.OwnerClientNotesSummaryDTO;
import com.vinda.vinda.model.dto.professional.ClientNoteDTO;
import com.vinda.vinda.model.dto.professional.CreateClientNoteDTO;
import com.vinda.vinda.model.entity.ProfessionalProfile;

import java.util.List;

public interface ClientNoteService {
    ClientNoteDTO createNote(ProfessionalProfile professional, Long companyId, CreateClientNoteDTO dto);
    List<ClientNoteDTO> getNotesByClient(ProfessionalProfile professional, Long clientId, Long companyId);
    ClientNoteDTO updateNote(ProfessionalProfile professional, Long noteId, Long companyId, String content);
    void deleteNote(ProfessionalProfile professional, Long noteId, Long companyId);
    CompanyNotePolicyDTO getNotePolicyForProfessional(Long companyId);
    OwnerClientNotesSummaryDTO getOwnerClientNotes(Long clientId, Long companyId);
}
