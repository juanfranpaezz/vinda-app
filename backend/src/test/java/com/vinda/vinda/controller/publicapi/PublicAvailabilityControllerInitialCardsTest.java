package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.model.dto.availability.SearchResultCardDTO;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.repository.ProfessionalRoomAssignmentRepository;
import com.vinda.vinda.repository.StrikePolicyRepository;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.AvailabilityService;
import com.vinda.vinda.service.ClientProfileResolver;
import com.vinda.vinda.service.FamilyMemberService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Tests para {@link PublicAvailabilityController#getInitialSearchCards(Integer)} —
 * issue CEO 2026-05-29: las salas virtuales (Branch.isVirtual=true) NO deben
 * aparecer como cards BRANCH en https://vinda.app/search ni inflar el badge
 * FRANCHISE de las empresas que las tienen.
 *
 * <p>Este endpoint ({@code /api/professionals/search/initial-cards}) es el que
 * alimenta {@code UnifiedSearchPage.jsx} vía {@code publicAvailabilityAPI.js}.
 * El fix tiene 3 sitios:
 * <ol>
 *   <li>L177 (Section 2): conteo de branches para badge isFranchise de COMPANY.</li>
 *   <li>L197 (Section 3): listado de branches para cards BRANCH (el CEO-facing).</li>
 *   <li>L219 (Section 3): conteo de branches para badge FRANCHISE_BRANCH.</li>
 * </ol>
 *
 * <p>Modelo Laura V1.0: psicóloga internacional con "Sala Fran"/"Sala Juan"
 * (Zoom/Meet rooms internas) — aparecían como cards SUCURSAL. Bug CEO-reported.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PublicAvailabilityController#getInitialSearchCards — filtrado salas virtuales")
class PublicAvailabilityControllerInitialCardsTest {

    @Mock private AvailabilityService availabilityService;
    @Mock private ProfessionalProfileService professionalProfileService;
    @Mock private ProfessionalProfileRepository professionalProfileRepository;
    @Mock private CompanyRepository companyRepository;
    @Mock private BranchRepository branchRepository;
    @Mock private ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;
    @Mock private ProfessionalRoomAssignmentRepository professionalRoomAssignmentRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private AppointmentService appointmentService;
    @Mock private ClientProfileResolver clientProfileResolver;
    @Mock private SecurityUtils securityUtils;
    @Mock private UserAccountService userAccountService;
    @Mock private StrikePolicyRepository strikePolicyRepository;
    @Mock private FamilyMemberService familyMemberService;

    @InjectMocks private PublicAvailabilityController controller;

    private Company lauraCompany;       // psicóloga internacional — solo salas virtuales
    private Branch lauraSalaVirtual1;   // "Sala Fran"
    private Branch lauraSalaVirtual2;   // "Sala Juan"
    private Company empresaPresencial;
    private Branch sucursalPresencial;

    @BeforeEach
    void setUp() {
        lauraCompany = Company.builder()
                .id(101L)
                .name("Laura Psicología")
                .isActive(true)
                .visibleInPublicSearch(true)
                .category("HEALTH")
                .build();

        // Mismas salas virtuales que UnifiedSearchServiceImplTest — consistencia entre fixes.
        lauraSalaVirtual1 = Branch.builder()
                .id(201L)
                .company(lauraCompany)
                .name("Sala Fran")
                .isVirtual(true)
                .isActive(true)
                .meetingUrl("https://us05web.zoom.us/j/123456")
                .build();

        lauraSalaVirtual2 = Branch.builder()
                .id(202L)
                .company(lauraCompany)
                .name("Sala Juan")
                .isVirtual(true)
                .isActive(true)
                .meetingUrl("https://meet.google.com/abc-defg-hij")
                .build();

        empresaPresencial = Company.builder()
                .id(102L)
                .name("Peluquería Centro")
                .isActive(true)
                .visibleInPublicSearch(true)
                .category("BEAUTY")
                .build();

        sucursalPresencial = Branch.builder()
                .id(301L)
                .company(empresaPresencial)
                .name("Sucursal Av. Corrientes")
                .isVirtual(false)
                .isActive(true)
                .address("Av. Corrientes 1234")
                .build();
    }

    @Test
    @DisplayName("CEO bug: salas virtuales NO aparecen como cards BRANCH en /search")
    void getInitialSearchCards_virtualBranches_notReturnedAsCards() {
        // Profesionales: ninguno para aislar el test a la sección BRANCH.
        when(professionalProfileRepository.findAllWithActiveAccount(any(Pageable.class)))
                .thenReturn(Collections.emptyList());

        // Companies: empty — aislamos el test al stream de branches.
        // (Si fueran no-empty, irían por L177 que ya está cubierto por el assert de Section 2
        // en otro test; acá nos enfocamos en el flag CEO-facing: cards BRANCH virtuales.)
        when(companyRepository.findByIsActiveTrue()).thenReturn(Collections.emptyList());

        // Mix: 2 salas virtuales + 1 sucursal presencial. El controller debe filtrar las 2 virtuales.
        when(branchRepository.findByIsActiveTrue())
                .thenReturn(List.of(lauraSalaVirtual1, lauraSalaVirtual2, sucursalPresencial));

        // findByCompanyAndIsActiveTrueAndIsVirtualFalse para empresaPresencial → 1 sede (DEFAULT, no FRANCHISE_BRANCH)
        when(branchRepository.findByCompanyAndIsActiveTrueAndIsVirtualFalse(empresaPresencial))
                .thenReturn(List.of(sucursalPresencial));

        ResponseEntity<List<SearchResultCardDTO>> response = controller.getInitialSearchCards(20);

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        List<SearchResultCardDTO> cards = response.getBody();
        assertThat(cards).isNotNull();

        // Filtro core: NINGUNA card debe ser una sala virtual.
        assertThat(cards).noneMatch(c -> "BRANCH".equals(c.getType()) && c.getId().equals(201L));
        assertThat(cards).noneMatch(c -> "BRANCH".equals(c.getType()) && c.getId().equals(202L));
        assertThat(cards).noneMatch(c -> "BRANCH".equals(c.getType()) && "Sala Fran".equals(c.getName()));
        assertThat(cards).noneMatch(c -> "BRANCH".equals(c.getType()) && "Sala Juan".equals(c.getName()));

        // Sanity check positivo: la sucursal presencial SÍ aparece como card BRANCH.
        assertThat(cards).anyMatch(c ->
                "BRANCH".equals(c.getType())
                        && c.getId().equals(301L)
                        && "Sucursal Av. Corrientes".equals(c.getName()));
    }

    @Test
    @DisplayName("FRANCHISE_BRANCH badge: empresa con 1 presencial + 2 virtuales NO es franquicia")
    void getInitialSearchCards_oneRealBranchPlusVirtuals_notFranchise() {
        // Empresa con 1 sede presencial + 2 salas virtuales — el badge FRANCHISE_BRANCH debe ser
        // DEFAULT (no FRANCHISE_BRANCH) porque las virtuales no cuentan como sedes de negocio.
        Branch sucursalUnica = Branch.builder()
                .id(401L)
                .company(lauraCompany)
                .name("Consultorio Palermo")
                .isVirtual(false)
                .isActive(true)
                .address("Av. Santa Fe 5000")
                .build();

        when(professionalProfileRepository.findAllWithActiveAccount(any(Pageable.class)))
                .thenReturn(Collections.emptyList());
        when(companyRepository.findByIsActiveTrue()).thenReturn(Collections.emptyList());

        // Listado de branches: 1 presencial + 2 virtuales. El filtro debe dejar pasar solo la presencial.
        when(branchRepository.findByIsActiveTrue())
                .thenReturn(List.of(sucursalUnica, lauraSalaVirtual1, lauraSalaVirtual2));

        // El count para FRANCHISE_BRANCH (L219, ahora findByCompanyAndIsActiveTrueAndIsVirtualFalse):
        // lauraCompany → solo sucursalUnica = 1 → branchMode=DEFAULT (no FRANCHISE_BRANCH).
        when(branchRepository.findByCompanyAndIsActiveTrueAndIsVirtualFalse(lauraCompany))
                .thenReturn(List.of(sucursalUnica));

        ResponseEntity<List<SearchResultCardDTO>> response = controller.getInitialSearchCards(20);
        List<SearchResultCardDTO> cards = response.getBody();

        assertThat(cards).isNotNull();

        // Solo la sucursal presencial aparece, y como DEFAULT (no FRANCHISE_BRANCH).
        SearchResultCardDTO branchCard = cards.stream()
                .filter(c -> "BRANCH".equals(c.getType()))
                .findFirst()
                .orElse(null);

        assertThat(branchCard).isNotNull();
        assertThat(branchCard.getId()).isEqualTo(401L);
        assertThat(branchCard.getPresentationMode()).isEqualTo("DEFAULT");
    }

    @Test
    @DisplayName("isFranchise badge COMPANY: virtuales NO inflan el conteo de sedes")
    void getInitialSearchCards_companyWithVirtuals_isFranchiseExcludesVirtual() {
        // Esta empresa tiene 1 presencial + 1 virtual → no es franquicia (badge DEFAULT).
        Company empresaMixta = Company.builder()
                .id(103L)
                .name("Consultorio Hibrido")
                .isActive(true)
                .visibleInPublicSearch(true)
                .category("HEALTH")
                .build();

        Branch presencialUnica = Branch.builder()
                .id(501L)
                .company(empresaMixta)
                .name("Sede Centro")
                .isVirtual(false)
                .isActive(true)
                .address("Av. Mayo 100")
                .build();

        Branch virtualSecundaria = Branch.builder()
                .id(502L)
                .company(empresaMixta)
                .name("Sala Online")
                .isVirtual(true)
                .isActive(true)
                .meetingUrl("https://meet.google.com/xyz")
                .build();

        when(professionalProfileRepository.findAllWithActiveAccount(any(Pageable.class)))
                .thenReturn(Collections.emptyList());
        when(companyRepository.findByIsActiveTrue()).thenReturn(List.of(empresaMixta));

        // L177 (Section 2) — variante sin virtuales. Solo 1 presencial → isFranchise=false → DEFAULT.
        when(branchRepository.findByCompanyAndIsActiveTrueAndIsVirtualFalse(empresaMixta))
                .thenReturn(List.of(presencialUnica));

        // Section 3 (lista de branches) — sirve mix; el filtro de virtuales saca la 502.
        when(branchRepository.findByIsActiveTrue())
                .thenReturn(List.of(presencialUnica, virtualSecundaria));

        ResponseEntity<List<SearchResultCardDTO>> response = controller.getInitialSearchCards(20);
        List<SearchResultCardDTO> cards = response.getBody();
        assertThat(cards).isNotNull();

        // COMPANY card → DEFAULT (no FRANCHISE) porque solo cuenta 1 sede presencial.
        SearchResultCardDTO companyCard = cards.stream()
                .filter(c -> "COMPANY".equals(c.getType()) && c.getId().equals(103L))
                .findFirst()
                .orElse(null);
        assertThat(companyCard).isNotNull();
        assertThat(companyCard.getPresentationMode()).isEqualTo("DEFAULT");

        // BRANCH card → solo presencialUnica; la virtual NO aparece.
        assertThat(cards).noneMatch(c -> "BRANCH".equals(c.getType()) && c.getId().equals(502L));
        assertThat(cards).anyMatch(c -> "BRANCH".equals(c.getType()) && c.getId().equals(501L));
    }
}
