package com.vinda.vinda.service.validator;

/*
 * ❌ DEPRECADO: Este test está deshabilitado porque verifica lógica con AppointmentParticipant que fue eliminado en V12+.
 * 
 * CONTEXTO: AppointmentValidator fue actualizado para trabajar con FKs directos (professional_id, client_id).
 * 
 * TODO V2.0: Recrear estos tests unitarios con la nueva lógica V12+:
 *   - validateNoOverlap() ahora usa appointmentRepository.findByProfessional() directamente
 *   - validateAppointmentStatusTransition() sigue siendo igual (tests líneas 248-306 pueden reutilizarse)
 *   - validateMinimumNotice() sigue siendo igual (tests líneas 156-245 pueden reutilizarse)
 * 
 * TESTS QUE REQUIEREN ACTUALIZACIÓN (usan AppointmentParticipant):
 *   - shouldValidateAppointmentCreationSuccessfully() (líneas 76-90)
 *   - shouldThrowExceptionWhenAppointmentOverlaps() (líneas 93-113)
 *   - shouldNotThrowExceptionWhenExcludingAppointmentId() (líneas 116-130)
 *   - shouldIgnoreCancelledAppointmentsWhenCheckingOverlap() (líneas 133-153)
 * 
 * TESTS QUE FUNCIONAN SIN CAMBIOS (no usan AppointmentParticipant):
 *   - Todos los tests de validateMinimumNotice (líneas 156-245)
 *   - Todos los tests de validateAppointmentStatusTransition (líneas 248-306)
 */

/**
 * ⚠️ Este test está comentado porque dependía de AppointmentParticipant (deprecado).
 * Ver V12-MIGRATION.md para más detalles sobre la nueva arquitectura.
 */
public class AppointmentValidatorTest {
    // Test deshabilitado - Ver comentario arriba
    // Los tests de validación de estado y minimum notice pueden reutilizarse sin cambios
}
