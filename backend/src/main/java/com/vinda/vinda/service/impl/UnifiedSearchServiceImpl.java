package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.search.*;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.monitoring.metrics.SearchMetrics;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.UnifiedSearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Implementación del servicio de búsqueda unificada.
 * 
 * Algoritmo de scoring basado en:
 * - Exact match (50 puntos)
 * - Partial match (30 puntos)
 * - Tag match (10 puntos)
 * - Rating (10 puntos)
 * - Distance (penalización)
 * - Availability boost (5 puntos)
 */
@Slf4j
@org.springframework.stereotype.Service
@RequiredArgsConstructor
public class UnifiedSearchServiceImpl implements UnifiedSearchService {

    private final BranchRepository branchRepository;
    private final CompanyRepository companyRepository;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;
    private final ProfessionalRoomAssignmentRepository professionalRoomAssignmentRepository;
    private final ServiceRepository serviceRepository;
    private final com.vinda.vinda.service.ProfessionalServiceService professionalServiceService;
    private final com.vinda.vinda.service.RatingService ratingService;
    // Vector-DB analysis 2026-04-25 Rec 2: instrumentation to inform post-launch decision on
    // whether to adopt a vector DB. Recorded once per search() call after results are computed.
    private final SearchMetrics searchMetrics;

    @Override
    @Transactional(readOnly = true)
    public UnifiedSearchResponseDTO search(SearchRequestDTO request) {
        long startTime = System.currentTimeMillis();
        
        String query = request.getQuery() != null ? request.getQuery().toLowerCase().trim() : "";
        String typeFilter = request.getType() != null ? request.getType().toUpperCase() : "ALL";
        
        log.info("🔍 [SEARCH START] query='{}', type='{}', location=({},{})", 
                 query, typeFilter, request.getLatitude(), request.getLongitude());
        
        List<SearchResultDTO> results = new ArrayList<>();
        
        // Buscar en cada entidad según el filtro
        if ("ALL".equals(typeFilter) || "BRANCH".equals(typeFilter)) {
            results.addAll(searchBranches(query, request));
        }
        
        if ("ALL".equals(typeFilter) || "PROFESSIONAL".equals(typeFilter)) {
            results.addAll(searchProfessionals(query, request));
        }
        
        if ("ALL".equals(typeFilter) || "COMPANY".equals(typeFilter)) {
            List<SearchResultDTO> companyResults = searchCompanies(query, request);
            results.addAll(companyResults);

            log.info("🔍 [SEARCH] Found {} companies", companyResults.size());

            // SOLO expandir resultados si el filtro es "ALL".
            // WAVE-B4 fix CAT09-P-004 (audit 2026-04-25): batch all expansion queries — was 3 queries per
            // company × N companies (~40 queries for 20 results). Now 3 total queries regardless of N.
            if ("ALL".equals(typeFilter) && !companyResults.isEmpty()) {
                List<Long> companyIds = companyResults.stream()
                        .map(SearchResultDTO::getId)
                        .filter(java.util.Objects::nonNull)
                        .distinct()
                        .toList();

                // 1 query: load active companies (was N findById in loop).
                Map<Long, Company> companiesById = companyRepository.findAllById(companyIds).stream()
                        .collect(Collectors.toMap(Company::getId, c -> c));

                // 1 query: load all active branches grouped by companyId.
                // Issue CEO 2026-05-29: filtrar virtuales también en el path ALL-expansion para que
                // matchear una Company no arrastre sus salas virtuales como tarjetas BRANCH.
                List<Branch> allBranches = branchRepository.findActiveNonVirtualByCompanyIdIn(companyIds);
                Map<Long, List<Branch>> branchesByCompanyId = allBranches.stream()
                        .filter(b -> b.getCompany() != null)
                        .collect(Collectors.groupingBy(b -> b.getCompany().getId()));

                // 1 query: load all professionals grouped by companyId (paired with companyId in projection).
                List<Object[]> profRows = professionalProfileRepository.findByCompanyIdIn(companyIds);
                Map<Long, List<ProfessionalProfile>> profsByCompanyId = new HashMap<>();
                for (Object[] row : profRows) {
                    ProfessionalProfile pp = (ProfessionalProfile) row[0];
                    Long cid = ((Number) row[1]).longValue();
                    profsByCompanyId.computeIfAbsent(cid, k -> new ArrayList<>()).add(pp);
                }

                for (SearchResultDTO companyResult : companyResults) {
                    try {
                        Company company = companiesById.get(companyResult.getId());
                        if (company == null) continue;

                        List<Branch> companyBranches = branchesByCompanyId.getOrDefault(company.getId(), List.of());
                        for (Branch branch : companyBranches) {
                            SearchResultDTO branchResult = convertBranchToResult(branch, query, request);
                            branchResult.setRelevanceScore(branchResult.getRelevanceScore() + 10);
                            results.add(branchResult);
                        }

                        List<ProfessionalProfile> companyProfessionals = profsByCompanyId.getOrDefault(company.getId(), List.of());
                        for (ProfessionalProfile prof : companyProfessionals) {
                            try {
                                SearchResultDTO profResult = convertProfessionalToResult(prof, query, request);
                                profResult.setRelevanceScore(profResult.getRelevanceScore() + 10);
                                results.add(profResult);
                            } catch (Exception e) {
                                log.error("[ERROR] [SEARCH] Error converting professional {} for company {}: {}",
                                        prof.getId(), company.getId(), e.getMessage(), e);
                            }
                        }
                    } catch (Exception e) {
                        log.error("[ERROR] [SEARCH] Error expanding company {}: {}", companyResult.getId(), e.getMessage(), e);
                    }
                }
            }
        }
        
        // Ordenar por relevancia (score descendente)
        String sortBy = request.getSortBy() != null ? request.getSortBy() : "RELEVANCE";
        sortResults(results, sortBy);
        
        // Aplicar paginación
        int page = request.getPage() != null ? request.getPage() : 0;
        int pageSize = request.getPageSize() != null ? request.getPageSize() : 20;
        int start = page * pageSize;
        int end = Math.min(start + pageSize, results.size());
        
        List<SearchResultDTO> paginatedResults = start < results.size() 
            ? results.subList(start, end) 
            : Collections.emptyList();
        
        // Calcular facets
        SearchFacetsDTO facets = calculateFacets(results);
        
        long executionTime = System.currentTimeMillis() - startTime;
        log.info("Search completed: {} results in {}ms", results.size(), executionTime);

        // Vector-DB analysis Rec 2: emit metrics for every search. topScore reads from the
        // pre-pagination result set so it reflects "the best we found", not "what's on this page".
        // Failure to record metrics MUST NOT bubble — handled inside SearchMetrics.
        double topScore = results.stream()
                .mapToDouble(SearchResultDTO::getRelevanceScore)
                .max()
                .orElse(0.0);
        searchMetrics.recordSearch(query, typeFilter, results.size(), topScore, executionTime, request.getClientId());

        return UnifiedSearchResponseDTO.builder()
            .results(paginatedResults)
            .totalResults((long) results.size())
            .facets(facets)
            .query(query)
            .appliedFilters(buildFiltersMap(request))
            .executionTimeMs(executionTime)
            .build();
    }

    /**
     * Busca sucursales activas.
     * Fix Problem #1 (Round 3): pre-load services per company in 1 batch query (was N queries via extractBranchTags).
     * Fix Problem #5 (Round 3): cap at 500 branches to prevent full-table OOM (same as professionals).
     * Fix Problem #7 (Round 3): pre-compute active branch counts per company in 1 query to replace
     *   isClinicBranch()/isFranchiseBranch() which each fired a findByCompanyAndIsActiveTrue() per branch.
     */
    private List<SearchResultDTO> searchBranches(String query, SearchRequestDTO request) {
        // Cap at 500 — pagination applied in Java after scoring.
        // Issue CEO 2026-05-29: excluir isVirtual=true — las salas virtuales son habitaciones internas
        // (modelo Laura), no sucursales de negocio; nunca deben aparecer como tarjetas SUCURSAL en /search.
        List<Branch> branches = branchRepository.findByIsActiveTrueAndIsVirtualFalse(PageRequest.of(0, 500)).stream()
                // Only include branches whose company is visible in public search
                .filter(b -> b.getCompany() != null && Boolean.TRUE.equals(b.getCompany().getVisibleInPublicSearch()))
                .collect(Collectors.toList());

        if (branches.isEmpty()) return Collections.emptyList();

        // Batch: service names per company (was 1 query per branch in extractBranchTags)
        List<Long> companyIds = branches.stream()
                .map(b -> b.getCompany().getId())
                .distinct()
                .collect(Collectors.toList());

        Map<Long, List<String>> serviceNamesByCompanyId = buildServiceNamesByCompanyId(companyIds);

        // Batch: active branch count per company (was 1-2 queries per branch in isClinicBranch/isFranchiseBranch)
        Map<Long, Long> branchCountByCompanyId = buildActiveBranchCountByCompanyId(companyIds);

        // Batch: professional count per company (reuse existing method)
        Map<Long, Integer> profCountByCompanyId = buildProfessionalCountByCompanyId(companyIds);

        double minScore = (query != null && !query.isEmpty()) ? 15.0 : 0.0;

        return branches.stream()
            .map(branch -> convertBranchToResult(branch, query, request,
                    serviceNamesByCompanyId, branchCountByCompanyId, profCountByCompanyId))
            .filter(result -> result.getRelevanceScore() >= minScore)
            .collect(Collectors.toList());
    }

    /** Builds a map of companyId → list of active service names for batch tag extraction. */
    private Map<Long, List<String>> buildServiceNamesByCompanyId(List<Long> companyIds) {
        if (companyIds.isEmpty()) return Collections.emptyMap();
        List<Object[]> rows = serviceRepository.findActiveServiceNamesByCompanyIdIn(companyIds);
        Map<Long, List<String>> result = new HashMap<>();
        for (Object[] row : rows) {
            Long companyId = ((Number) row[0]).longValue();
            String name = (String) row[1];
            result.computeIfAbsent(companyId, k -> new ArrayList<>()).add(name.toLowerCase());
        }
        return result;
    }

    /**
     * Builds a map of companyId → active NON-VIRTUAL branch count using a single GROUP BY query.
     * Issue CEO 2026-05-29: el conteo alimenta presentationMode (CLINIC / FRANCHISE_BRANCH / DEFAULT)
     * en convertBranchToResult. Si contara virtuales, una empresa con 0 presenciales + 3 virtuales
     * quedaría marcada como FRANCHISE_BRANCH, lo cual es semánticamente incorrecto.
     */
    private Map<Long, Long> buildActiveBranchCountByCompanyId(List<Long> companyIds) {
        if (companyIds.isEmpty()) return Collections.emptyMap();
        List<Object[]> rows = branchRepository.countActiveNonVirtualByCompanyIdIn(companyIds);
        Map<Long, Long> result = new HashMap<>();
        for (Object[] row : rows) {
            Long companyId = ((Number) row[0]).longValue();
            Long count = ((Number) row[1]).longValue();
            result.put(companyId, count);
        }
        return result;
    }

    /** Builds a map of companyId → active professional count using a single GROUP BY query. */
    private Map<Long, Integer> buildProfessionalCountByCompanyId(List<Long> companyIds) {
        if (companyIds.isEmpty()) return Collections.emptyMap();
        List<Object[]> rows = professionalCompanyAssignmentRepository.countActiveByCompanyIdIn(companyIds);
        Map<Long, Integer> result = new HashMap<>();
        for (Object[] row : rows) {
            Long companyId = ((Number) row[0]).longValue();
            Integer count = ((Number) row[1]).intValue();
            result.put(companyId, count);
        }
        return result;
    }

    /**
     * Busca profesionales activos.
     * N-21/N-22: Pre-fetch all company assignments in 1 batch query.
     * Builds a Map<professionalId, List<assignment>> used throughout conversion.
     */
    private List<SearchResultDTO> searchProfessionals(String query, SearchRequestDTO request) {
        List<ProfessionalProfile> professionals = professionalProfileRepository.findAllWithActiveAccount(PageRequest.of(0, 500));

        // N-21 FIX: single batch query for all assignments (was N queries)
        List<ProfessionalCompanyAssignment> allAssignments =
                professionalCompanyAssignmentRepository.findActiveByProfessionalsIn(professionals);

        Map<Long, List<ProfessionalCompanyAssignment>> assignmentsByProfId = allAssignments.stream()
                .collect(Collectors.groupingBy(a -> a.getProfessional().getId()));

        // Excluir profesionales que solo tienen asignaciones "scheduleOnly" (horarios internos)
        professionals = professionals.stream()
            .filter(prof -> {
                var assignments = assignmentsByProfId.getOrDefault(prof.getId(), List.of());
                if (assignments.isEmpty()) return true; // sin asignaciones = profesional independiente
                return assignments.stream().anyMatch(a -> !Boolean.TRUE.equals(a.getScheduleOnly()));
            })
            .collect(Collectors.toList());

        double minScore = (query != null && !query.isEmpty()) ? 15.0 : 0.0;

        return professionals.stream()
            .map(prof -> convertProfessionalToResult(prof, query, request, assignmentsByProfId))
            .filter(result -> result.getRelevanceScore() >= minScore)
            .collect(Collectors.toList());
    }

    /**
     * Busca empresas activas.
     * Fix Problem #5 (Round 3): cap at 500 to prevent full-table OOM.
     */
    private List<SearchResultDTO> searchCompanies(String query, SearchRequestDTO request) {
        List<Company> companies = companyRepository.findByIsActiveTrue(PageRequest.of(0, 500));

        if (companies.isEmpty()) return Collections.emptyList();

        double minScore = (query != null && !query.isEmpty()) ? 15.0 : 0.0;

        return companies.stream()
            // Only show companies visible in public search (consistent with /api/public/companies)
            .filter(c -> Boolean.TRUE.equals(c.getVisibleInPublicSearch()))
            .map(company -> convertCompanyToResult(company, query, request))
            .filter(result -> result.getRelevanceScore() >= minScore)
            .collect(Collectors.toList());
    }

    /**
     * Convierte Branch a SearchResultDTO usando mapas pre-cargados (batch mode).
     * Fix Problem #1 (Round 3): uses pre-fetched serviceNames instead of querying per branch.
     * Fix Problem #7 (Round 3): uses pre-computed branch/prof counts instead of per-branch queries.
     */
    private SearchResultDTO convertBranchToResult(Branch branch, String query, SearchRequestDTO request,
            Map<Long, List<String>> serviceNamesByCompanyId,
            Map<Long, Long> branchCountByCompanyId,
            Map<Long, Integer> profCountByCompanyId) {
        Long companyId = branch.getCompany().getId();
        List<String> tags = extractBranchTagsFromMap(branch, serviceNamesByCompanyId.getOrDefault(companyId, Collections.emptyList()));
        Double distance = calculateDistance(branch, request);
        double score = calculateRelevanceScore(query, branch.getName(), tags, null, distance);

        long activeBranchCount = branchCountByCompanyId.getOrDefault(companyId, 0L);
        int activeProfCount = profCountByCompanyId.getOrDefault(companyId, 0);

        String presentationMode;
        if (activeBranchCount == 1 && activeProfCount >= 2) {
            presentationMode = "CLINIC";
        } else if (activeBranchCount >= 2) {
            presentationMode = "FRANCHISE_BRANCH";
        } else {
            presentationMode = "DEFAULT";
        }

        var branchRatingSummary = ratingService.getBranchSummary(branch.getId());
        Double branchRating = branchRatingSummary.getHasEnoughRatings() ? branchRatingSummary.getBranchAverage() : null;
        int branchReviewCount = branchRatingSummary.getTotalCount() != null ? branchRatingSummary.getTotalCount().intValue() : 0;

        return SearchResultDTO.builder()
                .type(SearchResultType.BRANCH)
                .id(branch.getId())
                .name(branch.getName())
                .subtitle(branch.getCompany().getName())
                .address(branch.getAddress())
                .rating(branchRating)
                .reviewCount(branchReviewCount)
                .tags(tags)
                .distance(distance)
                .availability("UNKNOWN")
                .professionalsCount(activeProfCount)
                .branchesCount(null)
                .imageUrl(null)
                .relevanceScore(score)
                .companyId(companyId)
                .presentationMode(presentationMode)
                .build();
    }

    /**
     * Legacy overload — still used in company-expansion path (ALL type filter).
     * Calls through to the batch version with empty maps (falls back to live queries).
     */
    private SearchResultDTO convertBranchToResult(Branch branch, String query, SearchRequestDTO request) {
        List<String> tags = extractBranchTags(branch);
        Double distance = calculateDistance(branch, request);
        double score = calculateRelevanceScore(query, branch.getName(), tags, null, distance);
        int profCount = getProfessionalsCountForBranch(branch.getId());
        String presentationMode;
        if (isClinicBranch(branch)) {
            presentationMode = "CLINIC";
        } else if (isFranchiseBranch(branch)) {
            presentationMode = "FRANCHISE_BRANCH";
        } else {
            presentationMode = "DEFAULT";
        }
        var branchRatingSummary = ratingService.getBranchSummary(branch.getId());
        Double branchRating = branchRatingSummary.getHasEnoughRatings() ? branchRatingSummary.getBranchAverage() : null;
        int branchReviewCount = branchRatingSummary.getTotalCount() != null ? branchRatingSummary.getTotalCount().intValue() : 0;
        return SearchResultDTO.builder()
                .type(SearchResultType.BRANCH)
                .id(branch.getId())
                .name(branch.getName())
                .subtitle(branch.getCompany().getName())
                .address(branch.getAddress())
                .rating(branchRating)
                .reviewCount(branchReviewCount)
                .tags(tags)
                .distance(distance)
                .availability("UNKNOWN")
                .professionalsCount(profCount)
                .branchesCount(null)
                .imageUrl(null)
                .relevanceScore(score)
                .companyId(branch.getCompany().getId())
                .presentationMode(presentationMode)
                .build();
    }

    /**
     * Convierte ProfessionalProfile a SearchResultDTO (legacy overload — sin mapa pre-cargado).
     * Usado en expansión de empresa (path ALL) donde no hay mapa disponible.
     */
    private SearchResultDTO convertProfessionalToResult(ProfessionalProfile prof, String query, SearchRequestDTO request) {
        return convertProfessionalToResult(prof, query, request, null);
    }

    /**
     * Convierte ProfessionalProfile a SearchResultDTO.
     * N-21/N-22: assignmentsByProfId puede ser nulo (fallback al repositorio) o pre-cargado (batch mode).
     * Si el profesional es INDEPENDENT, enriquece el resultado con presentationMode y datos
     * de la sucursal/sala única para que el frontend pueda omitir pasos de selección.
     */
    private SearchResultDTO convertProfessionalToResult(ProfessionalProfile prof, String query,
            SearchRequestDTO request, Map<Long, List<ProfessionalCompanyAssignment>> assignmentsByProfId) {
        List<String> tags = extractProfessionalTags(prof);

        double score = calculateRelevanceScore(query, prof.getFullName(), tags, null, null);

        int branchCount = getBranchesCountForProfessional(prof.getId());

        // Detectar modo de presentación: INDEPENDENT tiene prioridad sobre CLINIC_PROFESSIONAL
        String presentationMode = "DEFAULT";
        Long companyId = null;
        Object typeSpecificData = null;

        // Use pre-fetched assignments when available (N-21 batch mode), fallback to repo otherwise
        List<ProfessionalCompanyAssignment> profAssignments = (assignmentsByProfId != null)
                ? assignmentsByProfId.getOrDefault(prof.getId(), List.of())
                : professionalCompanyAssignmentRepository.findByProfessionalAndIsActiveTrue(prof);

        Optional<IndependentInfo> independentOpt = detectIndependent(prof, profAssignments);
        if (independentOpt.isPresent()) {
            IndependentInfo info = independentOpt.get();
            presentationMode = "INDEPENDENT";
            companyId = info.company().getId();
            typeSpecificData = Map.of(
                    "branchId",      info.branch().getId(),
                    "roomId",        info.room().getId(),
                    "branchAddress", info.branch().getAddress() != null ? info.branch().getAddress() : "",
                    "branchName",    info.branch().getName() != null ? info.branch().getName() : ""
            );
        } else {
            Optional<ClinicProfessionalInfo> clinicOpt = detectClinicProfessional(prof, profAssignments);
            if (clinicOpt.isPresent()) {
                ClinicProfessionalInfo info = clinicOpt.get();
                presentationMode = "CLINIC_PROFESSIONAL";
                companyId = info.company().getId();
                typeSpecificData = Map.of(
                        "branchId",      info.branch().getId(),
                        "branchAddress", info.branch().getAddress() != null ? info.branch().getAddress() : "",
                        "branchName",    info.branch().getName() != null ? info.branch().getName() : "",
                        "clinicName",    info.company().getName() != null ? info.company().getName() : ""
                );
            } else {
                Optional<ItinerantInfo> itinerantOpt = detectItinerant(prof, profAssignments);
                if (itinerantOpt.isPresent()) {
                    ItinerantInfo info = itinerantOpt.get();
                    presentationMode = "ITINERANT";
                    // Sin companyId fijo; el cliente elige sucursal en el modal
                    typeSpecificData = Map.of(
                            "locationCount", info.locationCount(),
                            "companyNames",  info.companyNames()
                    );
                }
            }
        }

        // N-22: Rating del profesional (single query per professional — acceptable, no loop pattern here)
        var profRatingSummary = ratingService.getProfessionalSummary(prof.getId());
        Double profRating = profRatingSummary.getHasEnoughRatings() ? profRatingSummary.getProfessionalAverage() : null;
        int profReviewCount = profRatingSummary.getTotalCount() != null ? profRatingSummary.getTotalCount().intValue() : 0;

        return SearchResultDTO.builder()
                .type(SearchResultType.PROFESSIONAL)
                .id(prof.getId())
                .name(prof.getFullName())
                .subtitle(prof.getBio())
                .address(null)
                .rating(profRating)
                .reviewCount(profReviewCount)
                .tags(tags)
                .distance(null)
                .availability("UNKNOWN")
                .professionalsCount(null)
                .branchesCount(branchCount)
                .imageUrl(prof.getAvatarUrl())
                .relevanceScore(score)
                .presentationMode(presentationMode)
                .companyId(companyId)
                .typeSpecificData(typeSpecificData)
                .build();
    }

    // ── Detección de modos de presentación ───────────────────────────────────

    /**
     * Datos resultantes de la detección INDEPENDENT.
     * Usados para enriquecer el resultado de búsqueda con branchId/roomId pre-cargados.
     */
    private record IndependentInfo(Company company, Branch branch, Room room) {}

    /**
     * Datos resultantes de la detección CLINIC_PROFESSIONAL.
     * Similar a IndependentInfo pero sin la restricción de 1 sala (la clínica puede tener varias).
     */
    private record ClinicProfessionalInfo(Company company, Branch branch) {}

    /**
     * Datos resultantes de la detección ITINERANT.
     * Contiene la cantidad de empresas y sus nombres para mostrar contexto al cliente.
     */
    private record ItinerantInfo(int locationCount, String companyNames) {}

    /**
     * Determina si un profesional califica como INDEPENDENT:
     *  1. Tiene exactamente 1 empresa activa asignada.
     *  2. Es el owner de esa empresa.
     *  3. La empresa tiene exactamente 1 sucursal activa.
     *  4. La empresa tiene exactamente 1 profesional activo asignado.
     *  5. El profesional tiene exactamente 1 sala activa asignada.
     *
     * Con estas condiciones, el flujo de reserva no requiere pasos de selección
     * de empresa, sucursal ni sala → puede ir directo al calendario.
     *
     * N-21: accepts pre-loaded assignments to avoid repeated DB calls.
     * @return Optional con los datos de la empresa/sucursal/sala, vacío si no aplica.
     */
    private Optional<IndependentInfo> detectIndependent(ProfessionalProfile prof,
            List<ProfessionalCompanyAssignment> companyAssignments) {
        try {
            // 1. Exactamente 1 empresa activa asignada
            if (companyAssignments.size() != 1) return Optional.empty();

            Company company = companyAssignments.get(0).getCompany();

            // 2. El profesional ES el owner de la empresa
            if (prof.getUserAccount() == null || company.getOwner() == null ||
                    !prof.getUserAccount().getId().equals(company.getOwner().getId())) {
                return Optional.empty();
            }

            // 3. Exactamente 1 sucursal activa en la empresa
            List<Branch> branches = branchRepository.findByCompanyAndIsActiveTrue(company);
            if (branches.size() != 1) return Optional.empty();
            Branch branch = branches.get(0);

            // 4. Exactamente 1 profesional activo en la empresa
            int companyProfCount =
                    professionalCompanyAssignmentRepository.countByCompanyIdAndIsActive(company.getId(), true);
            if (companyProfCount != 1) return Optional.empty();

            // 5. Exactamente 1 sala activa asignada al profesional
            List<ProfessionalRoomAssignment> roomAssignments =
                    professionalRoomAssignmentRepository.findByProfessionalAndIsActiveTrue(prof);
            if (roomAssignments.size() != 1) return Optional.empty();

            Room room = roomAssignments.get(0).getRoom();
            return Optional.of(new IndependentInfo(company, branch, room));

        } catch (Exception e) {
            log.warn("Error detecting INDEPENDENT mode for professional {}: {}", prof.getId(), e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Detecta si un profesional pertenece a modo CLINIC_PROFESSIONAL:
     *  1. Exactamente 1 empresa activa asignada.
     *  2. La empresa tiene exactamente 1 sucursal activa.
     *  3. La empresa tiene 2+ profesionales activos.
     *
     * No requiere que sea owner ni restricción de salas. La sucursal única
     * sirve para pre-seleccionar el filtro en el modal de reserva.
     * N-21: accepts pre-loaded assignments.
     */
    private Optional<ClinicProfessionalInfo> detectClinicProfessional(ProfessionalProfile prof,
            List<ProfessionalCompanyAssignment> companyAssignments) {
        try {
            if (companyAssignments.size() != 1) return Optional.empty();

            Company company = companyAssignments.get(0).getCompany();

            List<Branch> branches = branchRepository.findByCompanyAndIsActiveTrue(company);
            if (branches.size() != 1) return Optional.empty();
            Branch branch = branches.get(0);

            int profCount = professionalCompanyAssignmentRepository
                    .countByCompanyIdAndIsActive(company.getId(), true);
            if (profCount < 2) return Optional.empty();

            return Optional.of(new ClinicProfessionalInfo(company, branch));
        } catch (Exception e) {
            log.warn("Error detecting CLINIC_PROFESSIONAL for professional {}: {}", prof.getId(), e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Determina si una sucursal es CLINIC:
     *  1. Su empresa tiene exactamente 1 sucursal activa.
     *  2. Su empresa tiene 2+ profesionales activos.
     *
     * Permite al frontend mostrar la tarjeta BRANCH como representación canónica
     * de la clínica y eliminar la tarjeta COMPANY redundante.
     */
    private boolean isClinicBranch(Branch branch) {
        try {
            List<Branch> branches = branchRepository.findByCompanyAndIsActiveTrue(branch.getCompany());
            if (branches.size() != 1) return false;
            int profCount = professionalCompanyAssignmentRepository
                    .countByCompanyIdAndIsActive(branch.getCompany().getId(), true);
            return profCount >= 2;
        } catch (Exception e) {
            log.warn("Error detecting CLINIC for branch {}: {}", branch.getId(), e.getMessage());
            return false;
        }
    }

    /**
     * Determina si una sucursal es FRANCHISE_BRANCH: su empresa tiene 2+ sucursales activas.
     * En ese caso la tarjeta muestra "Sede" y el nombre de la franquicia como contexto.
     * Mutuamente excluyente con CLINIC (CLINIC exige exactamente 1 sucursal).
     */
    private boolean isFranchiseBranch(Branch branch) {
        try {
            List<Branch> branches = branchRepository.findByCompanyAndIsActiveTrue(branch.getCompany());
            return branches.size() >= 2;
        } catch (Exception e) {
            log.warn("Error detecting FRANCHISE_BRANCH for branch {}: {}", branch.getId(), e.getMessage());
            return false;
        }
    }

    /**
     * Detecta si un profesional es ITINERANT: trabaja en 2+ empresas activas distintas.
     * A diferencia de INDEPENDENT/CLINIC_PROFESSIONAL no tiene una sede fija; el cliente
     * elige el lugar de atención en el modal de reserva.
     *
     * Prioridad: INDEPENDENT > CLINIC_PROFESSIONAL > ITINERANT
     * (si tiene 1 sola empresa calificada como INDEPENDENT/CLINIC, nunca llega acá)
     *
     * N-21: accepts pre-loaded assignments.
     * @return Optional con locationCount y nombres de empresa para contexto visual.
     */
    private Optional<ItinerantInfo> detectItinerant(ProfessionalProfile prof,
            List<ProfessionalCompanyAssignment> assignments) {
        try {
            if (assignments.size() < 2) return Optional.empty();

            String companyNames = assignments.stream()
                    .map(a -> a.getCompany().getName())
                    .collect(java.util.stream.Collectors.joining(", "));

            return Optional.of(new ItinerantInfo(assignments.size(), companyNames));
        } catch (Exception e) {
            log.warn("Error detecting ITINERANT for professional {}: {}", prof.getId(), e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Convierte Company a SearchResultDTO.
     * Si la empresa tiene 2+ sucursales activas se marca como FRANCHISE para que el frontend
     * muestre la etiqueta "Franquicia" y el botón "Ver Sedes".
     */
    private SearchResultDTO convertCompanyToResult(Company company, String query, SearchRequestDTO request) {
        List<String> tags = extractCompanyTags(company);

        double score = calculateRelevanceScore(query, company.getName(), tags, null, null);

        // Issue CEO 2026-05-29: el badge "N sucursales" y el presentationMode FRANCHISE deben
        // contar SOLO sedes presenciales — las salas virtuales son habitaciones internas, no sedes.
        List<Branch> activeBranches = branchRepository.findByCompanyAndIsActiveTrueAndIsVirtualFalse(company);

        int totalProfessionals = activeBranches.stream()
                .mapToInt(branch -> getProfessionalsCountForBranch(branch.getId()))
                .sum();

        String presentationMode = activeBranches.size() >= 2 ? "FRANCHISE" : "DEFAULT";

        return SearchResultDTO.builder()
                .type(SearchResultType.COMPANY)
                .id(company.getId())
                .name(company.getName())
                .subtitle(company.getLegalName())
                .address(null)
                .rating(null)
                .reviewCount(0)
                .tags(tags)
                .distance(null)
                .availability("UNKNOWN")
                .professionalsCount(totalProfessionals)
                .branchesCount(activeBranches.size())
                .imageUrl(null)
                .relevanceScore(score)
                .presentationMode(presentationMode)
                .build();
    }

    @Override
    public double calculateRelevanceScore(String query, String name, List<String> tags, 
                                         Double rating, Double distance) {
        if (query == null || query.isEmpty()) {
            return 50.0; // Default score si no hay query
        }
        
        String queryLower = query.toLowerCase();
        String nameLower = name != null ? name.toLowerCase() : "";
        
        double score = 0.0;
        
        // 1. Exact match (50 puntos)
        if (nameLower.equals(queryLower)) {
            score += 50.0;
        }
        // 2. Starts with (40 puntos)
        else if (nameLower.startsWith(queryLower)) {
            score += 40.0;
        }
        // 3. Contains (30 puntos)
        else if (nameLower.contains(queryLower)) {
            score += 30.0;
        }
        // 4. Word match (25 puntos)
        else if (Arrays.stream(nameLower.split("\\s+")).anyMatch(word -> word.startsWith(queryLower))) {
            score += 25.0;
        }
        
        // 5. Tag match (10 puntos max)
        if (tags != null && !tags.isEmpty()) {
            long tagMatches = tags.stream()
                .filter(tag -> tag.toLowerCase().contains(queryLower))
                .count();
            score += Math.min(tagMatches * 5.0, 10.0);
        }
        
        // 6. Rating boost (10 puntos max)
        if (rating != null && rating > 0) {
            score += (rating / 5.0) * 10.0;
        }
        
        // 7. Distance penalty (hasta -20 puntos)
        if (distance != null) {
            double distancePenalty = Math.min(distance * 2, 20.0);
            score -= distancePenalty;
        }
        
        // Normalizar entre 0 y 100
        return Math.max(0, Math.min(100, score));
    }

    /**
     * Extrae tags de una sucursal usando lista de nombres de servicios pre-cargada (batch mode).
     * Fix Problem #1 (Round 3): no DB query — uses pre-fetched service names.
     */
    private List<String> extractBranchTagsFromMap(Branch branch, List<String> preloadedServiceNames) {
        List<String> tags = new ArrayList<>();

        preloadedServiceNames.stream()
            .distinct()
            .limit(10)
            .forEach(tags::add);

        if (branch.getCompany() != null) {
            tags.add(branch.getCompany().getName().toLowerCase());
        }
        tags.add("sucursal");
        tags.add(branch.getName().toLowerCase());

        return tags;
    }

    /**
     * Extrae tags de una sucursal (basado en servicios, especialidades, etc).
     * Legacy — still used by company-expansion path.
     */
    private List<String> extractBranchTags(Branch branch) {
        List<String> tags = new ArrayList<>();

        // Tags desde servicios de la empresa
        List<Service> services = serviceRepository.findByCompanyAndIsActiveTrue(branch.getCompany());
        services.stream()
            .map(s -> s.getName().toLowerCase())
            .distinct()
            .limit(10)
            .forEach(tags::add);

        // Tags básicos
        if (branch.getCompany() != null) {
            tags.add(branch.getCompany().getName().toLowerCase());
        }
        tags.add("sucursal");
        tags.add(branch.getName().toLowerCase());

        return tags;
    }

    /**
     * Extrae tags de un profesional.
     * V17: Agregado soporte para servicios del profesional.
     */
    private List<String> extractProfessionalTags(ProfessionalProfile prof) {
        List<String> tags = new ArrayList<>();
        
        // ✅ V17: Agregar tags desde servicios asignados al profesional
        try {
            List<com.vinda.vinda.model.entity.Service> services = professionalServiceService.getActiveServices(prof);
            services.stream()
                .map(s -> s.getName().toLowerCase())
                .distinct()
                .limit(10)
                .forEach(tags::add);
        } catch (Exception e) {
            log.warn("Error loading services for professional {}: {}", prof.getId(), e.getMessage());
        }
        
        tags.add("profesional");
        if (prof.getBio() != null && !prof.getBio().isEmpty()) {
            // Extraer palabras clave del bio (simplificado)
            String[] words = prof.getBio().toLowerCase().split("\\s+");
            tags.addAll(Arrays.asList(words).stream()
                .filter(w -> w.length() > 4)
                .limit(5)
                .collect(Collectors.toList()));
        }
        
        return tags;
    }

    /**
     * Extrae tags de una empresa.
     */
    private List<String> extractCompanyTags(Company company) {
        List<String> tags = new ArrayList<>();
        
        // Tags desde servicios
        List<Service> services = serviceRepository.findByCompanyAndIsActiveTrue(company);
        services.stream()
            .map(s -> s.getName().toLowerCase())
            .distinct()
            .limit(10)
            .forEach(tags::add);
        
        // Tags básicos
        tags.add("empresa");
        tags.add(company.getName().toLowerCase());
        if (company.getLegalName() != null) {
            tags.add(company.getLegalName().toLowerCase());
        }
        
        return tags;
    }

    /**
     * Calcula distancia entre sucursal y usuario (Haversine formula simplificada).
     */
    private Double calculateDistance(Branch branch, SearchRequestDTO request) {
        if (request.getLatitude() == null || request.getLongitude() == null) {
            return null;
        }
        
        // TODO: Implementar si Branch tiene lat/lng
        // Por ahora retorna null
        return null;
    }

    /**
     * Cuenta profesionales en una sucursal.
     */
    private int getProfessionalsCountForBranch(Long branchId) {
        return professionalRoomAssignmentRepository.countDistinctProfessionalsByBranchId(branchId);
    }

    /**
     * Cuenta sucursales donde trabaja un profesional.
     */
    private int getBranchesCountForProfessional(Long professionalId) {
        return professionalRoomAssignmentRepository.countDistinctBranchesByProfessionalId(professionalId);
    }

    /**
     * Ordena resultados según criterio.
     */
    private void sortResults(List<SearchResultDTO> results, String sortBy) {
        Comparator<SearchResultDTO> comparator;
        
        switch (sortBy.toUpperCase()) {
            case "DISTANCE":
                comparator = Comparator.comparing(
                    r -> r.getDistance() != null ? r.getDistance() : Double.MAX_VALUE
                );
                break;
            case "RATING":
                comparator = Comparator.comparing(
                    r -> r.getRating() != null ? r.getRating() : 0.0,
                    Comparator.reverseOrder()
                );
                break;
            case "NAME":
                comparator = Comparator.comparing(SearchResultDTO::getName);
                break;
            case "RELEVANCE":
            default:
                comparator = Comparator.comparing(
                    SearchResultDTO::getRelevanceScore,
                    Comparator.reverseOrder()
                );
                break;
        }
        
        results.sort(comparator);
    }

    /**
     * Calcula facets (contadores por tipo).
     */
    private SearchFacetsDTO calculateFacets(List<SearchResultDTO> results) {
        long branches = results.stream().filter(r -> r.getType() == SearchResultType.BRANCH).count();
        long professionals = results.stream().filter(r -> r.getType() == SearchResultType.PROFESSIONAL).count();
        long companies = results.stream().filter(r -> r.getType() == SearchResultType.COMPANY).count();
        
        return SearchFacetsDTO.builder()
            .branches(branches)
            .professionals(professionals)
            .companies(companies)
            .total((long) results.size())
            .build();
    }

    /**
     * Construye mapa de filtros aplicados.
     */
    private Map<String, Object> buildFiltersMap(SearchRequestDTO request) {
        Map<String, Object> filters = new HashMap<>();
        if (request.getType() != null && !"ALL".equals(request.getType())) {
            filters.put("type", request.getType());
        }
        if (request.getMinRating() != null) {
            filters.put("minRating", request.getMinRating());
        }
        if (request.getOnlyAvailable() != null && request.getOnlyAvailable()) {
            filters.put("onlyAvailable", true);
        }
        return filters;
    }
}

