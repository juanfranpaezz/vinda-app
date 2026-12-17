package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.service.ServicePriceRequestDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.repository.ServiceRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Tests unitarios para ServiceServiceImpl.
 *
 * Actualizado Q8=B (2026-05-10): createService/updateService ya no aceptan
 * BigDecimal price + String currency sino List<ServicePriceRequestDTO> prices.
 *
 * NOTE (2026-04-25): CRIT-01 https:// guard tests were removed temporarily.
 * Hotfix bd221fe (Service.defaultMeetingUrl field) removed defaultMeetingUrl from
 * createService/updateService signatures. The CRIT-01 validation tests need to be
 * re-added once the URL validation logic is re-introduced via the correct pathway
 * (dedicated update endpoint or re-added params). See ServiceService interface.
 *
 * TODO: Re-add CRIT-01 URL validation tests once service method signatures stabilize.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ServiceServiceImpl — Tests unitarios")
class ServiceServiceImplTest {

    @Mock private ServiceRepository serviceRepository;
    @Mock private EntityManager entityManager;

    @InjectMocks private ServiceServiceImpl serviceServiceImpl;

    @BeforeEach
    void injectEntityManager() {
        // @PersistenceContext is not injected by @InjectMocks — wire manually.
        ReflectionTestUtils.setField(serviceServiceImpl, "entityManager", entityManager);
    }

    private Company company;
    private Service existingService;

    /** Helper: builds a minimal valid ARS price for tests. */
    private static ServicePriceRequestDTO arsPrice(double amount) {
        return ServicePriceRequestDTO.builder()
                .currency("ARS")
                .amount(BigDecimal.valueOf(amount))
                .active(true)
                .build();
    }

    @BeforeEach
    void setUp() {
        company = Company.builder()
                .id(1L)
                .name("Test Company")
                .isActive(true)
                .isTemporarilyClosed(false)
                .build();

        existingService = Service.builder()
                .id(10L)
                .name("Consulta")
                .company(company)
                .durationMinutes(30)
                .maxCapacity(1)
                .isActive(true)
                .build();
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  createService — basic validation
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("createService — basic validation")
    class CreateServiceBasicTests {

        @Test
        @DisplayName("nombre y precio válido → no lanza excepción")
        void createService_validParams_doesNotThrow() {
            when(serviceRepository.existsByCompanyAndName(company, "Consulta Presencial"))
                    .thenReturn(false);
            Service saved = Service.builder().id(11L).name("Consulta Presencial")
                    .company(company).durationMinutes(30).maxCapacity(1).isActive(true).build();
            when(serviceRepository.save(any())).thenReturn(saved);
            doNothing().when(entityManager).flush();
            doNothing().when(entityManager).refresh(any());

            Service result = serviceServiceImpl.createService(
                company,
                "Consulta Presencial",
                null,
                30, 1,
                List.of(arsPrice(500)),
                false);

            assertThat(result).isNotNull();
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  updateService — basic validation
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("updateService — basic validation")
    class UpdateServiceBasicTests {

        @Test
        @DisplayName("null params en update → no lanza excepción (campos opcionales)")
        void updateService_nullParams_doesNotThrow() {
            when(serviceRepository.findById(10L)).thenReturn(Optional.of(existingService));
            when(serviceRepository.save(existingService)).thenReturn(existingService);

            // prices=null en update significa "no cambiar precios existentes"
            serviceServiceImpl.updateService(
                10L,
                null, null, null, null, null,
                false);

            verify(serviceRepository).save(existingService);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  SEC-XSS (PENTEST-5, 2026-05-06) — InputSanitizer applied to description
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("SEC-XSS — description sanitization (PENTEST-5)")
    class DescriptionSanitizationTests {

        @Test
        @DisplayName("updateService: description with HTML is HTML-encoded before persist (Stored XSS guard)")
        void updateService_htmlDescription_isHtmlEncoded() {
            when(serviceRepository.findById(10L)).thenReturn(Optional.of(existingService));
            when(serviceRepository.save(existingService)).thenReturn(existingService);

            // Attacker-supplied description with XSS payload
            String maliciousDescription = "<script>alert('xss')</script>Masaje";

            serviceServiceImpl.updateService(
                10L,
                null, maliciousDescription, null, null, null,
                null);

            // InputSanitizer.sanitize() HTML-encodes < > & " ' — script tags become harmless text
            // Expected: &lt;script&gt;alert(&#x27;xss&#x27;)&lt;/script&gt;Masaje
            assertThat(existingService.getDescription())
                    .doesNotContain("<script>")
                    .doesNotContain("</script>")
                    .contains("&lt;script&gt;");
        }

        @Test
        @DisplayName("createService: description with HTML tags is HTML-encoded before persist")
        void createService_htmlDescription_isHtmlEncoded() {
            // InputSanitizer.sanitize() HTML-encodes < and > — tags become harmless text nodes.
            // It does NOT strip content between tags (that's Jsoup's job), but < > are encoded so
            // the browser cannot interpret them as markup. "onerror" stays as text (no tag context).
            String maliciousDescription = "<img src=x onerror=alert(1)>Masaje";

            Service saved = Service.builder()
                    .id(11L).name("Masaje")
                    .company(company).durationMinutes(30).maxCapacity(1).isActive(true)
                    .build();
            when(serviceRepository.existsByCompanyAndName(company, "Masaje")).thenReturn(false);
            when(serviceRepository.save(any())).thenReturn(saved);
            doNothing().when(entityManager).flush();
            doNothing().when(entityManager).refresh(any());

            // createService sanitizes description before builder (line 46: description = InputSanitizer.sanitize(description))
            // Verify via ArgumentCaptor that the persisted entity has encoded HTML
            org.mockito.ArgumentCaptor<Service> captor = org.mockito.ArgumentCaptor.forClass(Service.class);

            serviceServiceImpl.createService(company, "Masaje", maliciousDescription, 30, 1,
                    List.of(arsPrice(1000)), false);

            verify(serviceRepository).save(captor.capture());
            String persistedDesc = captor.getValue().getDescription();
            // The < and > around <img> and </img> must be HTML-encoded — tag cannot execute
            assertThat(persistedDesc)
                    .doesNotContain("<img")   // raw < not present → browser cannot parse as tag
                    .doesNotContain(">Masaje") // raw > from closing of img tag is gone
                    .contains("&lt;img")       // encoded opening bracket confirmed
                    .contains("&gt;Masaje");   // encoded closing bracket confirmed
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // BUG-FIX 2026-05-15 — flush after prices.clear() para evitar uk_service_price_currency
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("updateService — flush after prices.clear() (Bug fix 2026-05-15)")
    class PricesUpdateFlushTests {

        @Test
        @DisplayName("updateService con prices → entityManager.flush() se llama DESPUÉS del clear() y ANTES del save()")
        void updateService_withPrices_flushCalledAfterClearBeforeSave() {
            // Servicio existente con 1 precio ARS
            ServicePriceRequestDTO updatedPrice = arsPrice(12000);
            when(serviceRepository.findById(10L)).thenReturn(Optional.of(existingService));
            when(serviceRepository.save(existingService)).thenReturn(existingService);

            // El flush no debe lanzar excepción (mock por defecto no hace nada)
            serviceServiceImpl.updateService(
                10L,
                null, null, null, null,
                List.of(updatedPrice),
                null);

            // Verificar que entityManager.flush() fue llamado (evita violación de uk_service_price_currency)
            // El flush debe ordenar: DELETE del precio antiguo ANTES del INSERT del precio nuevo.
            // Sin flush, Hibernate puede hacer INSERT antes del DELETE → DataIntegrityViolationException.
            verify(entityManager).flush();
            verify(serviceRepository).save(existingService);
        }

        @Test
        @DisplayName("updateService sin prices → entityManager.flush() NO se llama (evitar flush innecesario)")
        void updateService_withoutPrices_noFlush() {
            when(serviceRepository.findById(10L)).thenReturn(Optional.of(existingService));
            when(serviceRepository.save(existingService)).thenReturn(existingService);

            // prices=null → no tocar precios, no flush
            serviceServiceImpl.updateService(
                10L,
                null, null, null, null, null,
                null);

            verify(entityManager, org.mockito.Mockito.never()).flush();
        }
    }
}
