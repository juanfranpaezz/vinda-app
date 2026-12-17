package com.vinda.vinda.service;

import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.entity.EmailVerificationToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.EmailVerificationTokenRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.impl.EmailTokenPersistenceHelper;
import com.vinda.vinda.service.impl.EmailVerificationServiceImpl;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Email Verification Service Tests")
class EmailVerificationServiceTest {

    @Mock private EmailVerificationTokenRepository tokenRepository;
    @Mock private UserAccountRepository userAccountRepository;
    @Mock private JavaMailSender mailSender;
    @Mock private EmailTokenPersistenceHelper tokenPersistenceHelper;
    // Fix 2026-05-12: CacheManager injected for userAccounts cache eviction post-verify.
    // Fix 2026-05-16: also stubs userActiveStatus cache (evicted so JwtAuthenticationFilter
    // sees isActive=true immediately after email verification).
    @Mock private org.springframework.cache.CacheManager cacheManager;
    @Mock private org.springframework.cache.Cache userAccountsCache;
    @Mock private org.springframework.cache.Cache userActiveStatusCache;

    @InjectMocks
    private EmailVerificationServiceImpl service;

    private UserAccount testUser;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "publicWebBaseUrl", "https://vinda.app");
        ReflectionTestUtils.setField(service, "mailFrom", "noreply@vinda.app");

        testUser = UserAccount.builder()
                .id(1L)
                .email("test@example.com")
                .fullName("Test User")
                .passwordHash("hash")
                .isActive(true)
                .emailVerified(false)
                .build();
    }

    // =========================================================
    // TEST 1: sendVerificationEmail — happy path con SMTP configurado
    // =========================================================

    @Test
    @DisplayName("sendVerificationEmail — delega al helper para persistir código y envía MimeMessage cuando SMTP está configurado")
    void sendVerificationEmail_withSmtp_savesTokenAndSendsEmail() throws Exception {
        // 2026-05-16: helper now returns a 6-digit code (not a long Base64 token).
        String fakeCode = "486231";
        when(tokenPersistenceHelper.createAndPersist(testUser)).thenReturn(fakeCode);

        MimeMessage mockMime = mock(MimeMessage.class);
        when(mailSender.createMimeMessage()).thenReturn(mockMime);

        service.sendVerificationEmail(testUser);

        verify(tokenPersistenceHelper).createAndPersist(testUser);
        verify(mailSender).createMimeMessage();
        verify(mailSender).send(mockMime);
    }

    // =========================================================
    // TEST 2: sendVerificationEmail — dev mode (sin SMTP): auto-verifica
    // =========================================================

    @Test
    @DisplayName("sendVerificationEmail — sin SMTP configurado: auto-verifica la cuenta (dev mode)")
    void sendVerificationEmail_noSmtp_autoVerifiesAccount() {
        ReflectionTestUtils.setField(service, "mailFrom", "");
        // 2026-05-16: dev mode now uses the helper too (consistent format).
        when(tokenPersistenceHelper.createAndPersist(testUser)).thenReturn("000123");
        when(userAccountRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.sendVerificationEmail(testUser);

        assertTrue(testUser.getEmailVerified(), "Email debe estar verificado en dev mode");
        assertNotNull(testUser.getEmailVerifiedAt(), "emailVerifiedAt debe establecerse en dev mode");
        assertTrue(testUser.getIsActive(), "isActive debe ser true en dev mode (parity con verifyByCode)");
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    // =========================================================
    // TEST 3: verifyByCode — código válido, usuario queda verificado y activo
    // =========================================================

    @Test
    @DisplayName("verifyByCode — código correcto: usuario queda verificado, activo, y token marcado como usado")
    void verifyByCode_validCode_verifiesUser() {
        String code = "123456";
        String codeHash = EmailTokenPersistenceHelper.sha256Hex(code);
        EmailVerificationToken evt = EmailVerificationToken.builder()
                .id(10L)
                .token(codeHash)
                .userAccount(testUser)
                .expiresAt(LocalDateTime.now().plusMinutes(10))
                .attempts(0)
                .build();

        when(userAccountRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));
        when(tokenRepository.findActiveByUserIdOrderByIdDesc(1L)).thenReturn(List.of(evt));
        when(userAccountRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(tokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(cacheManager.getCache("userAccounts")).thenReturn(userAccountsCache);
        when(cacheManager.getCache("userActiveStatus")).thenReturn(userActiveStatusCache);

        service.verifyByCode("test@example.com", code);

        assertTrue(testUser.getEmailVerified());
        assertNotNull(testUser.getEmailVerifiedAt());
        assertTrue(testUser.getIsActive(), "isActive=true post-verify (regression test for 2026-05-16 fix)");
        assertNotNull(evt.getUsedAt(), "Token debe quedar marcado como usado");
        verify(userAccountsCache).evict(1L);
        verify(userActiveStatusCache).evict(1L);
    }

    // =========================================================
    // TEST 4: verifyByCode — código incorrecto incrementa attempts y devuelve error claro
    // =========================================================

    @Test
    @DisplayName("verifyByCode — código incorrecto: attempts++ y mensaje GENÉRICO (SEC-01 2026-05-17: sin contador 'Te quedan N intentos')")
    void verifyByCode_wrongCode_incrementsAttempts() {
        String storedCode = "111111";
        String storedHash = EmailTokenPersistenceHelper.sha256Hex(storedCode);
        EmailVerificationToken evt = EmailVerificationToken.builder()
                .id(11L)
                .token(storedHash)
                .userAccount(testUser)
                .expiresAt(LocalDateTime.now().plusMinutes(10))
                .attempts(0)
                .build();

        when(userAccountRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));
        when(tokenRepository.findActiveByUserIdOrderByIdDesc(1L)).thenReturn(List.of(evt));
        when(tokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                () -> service.verifyByCode("test@example.com", "999999"));

        assertEquals(1, evt.getAttempts(), "attempts debe incrementarse a 1 (protección brute-force interna intacta)");
        // SEC-01 fix (2026-05-17): el mensaje user-facing NO menciona "intentos restantes" — eso era
        // diferenciable de "email no existe" / "no hay token activo" y permitía enumeration.
        // Mensaje genérico esperado: "Código incorrecto o expirado."
        assertFalse(ex.getMessage().toLowerCase().contains("te quedan"),
                "Mensaje NO debe revelar cantidad de intentos restantes (SEC-01 anti-enum)");
        assertTrue(ex.getMessage().toLowerCase().contains("incorrecto")
                        || ex.getMessage().toLowerCase().contains("expirado"),
                "Mensaje genérico esperado");
        verify(userAccountRepository, never()).save(any());
        assertFalse(testUser.getEmailVerified());
    }

    // =========================================================
    // TEST 5: verifyByCode — 5 intentos fallidos burns the token
    // =========================================================

    @Test
    @DisplayName("verifyByCode — al 5to intento fallido: token se invalida y mensaje 'Agotaste'")
    void verifyByCode_maxAttemptsReached_burnsToken() {
        String storedCode = "111111";
        String storedHash = EmailTokenPersistenceHelper.sha256Hex(storedCode);
        EmailVerificationToken evt = EmailVerificationToken.builder()
                .id(12L)
                .token(storedHash)
                .userAccount(testUser)
                .expiresAt(LocalDateTime.now().plusMinutes(10))
                .attempts(5) // ya consumió 5 intentos
                .build();

        when(userAccountRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));
        when(tokenRepository.findActiveByUserIdOrderByIdDesc(1L)).thenReturn(List.of(evt));
        when(tokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                () -> service.verifyByCode("test@example.com", "999999"));

        assertTrue(ex.getMessage().toLowerCase().contains("agotaste"),
                "Mensaje debe indicar que agotó intentos");
        assertNotNull(evt.getUsedAt(), "Token debe quedar invalidado tras superar max attempts");
        verify(userAccountRepository, never()).save(any());
    }

    // =========================================================
    // TEST 6: verifyByCode — código expirado lanza error claro
    // =========================================================

    @Test
    @DisplayName("verifyByCode — código expirado: mensaje claro 'El código expiró'")
    void verifyByCode_expiredCode_throwsException() {
        String code = "234567";
        String codeHash = EmailTokenPersistenceHelper.sha256Hex(code);
        EmailVerificationToken evt = EmailVerificationToken.builder()
                .id(13L)
                .token(codeHash)
                .userAccount(testUser)
                .expiresAt(LocalDateTime.now().minusMinutes(5)) // ya expiró
                .attempts(0)
                .build();

        when(userAccountRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));
        when(tokenRepository.findActiveByUserIdOrderByIdDesc(1L)).thenReturn(List.of(evt));
        when(tokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                () -> service.verifyByCode("test@example.com", code));

        assertTrue(ex.getMessage().toLowerCase().contains("expiró"),
                "Mensaje debe indicar expiración");
        verify(userAccountRepository, never()).save(any());
    }

    // =========================================================
    // TEST 7: verifyByCode — formato inválido (no son 6 dígitos)
    // =========================================================

    @Test
    @DisplayName("verifyByCode — código no numérico o longitud incorrecta: rechazo inmediato")
    void verifyByCode_invalidFormat_throwsImmediate() {
        // Letters, wrong length, special chars all reject before DB lookup.
        assertThrows(InvalidEntityException.class,
                () -> service.verifyByCode("test@example.com", "abc123"));
        assertThrows(InvalidEntityException.class,
                () -> service.verifyByCode("test@example.com", "12345"));
        assertThrows(InvalidEntityException.class,
                () -> service.verifyByCode("test@example.com", "1234567"));
        assertThrows(InvalidEntityException.class,
                () -> service.verifyByCode("test@example.com", "12-345"));

        verify(userAccountRepository, never()).findByEmail(anyString());
    }

    // =========================================================
    // TEST 8: verifyByCode — usuario ya verificado es idempotente (no lanza)
    // =========================================================

    @Test
    @DisplayName("verifyByCode — SEC-01 (2026-05-17): usuario ya verificado lanza GENERIC 400 (anti-enumeration), NO 200 OK silencioso. PT-02 equalización sigue activa.")
    void verifyByCode_alreadyVerified_throwsGenericAntiEnum() {
        // SEC-01 fix (2026-05-17): el camino "ya verificado" ANTES devolvía 200 OK silent. Eso era
        // distinguible de "código incorrecto" (400) y "email no existe" (400) — el atacante podía
        // probar (email, código random) y observar 200 vs 400 para enumerar emails verificados.
        // Ahora devuelve el MISMO error 400 genérico que las otras ramas.
        testUser.setEmailVerified(true);
        when(userAccountRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));
        // PT-02 (2026-05-17) sigue activa: equalización dispara findActiveByUserIdOrderByIdDesc(-1L)
        // como DB-read no-op para igualar la latencia del path crítico.
        when(tokenRepository.findActiveByUserIdOrderByIdDesc(-1L)).thenReturn(List.of());

        InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                () -> service.verifyByCode("test@example.com", "123456"));

        // Mensaje GENÉRICO — sin filtrar "ya verificado" / "ya existe la cuenta".
        assertFalse(ex.getMessage().toLowerCase().contains("ya verificado"),
                "Mensaje NO debe revelar que la cuenta ya está verificada (anti-enum)");
        assertFalse(ex.getMessage().toLowerCase().contains("existe"),
                "Mensaje NO debe revelar existencia de la cuenta");
        assertTrue(ex.getMessage().toLowerCase().contains("incorrecto")
                        || ex.getMessage().toLowerCase().contains("expirado"),
                "Mensaje genérico esperado: 'Código incorrecto o expirado.'");

        // Estado del usuario NO debe mutar.
        verify(userAccountRepository, never()).save(any());
        // Business-logic lookup for THE USER's tokens must NOT fire on this branch.
        verify(tokenRepository, never()).findActiveByUserIdOrderByIdDesc(eq(1L));
        // Equalization probe MUST fire (PT-02 fix sigue activo en esta rama).
        verify(tokenRepository).findActiveByUserIdOrderByIdDesc(-1L);
    }

    // =========================================================
    // TEST 9: verifyByCode — email desconocido: error genérico (anti-enumeration)
    // =========================================================

    @Test
    @DisplayName("verifyByCode — email no existe: mensaje genérico (anti-enumeration)")
    void verifyByCode_unknownEmail_genericError() {
        when(userAccountRepository.findByEmail("unknown@test.com")).thenReturn(Optional.empty());
        // PT-02 equalización: la rama "email no existe" invoca findActiveByUserIdOrderByIdDesc(-1L)
        // como DB-read no-op para igualar la latencia del path crítico. Mock vacío.
        when(tokenRepository.findActiveByUserIdOrderByIdDesc(-1L)).thenReturn(List.of());

        InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                () -> service.verifyByCode("unknown@test.com", "123456"));

        // Mensaje genérico — NO "email no encontrado" (eso filtraría existencia).
        assertFalse(ex.getMessage().toLowerCase().contains("no encontrado"),
                "Mensaje no debe revelar si el email existe (anti-enumeration)");
    }

    // =========================================================
    // TEST 10: verifyEmail (legacy link) — siempre rechaza con 410-like exception
    // =========================================================

    @Test
    @DisplayName("verifyEmail (legacy link) — siempre lanza InvalidEntityException con mensaje 'deprecado'")
    void verifyEmail_legacy_alwaysThrows() {
        InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                () -> service.verifyEmail("any-token"));
        assertTrue(ex.getMessage().toLowerCase().contains("deprec")
                || ex.getMessage().toLowerCase().contains("código"),
                "Mensaje legacy debe indicar deprecación + redirigir a flow de código");
    }

    // =========================================================
    // TEST 11: resendVerification — happy path
    // =========================================================

    @Test
    @DisplayName("resendVerification — usuario válido sin cooldown: reenvía email correctamente")
    void resendVerification_validUser_sendsEmail() throws Exception {
        when(userAccountRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));
        // No active tokens → no cooldown check needed → proceeds to hourly rate check
        when(tokenRepository.findActiveByUserIdOrderByIdDesc(1L)).thenReturn(List.of());
        when(tokenRepository.countByUserAccountIdAndCreatedAtAfter(eq(1L), any())).thenReturn(1L);

        when(tokenPersistenceHelper.createAndPersist(testUser)).thenReturn("654321");
        MimeMessage mockMime = mock(MimeMessage.class);
        when(mailSender.createMimeMessage()).thenReturn(mockMime);

        service.resendVerification("test@example.com");

        verify(tokenPersistenceHelper).createAndPersist(testUser);
        verify(mailSender).send(mockMime);
    }

    // =========================================================
    // TEST 12: resendVerification — cooldown 60s activo lanza error
    // =========================================================

    @Test
    @DisplayName("resendVerification — cooldown 60s activo: lanza con segundos restantes")
    void resendVerification_cooldownActive_throws() {
        EmailVerificationToken recent = EmailVerificationToken.builder()
                .id(20L)
                .token("hash")
                .userAccount(testUser)
                .expiresAt(LocalDateTime.now().plusMinutes(14))
                .lastResendAt(LocalDateTime.now().minusSeconds(20)) // 20s atrás → 40s restantes
                .attempts(0)
                .build();

        when(userAccountRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));
        when(tokenRepository.findActiveByUserIdOrderByIdDesc(1L)).thenReturn(List.of(recent));

        InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                () -> service.resendVerification("test@example.com"));

        assertTrue(ex.getMessage().toLowerCase().contains("esperá")
                || ex.getMessage().toLowerCase().contains("segundos"),
                "Mensaje debe pedir esperar X segundos");
        verify(tokenPersistenceHelper, never()).createAndPersist(any());
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    // =========================================================
    // TEST 13: resendVerification — rate limit horario excedido
    // =========================================================

    @Test
    @DisplayName("resendVerification — 3 requests/hora ya superados: lanza InvalidEntityException")
    void resendVerification_rateLimited_throwsException() {
        when(userAccountRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));
        when(tokenRepository.findActiveByUserIdOrderByIdDesc(1L)).thenReturn(List.of());
        when(tokenRepository.countByUserAccountIdAndCreatedAtAfter(eq(1L), any())).thenReturn(3L);

        InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                () -> service.resendVerification("test@example.com"));

        assertTrue(ex.getMessage().contains("Demasiados intentos"));
        verify(tokenPersistenceHelper, never()).createAndPersist(any());
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    // =========================================================
    // TEST 14: resendVerification — email desconocido es silencioso
    // =========================================================

    @Test
    @DisplayName("resendVerification — email desconocido: retorna silenciosamente (anti-enumeration)")
    void resendVerification_unknownEmail_silentNoOp() {
        when(userAccountRepository.findByEmail("unknown@test.com")).thenReturn(Optional.empty());

        assertDoesNotThrow(() -> service.resendVerification("unknown@test.com"));

        verify(tokenPersistenceHelper, never()).createAndPersist(any());
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    // =========================================================
    // TEST 15: resendVerification — usuario ya verificado es silencioso
    // =========================================================

    @Test
    @DisplayName("resendVerification — usuario ya verificado: retorna silenciosamente")
    void resendVerification_alreadyVerifiedUser_silentNoOp() {
        testUser.setEmailVerified(true);
        when(userAccountRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));

        assertDoesNotThrow(() -> service.resendVerification("test@example.com"));

        verify(tokenPersistenceHelper, never()).createAndPersist(any());
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    // =========================================================
    // TEST 16: verifyByCode — usuario con isActive=false queda activo (regression 2026-05-16)
    // =========================================================

    // =========================================================
    // TEST 17 (PT-02 — 2026-05-17): timing-equalization for verifyByCode anti-enumeration
    // =========================================================

    @Test
    @DisplayName("verifyByCode — PT-02 timing fix: email-no-existe ejecuta SHA-256 dummy + DB read no-op antes de tirar")
    void verifyByCode_emailNotFound_executesTimingEqualization() {
        // PT-02 (pentester report 2026-05-17): the "email not found" branch must perform the
        // same workload as the wrong-code branch (SHA-256 + 1 extra DB read) before throwing,
        // so an attacker cannot enumerate registered emails via timing differential.
        // We verify by observing the call to the equalization probe (userId=-1 query) which
        // ONLY exists in the equalization helper, not in any business path. Mock returns
        // empty list so the call is a no-op semantically but counts against verify().
        when(userAccountRepository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());
        when(tokenRepository.findActiveByUserIdOrderByIdDesc(-1L)).thenReturn(List.of());

        InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                () -> service.verifyByCode("nobody@example.com", "123456"));

        // Generic error message (anti-enumeration) — same as wrong-code branch.
        assertFalse(ex.getMessage().toLowerCase().contains("no encontrado"),
                "Mensaje debe ser genérico (anti-enumeration)");
        // Crucial: the equalization probe MUST have been invoked. If not, the branch is faster
        // than the wrong-code path and PT-02 is still exploitable.
        verify(tokenRepository).findActiveByUserIdOrderByIdDesc(-1L);
    }

    @Test
    @DisplayName("verifyByCode — PT-02 timing fix: usuario ya verificado SIGUE ejecutando equalización antes del throw genérico (SEC-01 2026-05-17 cambió throw, NO eliminó equalización)")
    void verifyByCode_alreadyVerified_executesTimingEqualization() {
        // PT-02 (timing-equalization): la rama "ya verificado" todavía necesita ejecutar el SHA-256
        // dummy + DB read no-op antes de devolver el error — sin esto, un atacante podría
        // distinguir "email registrado + verificado" (timing rápido) de "código mal" (timing
        // SHA-256 + UPDATE) aun con el throw genérico de SEC-01 (mismo mensaje).
        // SEC-01 (2026-05-17): el branch ahora lanza InvalidEntityException en vez de retornar
        // — la equalización sigue activa, solo cambia el outcome.
        testUser.setEmailVerified(true);
        when(userAccountRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));
        when(tokenRepository.findActiveByUserIdOrderByIdDesc(-1L)).thenReturn(List.of());

        assertThrows(InvalidEntityException.class,
                () -> service.verifyByCode("test@example.com", "123456"));

        // Equalization probe MUST have been invoked even on the SEC-01-thrown path.
        verify(tokenRepository).findActiveByUserIdOrderByIdDesc(-1L);
        // And the business-path query for active tokens MUST NOT have been invoked (this branch
        // doesn't need it semantically — it would be a separate side-channel if it ran).
        verify(tokenRepository, never()).findActiveByUserIdOrderByIdDesc(eq(1L));
    }

    @Test
    @DisplayName("verifyByCode — PT-02 timing fix: rama 'sin token activo' ejecuta SHA-256 dummy (no doble DB read)")
    void verifyByCode_noActiveToken_executesHashOnlyEqualization() {
        // For branches that already performed both DB reads (findByEmail + findActiveByUserId
        // with the real userId), only the SHA-256 dummy is needed — adding another DB read
        // would OVER-equalize and make this branch SLOWER than the wrong-code branch,
        // re-opening the side-channel in inverse. The equalizeVerifyByCodeTimingHashOnly()
        // helper deliberately omits the userId=-1 probe.
        when(userAccountRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));
        when(tokenRepository.findActiveByUserIdOrderByIdDesc(1L)).thenReturn(List.of());

        InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                () -> service.verifyByCode("test@example.com", "123456"));

        assertTrue(ex.getMessage().toLowerCase().contains("incorrecto")
                        || ex.getMessage().toLowerCase().contains("expirado"),
                "Mensaje genérico esperado");
        // userId=-1 probe MUST NOT fire here (branch already did the userId=1 lookup).
        verify(tokenRepository, never()).findActiveByUserIdOrderByIdDesc(-1L);
        // userId=1 lookup DID fire as part of business logic.
        verify(tokenRepository).findActiveByUserIdOrderByIdDesc(1L);
    }

    // =========================================================
    // TEST 18 (PT-02): existing happy-path remains intact (no equalization probe interferes)
    // =========================================================

    @Test
    @DisplayName("verifyByCode — PT-02 timing fix: happy path NO ejecuta equalización (no overhead innecesario)")
    void verifyByCode_happyPath_skipsEqualization() {
        // The correct-code branch already executes the full critical workload — equalizing it
        // would double the work and create a different signal. Verify the userId=-1 probe is
        // never invoked on the happy path.
        String code = "555444";
        String codeHash = EmailTokenPersistenceHelper.sha256Hex(code);
        EmailVerificationToken evt = EmailVerificationToken.builder()
                .id(40L)
                .token(codeHash)
                .userAccount(testUser)
                .expiresAt(LocalDateTime.now().plusMinutes(10))
                .attempts(0)
                .build();

        when(userAccountRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));
        when(tokenRepository.findActiveByUserIdOrderByIdDesc(1L)).thenReturn(List.of(evt));
        when(userAccountRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(tokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(cacheManager.getCache("userAccounts")).thenReturn(userAccountsCache);
        when(cacheManager.getCache("userActiveStatus")).thenReturn(userActiveStatusCache);

        service.verifyByCode("test@example.com", code);

        verify(tokenRepository, never()).findActiveByUserIdOrderByIdDesc(-1L);
        assertTrue(testUser.getEmailVerified());
    }

    @Test
    @DisplayName("verifyByCode — usuario con isActive=false: queda isActive=true (regression fix)")
    void verifyByCode_inactiveUser_setsActiveTrue() {
        testUser.setIsActive(false);
        assertFalse(testUser.getIsActive(), "Precondición");

        String code = "987654";
        String codeHash = EmailTokenPersistenceHelper.sha256Hex(code);
        EmailVerificationToken evt = EmailVerificationToken.builder()
                .id(30L)
                .token(codeHash)
                .userAccount(testUser)
                .expiresAt(LocalDateTime.now().plusMinutes(10))
                .attempts(0)
                .build();

        when(userAccountRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));
        when(tokenRepository.findActiveByUserIdOrderByIdDesc(1L)).thenReturn(List.of(evt));
        when(userAccountRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(tokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(cacheManager.getCache("userAccounts")).thenReturn(userAccountsCache);
        when(cacheManager.getCache("userActiveStatus")).thenReturn(userActiveStatusCache);

        service.verifyByCode("test@example.com", code);

        assertTrue(testUser.getIsActive(),
                "isActive debe ser true después de verificar — sin este fix → 401 post-login");
        assertTrue(testUser.getEmailVerified());
        verify(userActiveStatusCache).evict(testUser.getId());
        verify(userAccountsCache).evict(testUser.getId());
    }

    // =========================================================
    // TEST 19 (SEC-02 — 2026-05-17): verifyByCode normaliza Gmail (dots + plus-addressing)
    // =========================================================

    @Test
    @DisplayName("verifyByCode — SEC-02 (2026-05-17): plus-addressing y dots de Gmail normalizan a la cuenta real")
    void verifyByCode_gmailPlusAddressing_normalizesToCanonical() {
        // SEC-02: la cuenta fue persistida con email canonical "juan@gmail.com" (UserRegistrationStrategy
        // y registerOwner ahora normalizan ANTES de save). Si el usuario intenta verificar con la
        // variante "j.u.a.n+tag@gmail.com", debemos resolver al MISMO row de UserAccount.
        UserAccount gmailUser = UserAccount.builder()
                .id(99L)
                .email("juan@gmail.com")
                .fullName("Juan")
                .passwordHash("hash")
                .isActive(true)
                .emailVerified(false)
                .build();

        String code = "777888";
        String codeHash = EmailTokenPersistenceHelper.sha256Hex(code);
        EmailVerificationToken evt = EmailVerificationToken.builder()
                .id(50L)
                .token(codeHash)
                .userAccount(gmailUser)
                .expiresAt(LocalDateTime.now().plusMinutes(10))
                .attempts(0)
                .build();

        // El service debe normalizar "j.u.a.n+tag@gmail.com" → "juan@gmail.com" antes de findByEmail.
        // Si NO normaliza, el mock no matchea y devuelve empty → falso negativo.
        when(userAccountRepository.findByEmail("juan@gmail.com")).thenReturn(Optional.of(gmailUser));
        when(tokenRepository.findActiveByUserIdOrderByIdDesc(99L)).thenReturn(List.of(evt));
        when(userAccountRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(tokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(cacheManager.getCache("userAccounts")).thenReturn(userAccountsCache);
        when(cacheManager.getCache("userActiveStatus")).thenReturn(userActiveStatusCache);

        // Act: usuario tipea variant con dots + plus-addressing
        service.verifyByCode("j.u.a.n+tag@gmail.com", code);

        // Assert: verifica que normalize hizo matching contra "juan@gmail.com" y el flujo completó
        assertTrue(gmailUser.getEmailVerified(),
                "Variante con dots + plus debe resolver al mismo UserAccount canonical");
        // El lookup contra "juan@gmail.com" debió ejecutarse — si no, el normalize falló.
        verify(userAccountRepository).findByEmail("juan@gmail.com");
    }

    @Test
    @DisplayName("resendVerification — SEC-02 (2026-05-17): plus-addressing NO bypass del cooldown 60s")
    void resendVerification_gmailPlusAddressing_appliesCooldownToCanonical() {
        // Antes del fix, atacante podía mandar resend a juan+1@, juan+2@, juan+3@... y cada uno
        // pasaba findByEmail por su variante → cooldown 60s NO aplicaba entre ellos → flood SMTP.
        // Ahora normalize colapsa todos a "juan@gmail.com" → mismo UserAccount → mismo cooldown.
        UserAccount gmailUser = UserAccount.builder()
                .id(99L)
                .email("juan@gmail.com")
                .fullName("Juan")
                .passwordHash("hash")
                .isActive(true)
                .emailVerified(false)
                .build();

        // Token reciente: lastResendAt hace 10s → cooldown activo (40s restantes)
        EmailVerificationToken recent = EmailVerificationToken.builder()
                .id(60L)
                .token("hash")
                .userAccount(gmailUser)
                .expiresAt(LocalDateTime.now().plusMinutes(14))
                .lastResendAt(LocalDateTime.now().minusSeconds(10))
                .attempts(0)
                .build();

        // Lookup contra el email NORMALIZADO debe encontrar al usuario.
        when(userAccountRepository.findByEmail("juan@gmail.com")).thenReturn(Optional.of(gmailUser));
        when(tokenRepository.findActiveByUserIdOrderByIdDesc(99L)).thenReturn(List.of(recent));

        // Act: atacante intenta bypass con plus-tag distinto
        InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                () -> service.resendVerification("j.u.a.n+attack@gmail.com"));

        // Assert: cooldown SÍ aplicó — el plus-tag NO permitió bypass
        assertTrue(ex.getMessage().toLowerCase().contains("esperá")
                        || ex.getMessage().toLowerCase().contains("segundos"),
                "Cooldown 60s debe aplicar al mismo UserAccount canonical aunque entre con plus-tag");
        // Verifica que el normalize hizo la magia: lookup contra "juan@gmail.com", NO "j.u.a.n+attack@gmail.com"
        verify(userAccountRepository).findByEmail("juan@gmail.com");
        verify(mailSender, never()).send(any(MimeMessage.class));
    }
}
