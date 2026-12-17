package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.payment.PaymentReadinessDTO;
import com.vinda.vinda.model.dto.payment.PaymentReadinessDTO.ReadinessItemDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.PaymentProvider;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.repository.PaymentIntegrationRepository;
import com.vinda.vinda.repository.ServiceRepository;
import com.vinda.vinda.service.OwnerPaymentReadinessService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Calcula el nivel de configuración de pagos de una empresa para el endpoint
 * GET /api/owner/payment-readiness.
 *
 * Los 4 items se evalúan en orden estable (PLAN → MP → PAYPAL → SERVICE_PRICE)
 * porque el frontend los renderiza como checklist en ese orden visual.
 * Cambiar el orden rompería la UX sin cambiar el contrato formal — documentado R-46.
 *
 * Arquitectura de dependencias:
 *   - Company: ya cargada por el controller (incluye paypalEnabled + subscriptionStatus + subscriptionPlan).
 *     No necesitamos volver a la BD para la empresa — evita un SELECT redundante.
 *   - PaymentIntegrationRepository: check MP activo (EXISTS via boolean method).
 *   - ServiceRepository: check servicio con precio (EXISTS subquery —
 *     más eficiente que COUNT+JOIN porque el motor aborta al primer match).
 *
 * Performance: 2 queries de BD (MP check + service-price check), ambas O(1) en tiempo
 * de índice (idx_payment_integration_company + idx_service_company_active). Aceptable
 * en cada request para el dashboard del owner (no es un endpoint de alta frecuencia).
 *
 * Multi-tenant (R-04): recibe Company ya resuelta, no companyId crudo. El controller
 * garantiza que la Company pertenece al owner autenticado antes de invocar este service.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OwnerPaymentReadinessServiceImpl implements OwnerPaymentReadinessService {

    private final PaymentIntegrationRepository paymentIntegrationRepository;
    private final ServiceRepository serviceRepository;

    // ── CTAs de navegación (strings constantes para evitar typos en runtime) ──────
    // Por qué constantes en el backend y no en el frontend: el endpoint devuelve ctaLink
    // como parte del contrato — si el CEO cambia las rutas, se cambia en un solo lugar.
    // El frontend solo renderiza el link que recibe, sin lógica de construcción de rutas.
    private static final String CTA_BILLING      = "/owner/billing";
    private static final String CTA_INTEGRATIONS = "/owner/company-settings?tab=integrations";
    private static final String CTA_SERVICES     = "/dashboard/services";

    @Override
    @Transactional(readOnly = true)
    public PaymentReadinessDTO calculateReadiness(Company company) {

        // ── Item 1: PLAN ─────────────────────────────────────────────────────────
        // "Plan activo" = la suscripción está en un estado operativo.
        // TRIAL y ACTIVE son los estados normales de una empresa en uso.
        // PAST_DUE: pago falló pero la empresa sigue con acceso (período de reintento) —
        //   se considera "plan activo" porque el plan está asignado y funciona.
        // SUSPENDED / CANCELLED / PENDING_PAYMENT: el owner no puede aceptar reservas =>
        //   "plan no activo" desde la perspectiva del readiness de cobro.
        //
        // Nota: subscriptionPlan nunca es null (default = ESENCIAL desde Pricing V3) —
        // pero subscriptionStatus puede revelar que el plan expiró/fue cancelado.
        boolean planDone = company.getSubscriptionStatus() != null
                && (company.getSubscriptionStatus() == SubscriptionStatus.TRIAL
                ||  company.getSubscriptionStatus() == SubscriptionStatus.ACTIVE
                ||  company.getSubscriptionStatus() == SubscriptionStatus.PAST_DUE);

        // ── Item 2: MP ───────────────────────────────────────────────────────────
        // Usa existsByCompanyAndProviderAndIsActiveTrue del PaymentIntegrationRepository.
        // Pasa el objeto Company (no companyId) porque el método derivado de Spring Data
        // genera el JOIN por objeto — consistente con el resto del repository.
        // No necesitamos saber el accessToken ni nada más — solo si está conectado.
        boolean mpDone = paymentIntegrationRepository.existsByCompanyAndProviderAndIsActiveTrue(
                company, PaymentProvider.MERCADOPAGO);

        // ── Item 3: PAYPAL ───────────────────────────────────────────────────────
        // paypalEnabled se setea en Company cuando el owner conecta sus credenciales PayPal.
        // Null-safe: se inicializa como false en Company pero usamos Boolean (boxed) —
        // podría ser null en registros legacy migrados antes del campo. Default false.
        boolean paypalDone = Boolean.TRUE.equals(company.getPaypalEnabled());

        // ── Item 4: SERVICE_PRICE ────────────────────────────────────────────────
        // Subquery EXISTS en ServiceRepository: ≥1 servicio activo con ≥1 precio activo.
        // Pasamos companyId (Long) no Company para evitar un JOIN extra en Hibernate —
        // la query JPQL filtra por s.company.id directamente sobre el índice.
        boolean servicePriceDone = serviceRepository.existsActiveServiceWithPriceForCompany(
                company.getId());

        // ── Calcular porcentaje ──────────────────────────────────────────────────
        // 4 items, cada uno vale 25 puntos. División entera: (n * 100) / 4.
        // No usamos double para evitar resultados como 99.99 que el frontend redondearía
        // de forma inconsistente — el contrato garantiza 0/25/50/75/100.
        int doneCount = (planDone ? 1 : 0) + (mpDone ? 1 : 0) + (paypalDone ? 1 : 0) + (servicePriceDone ? 1 : 0);
        int percent   = (doneCount * 100) / 4;

        // ── Armar lista de items (orden estable — lo espera el frontend) ─────────
        List<ReadinessItemDTO> items = List.of(
                ReadinessItemDTO.builder()
                        .key("PLAN")
                        .label("Tu plan está activo")
                        .done(planDone)
                        .ctaLink(planDone ? null : CTA_BILLING)
                        .build(),

                ReadinessItemDTO.builder()
                        .key("MP")
                        .label("MercadoPago conectado")
                        .done(mpDone)
                        .ctaLink(mpDone ? null : CTA_INTEGRATIONS)
                        .build(),

                ReadinessItemDTO.builder()
                        .key("PAYPAL")
                        .label("PayPal conectado")
                        .done(paypalDone)
                        .ctaLink(paypalDone ? null : CTA_INTEGRATIONS)
                        .build(),

                ReadinessItemDTO.builder()
                        .key("SERVICE_PRICE")
                        .label("Al menos un servicio con precio")
                        .done(servicePriceDone)
                        .ctaLink(servicePriceDone ? null : CTA_SERVICES)
                        .build()
        );

        log.debug("Payment readiness for company {}: {}% ({}/4 items done)",
                company.getId(), percent, doneCount);

        return PaymentReadinessDTO.builder()
                .percent(percent)
                .items(items)
                .build();
    }
}
