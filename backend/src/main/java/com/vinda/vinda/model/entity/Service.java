package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.DepositMode;
import jakarta.persistence.*;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;
import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Entidad que representa un servicio ofrecido por una empresa.
 * 
 * Un servicio define:
 * - Nombre y descripción
 * - Duración en minutos
 * - Descanso después del servicio
 * - Capacidad máxima (1=individual, >1=grupal)
 * - Precio opcional
 * 
 * Casos de uso:
 * 1. Consulta médica (45 min, 1 persona, $5000)
 * 2. Clase grupal yoga (60 min, 15 personas, $2000)
 * 3. Taller (120 min, 10 personas, $8000)
 * 
 * Aplica Single Responsibility Principle - solo representa el servicio.
 * La lógica de disponibilidad está en AvailabilityService.
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Entity
@Table(name = "services",
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_service_company_name", columnNames = {"company_id", "name"})
       },
       indexes = {
           @Index(name = "idx_service_company", columnList = "company_id"),
           @Index(name = "idx_service_active", columnList = "is_active"),
           @Index(name = "idx_service_company_active", columnList = "company_id,is_active")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Service {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Empresa que ofrece el servicio.
     * NOT NULL - todo servicio pertenece a una empresa.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /**
     * Nombre del servicio.
     * Ejemplo: "Consulta Inicial", "Clase de Yoga", "Corte de Pelo"
     */
    @NotNull
    @Size(min = 1, max = 255)
    @Column(nullable = false)
    private String name;

    /**
     * Descripción detallada del servicio.
     * Opcional, puede contener información adicional.
     */
    @Column(columnDefinition = "TEXT")
    private String description;

    /**
     * Duración del servicio en minutos.
     * Debe ser mayor a 0.
     */
    @NotNull
    @Min(1)
    @Column(name = "duration_minutes", nullable = false)
    private Integer durationMinutes;

    // ✅ V17: Eliminado breakAfterMinutes - los servicios no tienen descanso
    // El descanso se configura a nivel de horario (Schedule), no de servicio

    /**
     * Capacidad máxima del servicio.
     * 1 = servicio individual (ej: consulta médica)
     * >1 = servicio grupal (ej: clase de yoga con 15 personas)
     */
    @Column(name = "max_capacity", nullable = false)
    @Builder.Default
    private Integer maxCapacity = 1;

    /**
     * Precios del servicio en distintas monedas (CEO Q8=B, 2026-05-10).
     *
     * Relación 1:N: un servicio tiene N precios independientes, uno por moneda.
     * CascadeType.ALL: si el servicio se elimina, sus precios también.
     * orphanRemoval=true: si el owner saca un precio del listado, la fila se borra en BD
     *   (sin orphanRemoval la FK quedaría huérfana y JPA lanzaría ConstraintViolationException).
     * LAZY: no cargar los precios hasta que los pidan (la mayoría de paths solo leen nombre/duración).
     */
    @OneToMany(mappedBy = "service", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private List<ServicePrice> prices = new ArrayList<>();

    /**
     * Indica si el servicio está activo.
     * Permite desactivar servicios sin eliminarlos.
     * 
     * ✅ CAUSA #15: @Builder.Default + @Column con default explícito
     * ✅ CAUSA #16: Inicialización directa en la declaración
     */
    @Column(name = "is_active", nullable = false, columnDefinition = "BOOLEAN DEFAULT TRUE")
    @Builder.Default
    private Boolean isActive = Boolean.TRUE; // ✅ CAUSA #17: Boolean.TRUE en lugar de true literal

    /**
     * Indica si este servicio debe asignarse automáticamente a nuevos profesionales.
     * Cuando es true, al aceptar una invitación, el profesional recibe este servicio automáticamente.
     * Default: false (requiere asignación manual)
     */
    @Column(name = "is_default_for_new_professionals", nullable = false, columnDefinition = "BOOLEAN DEFAULT FALSE")
    @Builder.Default
    private Boolean isDefaultForNewProfessionals = Boolean.FALSE;

    // ==================== DYNAMIC SLOTS METADATA (E-004 Opción B 2026-04-20) ====================

    /**
     * Marca este servicio como "Más pedido" en la sucursal.
     * Muestra el badge social-proof en ServiceSelector del cliente.
     * Decisión CEO E-004 Opción B: columna real, no hardcode — permite al owner
     * marcar qué servicio destacar para aumentar conversión via social proof (Cialdini).
     */
    @Column(name = "is_most_requested", nullable = false, columnDefinition = "BOOLEAN DEFAULT FALSE")
    @Builder.Default
    private Boolean isMostRequested = Boolean.FALSE;

    /**
     * Costo en créditos para reservar este servicio.
     * Solo relevante si la empresa usa sistema de paquetes/créditos.
     * Default = 1 (1 crédito por turno, el mínimo razonable).
     * NO usar 0 como default: un servicio de 0 créditos sería gratis aunque el paquete sea pago.
     */
    @Column(name = "credit_cost", nullable = false, columnDefinition = "INT DEFAULT 1")
    @Builder.Default
    private Integer creditCost = 1;

    // ==================== SEÑA / DEPÓSITO (MercadoPago D4 + LF-1 2026-04-28) ====================

    /**
     * Si el servicio requiere seña al reservar.
     * TRUE = el cliente debe pagar la seña vía MercadoPago al confirmar el turno.
     * FALSE = pago en el local (sin pasarela).
     *
     * D4: Seña configurable por servicio (el owner decide).
     * D6: Membresías no requieren seña (se controla en el flujo de reserva, no aquí).
     */
    @Column(name = "deposit_required", nullable = false, columnDefinition = "BOOLEAN DEFAULT FALSE")
    @Builder.Default
    private Boolean depositRequired = Boolean.FALSE;

    /**
     * Modo de cálculo de la seña (LF-1 2026-04-28).
     * PERCENT = usa depositPercent (ej. 35.00 = 35% del precio).
     * FIXED   = usa depositAmount (monto fijo legacy D4).
     *
     * NULL cuando depositRequired = false (modo irrelevante).
     * Invariante XOR: cuando depositRequired=true, exactamente uno de
     * (depositPercent, depositAmount) debe ser NOT NULL según el modo.
     * Validado en @PrePersist/@PreUpdate.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "deposit_mode", length = 10)
    private DepositMode depositMode;

    /**
     * Porcentaje de seña (LF-1 2026-04-28).
     * Solo relevante cuando depositMode = PERCENT.
     * Rango: 0.00 a 100.00 (acepta decimales: 33.33%, 12.5%, etc.).
     * NULL cuando depositMode = FIXED o depositRequired = false.
     * BigDecimal mandatory (no double) — precisión monetaria, evita rounding errors.
     */
    @DecimalMin(value = "0.00", message = "El porcentaje de seña no puede ser negativo")
    @DecimalMax(value = "100.00", message = "El porcentaje de seña no puede superar 100%")
    @Column(name = "deposit_percent", precision = 5, scale = 2)
    private BigDecimal depositPercent;

    /**
     * Monto de la seña (en la moneda del campo currency).
     * NULL cuando depositRequired = false O cuando depositMode = PERCENT.
     * Si depositRequired = true, depositMode = FIXED y este campo es null, se cobra el precio completo.
     * Legacy D4: mantenido para retrocompatibilidad — usar depositMode=FIXED para activar.
     */
    @Column(name = "deposit_amount", precision = 10, scale = 2)
    private BigDecimal depositAmount;

    // ==================== ZOOM / MEET / STREAMING ====================
    // Campo defaultMeetingUrl ELIMINADO (2026-05-10 CEO Q3="borralos todos y punto").
    // El link de sesión virtual fue migrado a Branch.meetingUrl. El modelo correcto es:
    // una sala virtual (Branch con isVirtual=true) tiene UNA URL fija (su propia sala Zoom/Meet).
    // Los clientes que reservan en esa sala virtual reciben ese link en el email de confirmación.

    // ==================== INFO BLOCK (LF-7 2026-04-28) ====================

    /**
     * Si TRUE, muestra botón (i) en el selector de servicio del cliente.
     * Al clickear, abre modal con infoBlockContent renderizado.
     * Default: false — no todos los servicios necesitan descripción expandida.
     * Configurable per-business: cada owner decide qué servicios exponen info extra.
     */
    @Column(name = "info_block_enabled", nullable = false, columnDefinition = "BOOLEAN DEFAULT FALSE")
    @Builder.Default
    private Boolean infoBlockEnabled = Boolean.FALSE;

    /**
     * Contenido HTML del bloque informativo (LF-7 2026-04-28).
     * Sanitizado server-side con jsoup Safelist.basic() en @PrePersist/@PreUpdate.
     * Allowlist: p, b, i, em, strong, ul, ol, li, a[href], br — suficiente para descripciones ricas.
     * NULL cuando infoBlockEnabled = false o el owner no cargó contenido.
     * XSS defense: sanitizar ANTES de persistir — nunca guardar HTML sin pasar por jsoup.
     */
    @Column(name = "info_block_content", columnDefinition = "TEXT")
    private String infoBlockContent;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * Validación y garantía de negocio.
     * ✅ FIX: Asegura que isActive siempre sea true al crear.
     */
    @PrePersist
    private void ensureActiveOnCreate() {
        // ✅ CAUSA #1: Garantizar que isActive siempre sea true al crear
        if (isActive == null || !isActive) {
            isActive = true;
        }

        // ✅ Garantizar que isDefaultForNewProfessionals tenga valor por defecto
        if (isDefaultForNewProfessionals == null) {
            isDefaultForNewProfessionals = false;
        }

        // LF-7: Garantizar defaults del info block
        if (infoBlockEnabled == null) {
            infoBlockEnabled = false;
        }

        // LF-7: XSS defense — sanitizar HTML antes de persistir.
        // Safelist.basic() permite: a, b, blockquote, br, cite, code, dd, dfn, dl, dt,
        // em, i, li, ol, p, pre, q, s, small, span, strike, strong, sub, sup, u, ul.
        // Script tags, inline event handlers, style attributes → eliminados silenciosamente.
        if (infoBlockContent != null && !infoBlockContent.isBlank()) {
            infoBlockContent = Jsoup.clean(infoBlockContent, Safelist.basic());
        }

        // Validaciones de negocio
        if (durationMinutes != null && durationMinutes <= 0) {
            throw new IllegalArgumentException("durationMinutes must be greater than 0");
        }

        // ✅ V17: Eliminado validación de breakAfterMinutes

        if (maxCapacity != null && maxCapacity <= 0) {
            throw new IllegalArgumentException("maxCapacity must be greater than 0");
        }

        // LF-1: Validación XOR del modo de seña — evita estados inconsistentes.
        // Si depositRequired=true, el modo debe ser coherente con los campos nulos/no-nulos.
        validateDepositModeXor();
    }

    /**
     * Validación en actualización (no fuerza isActive).
     */
    @PreUpdate
    private void validate() {
        // LF-7: Re-sanitizar HTML en cada update — protección ante bypass de capa controller.
        if (infoBlockContent != null && !infoBlockContent.isBlank()) {
            infoBlockContent = Jsoup.clean(infoBlockContent, Safelist.basic());
        }

        if (durationMinutes != null && durationMinutes <= 0) {
            throw new IllegalArgumentException("durationMinutes must be greater than 0");
        }

        // ✅ V17: Eliminado validación de breakAfterMinutes

        if (maxCapacity != null && maxCapacity <= 0) {
            throw new IllegalArgumentException("maxCapacity must be greater than 0");
        }

        // LF-1: Validación XOR del modo de seña — aplicada también en update.
        validateDepositModeXor();
    }

    /**
     * Valida invariante XOR del modo de seña (LF-1 2026-04-28).
     *
     * Reglas:
     * - depositRequired=false → depositMode, depositPercent, depositAmount pueden ser null (sin seña).
     * - depositRequired=true, depositMode=PERCENT → depositPercent NOT NULL, depositAmount debe ser NULL.
     * - depositRequired=true, depositMode=FIXED   → depositAmount NOT NULL, depositPercent debe ser NULL.
     * - depositRequired=true, depositMode=null    → OK solo si ambos campos son null (sin monto, cobra 100%).
     *
     * BigDecimal.compareTo usado para comparación monetaria — evita equals() con scale diferente.
     */
    private void validateDepositModeXor() {
        if (!Boolean.TRUE.equals(depositRequired)) {
            // Sin seña: limpiar campos para evitar basura en DB.
            return;
        }
        if (depositMode == DepositMode.PERCENT) {
            if (depositPercent == null) {
                throw new IllegalArgumentException(
                    "Cuando el modo de seña es PERCENT, el porcentaje (depositPercent) no puede ser nulo");
            }
            if (depositPercent.compareTo(BigDecimal.ZERO) < 0 || depositPercent.compareTo(new BigDecimal("100.00")) > 0) {
                throw new IllegalArgumentException(
                    "El porcentaje de seña debe estar entre 0 y 100");
            }
            if (depositAmount != null) {
                throw new IllegalArgumentException(
                    "Cuando el modo de seña es PERCENT, el monto fijo (depositAmount) debe ser nulo");
            }
        } else if (depositMode == DepositMode.FIXED) {
            if (depositAmount != null && depositAmount.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException(
                    "El monto de la seña no puede ser negativo");
            }
            if (depositPercent != null) {
                throw new IllegalArgumentException(
                    "Cuando el modo de seña es FIXED, el porcentaje (depositPercent) debe ser nulo");
            }
        }
        // depositMode=null con depositRequired=true: ambos campos null → cobra precio completo (legacy).
    }

    /**
     * Retorna los precios activos (active=true) del servicio.
     * Útil para mostrar precios vigentes al cliente sin exponer los desactivados.
     */
    public List<ServicePrice> getActivePrices() {
        if (prices == null) return new ArrayList<>();
        return prices.stream()
                .filter(p -> Boolean.TRUE.equals(p.getActive()))
                .toList();
    }

    /**
     * Retorna el monto activo para una moneda dada.
     * Usado por MP (necesita el precio en ARS específicamente).
     *
     * @param currencyCode código ISO 4217 (ej. "ARS", "USD")
     * @return Optional con el monto, vacío si no hay precio activo para esa moneda
     */
    public Optional<BigDecimal> getPriceFor(String currencyCode) {
        if (currencyCode == null || prices == null) return Optional.empty();
        return prices.stream()
                .filter(p -> Boolean.TRUE.equals(p.getActive())
                        && currencyCode.equalsIgnoreCase(p.getCurrency()))
                .map(ServicePrice::getAmount)
                .findFirst();
    }

    /**
     * Verifica si el servicio es individual (capacidad 1).
     */
    public boolean isIndividual() {
        return maxCapacity != null && maxCapacity == 1;
    }

    /**
     * Verifica si el servicio es grupal (capacidad > 1).
     */
    public boolean isGroup() {
        return maxCapacity != null && maxCapacity > 1;
    }

    /**
     * Calcula el tiempo total que ocupa el servicio (solo duración).
     * ✅ V17: Los servicios no tienen descanso, solo duración.
     */
    public int getTotalTimeMinutes() {
        return (durationMinutes != null ? durationMinutes : 0);
    }
}

