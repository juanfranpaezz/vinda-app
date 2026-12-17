package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.BookingForm;
import com.vinda.vinda.model.entity.RoutingRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio para RoutingRule (EJE E10 — Flujo Laura V1.0 2026-05-22).
 *
 * Multi-tenant: las reglas se acceden a través de BookingForm → Company.
 * No hay acceso directo por ruleId sin pasar por el form del owner.
 *
 * El orden ASC por priority, luego id es crítico (EC-20 — mismo priority → menor id gana).
 */
@Repository
public interface RoutingRuleRepository extends JpaRepository<RoutingRule, Long> {

    /**
     * Lista las reglas de routing de un formulario, ordenadas por priority ASC y luego id ASC.
     * EC-20: orden determinístico cuando dos reglas tienen la misma priority.
     * Multi-tenant: el bookingForm fue verificado como propiedad del owner en el controller.
     */
    List<RoutingRule> findByBookingFormOrderByPriorityAscIdAsc(BookingForm bookingForm);

    /**
     * Busca una regla específica de un formulario (ownership check doble).
     */
    Optional<RoutingRule> findByIdAndBookingForm(Long id, BookingForm bookingForm);
}
