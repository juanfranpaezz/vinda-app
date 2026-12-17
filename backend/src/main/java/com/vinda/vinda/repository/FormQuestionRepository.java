package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.BookingForm;
import com.vinda.vinda.model.entity.FormQuestion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio para FormQuestion (EJE E10 — Flujo Laura V1.0 2026-05-22).
 *
 * Multi-tenant: todos los métodos reciben BookingForm (que está filtrado por company).
 * No hay acceso directo por questionId sin pasar por el form del owner.
 *
 * Las preguntas no usan @Filter de Hibernate directamente — se acceden siempre
 * a través del BookingForm que sí está filtrado por tenantFilter.
 */
@Repository
public interface FormQuestionRepository extends JpaRepository<FormQuestion, Long> {

    /**
     * Lista las preguntas de un formulario, ordenadas por displayOrder y luego id.
     * Multi-tenant: el formId pertenece a un BookingForm del owner (verificado en controller).
     */
    List<FormQuestion> findByBookingFormOrderByDisplayOrderAscIdAsc(BookingForm bookingForm);

    /**
     * Busca una pregunta específica de un formulario (ownership check doble).
     * Previene que un owner acceda a preguntas de otro formulario que no es suyo.
     */
    Optional<FormQuestion> findByIdAndBookingForm(Long id, BookingForm bookingForm);
}
