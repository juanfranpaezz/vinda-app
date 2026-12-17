package com.vinda.vinda.service.finder;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AccountRole;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service to find clients by email.
 * Implements Single Responsibility Principle - only handles client finding logic.
 */
@Service
@RequiredArgsConstructor
public class ClientFinderService {

    private final UserAccountRepository userAccountRepository;
    private final ClientProfileRepository clientProfileRepository;

    @Transactional(readOnly = true)
    public ClientProfile findClientByEmail(String email) {
        // Refactor 2026-04-27: pre-refactor filtrábamos por UserRole.CLIENT (5 valores).
        // Post-refactor todos los usuarios son AccountRole.USER excepto staff VINDA (ADMIN).
        // El ClientProfile vinculado garantiza que esta cuenta efectivamente es cliente.
        UserAccount userAccount = userAccountRepository.findByEmailAndRole(email, AccountRole.USER)
                .orElseThrow(() -> new EntityNotFoundException("UserAccount", "email", email));
        
        return clientProfileRepository.findByUserAccount(userAccount)
                .orElseThrow(() -> new EntityNotFoundException("ClientProfile", "userAccount", email));
    }
    
    /**
     * @deprecated Usar findClientByEmail() en su lugar.
     * Mantenido para compatibilidad hacia atrás.
     */
    @Deprecated
    @Transactional(readOnly = true)
    public ClientProfile findPatientByEmail(String email) {
        return findClientByEmail(email);
    }
}
