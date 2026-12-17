package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.AbsoluteIri;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import com.networknt.schema.resource.InputStreamSource;
import com.networknt.schema.resource.SchemaLoader;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.form.BookingFormCreateDTO;
import com.vinda.vinda.model.dto.form.BookingFormResponseDTO;
import com.vinda.vinda.model.dto.form.FormOptionDTO;
import com.vinda.vinda.model.dto.form.FormQuestionDTO;
import com.vinda.vinda.model.dto.form.FormSubmitDTO;
import com.vinda.vinda.model.dto.form.RoutingResultDTO;
import com.vinda.vinda.model.dto.form.RoutingRuleDTO;
import com.vinda.vinda.model.entity.BookingForm;
import com.vinda.vinda.model.entity.BookingFormSubmission;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.FormOption;
import com.vinda.vinda.model.entity.FormQuestion;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.RoutingRule;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.BookingFormRepository;
import com.vinda.vinda.repository.BookingFormSubmissionRepository;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.FormOptionRepository;
import com.vinda.vinda.repository.FormQuestionRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.repository.RoutingRuleRepository;
import com.vinda.vinda.repository.ServiceRepository;
import com.vinda.vinda.service.BookingFormService;
import com.vinda.vinda.service.FormRoutingEngine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Implementación del servicio de formularios condicionales (LF-8 2026-04-28).
 *
 * Responsabilidades:
 * 1. CRUD del owner (crear/editar/activar/desactivar/eliminar formularios).
 * 2. Submit del cliente (guardar respuestas + ejecutar routing engine).
 * 3. Validación de JSON schema con networknt (draft-07).
 * 4. Multi-tenant: todas las operaciones filtran por company (R-04).
 *
 * Seguridad:
 * - Ownership verificado en CADA operación (findByIdAndCompany, no solo findById).
 * - Submit endpoint: companyUsername lookup → company lookup → form lookup.
 *   No se acepta companyId del cliente (IDOR prevention).
 * - skipIfHasHistory usa query por companyId (no global) (R-10 + multi-tenant).
 * - answersJson: sanitizado con Jsoup.clean(Safelist.none()) antes de guardar (SEC-FORM-XSS 2026-05-06).
 * - validateSchema: SchemaLoader bloqueante impide $ref remotos (SEC-SSRF 2026-05-06).
 *
 * @author VINDA Team
 * @since 2026-04-28 (LF-8)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingFormServiceImpl implements BookingFormService {

    private final BookingFormRepository bookingFormRepository;
    private final BookingFormSubmissionRepository submissionRepository;
    private final CompanyRepository companyRepository;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final ServiceRepository serviceRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final ObjectMapper objectMapper;
    private final FormRoutingEngine formRoutingEngine;
    private final FormQuestionRepository formQuestionRepository;
    private final FormOptionRepository formOptionRepository;
    private final RoutingRuleRepository routingRuleRepository;

    // Ventana de historia para skipIfHasHistory: si el cliente tuvo un turno en los últimos 2 años
    // con esta empresa, se omite el formulario.
    // Hardcodeado aquí solo como default razonable — V1.5 lo expone per-business en Company config.
    // TODO LF-8.1: mover a Company.formHistoryWindowDays configurable per-business
    private static final int HISTORY_WINDOW_YEARS = 2;

    /**
     * SchemaLoader que rechaza TODA resolución de URIs remotas en JSON Schema.
     *
     * SEC-SSRF (2026-05-06): networknt JsonSchemaFactory resuelve $ref remotas por defecto.
     * Un owner puede enviar {"$ref": "http://169.254.169.254/..."} y causar SSRF hacia metadata
     * de instancia cloud o servicios internos. El allowlist está vacío intencionalmente —
     * los schemas de VINDA son self-contained y nunca necesitan $ref externos.
     * Defense-in-depth: la validación previa de $ref ya bloquea en JSON, el fetcher es la
     * segunda línea para $ref anidados en definitions que no se validan a nivel raíz.
     *
     * API note: networknt 1.4.x removió URIFetcher; reemplazado por SchemaLoader con
     * InputStreamSource. Se registra como único loader (schemaLoaders().values() clear +
     * add) para que no haya fallback al DefaultLoader que sí resuelve HTTP.
     */
    private static final SchemaLoader BLOCK_ALL_SCHEMA_LOADER = (AbsoluteIri iri) -> {
        // Allowlist vacío: ninguna URI remota es permitida (allowlist, no blocklist).
        // Retorna InputStreamSource que lanza IOException — networknt lo propaga como SchemaException.
        final String blocked = iri.toString();
        return (InputStreamSource) () -> {
            throw new java.io.IOException(
                "SEC-SSRF: external $ref URI blocked — remote schema resolution is disabled: " + blocked);
        };
    };

    /**
     * JsonSchemaFactory con SSRF protection: SchemaLoader que bloquea todo acceso de red.
     * Singleton de clase — thread-safe (networknt factory es immutable post-build).
     * schemaLoaders().values(list -> list.clear()) elimina el DefaultLoader que resuelve HTTP.
     */
    private static final JsonSchemaFactory SAFE_SCHEMA_FACTORY = JsonSchemaFactory.builder(
            JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V7))
            .schemaLoaders(loaders -> loaders.values(list -> {
                list.clear(); // Remove DefaultLoader (HTTP-capable) — replace with blocker only
                list.add(BLOCK_ALL_SCHEMA_LOADER);
            }))
            .build();

    // ==================== Owner CRUD ====================

    @Override
    @Transactional(readOnly = true)
    public List<BookingFormResponseDTO> listForms(Company company) {
        return bookingFormRepository.findByCompanyOrderByNameAsc(company)
                .stream()
                .map(this::toResponseDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public BookingFormResponseDTO getForm(Long formId, Company company) {
        BookingForm form = findFormOrThrow(formId, company);
        return toResponseDTO(form);
    }

    @Override
    @Transactional
    public BookingFormResponseDTO createForm(BookingFormCreateDTO dto, Company company) {
        // Validar schema si fue provisto
        if (dto.getSchemaJson() != null && !dto.getSchemaJson().isBlank()) {
            List<String> errors = validateSchema(dto.getSchemaJson());
            if (!errors.isEmpty()) {
                throw new IllegalArgumentException("El schema JSON es inválido: " + String.join("; ", errors));
            }
        }

        boolean isEnabled = Boolean.TRUE.equals(dto.getIsEnabled());
        if (isEnabled && (dto.getSchemaJson() == null || dto.getSchemaJson().isBlank())) {
            throw new IllegalArgumentException("No se puede activar un formulario sin schema. Cargá el schema JSON antes de activarlo.");
        }

        // V1: si se activa, desactivar cualquier otro form activo (1 activo por empresa)
        if (isEnabled) {
            deactivateAllActiveFormsOfCompany(company, null);
        }

        BookingForm form = BookingForm.builder()
                .company(company)
                .name(dto.getName())
                .schemaJson(dto.getSchemaJson())
                .isEnabled(isEnabled)
                .skipIfHasHistory(dto.getSkipIfHasHistory() != null ? dto.getSkipIfHasHistory() : Boolean.TRUE)
                .build();

        BookingForm saved = bookingFormRepository.save(form);
        log.info("BookingForm created: id={}, company={}, isEnabled={}", saved.getId(), company.getId(), isEnabled);
        return toResponseDTO(saved);
    }

    @Override
    @Transactional
    public BookingFormResponseDTO updateForm(Long formId, BookingFormCreateDTO dto, Company company) {
        BookingForm form = findFormOrThrow(formId, company);

        if (dto.getName() != null) {
            form.setName(dto.getName());
        }

        if (dto.getSchemaJson() != null) {
            if (!dto.getSchemaJson().isBlank()) {
                List<String> errors = validateSchema(dto.getSchemaJson());
                if (!errors.isEmpty()) {
                    throw new IllegalArgumentException("El schema JSON es inválido: " + String.join("; ", errors));
                }
            }
            form.setSchemaJson(dto.getSchemaJson().isBlank() ? null : dto.getSchemaJson());
        }

        if (dto.getSkipIfHasHistory() != null) {
            form.setSkipIfHasHistory(dto.getSkipIfHasHistory());
        }

        // isEnabled: si se intenta activar, validar schema y desactivar otros
        if (dto.getIsEnabled() != null) {
            if (Boolean.TRUE.equals(dto.getIsEnabled()) && (form.getSchemaJson() == null || form.getSchemaJson().isBlank())) {
                throw new IllegalArgumentException("No se puede activar un formulario sin schema.");
            }
            if (Boolean.TRUE.equals(dto.getIsEnabled())) {
                deactivateAllActiveFormsOfCompany(company, formId);
            }
            form.setIsEnabled(dto.getIsEnabled());
        }

        BookingForm saved = bookingFormRepository.save(form);
        log.info("BookingForm updated: id={}, company={}", saved.getId(), company.getId());
        return toResponseDTO(saved);
    }

    @Override
    @Transactional
    public BookingFormResponseDTO activateForm(Long formId, Company company) {
        BookingForm form = findFormOrThrow(formId, company);

        if (form.getSchemaJson() == null || form.getSchemaJson().isBlank()) {
            throw new IllegalArgumentException("No se puede activar un formulario sin schema. Cargá el schema JSON primero.");
        }

        // V1: desactivar cualquier otro form activo
        deactivateAllActiveFormsOfCompany(company, formId);

        form.setIsEnabled(Boolean.TRUE);
        BookingForm saved = bookingFormRepository.save(form);
        log.info("BookingForm activated: id={}, company={}", saved.getId(), company.getId());
        return toResponseDTO(saved);
    }

    @Override
    @Transactional
    public BookingFormResponseDTO deactivateForm(Long formId, Company company) {
        BookingForm form = findFormOrThrow(formId, company);
        form.setIsEnabled(Boolean.FALSE);
        BookingForm saved = bookingFormRepository.save(form);
        log.info("BookingForm deactivated: id={}, company={}", saved.getId(), company.getId());
        return toResponseDTO(saved);
    }

    @Override
    @Transactional
    public void deleteForm(Long formId, Company company) {
        BookingForm form = findFormOrThrow(formId, company);

        // Proteger historial: si hay submissions, no se puede eliminar
        List<BookingFormSubmission> submissions = submissionRepository.findByFormIdAndCompanyId(formId, company.getId());
        if (!submissions.isEmpty()) {
            throw new IllegalStateException(
                "No se puede eliminar el formulario porque tiene " + submissions.size() +
                " respuesta(s) de clientes. Podés desactivarlo en su lugar.");
        }

        bookingFormRepository.delete(form);
        log.info("BookingForm deleted: id={}, company={}", formId, company.getId());
    }

    // ==================== Cliente: submit + routing ====================

    @Override
    @Transactional(readOnly = true)
    public BookingFormResponseDTO getActiveFormForBooking(String companyUsername, UserAccount currentUser) {
        Company company = companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue(companyUsername)
                .orElseThrow(() -> new EntityNotFoundException("Company", "username", companyUsername));

        Optional<BookingForm> activeFormOpt = bookingFormRepository.findByCompanyAndIsEnabledTrue(company);
        if (activeFormOpt.isEmpty()) {
            return null;
        }

        BookingForm activeForm = activeFormOpt.get();

        // skipIfHasHistory: si el cliente ya tiene historial con la empresa, omitir el form
        if (Boolean.TRUE.equals(activeForm.getSkipIfHasHistory()) && currentUser != null) {
            Long clientProfileId = resolveClientProfileId(currentUser);
            if (clientProfileId != null) {
                LocalDateTime since = LocalDateTime.now().minusYears(HISTORY_WINDOW_YEARS);
                boolean hasHistory = submissionRepository.existsByCompanyAndClientWithConfirmedAppointment(
                        company.getId(), clientProfileId, since);
                if (hasHistory) {
                    log.debug("skipIfHasHistory: client {} has history with company {}, skipping form",
                            clientProfileId, company.getId());
                    return null;
                }
            }
        }

        // EJE E14-FIX (Sub-G 2026-05-22): el endpoint público debe servir un schemaJson
        // renderizable por BookingFormStep.jsx aunque el owner haya armado el form vía wizard
        // (Sub-F) y no cargado schemaJson legacy directamente. Sin este auto-gen, una owner
        // como Laura que usa el wizard ve sus questions en el dashboard pero el cliente recibe
        // schemaJson vacío/legacy → form se salta o renderiza el viejo. Ground truth post-Sub-F:
        // entities FormQuestion+FormOption son la fuente, schemaJson storage es secundario.
        return toPublicResponseDTO(activeForm);
    }

    @Override
    @Transactional
    public RoutingResultDTO submitForm(String companyUsername, FormSubmitDTO dto, UserAccount currentUser) {
        // 1. Resolver empresa por username (no por ID del cliente — IDOR prevention)
        Company company = companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue(companyUsername)
                .orElseThrow(() -> new EntityNotFoundException("Company", "username", companyUsername));

        // 2. Verificar que el formId pertenece a la empresa (ownership check — R-04)
        BookingForm form = bookingFormRepository.findByIdAndCompany(dto.getFormId(), company)
                .orElseThrow(() -> new EntityNotFoundException("BookingForm", dto.getFormId()));

        if (!Boolean.TRUE.equals(form.getIsEnabled())) {
            throw new IllegalStateException("El formulario no está activo para esta empresa.");
        }

        // 3. Ejecutar el motor de routing
        // Las routing rules se cargan en orden por priority ASC, id ASC (EC-20)
        // Copiar en ArrayList mutable: form.getRoutingRules() puede ser List.of() (immutable) en tests
        // o una PersistentBag no-sorteable de Hibernate — siempre copiar antes de sort (defensive)
        List<RoutingRule> rules = new ArrayList<>(form.getRoutingRules() != null ? form.getRoutingRules() : new ArrayList<>());
        // Ordenar en memoria (si la colección no viene ordenada por JPA)
        rules.sort((a, b) -> {
            int cmp = Integer.compare(a.getPriority(), b.getPriority());
            return cmp != 0 ? cmp : Long.compare(a.getId(), b.getId());
        });

        // Flujo Laura V1.0 (EJE E9 2026-05-22): resolveAll() para unión de targets de TODAS las
        // reglas matcheadas. resolve() sigue siendo llamado para backward compat
        // (resolvedProfessionalId / resolvedServiceId = primera regla matcheada).
        List<RoutingRule> allMatchedRules = formRoutingEngine.resolveAll(dto.getAnswers(), rules);
        // Primera regla matcheada para campos backward-compat (puede ser null si ninguna coincide)
        RoutingRule matchedRule = allMatchedRules.isEmpty() ? null : allMatchedRules.get(0);

        // 4. Sanitizar y serializar las respuestas del cliente
        // SEC-FORM-XSS (2026-05-06): Jsoup.clean con Safelist.none() elimina TODO HTML/script antes de
        // persistir en DB. Si el owner dashboard renderizara con innerHTML, un answer "<img onerror=...>"
        // causaría XSS stored. Jsoup ya está en pom.xml (usado por LF-7 para infoBlockContent).
        String answersJson = serializeAnswers(dto);

        // 5. Serializar el resultado del routing
        String routingResultJson = serializeRoutingResult(matchedRule);

        // 6. Guardar la submission
        Long clientProfileId = resolveClientProfileId(currentUser);

        BookingFormSubmission submission = BookingFormSubmission.builder()
                .companyId(company.getId())
                .bookingForm(form)
                .formSchemaVersionAtResponse(form.getId()) // snapshot de versión (V1)
                .clientProfileId(clientProfileId)
                .answersJson(answersJson)
                .routingResultJson(routingResultJson)
                .build();

        BookingFormSubmission saved = submissionRepository.save(submission);
        log.info("BookingFormSubmission saved: id={}, company={}, matchedRule={}",
                saved.getId(), company.getId(), matchedRule != null ? matchedRule.getId() : "none");

        // 7. Construir y retornar el DTO de resultado (con union de todas las reglas matcheadas)
        // FIX F-01 (Agent C2 2026-05-22): pasamos `company` para validar resolvedProfessionalId
        // contra profesionales ACTIVOS de la empresa — RoutingRule.resolvedProfessionalId no
        // tiene FK constraint, si el owner desactiva al profesional la rule sigue matcheando
        // pero el cliente termina con dropdown vacío sin warning.
        return buildRoutingResultDTO(saved.getId(), matchedRule, allMatchedRules, company);
    }

    @Override
    public List<String> validateSchema(String schemaJson) {
        if (schemaJson == null || schemaJson.isBlank()) {
            return List.of("El schema JSON no puede estar vacío");
        }

        List<String> errors = new ArrayList<>();
        try {
            // Primero verificar que es JSON válido
            JsonNode schemaNode = objectMapper.readTree(schemaJson);

            // SEC-SSRF (2026-05-06): rechazar $ref externos ANTES de compilar el schema.
            // Un $ref remoto causaría SSRF al momento de getSchema() si el fetcher no lo bloquea.
            // Esta validación cubre el caso raíz; SAFE_SCHEMA_FACTORY es la defensa en profundidad
            // para $ref anidados en "definitions" que no aparecen en el nodo raíz.
            if (schemaNode.has("$ref")) {
                String refValue = schemaNode.get("$ref").asText("");
                if (!refValue.startsWith("#")) {
                    // Solo $ref internos (#/definitions/...) son válidos. HTTP/HTTPS/FTP bloqueados.
                    errors.add("El schema no puede contener referencias externas ($ref). Use solo referencias internas (#/definitions/...).");
                    return errors;
                }
            }

            // Validar con networknt draft-07 usando factory SSRF-safe (BLOCK_ALL_URI_FETCHER).
            JsonSchema schema = SAFE_SCHEMA_FACTORY.getSchema(schemaNode);

            // Verificar que el schema tenga al menos una propiedad o tipo definido
            // Un schema vacío {} es técnicamente válido (acepta todo) pero no tiene sentido para un form
            if (!schemaNode.has("properties") && !schemaNode.has("type")) {
                errors.add("El schema debe tener al menos 'properties' o 'type' definido para ser útil como formulario");
            }

        } catch (JsonProcessingException e) {
            errors.add("El schema no es JSON válido: " + e.getOriginalMessage());
        } catch (Exception e) {
            errors.add("El schema tiene errores de estructura: " + e.getMessage());
        }

        return errors;
    }

    // ==================== Helpers privados ====================

    private BookingForm findFormOrThrow(Long formId, Company company) {
        return bookingFormRepository.findByIdAndCompany(formId, company)
                .orElseThrow(() -> new EntityNotFoundException("BookingForm", formId));
    }

    /**
     * Desactiva todos los formularios activos de la empresa excepto el indicado.
     * V1: máximo 1 form activo por empresa.
     * excludeId null = desactivar todos (usado al crear).
     */
    private void deactivateAllActiveFormsOfCompany(Company company, Long excludeId) {
        bookingFormRepository.findByCompanyOrderByNameAsc(company).stream()
                .filter(f -> Boolean.TRUE.equals(f.getIsEnabled()))
                .filter(f -> excludeId == null || !f.getId().equals(excludeId))
                .forEach(f -> {
                    f.setIsEnabled(Boolean.FALSE);
                    bookingFormRepository.save(f);
                    log.info("BookingForm auto-deactivated: id={}, company={} (new form activation)", f.getId(), company.getId());
                });
    }

    private Long resolveClientProfileId(UserAccount user) {
        if (user == null) return null;
        try {
            return clientProfileRepository.findByUserAccount(user)
                    .map(cp -> cp.getId())
                    .orElse(null);
        } catch (Exception e) {
            log.warn("Could not resolve clientProfileId for user {}: {}", user.getId(), e.getMessage());
            return null;
        }
    }

    /**
     * Serializa las respuestas del cliente sanitizando cada answer con Jsoup.
     *
     * SEC-FORM-XSS (2026-05-06): Safelist.none() elimina todo HTML — solo queda texto plano.
     * Jsoup ya en pom.xml (LF-7). Si answer es null, se convierte a cadena vacía antes de sanitizar.
     */
    private String serializeAnswers(FormSubmitDTO dto) {
        try {
            // Sanitizar cada answer antes de serializar — Safelist.none() strip all HTML tags
            List<FormSubmitDTO.AnswerDTO> sanitized = dto.getAnswers().stream()
                    .map(a -> FormSubmitDTO.AnswerDTO.builder()
                            .questionId(a.getQuestionId())
                            .answer(a.getAnswer() != null
                                    ? Jsoup.clean(a.getAnswer(), Safelist.none())
                                    : null)
                            .build())
                    .collect(Collectors.toList());
            return objectMapper.writeValueAsString(sanitized);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize answers for formId={}: {}", dto.getFormId(), e.getMessage());
            return "[]";
        }
    }

    private String serializeRoutingResult(RoutingRule rule) {
        if (rule == null) return null;
        try {
            Map<String, Object> result = new HashMap<>();
            result.put("ruleId", rule.getId());
            result.put("resolvedProfessionalId", rule.getResolvedProfessionalId());
            result.put("resolvedServiceId", rule.getResolvedServiceId());
            return objectMapper.writeValueAsString(result);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize routing result for ruleId={}: {}", rule.getId(), e.getMessage());
            return null;
        }
    }

    /**
     * Construye el DTO de resultado del routing incluyendo las listas filtradas (EJE E9 2026-05-22).
     *
     * @param submissionId   ID de la submission guardada.
     * @param firstMatch     Primera regla matcheada (backward compat resolvedProfessionalId/ServiceId).
     *                       Null si ninguna regla coincidió.
     * @param allMatchedRules Lista de TODAS las reglas que coincidieron (para union filteredIds).
     *                       Vacía si ninguna coincidió.
     * @param company        Empresa actual (FIX F-01 2026-05-22): para validar que los
     *                       resolvedProfessionalId apunten a profesionales activos de la empresa.
     */
    private RoutingResultDTO buildRoutingResultDTO(Long submissionId, RoutingRule firstMatch, List<RoutingRule> allMatchedRules, Company company) {
        if (firstMatch == null) {
            // Sin match: campos backward-compat null, listas filtradas null (sin restricción)
            return RoutingResultDTO.builder()
                    .matched(false)
                    .submissionId(submissionId)
                    .build();
        }

        // Resolver nombres para UX del primer match (backward compat)
        String professionalName = null;
        String serviceName = null;

        if (firstMatch.getResolvedProfessionalId() != null) {
            professionalName = professionalProfileRepository.findById(firstMatch.getResolvedProfessionalId())
                    .map(ProfessionalProfile::getFullName)
                    .orElse(null);
        }

        if (firstMatch.getResolvedServiceId() != null) {
            serviceName = serviceRepository.findById(firstMatch.getResolvedServiceId())
                    .map(com.vinda.vinda.model.entity.Service::getName)
                    .orElse(null);
        }

        // Construir la unión de targets de TODAS las reglas matcheadas.
        // LinkedHashSet: preserva orden de inserción (priority ASC) + deduplica.
        // null targets se ignoran — la regla puede apuntar solo a profesional O solo a servicio.
        Set<Long> filteredServiceIds = new LinkedHashSet<>();
        Set<Long> filteredProfessionalIds = new LinkedHashSet<>();
        for (RoutingRule rule : allMatchedRules) {
            if (rule.getResolvedServiceId() != null) {
                filteredServiceIds.add(rule.getResolvedServiceId());
            }
            if (rule.getResolvedProfessionalId() != null) {
                filteredProfessionalIds.add(rule.getResolvedProfessionalId());
            }
        }

        // FIX F-01 (Agent C2 2026-05-22): si la rule devolvió professionalIds, validar que sean
        // profesionales ACTIVOS de la empresa actual. RoutingRule no tiene FK constraint sobre
        // resolvedProfessionalId — si el owner desactiva al profesional sin tocar las rules,
        // el cliente termina con un dropdown vacío sin warning. Comportamiento defensivo:
        //   - Si TODOS los IDs filtrados quedan activos → usar la lista tal cual.
        //   - Si ALGUNOS están desactivados → filtrar a los activos solamente (warning log).
        //   - Si NINGUNO está activo (lista filtrada vacía) → devolver null (sin restricción)
        //     para que el frontend muestre TODOS los profesionales disponibles, NO un dropdown
        //     vacío. Esto es preferible UX-wise a "matched=false" porque al menos la rule
        //     resolvedServiceId puede seguir aplicando.
        if (!filteredProfessionalIds.isEmpty()) {
            List<Long> activeIds = professionalProfileRepository
                    .findActiveIdsByIdInAndCompany(filteredProfessionalIds, company);
            if (activeIds.size() < filteredProfessionalIds.size()) {
                Set<Long> dropped = new LinkedHashSet<>(filteredProfessionalIds);
                dropped.removeAll(activeIds);
                log.warn("Routing rule(s) resolved to inactive professional(s) (company={}, dropped={}). " +
                                "Filtering to active only. Owner should review RoutingRule.resolvedProfessionalId.",
                        company.getId(), dropped);
            }
            // Preservar orden de inserción usando el orden ya armado
            filteredProfessionalIds.retainAll(new java.util.HashSet<>(activeIds));
        }

        // null/vacío → sin restricción para el frontend (frontend muestra todo).
        // null cuando la lista estaría vacía = misma semántica + ahorra bytes en JSON.
        List<Long> serviceIdsList = filteredServiceIds.isEmpty() ? null : new ArrayList<>(filteredServiceIds);
        List<Long> professionalIdsList = filteredProfessionalIds.isEmpty() ? null : new ArrayList<>(filteredProfessionalIds);

        return RoutingResultDTO.builder()
                .matched(true)
                .submissionId(submissionId)
                .resolvedProfessionalId(firstMatch.getResolvedProfessionalId())
                .resolvedServiceId(firstMatch.getResolvedServiceId())
                .resolvedProfessionalName(professionalName)
                .resolvedServiceName(serviceName)
                .filteredServiceIds(serviceIdsList)
                .filteredProfessionalIds(professionalIdsList)
                .build();
    }

    // ==================== Wizard: CRUD de preguntas (EJE E10 2026-05-22) ====================

    @Override
    @Transactional(readOnly = true)
    public List<FormQuestionDTO.Response> listQuestions(Long formId, Company company) {
        BookingForm form = findFormOrThrow(formId, company);
        return formQuestionRepository.findByBookingFormOrderByDisplayOrderAscIdAsc(form)
                .stream()
                .map(this::toQuestionResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public FormQuestionDTO.Response addQuestion(Long formId, FormQuestionDTO.CreateRequest dto, Company company) {
        BookingForm form = findFormOrThrow(formId, company);

        FormQuestion question = FormQuestion.builder()
                .bookingForm(form)
                .questionText(dto.getQuestionText())
                .questionType(dto.getQuestionType())
                .displayOrder(dto.getDisplayOrder() != null ? dto.getDisplayOrder() : 1)
                .conditionJson(dto.getConditionJson())
                .isRequired(dto.getIsRequired() != null ? dto.getIsRequired() : Boolean.TRUE)
                .build();

        FormQuestion saved = formQuestionRepository.save(question);

        // Agregar opciones si se proveyeron (para SINGLE_CHOICE/MULTI_CHOICE)
        if (dto.getOptions() != null && !dto.getOptions().isEmpty()) {
            for (FormOptionDTO.CreateRequest optDto : dto.getOptions()) {
                FormOption option = FormOption.builder()
                        .formQuestion(saved)
                        .optionText(optDto.getOptionText())
                        .optionValue(optDto.getOptionValue())
                        .displayOrder(optDto.getDisplayOrder() != null ? optDto.getDisplayOrder() : 1)
                        .build();
                formOptionRepository.save(option);
            }
            // Recargar la pregunta para que incluya las opciones recién guardadas
            saved = formQuestionRepository.findById(saved.getId()).orElse(saved);
        }

        log.info("FormQuestion added: id={}, formId={}, company={}", saved.getId(), formId, company.getId());
        return toQuestionResponse(saved);
    }

    @Override
    @Transactional
    public FormQuestionDTO.Response updateQuestion(Long formId, Long questionId, FormQuestionDTO.CreateRequest dto, Company company) {
        BookingForm form = findFormOrThrow(formId, company);
        FormQuestion question = formQuestionRepository.findByIdAndBookingForm(questionId, form)
                .orElseThrow(() -> new EntityNotFoundException("FormQuestion", questionId));

        if (dto.getQuestionText() != null) question.setQuestionText(dto.getQuestionText());
        if (dto.getQuestionType() != null) question.setQuestionType(dto.getQuestionType());
        if (dto.getDisplayOrder() != null) question.setDisplayOrder(dto.getDisplayOrder());
        if (dto.getConditionJson() != null) question.setConditionJson(dto.getConditionJson());
        if (dto.getIsRequired() != null) question.setIsRequired(dto.getIsRequired());

        FormQuestion saved = formQuestionRepository.save(question);
        log.info("FormQuestion updated: id={}, formId={}, company={}", saved.getId(), formId, company.getId());
        return toQuestionResponse(saved);
    }

    @Override
    @Transactional
    public void deleteQuestion(Long formId, Long questionId, Company company) {
        BookingForm form = findFormOrThrow(formId, company);
        FormQuestion question = formQuestionRepository.findByIdAndBookingForm(questionId, form)
                .orElseThrow(() -> new EntityNotFoundException("FormQuestion", questionId));

        // cascade=ALL + orphanRemoval en BookingForm.questions elimina las opciones automáticamente
        formQuestionRepository.delete(question);
        log.info("FormQuestion deleted: id={}, formId={}, company={}", questionId, formId, company.getId());
    }

    // ==================== Wizard: CRUD de opciones (EJE E10 2026-05-22) ====================

    @Override
    @Transactional
    public FormOptionDTO.Response addOption(Long formId, Long questionId, FormOptionDTO.CreateRequest dto, Company company) {
        BookingForm form = findFormOrThrow(formId, company);
        FormQuestion question = formQuestionRepository.findByIdAndBookingForm(questionId, form)
                .orElseThrow(() -> new EntityNotFoundException("FormQuestion", questionId));

        FormOption option = FormOption.builder()
                .formQuestion(question)
                .optionText(dto.getOptionText())
                .optionValue(dto.getOptionValue())
                .displayOrder(dto.getDisplayOrder() != null ? dto.getDisplayOrder() : 1)
                .build();

        FormOption saved = formOptionRepository.save(option);
        log.info("FormOption added: id={}, questionId={}, formId={}, company={}", saved.getId(), questionId, formId, company.getId());
        return toOptionResponse(saved);
    }

    @Override
    @Transactional
    public FormOptionDTO.Response updateOption(Long formId, Long questionId, Long optionId, FormOptionDTO.CreateRequest dto, Company company) {
        BookingForm form = findFormOrThrow(formId, company);
        FormQuestion question = formQuestionRepository.findByIdAndBookingForm(questionId, form)
                .orElseThrow(() -> new EntityNotFoundException("FormQuestion", questionId));
        FormOption option = formOptionRepository.findByIdAndFormQuestion(optionId, question)
                .orElseThrow(() -> new EntityNotFoundException("FormOption", optionId));

        if (dto.getOptionText() != null) option.setOptionText(dto.getOptionText());
        if (dto.getOptionValue() != null) option.setOptionValue(dto.getOptionValue());
        if (dto.getDisplayOrder() != null) option.setDisplayOrder(dto.getDisplayOrder());

        FormOption saved = formOptionRepository.save(option);
        log.info("FormOption updated: id={}, questionId={}, formId={}, company={}", saved.getId(), questionId, formId, company.getId());
        return toOptionResponse(saved);
    }

    @Override
    @Transactional
    public void deleteOption(Long formId, Long questionId, Long optionId, Company company) {
        BookingForm form = findFormOrThrow(formId, company);
        FormQuestion question = formQuestionRepository.findByIdAndBookingForm(questionId, form)
                .orElseThrow(() -> new EntityNotFoundException("FormQuestion", questionId));
        FormOption option = formOptionRepository.findByIdAndFormQuestion(optionId, question)
                .orElseThrow(() -> new EntityNotFoundException("FormOption", optionId));

        formOptionRepository.delete(option);
        log.info("FormOption deleted: id={}, questionId={}, formId={}, company={}", optionId, questionId, formId, company.getId());
    }

    // ==================== Wizard: CRUD de routing rules (EJE E10 2026-05-22) ====================

    @Override
    @Transactional(readOnly = true)
    public List<RoutingRuleDTO.Response> listRoutingRules(Long formId, Company company) {
        BookingForm form = findFormOrThrow(formId, company);
        return routingRuleRepository.findByBookingFormOrderByPriorityAscIdAsc(form)
                .stream()
                .map(this::toRoutingRuleResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public RoutingRuleDTO.Response addRoutingRule(Long formId, RoutingRuleDTO.CreateRequest dto, Company company) {
        BookingForm form = findFormOrThrow(formId, company);

        // Validar que resolvedProfessionalId/ServiceId pertenecen a la misma empresa
        // Previene cross-tenant ID injection (un owner malicioso podría apuntar a profesionales de otra empresa)
        validateProfessionalBelongsToCompany(dto.getResolvedProfessionalId(), company);
        validateServiceBelongsToCompany(dto.getResolvedServiceId(), company);

        RoutingRule rule = RoutingRule.builder()
                .bookingForm(form)
                .ruleName(dto.getRuleName())
                .conditionJson(dto.getConditionJson())
                .resolvedProfessionalId(dto.getResolvedProfessionalId())
                .resolvedServiceId(dto.getResolvedServiceId())
                .priority(dto.getPriority() != null ? dto.getPriority() : 100)
                .build();

        RoutingRule saved = routingRuleRepository.save(rule);
        log.info("RoutingRule added: id={}, formId={}, company={}", saved.getId(), formId, company.getId());
        return toRoutingRuleResponse(saved);
    }

    @Override
    @Transactional
    public RoutingRuleDTO.Response updateRoutingRule(Long formId, Long ruleId, RoutingRuleDTO.CreateRequest dto, Company company) {
        BookingForm form = findFormOrThrow(formId, company);
        RoutingRule rule = routingRuleRepository.findByIdAndBookingForm(ruleId, form)
                .orElseThrow(() -> new EntityNotFoundException("RoutingRule", ruleId));

        // Validar cross-tenant solo si se cambia el target
        if (dto.getResolvedProfessionalId() != null) {
            validateProfessionalBelongsToCompany(dto.getResolvedProfessionalId(), company);
        }
        if (dto.getResolvedServiceId() != null) {
            validateServiceBelongsToCompany(dto.getResolvedServiceId(), company);
        }

        if (dto.getRuleName() != null) rule.setRuleName(dto.getRuleName());
        if (dto.getConditionJson() != null) rule.setConditionJson(dto.getConditionJson());
        if (dto.getPriority() != null) rule.setPriority(dto.getPriority());
        // Permitir null explícito para "quitar" la derivación (patch semántico)
        if (dto.getResolvedProfessionalId() != null || rule.getResolvedProfessionalId() != null) {
            rule.setResolvedProfessionalId(dto.getResolvedProfessionalId());
        }
        if (dto.getResolvedServiceId() != null || rule.getResolvedServiceId() != null) {
            rule.setResolvedServiceId(dto.getResolvedServiceId());
        }

        RoutingRule saved = routingRuleRepository.save(rule);
        log.info("RoutingRule updated: id={}, formId={}, company={}", saved.getId(), formId, company.getId());
        return toRoutingRuleResponse(saved);
    }

    @Override
    @Transactional
    public void deleteRoutingRule(Long formId, Long ruleId, Company company) {
        BookingForm form = findFormOrThrow(formId, company);
        RoutingRule rule = routingRuleRepository.findByIdAndBookingForm(ruleId, form)
                .orElseThrow(() -> new EntityNotFoundException("RoutingRule", ruleId));

        routingRuleRepository.delete(rule);
        log.info("RoutingRule deleted: id={}, formId={}, company={}", ruleId, formId, company.getId());
    }

    // ==================== Helpers wizard privados ====================

    /**
     * Verifica que el professionalId pertenece a la empresa del owner.
     * Previene cross-tenant injection: un owner no puede apuntar a profesionales de otra empresa.
     * Solo valida si professionalId != null.
     */
    private void validateProfessionalBelongsToCompany(Long professionalId, Company company) {
        if (professionalId == null) return;
        // Verificar que el ProfessionalProfile está asignado a esta empresa via join
        boolean belongsToCompany = professionalProfileRepository.findByCompany(company)
                .stream()
                .anyMatch(p -> p.getId().equals(professionalId));
        if (!belongsToCompany) {
            throw new IllegalArgumentException(
                "El profesional id=" + professionalId + " no pertenece a esta empresa. No se puede crear la regla.");
        }
    }

    /**
     * Verifica que el serviceId pertenece a la empresa del owner.
     * Usa ServiceRepository.findByIdAndCompany (ownership check directo).
     * Solo valida si serviceId != null.
     */
    private void validateServiceBelongsToCompany(Long serviceId, Company company) {
        if (serviceId == null) return;
        if (serviceRepository.findByIdAndCompany(serviceId, company).isEmpty()) {
            throw new IllegalArgumentException(
                "El servicio id=" + serviceId + " no pertenece a esta empresa. No se puede crear la regla.");
        }
    }

    private FormQuestionDTO.Response toQuestionResponse(FormQuestion question) {
        List<FormOptionDTO.Response> options = formOptionRepository
                .findByFormQuestionOrderByDisplayOrderAscIdAsc(question)
                .stream()
                .map(this::toOptionResponse)
                .collect(Collectors.toList());

        return FormQuestionDTO.Response.builder()
                .id(question.getId())
                .formId(question.getBookingForm() != null ? question.getBookingForm().getId() : null)
                .questionText(question.getQuestionText())
                .questionType(question.getQuestionType())
                .displayOrder(question.getDisplayOrder())
                .conditionJson(question.getConditionJson())
                .isRequired(question.getIsRequired())
                .options(options)
                .build();
    }

    private FormOptionDTO.Response toOptionResponse(FormOption option) {
        return FormOptionDTO.Response.builder()
                .id(option.getId())
                .questionId(option.getFormQuestion() != null ? option.getFormQuestion().getId() : null)
                .optionText(option.getOptionText())
                .optionValue(option.getOptionValue())
                .displayOrder(option.getDisplayOrder())
                .build();
    }

    private RoutingRuleDTO.Response toRoutingRuleResponse(RoutingRule rule) {
        return RoutingRuleDTO.Response.builder()
                .id(rule.getId())
                .formId(rule.getBookingForm() != null ? rule.getBookingForm().getId() : null)
                .ruleName(rule.getRuleName())
                .conditionJson(rule.getConditionJson())
                .resolvedProfessionalId(rule.getResolvedProfessionalId())
                .resolvedServiceId(rule.getResolvedServiceId())
                .priority(rule.getPriority())
                .build();
    }

    private BookingFormResponseDTO toResponseDTO(BookingForm form) {
        return BookingFormResponseDTO.builder()
                .id(form.getId())
                .companyId(form.getCompany() != null ? form.getCompany().getId() : null)
                .name(form.getName())
                .schemaJson(form.getSchemaJson())
                .isEnabled(form.getIsEnabled())
                .skipIfHasHistory(form.getSkipIfHasHistory())
                .createdAt(form.getCreatedAt())
                .updatedAt(form.getUpdatedAt())
                .build();
    }

    /**
     * Mapeo del form al DTO público (consumido por BookingFormStep.jsx del cliente).
     *
     * EJE E14-FIX (Sub-G 2026-05-22): si el form tiene FormQuestion vinculadas (wizard
     * Sub-F) se REGENERA un schemaJson sintético desde entities. Si no hay questions,
     * se preserva el schemaJson storage (legacy V1 sin wizard). Esto cierra el gap
     * crítico: cliente recibe siempre un schema renderizable, sin importar el path
     * del owner para armar el form.
     *
     * Diseño:
     * - Property keys = "q_{questionId}" → frontend extrae el ID al submit (mapping
     *   estable para que routing engine encuentre el answer correcto).
     * - Order = displayOrder ASC, id ASC (mismo que findByBookingFormOrderBy...).
     * - JSON Schema draft-07 estricto: type=object + properties + required[].
     * - Defense in depth: si serialización falla (no debería con ObjectMapper interno),
     *   se hace fallback al schemaJson storage para no romper el cliente.
     */
    private BookingFormResponseDTO toPublicResponseDTO(BookingForm form) {
        String effectiveSchema = form.getSchemaJson();

        // Si la owner armó el form vía wizard (Sub-F), regeneramos el schema desde entities.
        // formQuestionRepository.findBy...AscIdAsc garantiza orden estable; no podemos
        // confiar en form.getQuestions() porque puede ser PersistentBag sin orden.
        List<FormQuestion> questions = formQuestionRepository.findByBookingFormOrderByDisplayOrderAscIdAsc(form);
        if (!questions.isEmpty()) {
            try {
                effectiveSchema = generateSchemaJsonFromEntities(questions);
                log.debug("BookingForm id={} schemaJson auto-generated from {} wizard questions",
                        form.getId(), questions.size());
            } catch (Exception e) {
                // Fallback: schemaJson storage (puede ser stale pero al menos no rompe el cliente).
                // Defense-in-depth: no debería pasar con un ObjectMapper interno bien configurado.
                log.warn("BookingForm id={} schema generation failed, using stored schemaJson: {}",
                        form.getId(), e.getMessage());
            }
        }

        return BookingFormResponseDTO.builder()
                .id(form.getId())
                .companyId(form.getCompany() != null ? form.getCompany().getId() : null)
                .name(form.getName())
                .schemaJson(effectiveSchema)
                .isEnabled(form.getIsEnabled())
                .skipIfHasHistory(form.getSkipIfHasHistory())
                .createdAt(form.getCreatedAt())
                .updatedAt(form.getUpdatedAt())
                .build();
    }

    /**
     * Construye un JSON Schema draft-07 desde una lista ordenada de FormQuestion.
     *
     * Mapping FormQuestionType → JSON Schema (parseable por parseSchemaToFields del frontend):
     * - TEXT          → {type:"string"}                             → uiType TEXT/TEXTAREA
     * - BOOLEAN       → {type:"boolean"}                            → uiType BOOLEAN (radio Sí/No)
     * - SINGLE_CHOICE → {type:"string", enum:[values], enumLabels}  → uiType RADIO o SELECT
     * - MULTI_CHOICE  → {type:"array", items:{enum,enumLabels}}     → uiType CHECKBOX
     *
     * Property keys = "q_{questionId}" → BookingFormStep.jsx debe parsear el sufijo
     * numérico al submit y poblarlo en answers[].questionId (sin esto, el routing
     * engine no matchea porque buildAnswerMap skip questionId=null).
     *
     * questionText se serializa en "title" — sanitizado en frontend (sanitizeSchemaText).
     * isRequired=true → key incluido en required[]. isRequired=false → no listado.
     */
    private String generateSchemaJsonFromEntities(List<FormQuestion> questions) throws JsonProcessingException {
        Map<String, Object> schema = new java.util.LinkedHashMap<>();
        schema.put("$schema", "http://json-schema.org/draft-07/schema#");
        schema.put("type", "object");

        // LinkedHashMap preserva el orden de inserción (= orden de displayOrder ASC).
        // V8/modern JS también preserva orden de string keys → frontend renderiza en orden.
        Map<String, Object> properties = new java.util.LinkedHashMap<>();
        List<String> required = new ArrayList<>();

        for (FormQuestion q : questions) {
            String key = "q_" + q.getId();
            Map<String, Object> propDef = new java.util.LinkedHashMap<>();
            propDef.put("title", q.getQuestionText() != null ? q.getQuestionText() : "");

            // Cargar opciones explícitamente — q.getOptions() puede ser LAZY proxy stale.
            // findBy...AscIdAsc garantiza orden estable para enums (sino frontend muestra random).
            List<FormOption> options = formOptionRepository.findByFormQuestionOrderByDisplayOrderAscIdAsc(q);

            switch (q.getQuestionType()) {
                case BOOLEAN -> propDef.put("type", "boolean");
                case TEXT -> propDef.put("type", "string");
                case SINGLE_CHOICE -> {
                    propDef.put("type", "string");
                    List<String> enumValues = new ArrayList<>();
                    Map<String, String> enumLabels = new java.util.LinkedHashMap<>();
                    for (FormOption opt : options) {
                        enumValues.add(opt.getOptionValue());
                        enumLabels.put(opt.getOptionValue(), opt.getOptionText());
                    }
                    propDef.put("enum", enumValues);
                    propDef.put("enumLabels", enumLabels);
                }
                case MULTI_CHOICE -> {
                    propDef.put("type", "array");
                    Map<String, Object> items = new java.util.LinkedHashMap<>();
                    List<String> enumValues = new ArrayList<>();
                    Map<String, String> enumLabels = new java.util.LinkedHashMap<>();
                    for (FormOption opt : options) {
                        enumValues.add(opt.getOptionValue());
                        enumLabels.put(opt.getOptionValue(), opt.getOptionText());
                    }
                    items.put("enum", enumValues);
                    items.put("enumLabels", enumLabels);
                    propDef.put("items", items);
                }
            }

            properties.put(key, propDef);
            if (Boolean.TRUE.equals(q.getIsRequired())) {
                required.add(key);
            }
        }

        schema.put("properties", properties);
        if (!required.isEmpty()) {
            schema.put("required", required);
        }

        return objectMapper.writeValueAsString(schema);
    }

    // ==================== E13: Profesionales filtrados por routing result (2026-05-22) ====================

    /**
     * EJE E13 (2026-05-22): Retorna los profesionales de la empresa intersectados con los IDs del routing result.
     *
     * Seguridad multi-tenant: resolvemos la empresa por companyUsername (no por ID del cliente)
     * y filtramos los IDs pedidos contra los profesionales REALES de esa empresa.
     * IDs que no pertenezcan a la empresa se descartan silenciosamente — previene IDOR.
     *
     * Cap: si professionalIds > 50, lanzamos IllegalArgumentException para prevenir
     * enumeración masiva de perfiles.
     */
    @Override
    @Transactional(readOnly = true)
    public List<com.vinda.vinda.model.dto.professional.ProfessionalPublicDTO> getFilteredProfessionals(
            String companyUsername, List<Long> professionalIds) {

        if (professionalIds == null || professionalIds.isEmpty()) {
            return new ArrayList<>();
        }
        // Cap para prevenir enumeración masiva
        if (professionalIds.size() > 50) {
            throw new IllegalArgumentException("Máximo 50 IDs de profesionales por request");
        }

        Company company = companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue(companyUsername)
                .orElseThrow(() -> new EntityNotFoundException("Company", "username", companyUsername));

        // findByCompany ya filtra por company (multi-tenant R-04).
        // Intersectamos con professionalIds para retornar solo los pedidos que pertenezcan a la empresa.
        List<ProfessionalProfile> companyProfessionals = professionalProfileRepository.findByCompany(company);

        Set<Long> requestedIds = new LinkedHashSet<>(professionalIds); // preserva el orden del routing result

        return companyProfessionals.stream()
                .filter(pp -> requestedIds.contains(pp.getId()))
                .map(pp -> com.vinda.vinda.model.dto.professional.ProfessionalPublicDTO.builder()
                        .id(pp.getId())
                        .companyId(company.getId())
                        .fullName(pp.getFullName())
                        .bio(pp.getBio())
                        .avatarUrl(pp.getAvatarUrl())
                        .schedule(java.util.Collections.emptyList()) // no incluir horarios en lista filtrada
                        .build())
                .collect(Collectors.toList());
    }
}
