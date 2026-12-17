package com.vinda.vinda.config;

import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.*;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Seed data para desarrollo y E2E tests.
 * Se activa con vinda.seed.enabled=true (default: false).
 *
 * Incluye: usuarios (owner/client/prof), empresa Clinica Demo A+B (isActive=true, description → GET /public/companies),
 * asignaciones con un profesional scheduleOnly=true (Owner Alpha en empresa A) para E2E employee-schedules,
 * ProfessionalService + ProfessionalSchedule (L–V 9–17) para slots (appointment-lifecycle),
 * appointments para mañana y próxima semana (AVAILABLE + CONFIRMED/COMPLETED),
 * ChatConfig por empresa (chat habilitado), una ChatRoom con 2 mensajes (cliente + owner) para E2E chat.
 *
 * Idempotente por entidad: cada registro se crea solo si no existe.
 * Seguro de correr múltiples veces contra la misma DB.
 */
@Slf4j
@Component
@Profile("!prod")
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    private final UserAccountRepository userAccountRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final CompanyRepository companyRepository;
    private final BranchRepository branchRepository;
    private final RoomRepository roomRepository;
    private final ServiceRepository serviceRepository;
    private final ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;
    private final ProfessionalRoomAssignmentRepository professionalRoomAssignmentRepository;
    private final UserRoleAssignmentRepository userRoleAssignmentRepository;
    private final AppointmentRepository appointmentRepository;
    private final ProfessionalServiceRepository professionalServiceRepository;
    private final ProfessionalScheduleRepository professionalScheduleRepository;
    private final ChatConfigRepository chatConfigRepository;
    private final ChatRoomRepository chatRoomRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final VindaFAQCategoryRepository vindaFAQCategoryRepository;
    private final VindaFAQRepository vindaFAQRepository;
    private final ProfessionalSchedulePermissionRepository schedulePermissionRepository;
    private final PasswordEncoder passwordEncoder;
    private final Environment environment;

    @Value("${vinda.seed.enabled:false}")
    private boolean seedEnabled;

    @Override
    public void run(String... args) {
        // SEC-01: Hard block — DataSeeder NEVER runs in production, regardless of property value
        if (Arrays.asList(environment.getActiveProfiles()).contains("prod")) {
            log.warn("[DataSeeder] BLOCKED — DataSeeder is disabled in production profile. " +
                     "Remove vinda.seed.enabled=true from prod config if present.");
            return;
        }

        if (!seedEnabled) {
            return;
        }

        log.info("[DataSeeder] Verificando datos seed...");

        // FAQ seeding runs independently (not blocked by company seed errors).
        // Admin seeding is handled by AdminSeeder (Order 0) which runs in all profiles.
        try {
            ensureVindaPlatformFaqs();
        } catch (Exception e) {
            log.error("[DataSeeder] Error en FAQ seed: {}", e.getMessage());
        }

        try {
            runSeed();
        } catch (Exception e) {
            log.error("[DataSeeder] Error en seed (la aplicación sigue en marcha): {}", e.getMessage());
            if (e.getCause() != null) {
                log.error("[DataSeeder] Causa: {}", e.getCause().getMessage());
            }
        }
    }

    private void runSeed() {
        // ──── 1. Usuarios E2E (owner@gmail.com, test@gmail.com, prof@gmail.com) ────
        // Refactor 2026-04-27: post-refactor TODOS los usuarios reales son AccountRole.USER.
        // El acceso a endpoints IS_OWNER / IS_PROFESSIONAL ya NO depende del AccountRole — depende
        // del UserRoleAssignment (creado por createOwnerOfCompany / asignación profesional).
        // Solo ADMIN (vindaappteam@gmail.com) tiene AccountRole.ADMIN, y eso lo hace AdminSeeder.
        UserAccount ownerUser = getOrCreate("owner@gmail.com", "Coco1010", "Owner E2E", AccountRole.USER);
        UserAccount testClientUser = getOrCreate("test@gmail.com", "Coco1010", "Cliente E2E", AccountRole.USER);
        UserAccount profUser = getOrCreate("prof@gmail.com", "Coco1010", "Dr. Profesional E2E", AccountRole.USER);

        // ── Normalize global roles (idempotent) ──
        // Refactor 2026-04-27: ya no hace falta "promover" a OWNER/PROFESSIONAL en el AccountRole —
        // basta con asegurar AccountRole.USER (default). El UserRoleAssignment intra-empresa
        // se crea más abajo cuando se crea la Company.
        ensureUserAccountRole(ownerUser);
        ensureUserAccountRole(profUser);

        // ──── 2. Clientes adicionales ────
        UserAccount clientUserA = getOrCreate("cliente_a@test.com", "Test1234!", "Cliente A Test", AccountRole.USER);
        UserAccount clientUserB = getOrCreate("cliente_b@test.com", "Test1234!", "Cliente B Test", AccountRole.USER);

        // ──── 3. ClientProfiles ────
        ClientProfile clientA = getOrCreateClientProfile(clientUserA, "+5491100001111");
        ClientProfile clientB = getOrCreateClientProfile(clientUserB, "+5491100002222");
        getOrCreateClientProfile(testClientUser, "+5491100000000");

        // ──── 4. ProfessionalProfile + ClientProfile para login ────
        ProfessionalProfile professional = getOrCreateProfProfile(profUser);
        getOrCreateClientProfile(profUser, "+5491100003333");

        // ──── 5. Empresa (owner siempre owner@gmail.com para E2E) ────
        // Primary lookup: by owner (unique constraint). Fallback: by name.
        // This avoids DataIntegrityViolationException when a previous E2E run left an
        // orphan company assigned to ownerUser with a different name.
        Optional<Company> existingCompany = companyRepository.findFirstByOwner(ownerUser)
                .or(() -> companyRepository.findByName("Clinica Demo A"))
                .or(() -> companyRepository.findByName("Clínica VINDA Test"));
        Company company;
        Branch branch;
        Room room;
        Service service;

        try {
        if (existingCompany.isPresent()) {
            company = existingCompany.get();
            // Normalize name without touching owner (owner is already correct — it's how we found this company)
            if (!"Clinica Demo A".equals(company.getName())) {
                company.setName("Clinica Demo A");
            }
            company.setMinProfessionalsRequired(0);
            company.setConfigurationPreset("{\"professionalsPerAppointment\":\"NONE\"}");
            if (company.getDescription() == null || company.getDescription().isBlank()) {
                company.setDescription("Clínica de demostración para E2E. Atención L–V 9–17.");
            }
            // Asegurar plan OFICINA en seed para que E2E no choque con límites
            company.setSubscriptionPlan(com.vinda.vinda.model.enums.SubscriptionPlan.OFICINA);
            companyRepository.saveAndFlush(company);
            branch = branchRepository.findByCompanyAndName(company, "Sede Central")
                    .orElseGet(() -> branchRepository.save(Branch.builder()
                            .company(company).name("Sede Central")
                            .address("Av. Test 1234, CABA").phone("+5491199998888")
                            .isActive(true).build()));
            room = roomRepository.findByBranchAndName(branch, "Consultorio 1")
                    .orElseGet(() -> roomRepository.save(Room.builder()
                            .branch(branch).name("Consultorio 1").capacity(1).isActive(true).build()));
            service = serviceRepository.findByCompanyAndName(company, "Consulta General")
                    .orElseGet(() -> {
                        Service s = Service.builder()
                                .company(company).name("Consulta General")
                                .description("Consulta médica general de 30 minutos")
                                .durationMinutes(30).isActive(true).build();
                        // Precio ARS para el seeder de demo (CEO Q8=B, 2026-05-10).
                        s.getPrices().add(ServicePrice.builder().service(s)
                                .currency("ARS").amount(java.math.BigDecimal.valueOf(5000)).active(true).build());
                        return serviceRepository.save(s);
                    });
            log.info("[DataSeeder] Empresa A existía (id={}), normalizada a 'Clinica Demo A'", company.getId());
        } else {
            company = companyRepository.save(Company.builder()
                    .owner(ownerUser).name("Clinica Demo A")
                    .legalName("VINDA Test SRL").taxId("30-12345678-9")
                    .description("Clínica de demostración para E2E. Atención L–V 9–17.")
                    .isActive(true)
                    .minProfessionalsRequired(0)
                    .configurationPreset("{\"professionalsPerAppointment\":\"NONE\"}")
                    .subscriptionPlan(com.vinda.vinda.model.enums.SubscriptionPlan.OFICINA)
                    .build());

            branch = branchRepository.save(Branch.builder()
                    .company(company).name("Sede Central")
                    .address("Av. Test 1234, CABA").phone("+5491199998888")
                    .isActive(true).build());

            company.setDefaultBranch(branch);
            companyRepository.save(company);

            room = roomRepository.save(Room.builder()
                    .branch(branch).name("Consultorio 1").capacity(1).isActive(true).build());

            {
                // Precio ARS para el seeder de demo (CEO Q8=B, 2026-05-10).
                Service s = Service.builder()
                        .company(company).name("Consulta General")
                        .description("Consulta médica general de 30 minutos")
                        .durationMinutes(30).isActive(true).build();
                s.getPrices().add(ServicePrice.builder().service(s)
                        .currency("ARS").amount(java.math.BigDecimal.valueOf(5000)).active(true).build());
                service = serviceRepository.save(s);
            }

            log.info("[DataSeeder] Empresa A creada: company={}, branch={}, room={}, service={}",
                    company.getId(), branch.getId(), room.getId(), service.getId());
        }
        } catch (DataIntegrityViolationException e) {
            log.error("[DataSeeder] Constraint violation al crear/actualizar Empresa A — abortando seed de empresa: {}", e.getMessage());
            return;
        }

        // ──── 7. Asignaciones (idempotentes) ────
        ensureOwnerRole(ownerUser, company);
        ensureProfAssignment(professional, company, room, ownerUser, false);

        // allowsFullManagement=true so that slot generation via API creates AVAILABLE (not PENDING_PROFESSIONAL_APPROVAL).
        // Without this, E2E Strategy 3 (generate slots at runtime) produces unusable PENDING slots.
        ensureSchedulePermission(professional, company, true);

        // Profesional con servicio asignado + horarios → GET availability/branch/... devuelve slots (E2E appointment-lifecycle).
        ensureProfessionalService(professional, service, ownerUser);
        ensureProfessionalSchedules(professional, company, branch, room, LocalTime.of(9, 0), LocalTime.of(17, 0));

        // ──── 7b. Profesional "Owner Alpha" en 2 empresas (E2E TEST-3-03 ITINERANT) ────
        // En empresa A: scheduleOnly=true para E2E employee-schedules (listar/toggle scheduleOnly).
        // owner_id en companies es UNIQUE → Company B debe tener otro owner.
        // Refactor 2026-04-27: USER global; OWNER/PROFESSIONAL intra-empresa via UserRoleAssignment más abajo.
        UserAccount ownerBUser = getOrCreate("owner_b@test.com", "Test1234!", "Owner Beta", AccountRole.USER);
        UserAccount ownerAlphaUser = getOrCreate("owner_a@test.com", "Test1234!", "Owner Alpha", AccountRole.USER);
        ProfessionalProfile ownerAlphaProf = getOrCreateProfProfile(ownerAlphaUser);
        ensureProfAssignment(ownerAlphaProf, company, room, ownerUser, true);

        // Primary lookup for B: by owner (unique constraint), fallback by name
        Optional<Company> existingCompanyB = companyRepository.findFirstByOwner(ownerBUser)
                .or(() -> companyRepository.findByName("Clinica Demo B"));
        Company companyB;
        Branch branchB;
        Room roomB;
        if (existingCompanyB.isPresent()) {
            companyB = existingCompanyB.get();
            // Normalize name without touching owner (owner is already correct — it's how we found this company)
            if (!"Clinica Demo B".equals(companyB.getName())) {
                companyB.setName("Clinica Demo B");
            }
            if (companyB.getDescription() == null || companyB.getDescription().isBlank()) {
                companyB.setDescription("Segunda sede de demostración E2E.");
            }
            companyB.setSubscriptionPlan(com.vinda.vinda.model.enums.SubscriptionPlan.OFICINA);
            final Company companyBForLambda = companyB;
            branchB = branchRepository.findByCompanyAndName(companyB, "Sede Central")
                    .orElseGet(() -> branchRepository.save(Branch.builder()
                            .company(companyBForLambda).name("Sede Central").address("Av. Santa Fe 5678, CABA").phone("+5491199997777")
                            .isActive(true).build()));
            if (branch != null && branch.getId().equals(branchB.getId())) {
                branchB = branchRepository.save(Branch.builder()
                        .company(companyB).name("Sede Central").address("Av. Santa Fe 5678, CABA").phone("+5491199997777")
                        .isActive(true).build());
            }
            companyB.setDefaultBranch(null);
            companyRepository.saveAndFlush(companyB);
            if (existingCompany.isPresent()) {
                company.setDefaultBranch(branch);
                companyRepository.saveAndFlush(company);
            }
            companyB.setDefaultBranch(branchB);
            companyRepository.saveAndFlush(companyB);
            final Branch branchBRef = branchB;
            roomB = roomRepository.findByBranchAndName(branchBRef, "Consultorio 1")
                    .orElseGet(() -> roomRepository.save(Room.builder()
                            .branch(branchBRef).name("Consultorio 1").capacity(1).isActive(true).build()));
        } else {
            companyB = companyRepository.save(Company.builder()
                    .owner(ownerBUser).name("Clinica Demo B")
                    .legalName("Clinica Demo B SRL").taxId("30-87654321-1")
                    .description("Segunda sede de demostración E2E.")
                    .isActive(true)
                    .subscriptionPlan(com.vinda.vinda.model.enums.SubscriptionPlan.OFICINA)
                    .build());
            branchB = branchRepository.save(Branch.builder()
                    .company(companyB).name("Sede Central").address("Av. Santa Fe 5678, CABA").phone("+5491199997777")
                    .isActive(true).build());
            companyB.setDefaultBranch(branchB);
            companyRepository.save(companyB);
            roomB = roomRepository.save(Room.builder()
                    .branch(branchB).name("Consultorio 1").capacity(1).isActive(true).build());
        }
        ensureOwnerRole(ownerBUser, companyB);
        ensureProfAssignment(ownerAlphaProf, companyB, roomB, ownerBUser, false);

        if (existingCompany.isPresent()) {
            company.setDefaultBranch(branch);
            companyRepository.saveAndFlush(company);
        }

        // ──── 8. Appointments ────
        // First: ensure ALL professionals in ALL companies accessible by owner have allowsFullManagement=true.
        // This ensures slot generation creates AVAILABLE (not PENDING_PROFESSIONAL_APPROVAL) appointments.
        fixAllSchedulePermissions(ownerUser);

        // Clean up stale PENDING_PROFESSIONAL_APPROVAL slots from ALL rooms accessible by owner.
        // Previous cleanup only targeted one room; this ensures ALL legacy rooms are clean.
        cleanupAllPendingApprovalSlots(company);

        long existingApts = appointmentRepository.countByCompany(company);
        if (existingApts == 0) {
            createSeedAppointments(company, branch, room, professional, service, clientA);
            log.info("[DataSeeder] Appointments creados");
        } else {
            // Even if appointments exist, ensure there are AVAILABLE future slots for E2E tests.
            // Tests consume AVAILABLE slots; this guarantees idempotent re-seeding of availability.
            // Search window: 205 days (matches createSeedAppointments which creates up to day 200).
            LocalDate tomorrow = LocalDate.now().plusDays(1);
            LocalDate in205days = LocalDate.now().plusDays(205);
            long availableFuture = appointmentRepository.countByCompanyAndStatusAndDateBetween(
                    company.getId(), AppointmentStatus.AVAILABLE, tomorrow, in205days, null);
            if (availableFuture < 200) {
                log.info("[DataSeeder] Only {} AVAILABLE future slots found (need 200+) — purging consumed slots and re-seeding", availableFuture);
                // Purge all AVAILABLE future slots for this room before re-seeding to avoid activeSlotKey conflicts.
                // CONFIRMED/BOOKED slots are preserved — they represent real test state.
                appointmentRepository.deleteAvailableFutureByRoom(room.getId(), tomorrow);
                log.info("[DataSeeder] Purged AVAILABLE future slots from room {} for clean re-seed", room.getId());
                createSeedAppointments(company, branch, room, professional, service, clientA);
                log.info("[DataSeeder] Re-seed appointments completado");
            } else {
                log.info("[DataSeeder] Ya existen {} appointments ({} AVAILABLE futuros) para la empresa, saltando",
                         existingApts, availableFuture);
            }
        }

        // ──── 9. ChatConfig (chat habilitado) y sala con mensajes para E2E ────
        ensureChatConfig(company);
        ensureChatConfig(companyB);
        ensureSeedChatRoom(branch, clientA, ownerUser);

        log.info("[DataSeeder] Seed completado.");
    }

    /** FAQs ayuda pública; idempotente por (translationKey, locale). */
    private void ensureVindaPlatformFaqs() {
        Map<String, VindaFAQCategory> catBySlug = new HashMap<>();
        for (VindaPlatformFaqSeedData.CategoryDef def : VindaPlatformFaqSeedData.CATEGORIES) {
            VindaFAQCategory c = vindaFAQCategoryRepository.findBySlug(def.slug())
                    .orElseGet(() -> vindaFAQCategoryRepository.save(VindaFAQCategory.builder()
                            .slug(def.slug())
                            .nameEs(def.nameEs())
                            .nameEn(def.nameEn())
                            .displayOrder(def.order())
                            .isActive(true)
                            .build()));
            catBySlug.put(def.slug(), c);
        }
        for (VindaPlatformFaqSeedData.FaqDef fd : VindaPlatformFaqSeedData.FAQS) {
            VindaFAQCategory cat = catBySlug.get(fd.categorySlug());
            if (cat == null) {
                continue;
            }
            saveVindaFaqIfMissing(cat, fd.key(), fd.order(), "es", fd.qEs(), fd.aEs());
            saveVindaFaqIfMissing(cat, fd.key(), fd.order(), "en", fd.qEn(), fd.aEn());
        }
        log.info("[DataSeeder] FAQ plataforma VINDA verificadas/insertadas");
    }

    private void saveVindaFaqIfMissing(VindaFAQCategory cat, String key, int order, String locale, String question, String answer) {
        boolean exists = vindaFAQRepository.findByTranslationKey(key).stream()
                .anyMatch(f -> locale.equals(f.getLocale()));
        if (exists) {
            return;
        }
        vindaFAQRepository.save(VindaFAQ.builder()
                .category(cat)
                .translationKey(key)
                .locale(locale)
                .question(question)
                .answer(answer)
                .displayOrder(order)
                .isActive(true)
                .build());
    }

    private UserAccount getOrCreate(String email, String password, String fullName, AccountRole role) {
        return userAccountRepository.findByEmail(email).orElseGet(() -> {
            log.info("[DataSeeder] Creando usuario: {} ({})", email, role);
            return userAccountRepository.save(UserAccount.builder()
                    .email(email)
                    .passwordHash(passwordEncoder.encode(password))
                    .fullName(fullName)
                    .role(role)
                    .isActive(true)
                    .emailVerified(true)
                    .emailVerifiedAt(LocalDateTime.now())
                    .build());
        });
    }

    /**
     * Refactor 2026-04-27: normaliza el AccountRole global a USER (idempotente). Reemplaza
     * los ex-helpers migrateToClientRole / ensureProfessionalRole / ensureOwnerGlobalRole
     * que dependían de los valores eliminados CLIENT/PROFESSIONAL/OWNER del enum UserRole.
     *
     * Post-refactor todos los usuarios E2E son AccountRole.USER. El acceso a endpoints
     * IS_OWNER / IS_PROFESSIONAL se valida via UserRoleAssignment + AccountRoleChecker SpEL,
     * no via Spring authority flat.
     */
    private void ensureUserAccountRole(UserAccount user) {
        if (user.getRole() != AccountRole.USER) {
            log.info("[DataSeeder] Normalizing global role {} → USER for user: {}",
                    user.getRole(), PiiMaskUtil.maskEmail(user.getEmail()));
            user.setRole(AccountRole.USER);
            userAccountRepository.save(user);
        }
    }

    private ClientProfile getOrCreateClientProfile(UserAccount user, String phone) {
        return clientProfileRepository.findByUserAccount(user).orElseGet(() ->
                clientProfileRepository.save(ClientProfile.builder()
                        .userAccount(user).fullName(user.getFullName()).phone(phone).build()));
    }

    private ProfessionalProfile getOrCreateProfProfile(UserAccount user) {
        return professionalProfileRepository.findByUserAccount(user).orElseGet(() ->
                professionalProfileRepository.save(ProfessionalProfile.builder()
                        .userAccount(user).fullName(user.getFullName())
                        .bio("Profesional de prueba para tests E2E").build()));
    }

    private void ensureOwnerRole(UserAccount owner, Company company) {
        boolean exists = userRoleAssignmentRepository
                .findByUserAccountAndCompanyAndRole(owner, company, UserRole.OWNER).isPresent();
        if (!exists) {
            userRoleAssignmentRepository.save(UserRoleAssignment.builder()
                    .userAccount(owner).company(company).role(UserRole.OWNER).isActive(true).build());
        }
    }

    private void ensureProfAssignment(ProfessionalProfile prof, Company company, Room room, UserAccount owner) {
        ensureProfAssignment(prof, company, room, owner, false);
    }

    private void ensureProfAssignment(ProfessionalProfile prof, Company company, Room room, UserAccount owner, boolean scheduleOnly) {
        var assignments = professionalCompanyAssignmentRepository.findByProfessionalAndIsActiveTrue(prof);
        Optional<ProfessionalCompanyAssignment> existing = assignments.stream()
                .filter(a -> a.getCompany().getId().equals(company.getId()))
                .findFirst();
        if (existing.isEmpty()) {
            professionalCompanyAssignmentRepository.save(ProfessionalCompanyAssignment.builder()
                    .professional(prof).company(company).role(UserRole.PROFESSIONAL)
                    .isActive(true).scheduleOnly(scheduleOnly).build());
        } else {
            ProfessionalCompanyAssignment a = existing.get();
            if (!a.getScheduleOnly().equals(scheduleOnly)) {
                a.setScheduleOnly(scheduleOnly);
                professionalCompanyAssignmentRepository.save(a);
            }
        }
        if (professionalRoomAssignmentRepository.findByProfessionalAndRoom(prof, room).isEmpty()) {
            professionalRoomAssignmentRepository.save(ProfessionalRoomAssignment.builder()
                    .professional(prof).room(room).assignedBy(owner).build());
        }
    }

    /**
     * Ensures the professional has a ProfessionalSchedulePermission for the given company.
     * When allowsFullManagement=true, slot generation via API creates AVAILABLE appointments directly
     * instead of PENDING_PROFESSIONAL_APPROVAL.
     */
    private void ensureSchedulePermission(ProfessionalProfile professional, Company company, boolean allowsFullManagement) {
        Optional<ProfessionalSchedulePermission> existing = schedulePermissionRepository
                .findByProfessionalAndCompany(professional.getId(), company.getId());
        if (existing.isPresent()) {
            ProfessionalSchedulePermission perm = existing.get();
            if (!perm.getAllowsFullManagement().equals(allowsFullManagement)) {
                perm.setAllowsFullManagement(allowsFullManagement);
                schedulePermissionRepository.save(perm);
                log.info("[DataSeeder] SchedulePermission actualizado: prof={}, company={}, allowsFullManagement={}",
                        professional.getId(), company.getId(), allowsFullManagement);
            }
        } else {
            // Find the ProfessionalCompanyAssignment for this professional+company
            var assignments = professionalCompanyAssignmentRepository.findByProfessionalAndIsActiveTrue(professional);
            Optional<ProfessionalCompanyAssignment> assignment = assignments.stream()
                    .filter(a -> a.getCompany().getId().equals(company.getId()))
                    .findFirst();
            if (assignment.isPresent()) {
                schedulePermissionRepository.save(ProfessionalSchedulePermission.builder()
                        .assignment(assignment.get())
                        .allowsFullManagement(allowsFullManagement)
                        .build());
                log.info("[DataSeeder] SchedulePermission creado: prof={}, company={}, allowsFullManagement={}",
                        professional.getId(), company.getId(), allowsFullManagement);
            } else {
                log.warn("[DataSeeder] No se encontro assignment para prof={}, company={} — no se puede crear SchedulePermission",
                        professional.getId(), company.getId());
            }
        }
    }

    /**
     * Updates ALL ProfessionalSchedulePermission records to allowsFullManagement=true,
     * AND creates missing permission records for any ProfessionalCompanyAssignment that doesn't have one.
     * This ensures slot generation always creates AVAILABLE appointments in dev/test.
     * Only runs in dev profile (blocked by SEC-01 in prod).
     */
    @SuppressWarnings("unused")
    private void fixAllSchedulePermissions(UserAccount owner) {
        // Step 1: Update existing permissions
        List<ProfessionalSchedulePermission> allPermissions = schedulePermissionRepository.findAll();
        int updated = 0;
        for (ProfessionalSchedulePermission perm : allPermissions) {
            if (!Boolean.TRUE.equals(perm.getAllowsFullManagement())) {
                perm.setAllowsFullManagement(true);
                schedulePermissionRepository.save(perm);
                updated++;
            }
        }

        // Step 2: Create missing permissions for assignments that don't have any
        List<ProfessionalCompanyAssignment> allAssignments = professionalCompanyAssignmentRepository.findAll();
        int created = 0;
        for (ProfessionalCompanyAssignment assignment : allAssignments) {
            if (!assignment.getIsActive()) continue;
            Optional<ProfessionalSchedulePermission> existingPerm = schedulePermissionRepository.findByAssignment(assignment);
            if (existingPerm.isEmpty()) {
                schedulePermissionRepository.save(ProfessionalSchedulePermission.builder()
                        .assignment(assignment)
                        .allowsFullManagement(true)
                        .build());
                created++;
            }
        }

        if (updated > 0 || created > 0) {
            log.info("[DataSeeder] SchedulePermissions: updated {} to allowsFullManagement=true, created {} new",
                    updated, created);
        }
    }

    /** Asignación servicio–profesional para que GET availability/branch/... devuelva slots (V17). */
    private void ensureProfessionalService(ProfessionalProfile professional, Service service, UserAccount assignedBy) {
        if (professionalServiceRepository.findByProfessionalAndService(professional, service).isEmpty()) {
            professionalServiceRepository.save(ProfessionalService.builder()
                    .professional(professional).service(service).assignedBy(assignedBy).isActive(true).build());
            log.info("[DataSeeder] ProfessionalService creado: prof={}, service={}", professional.getId(), service.getId());
        }
    }

    /** Horarios L–V 9–17 para que BranchAvailabilityService calcule slots en el rango de fechas E2E. */
    private void ensureProfessionalSchedules(ProfessionalProfile professional, Company company, Branch branch,
                                               Room room, LocalTime startTime, LocalTime endTime) {
        List<ProfessionalSchedule> existing = professionalScheduleRepository.findByProfessionalAndRoomAndIsActive(professional, room, true);
        if (!existing.isEmpty()) {
            return;
        }
        Weekday[] weekdays = { Weekday.MONDAY, Weekday.TUESDAY, Weekday.WEDNESDAY, Weekday.THURSDAY, Weekday.FRIDAY };
        for (Weekday w : weekdays) {
            professionalScheduleRepository.save(ProfessionalSchedule.builder()
                    .professional(professional).company(company).branch(branch).room(room)
                    .weekday(w).startTime(startTime).endTime(endTime)
                    .isActive(true).source(ScheduleSource.MANUAL).isEditable(true).build());
        }
        log.info("[DataSeeder] ProfessionalSchedule creados: prof={}, room={}, L–V {}–{}", professional.getId(), room.getId(), startTime, endTime);
    }

    /**
     * Removes PENDING_PROFESSIONAL_APPROVAL appointments from the given room.
     * These accumulate from previous E2E runs where Strategy 3 generated slots
     * before the professional had allowsFullManagement=true. They are unusable
     * ghost slots that prevent re-seeding from detecting the lack of AVAILABLE slots.
     */
    private void cleanupPendingApprovalSlots(Room room) {
        List<Appointment> roomSlots = appointmentRepository.findAvailableAppointmentsByRoomId(room.getId());
        List<Long> pendingIds = roomSlots.stream()
                .filter(a -> a.getStatus() == AppointmentStatus.PENDING_PROFESSIONAL_APPROVAL)
                .map(Appointment::getId)
                .toList();
        if (!pendingIds.isEmpty()) {
            appointmentRepository.deleteAllById(pendingIds);
            log.info("[DataSeeder] Cleaned up {} PENDING_PROFESSIONAL_APPROVAL slots from room {}",
                    pendingIds.size(), room.getId());
        }
    }

    /**
     * Removes all PENDING_PROFESSIONAL_APPROVAL slots for the given company.
     * Scoped by companyId per multi-tenant policy (R-04).
     * This is safe because DataSeeder only runs in dev profile (blocked in prod by SEC-01).
     */
    @SuppressWarnings("unused")
    private void cleanupAllPendingApprovalSlots(Company company) {
        int deleted = appointmentRepository.deleteAllPendingProfessionalApproval(company.getId());
        if (deleted > 0) {
            log.info("[DataSeeder] Cleaned {} PENDING_PROFESSIONAL_APPROVAL slots for company {}", deleted, company.getId());
        }
    }

    /**
     * Creates seed appointments.
     *
     * Generates ~800 AVAILABLE slots across future dates (days +1 through +50, 16 per day)
     * so that E2E tests always have enough slots even after consuming ~40 per run.
     * Re-seeds when fewer than 200 AVAILABLE slots remain within the next 55 days.
     * Also creates a few CONFIRMED/COMPLETED appointments for lifecycle tests.
     */
    private void createSeedAppointments(Company company, Branch branch, Room room,
                                         ProfessionalProfile professional, Service service,
                                         ClientProfile clientA) {
        LocalDate tomorrow = LocalDate.now().plusDays(1);

        // ── AVAILABLE slots: 200 days x 48 slots per day (8:00–19:45, each 15 min) = ~9,600 AVAILABLE ──
        // E2E suite has ~260 tests; even if every test consumed a slot, 9,600 is plenty.
        // Re-seed threshold is 200. Slots every 15 min from 08:00 to 19:45.
        int[] slotMinutes = {0, 15, 30, 45};
        for (int dayOffset = 1; dayOffset <= 200; dayOffset++) {
            LocalDate date = LocalDate.now().plusDays(dayOffset);
            for (int hour = 8; hour <= 19; hour++) {
                for (int minute : slotMinutes) {
                    // Skip 10:00 on tomorrow — reserved for CONFIRMED seed below
                    if (dayOffset == 1 && hour == 10 && minute == 0) continue;
                    int totalStartMinutes = hour * 60 + minute;
                    int totalEndMinutes = totalStartMinutes + 15;
                    int endHour = totalEndMinutes / 60;
                    int endMinute = totalEndMinutes % 60;
                    if (endHour > 20) continue; // don't go past 20:00
                    appointmentRepository.save(Appointment.builder()
                            .company(company).branch(branch).room(room)
                            .professional(professional).service(service)
                            .date(date).startTime(LocalTime.of(hour, minute)).endTime(LocalTime.of(endHour, endMinute))
                            .status(AppointmentStatus.AVAILABLE).maxCapacity(1).build());
                }
            }
        }

        // ── Non-AVAILABLE appointments for lifecycle / history tests ──
        appointmentRepository.save(Appointment.builder()
                .company(company).branch(branch).room(room)
                .professional(professional).service(service).client(clientA)
                .date(tomorrow).startTime(LocalTime.of(10, 0)).endTime(LocalTime.of(10, 30))
                .status(AppointmentStatus.CONFIRMED).maxCapacity(1).build());

        appointmentRepository.save(Appointment.builder()
                .company(company).branch(branch).room(room)
                .professional(professional).service(service).client(clientA)
                .date(LocalDate.now().minusDays(1))
                .startTime(LocalTime.of(14, 0)).endTime(LocalTime.of(14, 30))
                .status(AppointmentStatus.COMPLETED).maxCapacity(1).build());

        appointmentRepository.save(Appointment.builder()
                .company(company).branch(branch).room(room)
                .professional(professional).service(service).client(clientA)
                .date(LocalDate.now().minusDays(45))
                .startTime(LocalTime.of(11, 0)).endTime(LocalTime.of(11, 30))
                .status(AppointmentStatus.COMPLETED).maxCapacity(1).build());
    }

    /** Chat habilitado por empresa para que GET /public/companies y E2E chat no fallen. */
    private void ensureChatConfig(Company company) {
        if (chatConfigRepository.findByCompany(company).isEmpty()) {
            chatConfigRepository.save(ChatConfig.builder()
                    .company(company)
                    .chatEnabled(true)
                    .build());
            log.info("[DataSeeder] ChatConfig creado para company {}", company.getId());
        }
    }

    /** Una sala de chat con 2 mensajes (cliente + owner) para E2E que listan chats o mensajes. */
    private void ensureSeedChatRoom(Branch branch, ClientProfile client, UserAccount ownerUser) {
        if (chatRoomRepository.findByClientAndBranch(client, branch).isPresent()) {
            return;
        }
        ChatRoom chatRoom = chatRoomRepository.save(ChatRoom.builder()
                .client(client)
                .branch(branch)
                .isActive(true)
                .unreadByClient(0)
                .unreadByBranch(0)
                .build());
        LocalDateTime now = LocalDateTime.now();
        ChatMessage msg1 = chatMessageRepository.save(ChatMessage.builder()
                .chatRoom(chatRoom)
                .sender(client.getUserAccount())
                .messageText("Hola, quisiera consultar horarios para mañana.")
                .isRead(true)
                .build());
        ChatMessage msg2 = chatMessageRepository.save(ChatMessage.builder()
                .chatRoom(chatRoom)
                .sender(ownerUser)
                .messageText("Hola, tenemos turnos de 9 a 17. ¿Qué horario te queda bien?")
                .isRead(true)
                .build());
        String preview = msg2.getMessageText();
        if (preview != null && preview.length() > 200) {
            preview = preview.substring(0, 200);
        }
        chatRoom.setLastMessageAt(now);
        chatRoom.setLastMessagePreview(preview);
        chatRoomRepository.save(chatRoom);
        log.info("[DataSeeder] ChatRoom creado con 2 mensajes: room={}", chatRoom.getId());
    }
}
