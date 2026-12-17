-- Script complementario post-Hibernate. Compatible con schema V14+ (is_active, sin deleted_at).
-- Ejecutado por DatabaseSchemaEnhancer al arrancar si no detecta triggers aplicados.

-- Vista: resumen de disponibilidad por sala (usa is_active en lugar de deleted_at)
DROP VIEW IF EXISTS v_room_availability_summary;

CREATE VIEW v_room_availability_summary AS
SELECT
  r.id AS room_id,
  r.name AS room_name,
  b.id AS branch_id,
  b.name AS branch_name,
  c.id AS company_id,
  c.name AS company_name,
  COUNT(CASE WHEN a.status = 'AVAILABLE' AND a.date >= CURDATE() AND COALESCE(a.is_active, 1) = 1 THEN 1 END) AS available_slots,
  COUNT(CASE WHEN a.status = 'PENDING' AND a.date >= CURDATE() AND COALESCE(a.is_active, 1) = 1 THEN 1 END) AS reserved_slots,
  COUNT(CASE WHEN a.status = 'CONFIRMED' AND a.date >= CURDATE() AND COALESCE(a.is_active, 1) = 1 THEN 1 END) AS confirmed_slots,
  COUNT(CASE WHEN a.status = 'COMPLETED' AND COALESCE(a.is_active, 1) = 1 THEN 1 END) AS completed_slots,
  MIN(CASE WHEN a.status = 'AVAILABLE' AND a.date >= CURDATE() AND COALESCE(a.is_active, 1) = 1 THEN TIMESTAMP(a.date, a.start_time) END) AS next_available_slot,
  ROUND(
    COUNT(CASE WHEN a.status IN ('PENDING', 'CONFIRMED', 'COMPLETED') AND COALESCE(a.is_active, 1) = 1 THEN 1 END) * 100.0
    / NULLIF(COUNT(CASE WHEN COALESCE(a.is_active, 1) = 1 THEN 1 END), 0),
    2
  ) AS occupancy_rate,
  MAX(a.updated_at) AS last_appointment_update,
  NOW() AS view_updated_at
FROM rooms r
JOIN branches b ON r.branch_id = b.id
JOIN companies c ON b.company_id = c.id
LEFT JOIN appointments a ON r.id = a.room_id
GROUP BY r.id, r.name, b.id, b.name, c.id, c.name;
