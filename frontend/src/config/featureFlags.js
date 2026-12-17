/**
 * Feature flags — V1.0 VINDA
 *
 * SHOW_CLINICAL_NOTES: false — CEO 2026-05-27 "las notas clinicas para v1.0 no van".
 * Notas clínicas (ClientNote) quedan en backend intactas; UI oculta hasta V1.1.
 * Para reactivar en V1.1: cambiar a true (no requiere otro cambio de código).
 *
 * Contexto: ClientNote.content está plaintext en BD. Laura es psicóloga (datos
 * Ley 26.529 HCE). CEO descartó compliance V1.0; ocultar UI es la mitigación.
 */
export const SHOW_CLINICAL_NOTES = false;
