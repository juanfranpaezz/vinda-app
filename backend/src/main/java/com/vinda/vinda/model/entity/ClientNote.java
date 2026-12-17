package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.NoteType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Nota privada que un profesional deja sobre un cliente.
 * Soporta historial de notas (múltiples por par profesional-cliente)
 * y opcionalmente vinculada a un turno específico.
 *
 * BLOQUEANTE DE SEGURIDAD LEGAL — AR-HCD-02 / Ley 26.529 Art. 15 (historia clínica inviolable):
 * Esta entidad DEBERÍA ser @Immutable (igual que ConsentRecord) para cumplir con la ley de
 * historia clínica. Sin embargo, ClientNoteServiceImpl.updateNote() hace UPDATE activo sobre
 * registros ya persistidos — aplicar @Immutable rompería esa funcionalidad.
 *
 * TODO P0-SEC (2026-05-11): Eliminar updateNote() y reemplazar por delete-then-create
 * (el profesional elimina la nota original e inserta una nueva). Esto preserva el audit trail
 * y permite luego agregar @Immutable. Decisión de producto pendiente: ¿permite el sistema
 * edición de notas clínicas? Si la respuesta es NO (correcto para psicología/salud), eliminar
 * updateNote del controller también. Si es SÍ, implementar tabla client_note_edits como log.
 *
 * RIESGO ACTUAL: sin @Immutable, un admin con acceso a DB puede modificar notas sin rastro.
 * Mitigación parcial: el controller solo expone updateNote a ProfessionalProfile autenticado,
 * pero no hay inmutabilidad a nivel Hibernate.
 */
@Entity
@Table(name = "client_notes", indexes = {
    @Index(name = "idx_client_note_prof_client", columnList = "professional_id, client_id"),
    @Index(name = "idx_client_note_appointment", columnList = "appointment_id")
})
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"professional", "client", "company", "appointment"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientNote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professional_id", nullable = false)
    private ProfessionalProfile professional;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id", nullable = false)
    private ClientProfile client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "appointment_id")
    private Appointment appointment;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    /**
     * Tipo de nota: SESSION (vinculada a un turno) o STICKY (nota general sobre el cliente).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "note_type", nullable = false, length = 10)
    @Builder.Default
    private NoteType noteType = NoteType.SESSION;

    /**
     * Si la nota es confidencial (solo el profesional puede verla).
     * TRUE por defecto. Phase 2: el profesional puede marcar notas como visibles al cliente.
     */
    @Column(name = "is_confidential", nullable = false)
    @Builder.Default
    private boolean isConfidential = true;

    /**
     * Indica si la nota fue archivada (e.g. profesional dejó empresa con ownerCanReadNotes=false).
     */
    @Column(name = "is_archived", nullable = false)
    @Builder.Default
    private boolean isArchived = false;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
