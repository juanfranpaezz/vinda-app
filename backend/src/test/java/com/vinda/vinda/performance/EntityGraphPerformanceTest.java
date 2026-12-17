package com.vinda.vinda.performance;

/*
 * ❌ DEPRECADO: Este test está deshabilitado porque verifica AppointmentParticipant que fue eliminado en V12+.
 * 
 * CONTEXTO: AppointmentParticipant fue deprecado. Ahora se usa FKs directos (professional_id, client_id) en Appointment.
 * 
 * TODO V2.0: Crear nuevos performance tests que verifiquen:
 *   - appointmentRepository.findByProfessional() con @EntityGraph
 *   - appointmentRepository.findByClient() con @EntityGraph
 *   - Que no haya N+1 queries al acceder appointment.getProfessional() / getClient()
 */

/**
 * ⚠️ Este test está comentado porque dependía de AppointmentParticipant (deprecado).
 * Ver V12-MIGRATION.md para más detalles sobre la nueva arquitectura.
 */
public class EntityGraphPerformanceTest {
    // Test deshabilitado - Ver comentario arriba
}
