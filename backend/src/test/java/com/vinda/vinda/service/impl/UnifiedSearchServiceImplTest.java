package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.rating.RatingSummaryDTO;
import com.vinda.vinda.model.dto.search.SearchRequestDTO;
import com.vinda.vinda.model.dto.search.SearchResultDTO;
import com.vinda.vinda.model.dto.search.SearchResultType;
import com.vinda.vinda.model.dto.search.UnifiedSearchResponseDTO;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.monitoring.metrics.SearchMetrics;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.repository.ProfessionalRoomAssignmentRepository;
import com.vinda.vinda.repository.ServiceRepository;
import com.vinda.vinda.service.ProfessionalServiceService;
import com.vinda.vinda.service.RatingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests para {@link UnifiedSearchServiceImpl} — issue CEO 2026-05-29:
 * salas virtuales (Branch.isVirtual=true) NO deben aparecer como tarjetas
 * SUCURSAL en el search público /api/search ni inflar el badge "N sucursales"
 * de las tarjetas COMPANY.
 *
 * <p>Modelo Laura V1.0: las "salas virtuales" son habitaciones internas
 * donde atiende, no sucursales de negocio. Aparecían en https://vinda.app/search
 * como "Sala Fran" / "Sala Juan" — bug reportado por el CEO.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UnifiedSearchServiceImpl — filtrado de salas virtuales en /search")
class UnifiedSearchServiceImplTest {

    @Mock private BranchRepository branchRepository;
    @Mock private CompanyRepository companyRepository;
    @Mock private ProfessionalProfileRepository professionalProfileRepository;
    @Mock private ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;
    @Mock private ProfessionalRoomAssignmentRepository professionalRoomAssignmentRepository;
    @Mock private ServiceRepository serviceRepository;
    @Mock private ProfessionalServiceService professionalServiceService;
    @Mock private RatingService ratingService;
    @Mock private SearchMetrics searchMetrics;

    @InjectMocks private UnifiedSearchServiceImpl service;

    private Company lauraCompany;       // psicóloga internacional — solo salas virtuales
    private Branch lauraSalaVirtual1;   // "Sala Fran"
    private Branch lauraSalaVirtual2;   // "Sala Juan"
    private Branch presencialBranch;    // sucursal física de otra empresa (sanity check positivo)
    private Company empresaPresencial;

    @BeforeEach
    void setUp() {
        // Empresa Laura — visible en search, pero sus branches son TODAS virtuales.
        lauraCompany = Company.builder()
                .id(101L)
                .name("Laura Psicología")
                .isActive(true)
                .visibleInPublicSearch(true)
                .build();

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

        // Empresa con sucursal presencial real — debe SEGUIR apareciendo en /search.
        empresaPresencial = Company.builder()
                .id(102L)
                .name("Peluquería Centro")
                .isActive(true)
                .visibleInPublicSearch(true)
                .build();

        presencialBranch = Branch.builder()
                .id(301L)
                .company(empresaPresencial)
                .name("Sucursal Av. Corrientes")
                .isVirtual(false)
                .isActive(true)
                .address("Av. Corrientes 1234")
                .build();
    }

    /**
     * Helper: mock RatingService devuelve siempre "sin ratings suficientes" para
     * que el flujo no dependa de averages reales.
     */
    private void stubRatingServiceEmpty() {
        RatingSummaryDTO empty = RatingSummaryDTO.builder()
                .hasEnoughRatings(false)
                .totalCount(0L)
                .build();
        lenient().when(ratingService.getBranchSummary(anyLong())).thenReturn(empty);
        lenient().when(ratingService.getProfessionalSummary(anyLong())).thenReturn(empty);
    }

    // ───────────────────────────── Test (a) ─────────────────────────────
    // searchBranches usa el repo findByIsActiveTrueAndIsVirtualFalse, así que el
    // caso típico (filtrar virtuales) se valida verificando QUÉ repo se invoca
    // + qué resultados llegan al SearchResultDTO list.

    @Test
    @DisplayName("/search BRANCH: NO incluye salas virtuales (Sala Fran / Sala Juan ocultas)")
    void searchBranches_excludesVirtualRooms() {
        // El nuevo repo method devuelve SOLO la branch presencial — las virtuales de Laura
        // las filtró la query a nivel DB (isVirtual = false en el JPQL).
        when(branchRepository.findByIsActiveTrueAndIsVirtualFalse(any(Pageable.class)))
                .thenReturn(List.of(presencialBranch));

        // Stubs requeridos por el flujo de searchBranches downstream
        when(serviceRepository.findActiveServiceNamesByCompanyIdIn(anyList()))
                .thenReturn(Collections.emptyList());
        // List.of(new Object[]{...}) infiere List<Object> — explicit cast a List<Object[]> para Mockito.
        List<Object[]> branchCountRows = new java.util.ArrayList<>();
        branchCountRows.add(new Object[]{102L, 1L});
        when(branchRepository.countActiveNonVirtualByCompanyIdIn(anyList()))
                .thenReturn(branchCountRows);
        when(professionalCompanyAssignmentRepository.countActiveByCompanyIdIn(anyList()))
                .thenReturn(Collections.emptyList());
        stubRatingServiceEmpty();

        SearchRequestDTO req = SearchRequestDTO.builder()
                .query("")
                .type("BRANCH")
                .build();

        UnifiedSearchResponseDTO response = service.search(req);

        // Verificación 1: el repo VIEJO findByIsActiveTrue NO se invoca — eso es
        // garantía de que las virtuales no entran ni siquiera al stream.
        verify(branchRepository, never()).findByIsActiveTrue(any(Pageable.class));
        verify(branchRepository).findByIsActiveTrueAndIsVirtualFalse(any(Pageable.class));

        // Verificación 2: en el resultado NO aparecen las salas virtuales de Laura.
        List<SearchResultDTO> branchResults = response.getResults().stream()
                .filter(r -> r.getType() == SearchResultType.BRANCH)
                .toList();

        assertThat(branchResults).noneMatch(r -> "Sala Fran".equals(r.getName()));
        assertThat(branchResults).noneMatch(r -> "Sala Juan".equals(r.getName()));
        assertThat(branchResults).anyMatch(r -> "Sucursal Av. Corrientes".equals(r.getName()));
    }

    // ───────────────────────────── Test (b) ─────────────────────────────
    // En el path "ALL" expansion (typeFilter=ALL), cuando una Company matchea
    // y se expanden sus branches, también hay que excluir virtuales.

    @Test
    @DisplayName("/search ALL: Company Laura matchea pero sus salas virtuales NO se agregan como BRANCH cards")
    void searchAll_expansionExcludesVirtualRoomsFromCompanyBranches() {
        // Empresa Laura visible en search — devuelta por findByIsActiveTrue de companies.
        when(companyRepository.findByIsActiveTrue(any(Pageable.class)))
                .thenReturn(List.of(lauraCompany));

        // Path searchBranches inicial: el repo NUEVO devuelve solo presenciales (Laura no aparece).
        when(branchRepository.findByIsActiveTrueAndIsVirtualFalse(any(Pageable.class)))
                .thenReturn(Collections.emptyList());

        // Path searchProfessionals: vacío para aislar el efecto al expansion path.
        when(professionalProfileRepository.findAllWithActiveAccount(any(Pageable.class)))
                .thenReturn(Collections.emptyList());

        // Path ALL expansion: companyRepository.findAllById devuelve la Laura matcheada,
        // y findActiveNonVirtualByCompanyIdIn debe devolver lista vacía (sus 2 branches son virtuales).
        when(companyRepository.findAllById(anyList())).thenReturn(List.of(lauraCompany));
        when(branchRepository.findActiveNonVirtualByCompanyIdIn(anyList()))
                .thenReturn(Collections.emptyList());
        when(professionalProfileRepository.findByCompanyIdIn(anyList()))
                .thenReturn(Collections.emptyList());

        // convertCompanyToResult llama findByCompanyAndIsActiveTrueAndIsVirtualFalse — vacío para Laura.
        when(branchRepository.findByCompanyAndIsActiveTrueAndIsVirtualFalse(any(Company.class)))
                .thenReturn(Collections.emptyList());

        // Stubs neutros que el flujo igual invoca.
        when(serviceRepository.findByCompanyAndIsActiveTrue(any(Company.class)))
                .thenReturn(Collections.emptyList());

        SearchRequestDTO req = SearchRequestDTO.builder()
                .query("laura")
                .type("ALL")
                .build();

        UnifiedSearchResponseDTO response = service.search(req);

        // Verificación 1: el repo VIEJO findActiveByCompanyIdIn NO se invoca — su reemplazo lo hace.
        verify(branchRepository, never()).findActiveByCompanyIdIn(anyList());
        verify(branchRepository).findActiveNonVirtualByCompanyIdIn(anyList());

        // Verificación 2: ningún resultado BRANCH (Laura solo tiene virtuales que ya quedaron filtradas).
        List<SearchResultDTO> branchResults = response.getResults().stream()
                .filter(r -> r.getType() == SearchResultType.BRANCH)
                .toList();
        assertThat(branchResults).isEmpty();

        // Verificación 3: Laura SÍ aparece como tarjeta COMPANY (sigue siendo buscable).
        List<SearchResultDTO> companyResults = response.getResults().stream()
                .filter(r -> r.getType() == SearchResultType.COMPANY)
                .toList();
        assertThat(companyResults).anyMatch(r -> "Laura Psicología".equals(r.getName()));
    }

    // ───────────────────────────── Test (c) ─────────────────────────────
    // El badge "N sucursales" en una tarjeta COMPANY debe contar SOLO presenciales.
    // Laura con 2 salas virtuales + 0 presenciales debe mostrar branchesCount=0, no 2.

    @Test
    @DisplayName("/search COMPANY: badge 'N sucursales' cuenta solo presenciales (Laura → 0)")
    void searchCompanies_badgeExcludesVirtualBranches() {
        when(companyRepository.findByIsActiveTrue(any(Pageable.class)))
                .thenReturn(List.of(lauraCompany));

        // findByCompanyAndIsActiveTrueAndIsVirtualFalse (el nuevo) devuelve vacío para Laura.
        when(branchRepository.findByCompanyAndIsActiveTrueAndIsVirtualFalse(lauraCompany))
                .thenReturn(Collections.emptyList());

        when(serviceRepository.findByCompanyAndIsActiveTrue(any(Company.class)))
                .thenReturn(Collections.emptyList());

        SearchRequestDTO req = SearchRequestDTO.builder()
                .query("laura")
                .type("COMPANY")
                .build();

        UnifiedSearchResponseDTO response = service.search(req);

        // Verificación 1: NO se llamó al método viejo (que contaba virtuales).
        verify(branchRepository, never()).findByCompanyAndIsActiveTrue(lauraCompany);
        verify(branchRepository).findByCompanyAndIsActiveTrueAndIsVirtualFalse(lauraCompany);

        SearchResultDTO lauraCard = response.getResults().stream()
                .filter(r -> r.getType() == SearchResultType.COMPANY && "Laura Psicología".equals(r.getName()))
                .findFirst()
                .orElseThrow();

        // Verificación 2: badge "N sucursales" = 0 (no 2 mentiroso por incluir virtuales).
        assertThat(lauraCard.getBranchesCount()).isEqualTo(0);
        // Verificación 3: presentationMode NO es FRANCHISE (FRANCHISE exige >=2 presenciales).
        assertThat(lauraCard.getPresentationMode()).isEqualTo("DEFAULT");
    }

    // ───────────────────────────── Test (d) ─────────────────────────────
    // Profesional Laura (con SOLO sala virtual) debe SEGUIR siendo buscable
    // como PROFESSIONAL — el filtro de virtuales aplica a BRANCH/COMPORTAMIENTO
    // de badge, no a profesionales.

    @Test
    @DisplayName("/search PROFESSIONAL: Laura con SOLO sala virtual sigue siendo buscable")
    void searchProfessionals_virtualOnlyProfessionalRemainsSearchable() {
        ProfessionalProfile lauraProf = ProfessionalProfile.builder()
                .id(401L)
                .fullName("Laura Psicóloga")
                .bio("Psicóloga clínica internacional")
                .build();

        when(professionalProfileRepository.findAllWithActiveAccount(any(Pageable.class)))
                .thenReturn(List.of(lauraProf));

        // Sin asignaciones registradas — el profesional es independiente desde el punto
        // de vista del search; la lógica de detectIndependent fallará por mocks vacíos,
        // pero el profesional debe seguir apareciendo con presentationMode=DEFAULT.
        when(professionalCompanyAssignmentRepository.findActiveByProfessionalsIn(anyList()))
                .thenReturn(Collections.emptyList());

        stubRatingServiceEmpty();

        SearchRequestDTO req = SearchRequestDTO.builder()
                .query("laura")
                .type("PROFESSIONAL")
                .build();

        UnifiedSearchResponseDTO response = service.search(req);

        // Verificación 1: ningún path de filtrado de virtuales toca branches aquí.
        verify(branchRepository, never()).findByIsActiveTrueAndIsVirtualFalse(any(Pageable.class));

        // Verificación 2: Laura aparece como PROFESSIONAL.
        List<SearchResultDTO> profResults = response.getResults().stream()
                .filter(r -> r.getType() == SearchResultType.PROFESSIONAL)
                .toList();
        assertThat(profResults).anyMatch(r -> "Laura Psicóloga".equals(r.getName()));
    }
}
