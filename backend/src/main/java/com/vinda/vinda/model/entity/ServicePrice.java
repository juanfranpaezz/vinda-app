package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Precio de un servicio en una moneda específica.
 *
 * Un servicio puede tener N precios independientes, uno por moneda.
 * Ejemplo: "Sesión psi" → ARS$50.000 + USD$80.
 *
 * Invariante: unique(service_id, currency) — dos filas con la misma moneda
 * para el mismo servicio no tienen sentido de negocio (¿cuál usaría MP?).
 *
 * Por qué orphanRemoval=true en Service.prices: si el owner elimina un precio
 * del listado, la fila debe borrarse de la BD. Sin orphanRemoval, la FK queda
 * huérfana y JPA lanza excepción en el siguiente flush.
 *
 * @since 2026-05-10 (CEO Q8=B: multi-moneda por servicio)
 */
@Entity
@Table(
    name = "service_prices",
    uniqueConstraints = {
        // Un servicio no puede tener dos precios en la misma moneda (invariante de negocio).
        // Si el owner quiere cambiar el precio en ARS, actualiza la fila existente — no crea una nueva.
        @UniqueConstraint(name = "uk_service_price_currency", columnNames = {"service_id", "currency"})
    },
    indexes = {
        @Index(name = "idx_service_price_service", columnList = "service_id"),
        @Index(name = "idx_service_price_active", columnList = "service_id,active")
    }
)
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"service"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ServicePrice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Servicio al que pertenece este precio.
     * LAZY: en la mayoría de los casos se accede al servicio directamente,
     * no al precio inverso — no cargar el grafo completo sin necesidad.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_id", nullable = false)
    private Service service;

    /**
     * Código ISO 4217 de la moneda (ej. "ARS", "USD", "EUR").
     * Max 3 chars para garantizar formato ISO. Almacenado en mayúsculas.
     * Combinado con service_id forma la clave única (UK uk_service_price_currency).
     */
    @Column(nullable = false, length = 3)
    private String currency;

    /**
     * Monto en la moneda indicada.
     * precision=12 permite hasta $999.999.999.99 — suficiente para ARS con inflación.
     * scale=2 garantiza centavos correctos sin rounding errors (BigDecimal, no double).
     */
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    /**
     * Si este precio está activo. Un precio inactivo no se muestra al cliente
     * pero se conserva en la BD para auditoría (soft-disable sin borrar historial).
     * Default true: al crear un precio, está activo de inmediato.
     */
    @Column(nullable = false, columnDefinition = "BOOLEAN DEFAULT TRUE")
    @Builder.Default
    private Boolean active = Boolean.TRUE;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;
}
