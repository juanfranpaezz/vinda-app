package com.vinda.vinda.controller;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.service.ServiceResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.multitenancy.TenantFilterManager;
import com.vinda.vinda.service.ServiceService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.service.mapper.ServiceMapper;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ServiceController")
class ServiceControllerTest {

    private MockMvc mockMvc;

    @Mock private ServiceService serviceService;
    @Mock private ServiceMapper serviceMapper;
    @Mock private UserCompanyContextService userCompanyContextService;
    @Mock private SecurityUtils securityUtils;
    @Mock private UserAccountService userAccountService;
    @Mock private TenantFilterManager tenantFilterManager;

    @InjectMocks private ServiceController controller;

    private UserAccount owner;
    private Company company;
    private com.vinda.vinda.model.entity.Service serviceEntity;
    private ServiceResponseDTO serviceDTO;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(Collections.emptyList(), org.mockito.Mockito.mock(Environment.class)))
                .build();

        owner = new UserAccount();
        owner.setId(1L);
        // Refactor 2026-04-27: AccountRole.USER global; OWNER intra-empresa via UserRoleAssignment.
        owner.setRole(com.vinda.vinda.model.enums.AccountRole.USER);

        company = Company.builder().id(10L).owner(owner).build();

        serviceEntity = com.vinda.vinda.model.entity.Service.builder()
                .id(1L).name("Consulta General").durationMinutes(30)
                .maxCapacity(1).isActive(true).company(company).build();

        serviceDTO = new ServiceResponseDTO();
        serviceDTO.setId(1L);
        serviceDTO.setName("Consulta General");
        serviceDTO.setIsActive(true);

        lenient().when(securityUtils.getCurrentUserAccount()).thenReturn(owner);
        lenient().when(securityUtils.getCurrentOwnerCompany()).thenReturn(company);
    }

    @Test
    @DisplayName("POST /api/services → crea servicio → 201")
    void createService_returnsCreated() throws Exception {

        when(serviceService.createService(any(), any(), any(), anyInt(), anyInt(), any(), any()))
                .thenReturn(serviceEntity);
        when(serviceMapper.toDTO(serviceEntity)).thenReturn(serviceDTO);

        String body = """
                {"name":"Consulta General","durationMinutes":30,"maxCapacity":1,"price":5000}
                """;

        mockMvc.perform(post("/api/services")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Consulta General"));
    }

    @Test
    @DisplayName("GET /api/services → lista servicios → 200")
    void getServices_returnsOk() throws Exception {

        when(serviceService.getAllServices(company)).thenReturn(List.of(serviceEntity));
        when(serviceMapper.toDTO(serviceEntity)).thenReturn(serviceDTO);

        mockMvc.perform(get("/api/services"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Consulta General"));
    }

    @Test
    @DisplayName("GET /api/services/{id} → retorna servicio por ID → 200")
    void getServiceById_returnsOk() throws Exception {
        when(serviceService.getServiceById(1L)).thenReturn(serviceEntity);
        doNothing().when(securityUtils).validateCompanyAccess(any(UserAccount.class), any(Company.class));
        when(serviceMapper.toDTO(serviceEntity)).thenReturn(serviceDTO);

        mockMvc.perform(get("/api/services/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    @DisplayName("PUT /api/services/{id} → actualiza servicio → 200")
    void updateService_returnsOk() throws Exception {
        when(serviceService.getServiceById(1L)).thenReturn(serviceEntity);
        doNothing().when(securityUtils).validateCompanyAccess(any(UserAccount.class), any(Company.class));
        when(serviceService.updateService(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(serviceEntity);
        when(serviceMapper.toDTO(serviceEntity)).thenReturn(serviceDTO);

        String body = """
                {"name":"Consulta Especial","durationMinutes":60,"maxCapacity":1,"price":8000}
                """;

        mockMvc.perform(put("/api/services/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("PUT /api/services/{id} — servicio archivado → 422")
    void updateService_archived_throwsError() throws Exception {
        serviceEntity.setIsActive(false);
        when(serviceService.getServiceById(1L)).thenReturn(serviceEntity);
        doNothing().when(securityUtils).validateCompanyAccess(any(UserAccount.class), any(Company.class));

        String body = """
                {"name":"Test","durationMinutes":30,"maxCapacity":1}
                """;

        mockMvc.perform(put("/api/services/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("DELETE /api/services/{id} → desactiva → 204")
    void deleteService_returnsNoContent() throws Exception {
        when(serviceService.getServiceById(1L)).thenReturn(serviceEntity);
        doNothing().when(securityUtils).validateCompanyAccess(any(UserAccount.class), any(Company.class));
        doNothing().when(serviceService).deactivateService(1L);

        mockMvc.perform(delete("/api/services/1"))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("PATCH /api/services/{id}/activate → reactiva → 200")
    void activateService_returnsOk() throws Exception {
        when(serviceService.getServiceById(1L)).thenReturn(serviceEntity);
        doNothing().when(securityUtils).validateCompanyAccess(any(UserAccount.class), any(Company.class));
        when(serviceService.activateService(1L)).thenReturn(serviceEntity);
        when(serviceMapper.toDTO(serviceEntity)).thenReturn(serviceDTO);

        mockMvc.perform(patch("/api/services/1/activate"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("GET /api/services/search?name=Cons → busca por nombre → 200")
    void searchServices_returnsOk() throws Exception {

        when(serviceService.searchByName(company, "Cons")).thenReturn(List.of(serviceEntity));
        when(serviceMapper.toDTO(serviceEntity)).thenReturn(serviceDTO);

        mockMvc.perform(get("/api/services/search").param("name", "Cons"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Consulta General"));
    }

    @Test
    @DisplayName("POST /api/services — usuario sin empresa → 422")
    void createService_noCompany_throwsError() throws Exception {
        when(securityUtils.getCurrentOwnerCompany())
                .thenThrow(new IllegalStateException("El usuario no es owner ni supervisor de ninguna empresa"));

        String body = """
                {"name":"Test","durationMinutes":30,"maxCapacity":1}
                """;

        mockMvc.perform(post("/api/services")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnprocessableEntity());
    }

    // ─── LF-7: Info Block tests ─────────────────────────────────────────────

    @Test
    @DisplayName("POST /api/services con infoBlock → llama updateInfoBlock → 201")
    void createService_withInfoBlock_callsUpdateInfoBlock() throws Exception {
        when(serviceService.createService(any(), any(), any(), anyInt(), anyInt(), any(), any()))
                .thenReturn(serviceEntity);
        // updateInfoBlock called when infoBlockEnabled/infoBlockContent sent
        when(serviceService.updateInfoBlock(eq(1L), eq(true), anyString()))
                .thenReturn(serviceEntity);
        when(serviceMapper.toDTO(any())).thenReturn(serviceDTO);

        String body = """
                {"name":"Consulta General","durationMinutes":30,"maxCapacity":1,
                 "infoBlockEnabled":true,"infoBlockContent":"<p>Incluye masaje</p>"}
                """;

        mockMvc.perform(post("/api/services")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        // Verify updateInfoBlock was invoked — jsoup sanitization happens inside the service/entity
        verify(serviceService).updateInfoBlock(eq(1L), eq(true), eq("<p>Incluye masaje</p>"));
    }

    @Test
    @DisplayName("PUT /api/services/{id} con infoBlock → llama updateInfoBlock → 200")
    void updateService_withInfoBlock_callsUpdateInfoBlock() throws Exception {
        when(serviceService.getServiceById(1L)).thenReturn(serviceEntity);
        doNothing().when(securityUtils).validateCompanyAccess(any(UserAccount.class), any(Company.class));
        when(serviceService.updateService(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(serviceEntity);
        when(serviceService.updateInfoBlock(eq(1L), eq(false), isNull()))
                .thenReturn(serviceEntity);
        when(serviceMapper.toDTO(any())).thenReturn(serviceDTO);

        String body = """
                {"name":"Consulta General","durationMinutes":30,"maxCapacity":1,
                 "infoBlockEnabled":false,"infoBlockContent":null}
                """;

        mockMvc.perform(put("/api/services/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        verify(serviceService).updateInfoBlock(eq(1L), eq(false), isNull());
    }

    @Test
    @DisplayName("POST /api/services sin infoBlock → NO llama updateInfoBlock → 201")
    void createService_withoutInfoBlock_doesNotCallUpdateInfoBlock() throws Exception {
        when(serviceService.createService(any(), any(), any(), anyInt(), anyInt(), any(), any()))
                .thenReturn(serviceEntity);
        when(serviceMapper.toDTO(any())).thenReturn(serviceDTO);

        String body = """
                {"name":"Consulta General","durationMinutes":30,"maxCapacity":1}
                """;

        mockMvc.perform(post("/api/services")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        // No info block fields sent → updateInfoBlock must NOT be called
        verify(serviceService, never()).updateInfoBlock(anyLong(), any(), any());
    }

    // ─── BUG-FIX 2026-05-28 (deposit gate by toggle + atomicity) ─────────────
    // Regression tests for the two-bug chain reported by CEO on 2026-05-28:
    //   #1: "El porcentaje de seña es requerido cuando el modo es PORCENTAJE" lanzado
    //       cuando el owner crea servicio SIN seña pero el frontend manda depositMode='PERCENT'
    //       como default visual.
    //   #2: "Ya existe un servicio con el nombre X" en el reintento porque el primer save
    //       commiteó antes de que updateDepositMode fallara → fila fantasma.
    // Root cause: ServiceController no gateaba la lógica de seña por depositRequired y no
    // tenía atomicidad transaccional. Ambos arreglados en este commit.

    @Test
    @DisplayName("POST /api/services con depositRequired=false → ignora depositMode/Percent → 201 (BUG-FIX 2026-05-28 #1)")
    void createService_depositRequiredFalse_ignoresMode_returnsCreated() throws Exception {
        when(serviceService.createService(any(), any(), any(), anyInt(), anyInt(), any(), any()))
                .thenReturn(serviceEntity);
        when(serviceService.updateDepositConfig(eq(1L), eq(Boolean.FALSE), isNull()))
                .thenReturn(serviceEntity);
        when(serviceMapper.toDTO(any())).thenReturn(serviceDTO);

        // Payload típico del frontend: owner desactivó la seña pero depositMode quedó en su
        // default 'PERCENT' por el state inicial. Antes del fix esto rompía con 422.
        String body = """
                {"name":"Consulta sin seña","durationMinutes":30,"maxCapacity":1,
                 "depositRequired":false,"depositMode":"PERCENT","depositPercent":null,"depositAmount":null}
                """;

        mockMvc.perform(post("/api/services")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        // updateDepositMode NO debe llamarse cuando depositRequired=false, aún con depositMode='PERCENT'.
        verify(serviceService, never()).updateDepositMode(anyLong(), any(), any());
        // updateDepositConfig SÍ se llama para registrar el flag false explícito (path coherente).
        verify(serviceService).updateDepositConfig(eq(1L), eq(Boolean.FALSE), isNull());
    }

    @Test
    @DisplayName("POST /api/services con depositRequired=true + %=null → 400 ('seña requerido') (BUG-FIX 2026-05-28 #1 regression guard)")
    void createService_depositRequiredTrue_missingPercent_throws() throws Exception {
        when(serviceService.createService(any(), any(), any(), anyInt(), anyInt(), any(), any()))
                .thenReturn(serviceEntity);
        // Stub: updateDepositMode lanza la misma validación que el real ServiceServiceImpl.
        // Garantiza que el path con seña activa SIGUE validando — sin esto, el gate del controller
        // podría parecer demasiado permisivo. IllegalArgumentException → 400 vía GlobalExceptionHandler.
        when(serviceService.updateDepositMode(eq(1L), eq(com.vinda.vinda.model.enums.DepositMode.PERCENT), isNull()))
                .thenThrow(new IllegalArgumentException(
                    "El porcentaje de seña es requerido cuando el modo es PORCENTAJE"));

        String body = """
                {"name":"Consulta con seña mal config","durationMinutes":30,"maxCapacity":1,
                 "depositRequired":true,"depositMode":"PERCENT","depositPercent":null}
                """;

        mockMvc.perform(post("/api/services")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /api/services con depositRequired=true + %=35 → 201 (BUG-FIX 2026-05-28 #1 happy path con seña)")
    void createService_depositRequiredTrue_validPercent_returnsCreated() throws Exception {
        when(serviceService.createService(any(), any(), any(), anyInt(), anyInt(), any(), any()))
                .thenReturn(serviceEntity);
        when(serviceService.updateDepositMode(eq(1L), eq(com.vinda.vinda.model.enums.DepositMode.PERCENT), any()))
                .thenReturn(serviceEntity);
        when(serviceService.updateDepositConfig(eq(1L), eq(Boolean.TRUE), isNull()))
                .thenReturn(serviceEntity);
        when(serviceMapper.toDTO(any())).thenReturn(serviceDTO);

        String body = """
                {"name":"Consulta con seña","durationMinutes":30,"maxCapacity":1,
                 "depositRequired":true,"depositMode":"PERCENT","depositPercent":35.00}
                """;

        mockMvc.perform(post("/api/services")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        verify(serviceService).updateDepositMode(eq(1L), eq(com.vinda.vinda.model.enums.DepositMode.PERCENT), any());
        verify(serviceService).updateDepositConfig(eq(1L), eq(Boolean.TRUE), isNull());
    }

    @Test
    @DisplayName("POST /api/services sin depositRequired (campo omitido) → NO llama deposit endpoints → 201")
    void createService_depositRequiredOmitted_doesNotCallDepositEndpoints() throws Exception {
        when(serviceService.createService(any(), any(), any(), anyInt(), anyInt(), any(), any()))
                .thenReturn(serviceEntity);
        when(serviceMapper.toDTO(any())).thenReturn(serviceDTO);

        // Owner no tocó la sección de seña en absoluto — depositRequired = null implícito.
        // El gate del controller debe dejar la default builder (FALSE) intacta sin llamadas extra.
        String body = """
                {"name":"Consulta básica","durationMinutes":30,"maxCapacity":1}
                """;

        mockMvc.perform(post("/api/services")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        verify(serviceService, never()).updateDepositMode(anyLong(), any(), any());
        verify(serviceService, never()).updateDepositConfig(anyLong(), any(), any());
    }

    @Test
    @DisplayName("POST /api/services con depositRequired=true + mode=FIXED → 201 (BUG-FIX 2026-05-28 #1 FIXED path regression)")
    void createService_depositRequiredTrue_fixedMode_returnsCreated() throws Exception {
        when(serviceService.createService(any(), any(), any(), anyInt(), anyInt(), any(), any()))
                .thenReturn(serviceEntity);
        when(serviceService.updateDepositMode(eq(1L), eq(com.vinda.vinda.model.enums.DepositMode.FIXED), isNull()))
                .thenReturn(serviceEntity);
        when(serviceService.updateDepositConfig(eq(1L), eq(Boolean.TRUE), any()))
                .thenReturn(serviceEntity);
        when(serviceMapper.toDTO(any())).thenReturn(serviceDTO);

        // FIXED path (legacy D4): owner usa monto fijo en vez de %. Sigue siendo válido post-fix.
        // Verifica que el gate por depositRequired=true NO bloquea el modo FIXED.
        String body = """
                {"name":"Consulta con seña FIXED","durationMinutes":30,"maxCapacity":1,
                 "depositRequired":true,"depositMode":"FIXED","depositAmount":500.00}
                """;

        mockMvc.perform(post("/api/services")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        verify(serviceService).updateDepositMode(eq(1L), eq(com.vinda.vinda.model.enums.DepositMode.FIXED), isNull());
        verify(serviceService).updateDepositConfig(eq(1L), eq(Boolean.TRUE), any());
    }

    @Test
    @DisplayName("PUT /api/services/{id} con depositRequired=false → ignora depositMode → 200 (BUG-FIX 2026-05-28 #1 UPDATE path)")
    void updateService_depositRequiredFalse_ignoresMode_returnsOk() throws Exception {
        when(serviceService.getServiceById(1L)).thenReturn(serviceEntity);
        doNothing().when(securityUtils).validateCompanyAccess(any(UserAccount.class), any(Company.class));
        when(serviceService.updateService(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(serviceEntity);
        when(serviceService.updateDepositConfig(eq(1L), eq(Boolean.FALSE), isNull()))
                .thenReturn(serviceEntity);
        when(serviceMapper.toDTO(any())).thenReturn(serviceDTO);

        // Owner editó el servicio y apagó el toggle de seña. depositMode queda 'PERCENT' por el
        // default visual del frontend — el gate debe ignorarlo y solo clear el flag.
        String body = """
                {"name":"Consulta General","durationMinutes":30,"maxCapacity":1,
                 "depositRequired":false,"depositMode":"PERCENT","depositPercent":null}
                """;

        mockMvc.perform(put("/api/services/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        verify(serviceService, never()).updateDepositMode(anyLong(), any(), any());
        verify(serviceService).updateDepositConfig(eq(1L), eq(Boolean.FALSE), isNull());
    }
}
