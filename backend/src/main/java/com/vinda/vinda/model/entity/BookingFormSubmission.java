package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;

import java.time.LocalDateTime;

/**
 * Respuesta del cliente a un formulario de pre-turno (LF-8 2026-04-28).
 *
 * Una submission se crea cuando el cliente completa el formulario antes de elegir slot.
 * Puede o no estar asociada a un Appointment (el cliente puede abandonar el booking
 * después de completar el form — la submission queda registrada).
 *
 * answersJson: JSON con las respuestas del cliente, estructura:
 * { "answers": [ { "questionId": 1, "answer": "primera_vez" }, ... ] }
 *
 * formSchemaVersionAtResponse: snapshot del id del BookingForm al momento de la submission.
 * Si el owner cambia el schema, las submissions históricas mantienen referencia al form viejo.
 * EC-21: si el cliente envía respuestas de schema viejo, el backend evalúa contra las reglas
 * actuales (las preguntas que no existen en el form actual se ignoran graciosamente).
 *
 * answersJson es texto plano saneado: el cliente puede ingresar texto libre en preguntas TEXT,
 * ese texto se almacena como raw string (no HTML). Al renderizar en el owner dashboard,
 * el frontend debe escaparlo (text-content, no innerHTML).
 *
 * Multi-tenant: companyId filtra en todas las queries (R-04).
 *
 * @author VINDA Team
 * @since 2026-04-28 (LF-8)
 */
@Entity
@Table(name = "booking_form_submissions",
       indexes = {
           @Index(name = "idx_bfs_company", columnList = "company_id"),
           @Index(name = "idx_bfs_appointment", columnList = "appointment_id"),
           @Index(name = "idx_bfs_client_company", columnList = "company_id, client_profile_id"),
           @Index(name = "idx_bfs_booking_form", columnList = "booking_form_id")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"bookingForm", "appointment"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BookingFormSubmission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Empresa a la que corresponde la submission.
     * Multi-tenant: todas las queries filtran por esta columna (R-04).
     */
    @NotNull
    @Column(name = "company_id", nullable = false)
    private Long companyId;

    /**
     * Formulario que el cliente respondió.
     * NOT NULL — toda submission tiene un form de origen.
     */
    @NotNull
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_form_id", nullable = false)
    private BookingForm bookingForm;

    /**
     * ID del form al momento de la submission (snapshot de versión).
     * Igual a bookingForm.id en V1 (1 form per company), pero permite futura V2
     * con múltiples versiones del mismo form.
     *
     * EC-21: el backend evalúa las respuestas contra las reglas ACTUALES del form,
     * ignorando graciosamente las preguntas que ya no existen en el schema actual.
     */
    @Column(name = "form_schema_version_at_response", nullable = false)
    private Long formSchemaVersionAtResponse;

    /**
     * ID del cliente que completó el formulario.
     * Null si el cliente no está logueado (booking como invitado — V2 feature).
     * V1: siempre autenticado.
     */
    @Column(name = "client_profile_id")
    private Long clientProfileId;

    /**
     * Turno asociado a esta submission.
     * Null mientras el cliente no confirme el turno (puede abandonar el booking).
     * Se linkea cuando AppointmentService.create() confirma el turno.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "appointment_id")
    private Appointment appointment;

    /**
     * Respuestas del cliente en formato JSON.
     * Estructura: { "answers": [ { "questionId": 1, "answer": "primera_vez" } ] }
     *
     * El contenido de "answer" para preguntas TEXT es texto libre saneado por el cliente.
     * El frontend DEBE usar text-content (no innerHTML) para renderizar estas respuestas.
     * Sin HTML en answersJson — previene XSS en el owner dashboard.
     */
    @Column(name = "answers_json", columnDefinition = "TEXT", nullable = false)
    private String answersJson;

    /**
     * Resultado del routing engine al momento de la submission.
     * Null si ninguna regla coincidió (el cliente elige libremente).
     * JSON: { "resolvedProfessionalId": 1, "resolvedServiceId": 2 }
     */
    @Column(name = "routing_result_json", columnDefinition = "TEXT")
    private String routingResultJson;

    @CreationTimestamp
    @Column(name = "submitted_at", nullable = false, updatable = false)
    private LocalDateTime submittedAt;
}
