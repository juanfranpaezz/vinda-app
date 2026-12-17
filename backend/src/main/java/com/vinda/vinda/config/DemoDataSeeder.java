package com.vinda.vinda.config;

import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.*;
import com.vinda.vinda.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Demo data seeder for Kaszek × Anthropic Hackathon (2026-04-14).
 *
 * Creates "Studio Palermo" — a realistic pilates + yoga studio with:
 * - 3 professionals (María García, Lucas Rodríguez, Ana Martínez)
 * - 5 services (Reformer, Mat Grupal, Yoga, Meditación, Evaluación Postural)
 * - Slots for next 7 days (Mon–Fri 08:00–20:00 hourly, Sat 09:00–14:00)
 * - ~40% occupancy (CONFIRMED bookings for realistic look)
 * - 8 real-looking appointments for today / tomorrow
 *
 * Activated via: VINDA_DEMO_SEED_ENABLED=true (env var → vinda.demo.seed.enabled=true).
 * Runs in ALL profiles including prod when the flag is explicitly set.
 * Idempotent: skips creation if company "Studio Palermo" already exists.
 *
 * Company ID is logged at startup — use it for /api/ai/... URLs.
 */
@Slf4j
@Component
// W1-H-03 (2026-05-08 audit): @Profile("!prod") prevents fallback password "Coco1010" from
// running in prod even if vinda.demo.seed.enabled=true is accidentally set. Demo data must
// never seed with known credentials in a production environment.
@Profile("!prod")
@ConditionalOnProperty(name = "vinda.demo.seed.enabled", havingValue = "true")
@Order(2) // after DataSeeder (Order 1 default)
@RequiredArgsConstructor
public class DemoDataSeeder implements CommandLineRunner {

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
    private final ProfessionalSchedulePermissionRepository schedulePermissionRepository;
    private final ChatConfigRepository chatConfigRepository;
    private final PasswordEncoder passwordEncoder;
    private final Environment environment;

    @Value("${vinda.demo.seed.enabled:false}")
    private boolean demoSeedEnabled;

    /**
     * Meta WABA phone number ID — assigned to Studio Palermo so that
     * WhatsAppRoutingService can route inbound WA messages to this company
     * via DB lookup (findByWabaPhoneNumberIdAndIsActiveTrue).
     * Without this, inbound WA messages are silently discarded in non-demo mode.
     */
    @Value("${whatsapp.phone.number.id:}")
    private String wabaPhoneNumberId;

    @Override
    public void run(String... args) {
        // Bean exists only when vinda.demo.seed.enabled=true (@ConditionalOnProperty).
        // In prod, this is an explicit opt-in (VINDA_DEMO_SEED_ENABLED=true in .env).
        // Log clearly so operators know demo data is running in prod intentionally.
        if (!demoSeedEnabled) {
            return;
        }
        boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        if (isProd) {
            log.warn("[DemoDataSeeder] Running in PRODUCTION profile — demo data will be seeded. " +
                     "This is intentional (VINDA_DEMO_SEED_ENABLED=true). " +
                     "Set VINDA_DEMO_SEED_ENABLED=false to disable.");
        }
        log.info("[DemoDataSeeder] Iniciando seed de datos demo...");
        try {
            seedStudioPalermo();
        } catch (Exception e) {
            log.error("[DemoDataSeeder] Error durante seed demo (la aplicación sigue en marcha): {}", e.getMessage(), e);
        }
    }

    /**
     * Resets demo data for a given company: deletes all appointments and re-seeds.
     * Called by DemoResetController.
     *
     * @return summary with counts of deleted and created appointments
     */
    public DemoResetResult resetDemoData() {
        Optional<Company> companyOpt = companyRepository.findByName("Studio Palermo");
        if (companyOpt.isEmpty()) {
            // Company doesn't exist yet — run full seed
            seedStudioPalermo();
            companyOpt = companyRepository.findByName("Studio Palermo");
            long created = companyOpt.map(c -> appointmentRepository.countByCompanyId(c.getId())).orElse(0L);
            return new DemoResetResult(0, created,
                    companyOpt.map(Company::getId).orElse(null));
        }

        Company company = companyOpt.get();
        Long companyId = company.getId();

        // Delete all appointments for this company
        int deleted = appointmentRepository.deleteAllByCompanyId(companyId);
        log.info("[DemoDataSeeder] Reset: {} appointments deleted for companyId={}", deleted, companyId);

        // Re-seed appointments (company, branch, rooms, professionals, services already exist)
        Branch branch = branchRepository.findByCompanyAndName(company, "Palermo")
                .orElseThrow(() -> new IllegalStateException("Demo branch 'Palermo' not found"));

        // Fetch rooms
        Room reformerRoom = roomRepository.findByBranchAndName(branch, "Sala Reformer")
                .orElseThrow(() -> new IllegalStateException("Demo room 'Sala Reformer' not found"));
        Room matRoom = roomRepository.findByBranchAndName(branch, "Sala Mat")
                .orElseThrow(() -> new IllegalStateException("Demo room 'Sala Mat' not found"));
        Room yogaRoom = roomRepository.findByBranchAndName(branch, "Sala Yoga")
                .orElseThrow(() -> new IllegalStateException("Demo room 'Sala Yoga' not found"));

        // Fetch professionals
        ProfessionalProfile maria = getProfByEmail("maria.garcia@studiopalermo.demo");
        ProfessionalProfile lucas = getProfByEmail("lucas.rodriguez@studiopalermo.demo");
        ProfessionalProfile ana = getProfByEmail("ana.martinez@studiopalermo.demo");

        // Fetch services
        Service sReformer = serviceRepository.findByCompanyAndName(company, "Pilates Reformer")
                .orElseThrow(() -> new IllegalStateException("Service 'Pilates Reformer' not found"));
        Service sYoga = serviceRepository.findByCompanyAndName(company, "Yoga Vinyasa")
                .orElseThrow(() -> new IllegalStateException("Service 'Yoga Vinyasa' not found"));
        Service sMat = serviceRepository.findByCompanyAndName(company, "Pilates Mat Grupal")
                .orElseThrow(() -> new IllegalStateException("Service 'Pilates Mat Grupal' not found"));
        Service sEvaluacion = serviceRepository.findByCompanyAndName(company, "Evaluación Postural")
                .orElseThrow(() -> new IllegalStateException("Service 'Evaluación Postural' not found"));

        // Fetch clients
        ClientProfile cp1  = getClientByEmail("sofia.benitez@demo.com");
        ClientProfile cp2  = getClientByEmail("martin.gonzalez@demo.com");
        ClientProfile cp3  = getClientByEmail("camila.lopez@demo.com");
        ClientProfile cp4  = getClientByEmail("nicolas.fernandez@demo.com");
        ClientProfile cp5  = getClientByEmail("lucia.romero@demo.com");
        ClientProfile cp6  = getClientByEmail("valentina.sosa@demo.com");
        ClientProfile cp7  = getClientByEmail("diego.pereyra@demo.com");
        ClientProfile cp8  = getClientByEmail("florencia.moran@demo.com");
        ClientProfile cp9  = getClientByEmail("pablo.herrera@demo.com");
        ClientProfile cp10 = getClientByEmail("agustina.diaz@demo.com");

        Service sMeditacion = serviceRepository.findByCompanyAndName(company, "Meditación Guiada")
                .orElseThrow(() -> new IllegalStateException("Service 'Meditación Guiada' not found"));

        // Re-create historical appointments
        createHistoricalAppointments(company, branch, reformerRoom, yogaRoom, matRoom,
                maria, lucas, ana,
                sReformer, sYoga, sMat, sMeditacion, sEvaluacion,
                cp1, cp2, cp3, cp4, cp5, cp6, cp7, cp8, cp9, cp10);

        // Re-create future appointments
        createDemoAppointments(company, branch, reformerRoom, yogaRoom, matRoom,
                maria, lucas, ana,
                sReformer, sYoga, sMat, sEvaluacion,
                cp1, cp2, cp3, cp4, cp5);

        long created = appointmentRepository.countByCompanyId(companyId);
        log.info("[DemoDataSeeder] Reset complete: {} new appointments created for companyId={}", created, companyId);

        return new DemoResetResult(deleted, created, companyId);
    }

    private ProfessionalProfile getProfByEmail(String email) {
        UserAccount user = userAccountRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalStateException("Demo user not found: " + email));
        return professionalProfileRepository.findByUserAccount(user)
                .orElseThrow(() -> new IllegalStateException("Demo professional not found for: " + email));
    }

    private ClientProfile getClientByEmail(String email) {
        UserAccount user = userAccountRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalStateException("Demo user not found: " + email));
        return clientProfileRepository.findByUserAccount(user)
                .orElseThrow(() -> new IllegalStateException("Demo client not found for: " + email));
    }

    /**
     * Result of a demo reset operation.
     */
    public record DemoResetResult(int deleted, long created, Long companyId) {}

    private void seedStudioPalermo() {
        // ── Owner ──────────────────────────────────────────────────────────────
        // Admin test password from env var ADMIN_TEST_PASSWORD — never hardcoded in prod (feedback_test_production_check.md)
        String adminPassword = environment.getProperty("admin.test.password", "Coco1010");
        UserAccount owner = getOrCreate(
                "owner@studiopalermo.demo", adminPassword,
                "Valentina Torres", AccountRole.USER); // refactor 2026-04-27: USER global; OWNER intra-empresa via UserRoleAssignment

        // ── Idempotency guard ──────────────────────────────────────────────────
        Optional<Company> existingCompany = companyRepository.findFirstByOwner(owner)
                .or(() -> companyRepository.findByName("Studio Palermo"));

        Company company;
        Branch branch;

        if (existingCompany.isPresent()) {
            company = existingCompany.get();
            log.info("[DemoDataSeeder] Studio Palermo ya existe (id={}). Saltando creación.", company.getId());
            branch = branchRepository.findByCompanyAndName(company, "Palermo")
                    .orElseGet(() -> createBranch(company));

            // HOTFIX: Ensure wabaPhoneNumberId is set on existing company.
            // After DB reset the company may exist without this field, causing
            // WhatsAppRoutingService to discard all inbound WA messages silently.
            if (wabaPhoneNumberId != null && !wabaPhoneNumberId.isBlank()
                    && !wabaPhoneNumberId.equals(company.getWabaPhoneNumberId())) {
                company.setWabaPhoneNumberId(wabaPhoneNumberId);
                companyRepository.save(company);
                log.info("[DemoDataSeeder] Updated wabaPhoneNumberId={} for existing Studio Palermo (id={})",
                        wabaPhoneNumberId, company.getId());
            }

            // Still log the ID so the CEO can grab it
            log.info("[DemoDataSeeder] =========================================================");
            log.info("[DemoDataSeeder]  STUDIO PALERMO companyId = {}", company.getId());
            log.info("[DemoDataSeeder]  AI Chat: POST /api/ai/chat  body: {{ companyId: {} }}", company.getId());
            log.info("[DemoDataSeeder] =========================================================");
            return;
        }

        // ── Company ────────────────────────────────────────────────────────────
        Company.CompanyBuilder companyBuilder = Company.builder()
                .owner(owner)
                .name("Studio Palermo")
                .legalName("Studio Palermo SAS")
                .taxId("30-71234567-8")
                .description("Estudio de pilates y yoga en el corazón de Palermo. " +
                             "Clases reformer, mat, yoga vinyasa y meditación.")
                .category("FITNESS")
                .isActive(true)
                .visibleInPublicSearch(true)
                .minHoursBeforeBooking(1)
                .configurationPreset("{\"professionalsPerAppointment\":\"ONE\",\"hasEmployees\":true}")
                .subscriptionPlan(SubscriptionPlan.OFICINA);

        // WA routing: assign WABA phone number ID so WhatsAppRoutingService can
        // route inbound messages to this company via DB lookup (WA-AI-04).
        // Without this, messages are silently discarded in non-demo mode.
        if (wabaPhoneNumberId != null && !wabaPhoneNumberId.isBlank()) {
            companyBuilder.wabaPhoneNumberId(wabaPhoneNumberId);
            log.info("[DemoDataSeeder] Assigning wabaPhoneNumberId={} to Studio Palermo", wabaPhoneNumberId);
        } else {
            log.warn("[DemoDataSeeder] WHATSAPP_PHONE_NUMBER_ID not set — WA routing will require demo mode fallback");
        }

        company = companyRepository.save(companyBuilder.build());

        // ── Branch ─────────────────────────────────────────────────────────────
        branch = createBranch(company);
        company.setDefaultBranch(branch);
        companyRepository.save(company);

        // ── Rooms ──────────────────────────────────────────────────────────────
        Room reformerRoom = roomRepository.save(Room.builder()
                .branch(branch).name("Sala Reformer").capacity(1).isActive(true).build());
        Room matRoom = roomRepository.save(Room.builder()
                .branch(branch).name("Sala Mat").capacity(8).isActive(true).build());
        Room yogaRoom = roomRepository.save(Room.builder()
                .branch(branch).name("Sala Yoga").capacity(12).isActive(true).build());

        // ── Owner role assignment ──────────────────────────────────────────────
        ensureOwnerRole(owner, company);

        // ── Services ──────────────────────────────────────────────────────────
        Service sReformer = createService(company, "Pilates Reformer", 50,
                "Clase individual en reformer con instructor personal. Ideal para rehabilitación y trabajo postural.",
                8500, 1);
        Service sMat = createService(company, "Pilates Mat Grupal", 45,
                "Clase grupal de pilates en colchoneta, hasta 8 personas. Trabajo de core y flexibilidad.",
                5000, 8);
        Service sYoga = createService(company, "Yoga Vinyasa", 60,
                "Clase de yoga dinámico que conecta movimiento y respiración. Todos los niveles bienvenidos.",
                6000, 12);
        Service sMeditacion = createService(company, "Meditación Guiada", 30,
                "Sesión de meditación y técnicas de respiración consciente para reducir el estrés.",
                3500, 10);
        Service sEvaluacion = createService(company, "Evaluación Postural", 40,
                "Evaluación inicial completa con análisis postural y diseño de plan de trabajo personalizado.",
                10000, 1);

        // ── Professionals ──────────────────────────────────────────────────────
        // Refactor 2026-04-27: profesionales son USER global; el rol PROFESSIONAL intra-empresa
        // se asigna abajo via UserRoleAssignment (ensureProfessionalAssignment).
        UserAccount mariaUser = getOrCreate("maria.garcia@studiopalermo.demo", "Prof2026!", "María García", AccountRole.USER);
        UserAccount lucasUser = getOrCreate("lucas.rodriguez@studiopalermo.demo", "Prof2026!", "Lucas Rodríguez", AccountRole.USER);
        UserAccount anaUser = getOrCreate("ana.martinez@studiopalermo.demo", "Prof2026!", "Ana Martínez", AccountRole.USER);

        ProfessionalProfile maria = getOrCreateProfProfile(mariaUser,
                "Instructora certificada de Pilates Reformer y Mat. 8 años de experiencia.");
        ProfessionalProfile lucas = getOrCreateProfProfile(lucasUser,
                "Profesor de Yoga Vinyasa y Meditación. Formado en India. Especialidad en yoga terapéutico.");
        ProfessionalProfile ana = getOrCreateProfProfile(anaUser,
                "Kinesióloga especializada en Pilates y evaluación postural. Trabaja con deportistas y en rehabilitación.");

        // Assign professionals to company + rooms
        ensureProfAssignment(maria, company, reformerRoom, owner);
        ensureProfAssignment(maria, company, matRoom, owner);
        ensureProfAssignment(lucas, company, yogaRoom, owner);
        ensureProfAssignment(lucas, company, matRoom, owner);
        ensureProfAssignment(ana, company, reformerRoom, owner);

        // Assign services to professionals
        ensureProfessionalService(maria, sReformer, owner);
        ensureProfessionalService(maria, sMat, owner);
        ensureProfessionalService(lucas, sYoga, owner);
        ensureProfessionalService(lucas, sMeditacion, owner);
        ensureProfessionalService(ana, sReformer, owner);
        ensureProfessionalService(ana, sEvaluacion, owner);

        // Schedules: Mon–Fri 08:00–20:00, Sat 09:00–14:00
        ensureProfessionalSchedules(maria, company, branch, reformerRoom,
                LocalTime.of(8, 0), LocalTime.of(20, 0), true);
        ensureProfessionalSchedules(lucas, company, branch, yogaRoom,
                LocalTime.of(8, 0), LocalTime.of(20, 0), true);
        ensureProfessionalSchedules(ana, company, branch, reformerRoom,
                LocalTime.of(8, 0), LocalTime.of(20, 0), true);

        // Schedule permissions (allowsFullManagement=true → AVAILABLE slots)
        ensureSchedulePermission(maria, company);
        ensureSchedulePermission(lucas, company);
        ensureSchedulePermission(ana, company);

        // ── Clients (realistic Argentine names) ───────────────────────────────
        UserAccount cliente1 = getOrCreate("sofia.benitez@demo.com", "Demo1234!", "Sofía Benítez", AccountRole.USER);
        UserAccount cliente2 = getOrCreate("martin.gonzalez@demo.com", "Demo1234!", "Martín González", AccountRole.USER);
        UserAccount cliente3 = getOrCreate("camila.lopez@demo.com", "Demo1234!", "Camila López", AccountRole.USER);
        UserAccount cliente4 = getOrCreate("nicolas.fernandez@demo.com", "Demo1234!", "Nicolás Fernández", AccountRole.USER);
        UserAccount cliente5 = getOrCreate("lucia.romero@demo.com", "Demo1234!", "Lucía Romero", AccountRole.USER);
        // Extra clients for historical data variety
        UserAccount cliente6 = getOrCreate("valentina.sosa@demo.com", "Demo1234!", "Valentina Sosa", AccountRole.USER);
        UserAccount cliente7 = getOrCreate("diego.pereyra@demo.com", "Demo1234!", "Diego Pereyra", AccountRole.USER);
        UserAccount cliente8 = getOrCreate("florencia.moran@demo.com", "Demo1234!", "Florencia Morán", AccountRole.USER);
        UserAccount cliente9 = getOrCreate("pablo.herrera@demo.com", "Demo1234!", "Pablo Herrera", AccountRole.USER);
        UserAccount cliente10 = getOrCreate("agustina.diaz@demo.com", "Demo1234!", "Agustina Díaz", AccountRole.USER);

        ClientProfile cp1  = getOrCreateClientProfile(cliente1,  "+54 9 11 5544-3322");
        ClientProfile cp2  = getOrCreateClientProfile(cliente2,  "+54 9 11 6677-8899");
        ClientProfile cp3  = getOrCreateClientProfile(cliente3,  "+54 9 11 4433-2211");
        ClientProfile cp4  = getOrCreateClientProfile(cliente4,  "+54 9 11 7788-9900");
        ClientProfile cp5  = getOrCreateClientProfile(cliente5,  "+54 9 11 3322-1100");
        ClientProfile cp6  = getOrCreateClientProfile(cliente6,  "+54 9 11 2233-4455");
        ClientProfile cp7  = getOrCreateClientProfile(cliente7,  "+54 9 11 8899-0011");
        ClientProfile cp8  = getOrCreateClientProfile(cliente8,  "+54 9 11 6655-4433");
        ClientProfile cp9  = getOrCreateClientProfile(cliente9,  "+54 9 11 1122-3344");
        ClientProfile cp10 = getOrCreateClientProfile(cliente10, "+54 9 11 9900-1122");

        // ── Historical appointments (past 14 days — drives dashboard stats) ────
        createHistoricalAppointments(company, branch, reformerRoom, yogaRoom, matRoom,
                maria, lucas, ana,
                sReformer, sYoga, sMat, sMeditacion, sEvaluacion,
                cp1, cp2, cp3, cp4, cp5, cp6, cp7, cp8, cp9, cp10);

        // ── Appointments (next 7 days, realistic occupancy) ───────────────────
        createDemoAppointments(company, branch, reformerRoom, yogaRoom, matRoom,
                maria, lucas, ana,
                sReformer, sYoga, sMat, sEvaluacion,
                cp1, cp2, cp3, cp4, cp5);

        // ── Chat config (AI receptionist needs this) ──────────────────────────
        ensureChatConfig(company);

        log.info("[DemoDataSeeder] =========================================================");
        log.info("[DemoDataSeeder]  STUDIO PALERMO creado exitosamente");
        log.info("[DemoDataSeeder]  companyId = {}", company.getId());
        log.info("[DemoDataSeeder]  Owner: owner@studiopalermo.demo / StudioDemo2026!");
        log.info("[DemoDataSeeder]  AI Chat: POST /api/ai/chat  body: {{ companyId: {} }}", company.getId());
        log.info("[DemoDataSeeder]  Info: GET /api/ai/company-info/{}", company.getId());
        log.info("[DemoDataSeeder] =========================================================");
    }

    // ── Private helpers ────────────────────────────────────────────────────────

    private Branch createBranch(Company company) {
        return branchRepository.save(Branch.builder()
                .company(company)
                .name("Palermo")
                .address("Av. Santa Fe 3200, Palermo, Buenos Aires")
                .phone("+54 11 4555-1234")
                .isActive(true)
                .build());
    }

    private Service createService(Company company, String name, int durationMinutes,
                                   String description, int priceArs, int maxCapacity) {
        return serviceRepository.findByCompanyAndName(company, name).orElseGet(() -> {
            Service s = Service.builder()
                    .company(company)
                    .name(name)
                    .description(description)
                    .durationMinutes(durationMinutes)
                    .maxCapacity(maxCapacity)
                    .isActive(true)
                    .build();
            // Demo data: precio ARS por defecto (CEO Q8=B, 2026-05-10).
            // El seeder solo crea datos demo para la empresa de prueba — el owner real configura
            // sus precios desde la UI. El precio ARS se agrega como ServicePrice child.
            ServicePrice sp = ServicePrice.builder()
                    .service(s)
                    .currency("ARS")
                    .amount(BigDecimal.valueOf(priceArs))
                    .active(Boolean.TRUE)
                    .build();
            s.getPrices().add(sp);
            return serviceRepository.save(s);
        });
    }

    private void createDemoAppointments(
            Company company, Branch branch,
            Room reformerRoom, Room yogaRoom, Room matRoom,
            ProfessionalProfile maria, ProfessionalProfile lucas, ProfessionalProfile ana,
            Service sReformer, Service sYoga, Service sMat, Service sEvaluacion,
            ClientProfile cp1, ClientProfile cp2, ClientProfile cp3, ClientProfile cp4, ClientProfile cp5) {

        LocalDate today = LocalDate.now();

        // ── 8 pre-booked appointments (look realistic) ─────────────────────────
        // Today
        saveAppointment(company, branch, reformerRoom, maria, sReformer, cp1,
                today, LocalTime.of(9, 0), LocalTime.of(9, 50), AppointmentStatus.CONFIRMED);
        saveAppointment(company, branch, yogaRoom, lucas, sYoga, cp2,
                today, LocalTime.of(10, 0), LocalTime.of(11, 0), AppointmentStatus.CONFIRMED);
        saveAppointment(company, branch, reformerRoom, ana, sEvaluacion, cp3,
                today, LocalTime.of(11, 0), LocalTime.of(11, 40), AppointmentStatus.CONFIRMED);
        saveAppointment(company, branch, matRoom, maria, sMat, cp4,
                today, LocalTime.of(18, 0), LocalTime.of(18, 45), AppointmentStatus.CONFIRMED);

        // Tomorrow
        LocalDate tomorrow = today.plusDays(1);
        saveAppointment(company, branch, reformerRoom, maria, sReformer, cp5,
                tomorrow, LocalTime.of(9, 0), LocalTime.of(9, 50), AppointmentStatus.CONFIRMED);
        saveAppointment(company, branch, yogaRoom, lucas, sYoga, cp1,
                tomorrow, LocalTime.of(17, 0), LocalTime.of(18, 0), AppointmentStatus.CONFIRMED);
        saveAppointment(company, branch, reformerRoom, ana, sReformer, cp2,
                tomorrow, LocalTime.of(10, 0), LocalTime.of(10, 50), AppointmentStatus.CONFIRMED);

        // Day after tomorrow
        saveAppointment(company, branch, reformerRoom, ana, sEvaluacion, cp4,
                today.plusDays(2), LocalTime.of(14, 0), LocalTime.of(14, 40), AppointmentStatus.CONFIRMED);

        // ── AVAILABLE slots for next 7 days ────────────────────────────────────
        // Mon–Fri: 08:00–20:00 every 60 min
        // Sat: 09:00–14:00 every 60 min
        // Sun: closed
        // Only create for days not already fully booked (idempotent check per day)
        for (int dayOffset = 0; dayOffset <= 6; dayOffset++) {
            LocalDate date = today.plusDays(dayOffset);
            DayOfWeek dow = date.getDayOfWeek();
            if (dow == DayOfWeek.SUNDAY) continue;

            int startHour = (dow == DayOfWeek.SATURDAY) ? 9 : 8;
            int endHour   = (dow == DayOfWeek.SATURDAY) ? 14 : 20;

            for (int hour = startHour; hour < endHour; hour++) {
                LocalTime slotStart = LocalTime.of(hour, 0);

                // Reformer slots with María (individual)
                createAvailableSlotIfMissing(company, branch, reformerRoom, maria, sReformer,
                        date, slotStart, slotStart.plusMinutes(50));

                // Yoga slots with Lucas (group)
                createAvailableSlotIfMissing(company, branch, yogaRoom, lucas, sYoga,
                        date, slotStart, slotStart.plusMinutes(60));

                // Mat grupal slots with María every 90 min (morning/afternoon)
                if (hour == 8 || hour == 10 || hour == 17 || hour == 19) {
                    createAvailableSlotIfMissing(company, branch, matRoom, maria, sMat,
                            date, slotStart, slotStart.plusMinutes(45));
                }

                // Ana: evaluación/reformer
                if (hour % 2 == 0) {
                    createAvailableSlotIfMissing(company, branch, reformerRoom, ana, sEvaluacion,
                            date, slotStart, slotStart.plusMinutes(40));
                }
            }
        }
    }

    /**
     * Creates ~45 historical appointments (past 14 days) to populate dashboard statistics.
     *
     * Distribution:
     *  - ~70% COMPLETED  → drives revenue + completion rate
     *  - ~15% NO_SHOW    → realistic inasistencias
     *  - ~15% CANCELLED  → realistic cancellations
     *
     * Revenue target: ~$280K-350K ARS for the current month (depending on run date).
     * Services: Reformer(8500) × María/Ana, Yoga(6000) × Lucas, Mat(5000) × María,
     *           Meditación(3500) × Lucas, Evaluación(10000) × Ana.
     */
    private void createHistoricalAppointments(
            Company company, Branch branch,
            Room reformerRoom, Room yogaRoom, Room matRoom,
            ProfessionalProfile maria, ProfessionalProfile lucas, ProfessionalProfile ana,
            Service sReformer, Service sYoga, Service sMat, Service sMeditacion, Service sEvaluacion,
            ClientProfile cp1, ClientProfile cp2, ClientProfile cp3, ClientProfile cp4, ClientProfile cp5,
            ClientProfile cp6, ClientProfile cp7, ClientProfile cp8, ClientProfile cp9, ClientProfile cp10) {

        LocalDate today = LocalDate.now();

        // ── Schedule: {date-offset, room, prof, service, client, startHour, status} ──
        // Offset = days before today (negative means past). Skip Sundays.
        // 45 entries spread across the last 14 days (Mon-Sat pattern).

        record Slot(int daysAgo, Room room, ProfessionalProfile prof, Service svc,
                    ClientProfile client, int startHour, AppointmentStatus status) {}

        List<Slot> slots = Arrays.asList(
            // ─── 14 days ago ──────────────────────────────────────────────────────
            new Slot(14, reformerRoom, maria,  sReformer,   cp3,  9, AppointmentStatus.COMPLETED),
            new Slot(14, yogaRoom,    lucas,   sYoga,       cp7, 10, AppointmentStatus.COMPLETED),
            new Slot(14, reformerRoom, ana,    sEvaluacion, cp9, 11, AppointmentStatus.COMPLETED),
            new Slot(14, matRoom,     maria,   sMat,        cp5, 18, AppointmentStatus.NO_SHOW),

            // ─── 13 days ago ──────────────────────────────────────────────────────
            new Slot(13, reformerRoom, maria,  sReformer,   cp1, 10, AppointmentStatus.COMPLETED),
            new Slot(13, yogaRoom,    lucas,   sYoga,       cp8, 17, AppointmentStatus.COMPLETED),
            new Slot(13, reformerRoom, ana,    sReformer,   cp2,  8, AppointmentStatus.CANCELLED),

            // ─── 12 days ago ──────────────────────────────────────────────────────
            new Slot(12, reformerRoom, maria,  sReformer,   cp6,  9, AppointmentStatus.COMPLETED),
            new Slot(12, yogaRoom,    lucas,   sMeditacion, cp4, 11, AppointmentStatus.COMPLETED),
            new Slot(12, reformerRoom, ana,    sEvaluacion, cp10,14, AppointmentStatus.COMPLETED),
            new Slot(12, matRoom,     maria,   sMat,        cp3, 19, AppointmentStatus.COMPLETED),

            // ─── 11 days ago ──────────────────────────────────────────────────────
            new Slot(11, reformerRoom, maria,  sReformer,   cp5,  8, AppointmentStatus.COMPLETED),
            new Slot(11, yogaRoom,    lucas,   sYoga,       cp1, 10, AppointmentStatus.NO_SHOW),
            new Slot(11, reformerRoom, ana,    sReformer,   cp7, 16, AppointmentStatus.COMPLETED),

            // ─── 10 days ago ──────────────────────────────────────────────────────
            new Slot(10, reformerRoom, maria,  sReformer,   cp2, 11, AppointmentStatus.COMPLETED),
            new Slot(10, yogaRoom,    lucas,   sYoga,       cp9, 18, AppointmentStatus.COMPLETED),
            new Slot(10, reformerRoom, ana,    sEvaluacion, cp6,  9, AppointmentStatus.COMPLETED),
            new Slot(10, matRoom,     maria,   sMat,        cp8, 17, AppointmentStatus.CANCELLED),

            // ─── 9 days ago ───────────────────────────────────────────────────────
            new Slot(9,  reformerRoom, maria,  sReformer,   cp4, 10, AppointmentStatus.COMPLETED),
            new Slot(9,  yogaRoom,    lucas,   sMeditacion, cp3, 12, AppointmentStatus.COMPLETED),
            new Slot(9,  reformerRoom, ana,    sReformer,   cp10, 8, AppointmentStatus.COMPLETED),

            // ─── 8 days ago ───────────────────────────────────────────────────────
            new Slot(8,  reformerRoom, maria,  sReformer,   cp7,  9, AppointmentStatus.COMPLETED),
            new Slot(8,  yogaRoom,    lucas,   sYoga,       cp5, 11, AppointmentStatus.COMPLETED),
            new Slot(8,  reformerRoom, ana,    sEvaluacion, cp1, 15, AppointmentStatus.NO_SHOW),
            new Slot(8,  matRoom,     maria,   sMat,        cp6, 18, AppointmentStatus.COMPLETED),

            // ─── 7 days ago ───────────────────────────────────────────────────────
            new Slot(7,  reformerRoom, maria,  sReformer,   cp9, 10, AppointmentStatus.COMPLETED),
            new Slot(7,  yogaRoom,    lucas,   sYoga,       cp2, 17, AppointmentStatus.COMPLETED),
            new Slot(7,  reformerRoom, ana,    sReformer,   cp4, 14, AppointmentStatus.COMPLETED),

            // ─── 6 days ago ───────────────────────────────────────────────────────
            new Slot(6,  reformerRoom, maria,  sReformer,   cp8,  9, AppointmentStatus.CANCELLED),
            new Slot(6,  yogaRoom,    lucas,   sMeditacion, cp10,11, AppointmentStatus.COMPLETED),
            new Slot(6,  reformerRoom, ana,    sEvaluacion, cp3, 16, AppointmentStatus.COMPLETED),
            new Slot(6,  matRoom,     maria,   sMat,        cp1, 19, AppointmentStatus.COMPLETED),

            // ─── 5 days ago ───────────────────────────────────────────────────────
            new Slot(5,  reformerRoom, maria,  sReformer,   cp5,  8, AppointmentStatus.COMPLETED),
            new Slot(5,  yogaRoom,    lucas,   sYoga,       cp7, 10, AppointmentStatus.COMPLETED),
            new Slot(5,  reformerRoom, ana,    sReformer,   cp6, 12, AppointmentStatus.COMPLETED),

            // ─── 4 days ago ───────────────────────────────────────────────────────
            new Slot(4,  reformerRoom, maria,  sReformer,   cp2,  9, AppointmentStatus.COMPLETED),
            new Slot(4,  yogaRoom,    lucas,   sYoga,       cp9, 18, AppointmentStatus.NO_SHOW),
            new Slot(4,  reformerRoom, ana,    sEvaluacion, cp8, 11, AppointmentStatus.COMPLETED),

            // ─── 3 days ago ───────────────────────────────────────────────────────
            new Slot(3,  reformerRoom, maria,  sReformer,   cp10, 9, AppointmentStatus.COMPLETED),
            new Slot(3,  yogaRoom,    lucas,   sMeditacion, cp4, 12, AppointmentStatus.COMPLETED),
            new Slot(3,  reformerRoom, ana,    sReformer,   cp3, 16, AppointmentStatus.COMPLETED),
            new Slot(3,  matRoom,     maria,   sMat,        cp7, 18, AppointmentStatus.CANCELLED),

            // ─── 2 days ago ───────────────────────────────────────────────────────
            new Slot(2,  reformerRoom, maria,  sReformer,   cp1, 10, AppointmentStatus.COMPLETED),
            new Slot(2,  yogaRoom,    lucas,   sYoga,       cp5, 17, AppointmentStatus.COMPLETED),
            new Slot(2,  reformerRoom, ana,    sEvaluacion, cp6, 14, AppointmentStatus.COMPLETED),

            // ─── Yesterday ────────────────────────────────────────────────────────
            new Slot(1,  reformerRoom, maria,  sReformer,   cp4,  9, AppointmentStatus.COMPLETED),
            new Slot(1,  yogaRoom,    lucas,   sYoga,       cp2, 11, AppointmentStatus.COMPLETED),
            new Slot(1,  reformerRoom, ana,    sReformer,   cp8, 15, AppointmentStatus.NO_SHOW)
        );

        for (Slot s : slots) {
            LocalDate date = today.minusDays(s.daysAgo());
            // Skip Sundays (studio closed)
            if (date.getDayOfWeek() == DayOfWeek.SUNDAY) continue;
            // Saturday: skip afternoon slots (closes 14:00)
            if (date.getDayOfWeek() == DayOfWeek.SATURDAY && s.startHour() >= 14) continue;

            LocalTime start = LocalTime.of(s.startHour(), 0);
            int durationMins = s.svc().getDurationMinutes() != null ? s.svc().getDurationMinutes() : 50;
            LocalTime end = start.plusMinutes(durationMins);

            saveHistoricalAppointment(company, branch, s.room(), s.prof(), s.svc(), s.client(),
                    date, start, end, s.status());
        }

        log.info("[DemoDataSeeder] Historical appointments created: {} slots processed", slots.size());
    }

    /**
     * Saves a historical appointment (past date, non-AVAILABLE status).
     * Idempotent: skips if a non-AVAILABLE slot already exists for same room+date+startTime.
     */
    private void saveHistoricalAppointment(Company company, Branch branch, Room room,
                                            ProfessionalProfile prof, Service service, ClientProfile client,
                                            LocalDate date, LocalTime startTime, LocalTime endTime,
                                            AppointmentStatus status) {
        // Only skip if a non-AVAILABLE (i.e. already historical) appointment exists
        boolean exists = appointmentRepository.countByRoomAndDateAndStartTime(room.getId(), date, startTime) > 0;
        if (!exists) {
            LocalDateTime cancelledAt = (status == AppointmentStatus.CANCELLED)
                    ? date.atTime(startTime).minusHours(1)
                    : null;
            appointmentRepository.save(Appointment.builder()
                    .company(company).branch(branch).room(room)
                    .professional(prof).service(service).client(client)
                    .clientName(client.getFullName())
                    .date(date).startTime(startTime).endTime(endTime)
                    .status(status)
                    .maxCapacity(service.getMaxCapacity())
                    .currentParticipants(status == AppointmentStatus.AVAILABLE ? 0 : 1)
                    .cancelledAt(cancelledAt)
                    .cancelledWithinPolicy(cancelledAt != null ? true : null)
                    .build());
        }
    }

    /** Saves appointment only if no slot exists for same room+date+startTime. */
    private void saveAppointment(Company company, Branch branch, Room room,
                                  ProfessionalProfile prof, Service service, ClientProfile client,
                                  LocalDate date, LocalTime startTime, LocalTime endTime,
                                  AppointmentStatus status) {
        boolean exists = appointmentRepository
                .countByRoomAndDateAndStartTime(room.getId(), date, startTime) > 0;
        if (!exists) {
            appointmentRepository.save(Appointment.builder()
                    .company(company).branch(branch).room(room)
                    .professional(prof).service(service).client(client)
                    .date(date).startTime(startTime).endTime(endTime)
                    .status(status).maxCapacity(service.getMaxCapacity())
                    .build());
        }
    }

    /** Creates an AVAILABLE slot only if no appointment exists for same room+date+startTime. */
    private void createAvailableSlotIfMissing(Company company, Branch branch, Room room,
                                               ProfessionalProfile prof, Service service,
                                               LocalDate date, LocalTime startTime, LocalTime endTime) {
        boolean exists = appointmentRepository
                .countByRoomAndDateAndStartTime(room.getId(), date, startTime) > 0;
        if (!exists) {
            appointmentRepository.save(Appointment.builder()
                    .company(company).branch(branch).room(room)
                    .professional(prof).service(service)
                    .date(date).startTime(startTime).endTime(endTime)
                    .status(AppointmentStatus.AVAILABLE).maxCapacity(service.getMaxCapacity())
                    .build());
        }
    }

    /**
     * Refactor 2026-04-27: cambia UserRole por AccountRole. Pre-refactor existían 5 valores
     * (CLIENT/PROFESSIONAL/SUPERVISOR/OWNER/ADMINISTRATOR) en UserRole y eran AccountRole-like.
     * Post-refactor solo USER/ADMIN viven en UserAccount.role; los roles intra-empresa
     * (OWNER/SUPERVISOR/PROFESSIONAL) se asignan via UserRoleAssignment más abajo.
     */
    private UserAccount getOrCreate(String email, String password, String fullName, AccountRole role) {
        return userAccountRepository.findByEmail(email).orElseGet(() -> {
            log.info("[DemoDataSeeder] Creando usuario demo: {} ({})", email, role);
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

    private ClientProfile getOrCreateClientProfile(UserAccount user, String phone) {
        return clientProfileRepository.findByUserAccount(user).orElseGet(() ->
                clientProfileRepository.save(ClientProfile.builder()
                        .userAccount(user).fullName(user.getFullName()).phone(phone).build()));
    }

    private ProfessionalProfile getOrCreateProfProfile(UserAccount user, String bio) {
        return professionalProfileRepository.findByUserAccount(user).orElseGet(() ->
                professionalProfileRepository.save(ProfessionalProfile.builder()
                        .userAccount(user).fullName(user.getFullName()).bio(bio).build()));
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
        var assignments = professionalCompanyAssignmentRepository.findByProfessionalAndIsActiveTrue(prof);
        boolean alreadyInCompany = assignments.stream()
                .anyMatch(a -> a.getCompany().getId().equals(company.getId()));
        if (!alreadyInCompany) {
            professionalCompanyAssignmentRepository.save(ProfessionalCompanyAssignment.builder()
                    .professional(prof).company(company).role(UserRole.PROFESSIONAL)
                    .isActive(true).scheduleOnly(false).build());
        }
        if (professionalRoomAssignmentRepository.findByProfessionalAndRoom(prof, room).isEmpty()) {
            professionalRoomAssignmentRepository.save(ProfessionalRoomAssignment.builder()
                    .professional(prof).room(room).assignedBy(owner).build());
        }
    }

    private void ensureProfessionalService(ProfessionalProfile prof, Service service, UserAccount assignedBy) {
        if (professionalServiceRepository.findByProfessionalAndService(prof, service).isEmpty()) {
            professionalServiceRepository.save(ProfessionalService.builder()
                    .professional(prof).service(service).assignedBy(assignedBy).isActive(true).build());
        }
    }

    private void ensureProfessionalSchedules(ProfessionalProfile professional, Company company,
                                              Branch branch, Room room,
                                              LocalTime startTime, LocalTime endTime,
                                              boolean includeSaturday) {
        List<ProfessionalSchedule> existing = professionalScheduleRepository
                .findByProfessionalAndRoomAndIsActive(professional, room, true);
        if (!existing.isEmpty()) return;

        Weekday[] weekdays = includeSaturday
                ? new Weekday[]{ Weekday.MONDAY, Weekday.TUESDAY, Weekday.WEDNESDAY, Weekday.THURSDAY, Weekday.FRIDAY, Weekday.SATURDAY }
                : new Weekday[]{ Weekday.MONDAY, Weekday.TUESDAY, Weekday.WEDNESDAY, Weekday.THURSDAY, Weekday.FRIDAY };

        LocalTime satEnd = LocalTime.of(14, 0);
        for (Weekday w : weekdays) {
            LocalTime wEnd = (includeSaturday && w == Weekday.SATURDAY) ? satEnd : endTime;
            professionalScheduleRepository.save(ProfessionalSchedule.builder()
                    .professional(professional).company(company).branch(branch).room(room)
                    .weekday(w).startTime(startTime).endTime(wEnd)
                    .isActive(true).source(ScheduleSource.MANUAL).isEditable(true).build());
        }
        log.info("[DemoDataSeeder] Horarios creados: prof={}, room={}", professional.getId(), room.getId());
    }

    private void ensureSchedulePermission(ProfessionalProfile professional, Company company) {
        var assignments = professionalCompanyAssignmentRepository.findByProfessionalAndIsActiveTrue(professional);
        for (ProfessionalCompanyAssignment assignment : assignments) {
            if (!assignment.getCompany().getId().equals(company.getId())) continue;
            Optional<ProfessionalSchedulePermission> existing = schedulePermissionRepository.findByAssignment(assignment);
            if (existing.isEmpty()) {
                schedulePermissionRepository.save(ProfessionalSchedulePermission.builder()
                        .assignment(assignment)
                        .allowsFullManagement(true)
                        .build());
            } else if (!Boolean.TRUE.equals(existing.get().getAllowsFullManagement())) {
                existing.get().setAllowsFullManagement(true);
                schedulePermissionRepository.save(existing.get());
            }
        }
    }

    private void ensureChatConfig(Company company) {
        if (chatConfigRepository.findByCompany(company).isEmpty()) {
            chatConfigRepository.save(ChatConfig.builder()
                    .company(company)
                    .chatEnabled(true)
                    .build());
        }
    }
}
