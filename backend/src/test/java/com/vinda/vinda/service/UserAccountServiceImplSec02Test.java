package com.vinda.vinda.service;

import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.UserAccountChangeLogRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.impl.UserAccountServiceImpl;
import com.vinda.vinda.service.registration.impl.UserRegistrationStrategy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

/**
 * SEC-02 fix tests (2026-05-17) — registerOwner ahora normaliza el email con EmailNormalizer
 * antes de existsByEmail y antes de persistir. Sin esto, juan@gmail.com y j.u.a.n+1@gmail.com
 * se registraban como cuentas distintas pero autenticaban contra la misma → ambigüedad +
 * cuenta sombra + flood SMTP trivial.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserAccountServiceImpl — SEC-02 registerOwner email normalization")
class UserAccountServiceImplSec02Test {

    @Mock private UserAccountRepository userAccountRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private UserRegistrationStrategy userRegistrationStrategy;
    @Mock private UserAccountChangeLogRepository userAccountChangeLogRepository;

    @InjectMocks
    private UserAccountServiceImpl service;

    @BeforeEach
    void setUp() {
        // PasswordEncoder.encode debe devolver algo para que la entity build no falle.
        // lenient: algunos tests no llaman a encode (rechazo temprano por existsByEmail).
        lenient().when(passwordEncoder.encode(any())).thenReturn("$2a$10$encodedhash");
    }

    @Test
    @DisplayName("SEC-02-RO01: registerOwner con plus-addressing → existsByEmail recibe email canonical")
    void registerOwner_plusAddressing_existsByEmailReceivesCanonical() {
        // SEC-02: el atacante registra una cuenta legítima con "juan@gmail.com", luego intenta
        // registrar OTRA cuenta con "juan+tag@gmail.com". ANTES del fix, existsByEmail recibía
        // "juan+tag@gmail.com" → false → creaba cuenta duplicada (shadow account). AHORA recibe
        // "juan@gmail.com" → true (ya existe) → rechaza el registro.
        when(userAccountRepository.existsByEmail("juan@gmail.com")).thenReturn(true);

        InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                () -> service.registerOwner("juan+tag@gmail.com", "Password123!", "Juan", "+5491100000000"));

        assertTrue(ex.getMessage().toLowerCase().contains("user already exists"),
                "Mensaje esperado: rechazo por duplicado");

        // CRÍTICO: existsByEmail debió llamarse con la VERSIÓN CANONICAL "juan@gmail.com",
        // NO con "juan+tag@gmail.com". Sin el fix, esto falla — atacante crea shadow account.
        verify(userAccountRepository).existsByEmail("juan@gmail.com");
        // El save NUNCA debe ejecutarse porque ya existe la cuenta canonical.
        verify(userAccountRepository, never()).save(any());
    }

    @Test
    @DisplayName("SEC-02-RO02: registerOwner persiste el email YA NORMALIZADO (Gmail dots removidos)")
    void registerOwner_dotsInLocalPart_persistsCanonical() {
        // Cuenta nueva: el usuario tipea "J.U.A.N@gmail.com" — Gmail lo trata como "juan@gmail.com".
        // El service debe persistir EXACTAMENTE "juan@gmail.com" para que findByEmail posterior
        // (auth, password reset, change email) matcheen sin necesidad de re-normalizar en cada
        // query.
        when(userAccountRepository.existsByEmail("juan@gmail.com")).thenReturn(false);
        when(userAccountRepository.save(any(UserAccount.class)))
                .thenAnswer(inv -> {
                    UserAccount u = inv.getArgument(0);
                    u.setId(123L);
                    return u;
                });

        service.registerOwner("J.U.A.N@gmail.com", "Password123!", "Juan", "+5491100000000");

        // Assert: save() recibe la versión normalizada "juan@gmail.com", NO "J.U.A.N@gmail.com"
        verify(userAccountRepository).save(argThat(u ->
                "juan@gmail.com".equals(u.getEmail())
                        && Boolean.FALSE.equals(u.getEmailVerified())
                        && Boolean.TRUE.equals(u.getIsActive())));
    }

    @Test
    @DisplayName("SEC-02-RO03: registerOwner con email no-Gmail respeta lowercase pero NO altera local-part")
    void registerOwner_nonGmailDomain_lowercaseOnly() {
        // EmailNormalizer aplica reglas de Gmail SOLO a gmail.com y googlemail.com. Para otros
        // proveedores (Outlook, Yahoo) los dots y plus-addressing son significativos — no los
        // tocamos. Solo trim+lowercase.
        when(userAccountRepository.existsByEmail("user.name+tag@outlook.com")).thenReturn(false);
        when(userAccountRepository.save(any(UserAccount.class)))
                .thenAnswer(inv -> {
                    UserAccount u = inv.getArgument(0);
                    u.setId(124L);
                    return u;
                });

        service.registerOwner("USER.NAME+tag@Outlook.com", "Password123!", "User", "+5491100000000");

        // Outlook: solo lowercase, NO collapse de dots ni plus-truncation
        verify(userAccountRepository).existsByEmail("user.name+tag@outlook.com");
        verify(userAccountRepository).save(argThat(u ->
                "user.name+tag@outlook.com".equals(u.getEmail())));
    }

    @Test
    @DisplayName("SEC-02-RO04: registerOwner con email null/blank → rechazo claro antes de DB")
    void registerOwner_nullOrBlankEmail_throwsClearError() {
        // Defensa: si Bean Validation falla (caso edge) y un email null/blank llega al service,
        // el normalize debe rechazar con mensaje claro en vez de NPE más abajo.
        assertThrows(InvalidEntityException.class,
                () -> service.registerOwner("", "Password123!", "User", "+5491100000000"));

        // NO se debe llamar a la DB con string vacío
        verify(userAccountRepository, never()).existsByEmail(any());
        verify(userAccountRepository, never()).save(any());
    }
}
