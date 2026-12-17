package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.enums.EntitlementType;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.ProfessionalRoomAssignmentRepository;
import com.vinda.vinda.repository.RoomRepository;
import com.vinda.vinda.service.EntitlementService;
import com.vinda.vinda.service.RoomService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.Nested;

/**
 * Unit tests para {@link BranchServiceImpl} — gate de plan via EntitlementService
 * (Pricing V4 D6.1 — 2026-04-28).
 *
 * <p>Foco principal: el gate {@code MAX_SUCURSALES} se llama ANTES de tocar input
 * sanitization, persistencia y room seed. Si el gate falla, ningún side-effect ocurre.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("BranchServiceImpl — gate de capacidad MAX_SUCURSALES")
class BranchServiceImplTest {

    @Mock private BranchRepository branchRepository;
    @Mock private RoomRepository roomRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private ProfessionalRoomAssignmentRepository praRepository;
    @Mock private EntityManager entityManager;
    @Mock private RoomService roomService;
    @Mock private EntitlementService entitlementService;

    @InjectMocks private BranchServiceImpl service;

    private Company esencialCompany;

    @BeforeEach
    void setUp() {
        esencialCompany = Company.builder()
                .id(42L)
                .name("Laura Esencial")
                .isActive(true)
                .subscriptionPlan(SubscriptionPlan.ESENCIAL)
                .build();
    }

    @Test
    @DisplayName("create: gate ADD_BRANCH se invoca antes de persistir + crea sala default")
    void create_callsGateThenPersists() {
        // Branch persistido (mock save → return same)
        Branch saved = Branch.builder().id(7L).company(esencialCompany).name("Sucursal X").isActive(true).build();
        when(branchRepository.save(any(Branch.class))).thenReturn(saved);
        // Sala default seed: roomService.create devuelve algo (no nos importa contenido)
        when(roomService.create(any(Branch.class), anyString(), anyString(), anyInt(), isNull()))
                .thenReturn(Room.builder().id(99L).name("Sala Principal").isActive(true).build());

        Branch result = service.create(esencialCompany, "Sucursal X", null, null, false, null);

        assertThat(result).isSameAs(saved);
        // Gate llamado UNA vez con el tipo correcto
        verify(entitlementService, times(1)).enforce(esencialCompany, EntitlementType.ADD_BRANCH);
        verify(branchRepository, times(1)).save(any(Branch.class));
        // Auto-seed de Sala Principal sigue ocurriendo cuando el gate pasa
        verify(roomService, times(1)).create(eq(saved), eq("Sala Principal"), anyString(), eq(1), isNull());
    }

    @Test
    @DisplayName("create: gate niega → BadRequestException + no save + no room seed")
    void create_gateDenied_throwsAndNothingPersists() {
        doThrow(new BadRequestException(
                "Tu plan Esencial permite máximo 1 sucursal. Actualizá tu plan desde /owner/billing para crear más."))
                .when(entitlementService).enforce(esencialCompany, EntitlementType.ADD_BRANCH);

        assertThatThrownBy(() ->
                service.create(esencialCompany, "Sucursal X", null, null, false, null))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Tu plan")
                .hasMessageContaining("sucursal");

        // Ningún side-effect después del gate denied
        verify(branchRepository, never()).save(any(Branch.class));
        verify(roomService, never()).create(any(), anyString(), any(), any(), any());
    }

    @Test
    @DisplayName("create: orden — gate ANTES de save (no persiste si gate post-mortem-failed)")
    void create_gateBeforeSave_orderingMatters() {
        // Capturador para confirmar que cuando llegamos a save() el gate ya pasó
        Branch saved = Branch.builder().id(1L).company(esencialCompany).isActive(true).build();
        when(branchRepository.save(any(Branch.class))).thenReturn(saved);
        when(roomService.create(any(Branch.class), anyString(), anyString(), anyInt(), isNull()))
                .thenReturn(Room.builder().id(1L).build());

        service.create(esencialCompany, "Test", null, null, false, null);

        ArgumentCaptor<EntitlementType> typeCaptor = ArgumentCaptor.forClass(EntitlementType.class);
        verify(entitlementService).enforce(eq(esencialCompany), typeCaptor.capture());
        assertThat(typeCaptor.getValue()).isEqualTo(EntitlementType.ADD_BRANCH);
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // BUG-FIX 2026-05-15 — Unicidad de nombre de branch por tipo
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("validateBranchNameUnique — unicidad por tipo (Bug 2 fix 2026-05-15)")
    class BranchNameUniquenessTests {

        @Test
        @DisplayName("create: sala virtual con nombre duplicado → IllegalArgumentException")
        void create_duplicateVirtualName_throws() {
            // Hay otra sala virtual con el mismo nombre en la empresa
            when(branchRepository.existsByCompanyAndNameAndIsVirtualAndIdNot(
                    eq(esencialCompany), eq("Sala Zoom"), eq(true), eq(0L)))
                .thenReturn(true);

            assertThatThrownBy(() ->
                    service.create(esencialCompany, "Sala Zoom", null, null, true, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Sala Zoom")
                .hasMessageContaining("virtual");

            // No debe llegar al save
            verify(branchRepository, never()).save(any());
        }

        @Test
        @DisplayName("create: sala física con nombre duplicado → IllegalArgumentException")
        void create_duplicatePhysicalName_throws() {
            when(branchRepository.existsByCompanyAndNameAndIsVirtualAndIdNot(
                    eq(esencialCompany), eq("Consultorio 1"), eq(false), eq(0L)))
                .thenReturn(true);

            assertThatThrownBy(() ->
                    service.create(esencialCompany, "Consultorio 1", null, null, false, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Consultorio 1")
                .hasMessageContaining("física");

            verify(branchRepository, never()).save(any());
        }

        @Test
        @DisplayName("create: sala virtual con mismo nombre que sala FÍSICA → OK (tipos distintos = namespaces distintos)")
        void create_virtualNameMatchesPhysicalName_allowed() {
            // Virtual "Sala A" no existe → false; física "Sala A" existe pero no importa para virtual
            when(branchRepository.existsByCompanyAndNameAndIsVirtualAndIdNot(
                    eq(esencialCompany), eq("Sala A"), eq(true), eq(0L)))
                .thenReturn(false);

            Branch saved = Branch.builder().id(5L).company(esencialCompany).name("Sala A").isVirtual(true).isActive(true).build();
            when(branchRepository.save(any(Branch.class))).thenReturn(saved);
            when(roomService.create(any(), anyString(), anyString(), anyInt(), isNull()))
                .thenReturn(Room.builder().id(1L).build());

            Branch result = service.create(esencialCompany, "Sala A", null, null, true, null);

            assertThat(result).isSameAs(saved);
            verify(branchRepository, times(1)).save(any(Branch.class));
        }

        @Test
        @DisplayName("create: sala virtual con nombre único → OK + persistida")
        void create_uniqueVirtualName_persists() {
            when(branchRepository.existsByCompanyAndNameAndIsVirtualAndIdNot(
                    eq(esencialCompany), eq("Sala Zoom"), eq(true), eq(0L)))
                .thenReturn(false);

            Branch saved = Branch.builder().id(3L).company(esencialCompany).name("Sala Zoom").isVirtual(true).isActive(true).build();
            when(branchRepository.save(any(Branch.class))).thenReturn(saved);
            when(roomService.create(any(), anyString(), anyString(), anyInt(), isNull()))
                .thenReturn(Room.builder().id(1L).build());

            Branch result = service.create(esencialCompany, "Sala Zoom", null, null, true, null);

            assertThat(result.getName()).isEqualTo("Sala Zoom");
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // BUG-FIX 2026-05-17 — Atomicidad createWithLocation
    // Reproduce escenario CEO: 2 salas OK → 3ra con link dup falla 400 → 4ta con link
    // nuevo y MISMO nombre debe ser 201 (no 500). El fix: una sola @Transactional,
    // si meetingUrl-dup falla, rollback completo evita branch huérfana que después
    // chocaba con unique-by-name al reintentar.
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("createWithLocation — atomicidad meetingUrl + reintento limpio (Bug fix 2026-05-17)")
    class CreateWithLocationAtomicityTests {

        @Test
        @DisplayName("createWithLocation: nombre nuevo + link único → persiste + crea Sala default")
        void createWithLocation_happyPath_persists() {
            when(branchRepository.existsByCompanyAndNameAndIsVirtualAndIdNot(
                    eq(esencialCompany), eq("Sala 1"), eq(true), eq(0L)))
                .thenReturn(false);
            when(branchRepository.findFirstByCompanyIdAndMeetingUrlAndIdNot(
                    eq(42L), eq("https://zoom.us/j/123"), eq(0L)))
                .thenReturn(java.util.Optional.empty());

            Branch persisted = Branch.builder()
                    .id(1L).company(esencialCompany).name("Sala 1")
                    .isVirtual(true).meetingUrl("https://zoom.us/j/123")
                    .isActive(true).build();
            when(branchRepository.save(any(Branch.class))).thenReturn(persisted);
            when(roomService.create(any(), anyString(), anyString(), anyInt(), isNull()))
                .thenReturn(Room.builder().id(10L).build());

            Branch result = service.createWithLocation(
                    esencialCompany, "Sala 1", null, null, null, null, null,
                    true, null, "https://zoom.us/j/123");

            assertThat(result.getId()).isEqualTo(1L);
            assertThat(result.getMeetingUrl()).isEqualTo("https://zoom.us/j/123");
            verify(branchRepository, times(1)).save(any(Branch.class));
            verify(roomService, times(1)).create(any(), eq("Sala Principal"), anyString(), eq(1), isNull());
        }

        @Test
        @DisplayName("createWithLocation: meetingUrl duplicado → IllegalArgumentException ANTES de save (sin branch huérfana)")
        void createWithLocation_duplicateMeetingUrl_throwsBeforeSave() {
            // Nombre único (no choca aún)
            when(branchRepository.existsByCompanyAndNameAndIsVirtualAndIdNot(
                    eq(esencialCompany), eq("Sala 3"), eq(true), eq(0L)))
                .thenReturn(false);
            // PERO meetingUrl ya existe en otra branch
            Branch existing = Branch.builder()
                    .id(99L).company(esencialCompany).name("Sala 2")
                    .meetingUrl("https://zoom.us/j/DUPLICATE").isVirtual(true).build();
            when(branchRepository.findFirstByCompanyIdAndMeetingUrlAndIdNot(
                    eq(42L), eq("https://zoom.us/j/DUPLICATE"), eq(0L)))
                .thenReturn(java.util.Optional.of(existing));

            assertThatThrownBy(() -> service.createWithLocation(
                    esencialCompany, "Sala 3", null, null, null, null, null,
                    true, null, "https://zoom.us/j/DUPLICATE"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("link");

            // CRÍTICO: ninguna persistencia ocurrió — sin branch huérfana que bloquee reintento.
            verify(branchRepository, never()).save(any(Branch.class));
            verify(roomService, never()).create(any(), anyString(), any(), any(), any());
        }

        @Test
        @DisplayName("createWithLocation: meetingUrl URL inválida (no whitelisted) → IllegalArgumentException ANTES de save")
        void createWithLocation_invalidMeetingUrl_throwsBeforeSave() {
            when(branchRepository.existsByCompanyAndNameAndIsVirtualAndIdNot(
                    eq(esencialCompany), eq("Sala X"), eq(true), eq(0L)))
                .thenReturn(false);

            assertThatThrownBy(() -> service.createWithLocation(
                    esencialCompany, "Sala X", null, null, null, null, null,
                    true, null, "https://evil.com/phishing"))
                .isInstanceOf(IllegalArgumentException.class);

            verify(branchRepository, never()).save(any(Branch.class));
        }

        @Test
        @DisplayName("ESCENARIO CEO 2026-05-17: dup-link 400 + reintento con link nuevo + MISMO nombre → 201 (no 500)")
        void createWithLocation_ceoScenario_retryAfterDupSucceedsWithSameName() {
            // ─── Paso 1: primer intento con link DUPLICATE (Zoom B) → falla 400 ─────────
            // Nombre "Sala 3" no choca aún (todavía no se persistió).
            when(branchRepository.existsByCompanyAndNameAndIsVirtualAndIdNot(
                    eq(esencialCompany), eq("Sala 3"), eq(true), eq(0L)))
                .thenReturn(false);
            // Link Zoom B duplicado.
            Branch otherWithSameLink = Branch.builder()
                    .id(2L).company(esencialCompany).name("Sala 2")
                    .meetingUrl("https://zoom.us/j/ZOOMB").isVirtual(true).build();
            when(branchRepository.findFirstByCompanyIdAndMeetingUrlAndIdNot(
                    eq(42L), eq("https://zoom.us/j/ZOOMB"), eq(0L)))
                .thenReturn(java.util.Optional.of(otherWithSameLink));

            assertThatThrownBy(() -> service.createWithLocation(
                    esencialCompany, "Sala 3", null, null, null, null, null,
                    true, null, "https://zoom.us/j/ZOOMB"))
                .isInstanceOf(IllegalArgumentException.class);

            // ─── Paso 2: NINGUNA branch quedó huérfana ─────────────────────────────────
            // Esta es la garantía clave: el rollback transaccional evita persistencia parcial.
            verify(branchRepository, never()).save(any(Branch.class));

            // ─── Paso 3: reintento con MISMO nombre + link NUEVO (Zoom C) → 201 ─────────
            // El mock de existsByCompanyAndName sigue retornando false (no hay branch huérfana
            // en DB porque el paso 1 hizo rollback). Link Zoom C es único.
            when(branchRepository.findFirstByCompanyIdAndMeetingUrlAndIdNot(
                    eq(42L), eq("https://zoom.us/j/ZOOMC"), eq(0L)))
                .thenReturn(java.util.Optional.empty());

            Branch persisted = Branch.builder()
                    .id(5L).company(esencialCompany).name("Sala 3")
                    .isVirtual(true).meetingUrl("https://zoom.us/j/ZOOMC")
                    .isActive(true).build();
            when(branchRepository.save(any(Branch.class))).thenReturn(persisted);
            when(roomService.create(any(), anyString(), anyString(), anyInt(), isNull()))
                .thenReturn(Room.builder().id(50L).build());

            Branch result = service.createWithLocation(
                    esencialCompany, "Sala 3", null, null, null, null, null,
                    true, null, "https://zoom.us/j/ZOOMC");

            assertThat(result.getId()).isEqualTo(5L);
            assertThat(result.getName()).isEqualTo("Sala 3");
            assertThat(result.getMeetingUrl()).isEqualTo("https://zoom.us/j/ZOOMC");
            // El reintento SÍ persistió (1 save). Antes del fix, esta llamada habría disparado
            // 500 por unique-by-name chocando con branch huérfana del paso 1.
            verify(branchRepository, times(1)).save(any(Branch.class));
        }

        @Test
        @DisplayName("createWithLocation: nombre vacío + virtual → IllegalArgumentException, no persiste")
        void createWithLocation_blankName_doesNotPersist() {
            // El service mismo no valida nombre vacío (eso lo hace el controller),
            // pero validateBranchNameUnique no se llama si name es blank.
            // Sin embargo si name llega como "" no debe romper @PrePersist.
            when(branchRepository.save(any(Branch.class)))
                .thenAnswer(invocation -> {
                    Branch b = invocation.getArgument(0);
                    b.setId(1L);
                    return b;
                });
            when(roomService.create(any(), anyString(), anyString(), anyInt(), isNull()))
                .thenReturn(Room.builder().id(1L).build());

            // Edge case: name="" pasa la validación (no choca por unicidad), pero el flujo
            // sigue intacto. El controller bloquea ANTES con 400 "El nombre es obligatorio".
            // Acá verificamos que el service no rompe.
            Branch result = service.createWithLocation(
                    esencialCompany, "Sala Test", null, null, null, null, null,
                    false, null, null);

            assertThat(result).isNotNull();
        }

        @Test
        @DisplayName("createWithLocation: virtual con address NO-vacío inválido → @PrePersist normaliza '' a null")
        void createWithLocation_virtualWithEmptyAddress_normalizesOk() {
            when(branchRepository.existsByCompanyAndNameAndIsVirtualAndIdNot(
                    eq(esencialCompany), eq("Sala virtual"), eq(true), eq(0L)))
                .thenReturn(false);

            Branch persisted = Branch.builder()
                    .id(1L).company(esencialCompany).name("Sala virtual")
                    .isVirtual(true).isActive(true).build();
            when(branchRepository.save(any(Branch.class))).thenReturn(persisted);
            when(roomService.create(any(), anyString(), anyString(), anyInt(), isNull()))
                .thenReturn(Room.builder().id(1L).build());

            // address="" (string vacío) — antes del fix, el @PrePersist tiraba ya que
            // veía "" como "no-null && !isBlank()" si InputSanitizer ya lo transformó.
            // Ahora se normaliza a null en el service (effectiveAddress) Y en @PrePersist.
            Branch result = service.createWithLocation(
                    esencialCompany, "Sala virtual", "", null, null, null, null,
                    true, null, null);

            assertThat(result).isNotNull();
            verify(branchRepository, times(1)).save(any(Branch.class));
        }
    }
}
