package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.FormOption;
import com.vinda.vinda.model.entity.FormQuestion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio para FormOption (EJE E10 — Flujo Laura V1.0 2026-05-22).
 *
 * Multi-tenant: las opciones se acceden a través de FormQuestion → BookingForm → Company.
 * El acceso directo por optionId siempre incluye el formQuestion parent (ownership check).
 */
@Repository
public interface FormOptionRepository extends JpaRepository<FormOption, Long> {

    /**
     * Lista las opciones de una pregunta, ordenadas por displayOrder y luego id.
     */
    List<FormOption> findByFormQuestionOrderByDisplayOrderAscIdAsc(FormQuestion formQuestion);

    /**
     * Busca una opción específica de una pregunta (ownership check doble).
     * Previene que un owner acceda a opciones de una pregunta de otro formulario.
     */
    Optional<FormOption> findByIdAndFormQuestion(Long id, FormQuestion formQuestion);
}
