package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;

import java.time.LocalDateTime;

/**
 * Registro de clases de prueba usadas por un cliente.
 *
 * Regla: máximo 1 clase de prueba por año por tipo de servicio por cliente por empresa.
 * La elegibilidad se verifica en el service layer consultando si existe un registro
 * del mismo año para la combinación (client, company, service).
 */
@Entity
@Table(name = "trial_class_records",
       indexes = {
           @Index(name = "idx_tcr_client", columnList = "client_id"),
           @Index(name = "idx_tcr_company", columnList = "company_id"),
           @Index(name = "idx_tcr_service", columnList = "service_id"),
           @Index(name = "idx_tcr_used_at", columnList = "used_at")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"client", "company", "service"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TrialClassRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id", nullable = false)
    private UserAccount client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_id", nullable = false)
    private Service service;

    @CreationTimestamp
    @Column(name = "used_at", nullable = false, updatable = false)
    private LocalDateTime usedAt;
}
