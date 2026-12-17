package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.payment.PaymentReadinessDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.service.OwnerPaymentReadinessService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoint que informa al owner qué tan configurada está su empresa para cobrar online.
 *
 * GET /api/owner/payment-readiness → {@link PaymentReadinessDTO}
 *
 * Devuelve el porcentaje de completitud (0-100) y una lista de 4 items con estado
 * y link de acción, para que el frontend renderice la tarjeta de progreso de pagos.
 *
 * Voto CEO P3=A (2026-05-10): la tarjeta se oculta con animación cuando llega a 100%.
 *
 * Multi-tenant (R-04): NO acepta companyId como parámetro — lo deriva del JWT via
 * SecurityUtils.getCurrentOwnerCompany(). Esto cierra el vector de tenant-confusion:
 * un owner no puede ver la readiness de otra empresa pasando un companyId arbitrario.
 * El método getCurrentOwnerCompany() también activa el filtro Hibernate tenant
 * automáticamente, por lo que las queries de ServiceRepository son tenant-safe.
 *
 * Auth: OWNER o SUPERVISOR (clase-level @PreAuthorize). Q-O3=C (2026-05-22): SUPERVISOR
 * tiene los mismos permisos que OWNER. Usa IS_OWNER_OR_SUPERVISOR genérico (no FOR_COMPANY)
 * porque no recibimos companyId en el path — el check SpEL es "tiene rol OWNER o SUPERVISOR
 * en alguna empresa", y la resolución de cuál empresa es tarea de getCurrentOwnerCompany().
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/payment-readiness")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class OwnerPaymentReadinessController {

    private final OwnerPaymentReadinessService paymentReadinessService;
    private final SecurityUtils securityUtils;

    /**
     * Devuelve el nivel de configuración de pagos de la empresa del owner autenticado.
     *
     * Respuesta rápida: 2 queries de BD (MP check + service-price check), sin caches.
     * El dashboard del owner llama a este endpoint al montar el componente — no es alta frecuencia.
     *
     * @return 200 OK con {@link PaymentReadinessDTO} siempre (nunca 404 si el owner existe)
     */
    @GetMapping("")
    public ResponseEntity<PaymentReadinessDTO> getPaymentReadiness() {
        // R-04: empresa derivada del JWT, nunca de un parámetro del cliente.
        // getCurrentOwnerCompany() valida que el usuario sea owner Y activa el filtro tenant.
        Company company = securityUtils.getCurrentOwnerCompany();

        PaymentReadinessDTO readiness = paymentReadinessService.calculateReadiness(company);

        log.info("Payment readiness consulted for company {} — {}%", company.getId(), readiness.getPercent());

        return ResponseEntity.ok(readiness);
    }
}
