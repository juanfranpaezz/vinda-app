package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.payment.PaymentReadinessDTO;
import com.vinda.vinda.model.entity.Company;

/**
 * Calcula el nivel de configuración de pagos para una empresa owner.
 *
 * Los 4 items evaluados (voto CEO Q5=A — sin CBU):
 *   1. PLAN     — la cuenta está en un estado activo (TRIAL / ACTIVE / PAST_DUE).
 *   2. MP       — hay una integración MercadoPago activa.
 *   3. PAYPAL   — el campo paypalEnabled=true en Company.
 *   4. SERVICE_PRICE — al menos un servicio activo tiene ≥1 precio activo.
 *
 * El resultado NO se persiste — se calcula en runtime desde datos existentes.
 * Multi-tenant: recibe la Company ya resuelta (no el companyId raw),
 * garantizando que el caller validó el acceso antes de invocar.
 */
public interface OwnerPaymentReadinessService {

    /**
     * Calcula el porcentaje y lista de items de configuración de pagos para la empresa dada.
     *
     * @param company empresa cuya readiness se calcula — debe ser la del owner autenticado
     * @return DTO con percent (0-100) e items con estado y CTA de cada check
     */
    PaymentReadinessDTO calculateReadiness(Company company);
}
