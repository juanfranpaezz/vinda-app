-- ====================================================================
-- VALIDACIÓN DE TRIGGERS V19 - CAPACIDAD GRUPAL
-- ====================================================================
-- Script para verificar que los triggers de capacidad estén activos
-- y que los datos estén consistentes.
-- ====================================================================

-- ====================================================================
-- PASO 1: Verificar que los triggers estén creados
-- ====================================================================
SELECT 
    TRIGGER_NAME, 
    EVENT_MANIPULATION, 
    EVENT_OBJECT_TABLE, 
    ACTION_TIMING,
    CREATED
FROM information_schema.TRIGGERS 
WHERE TRIGGER_SCHEMA = DATABASE() 
  AND EVENT_OBJECT_TABLE = 'appointment_clients'
ORDER BY TRIGGER_NAME;

-- Resultado esperado:
-- - trg_appointment_client_insert | INSERT | appointment_clients | AFTER | [fecha]
-- - trg_appointment_client_delete | DELETE | appointment_clients | AFTER | [fecha]

-- ====================================================================
-- PASO 2: Verificar consistencia de datos (appointments vs appointment_clients)
-- ====================================================================

-- 2.1: Appointments con currentParticipants != count real de appointment_clients
SELECT 
    a.id AS appointment_id,
    a.status,
    a.current_participants AS db_count,
    COUNT(ac.id) AS real_count,
    a.max_capacity,
    CASE 
        WHEN a.current_participants != COUNT(ac.id) THEN '❌ INCONSISTENTE'
        ELSE '✅ OK'
    END AS consistency
FROM appointments a
LEFT JOIN appointment_clients ac ON ac.appointment_id = a.id
WHERE a.status IN ('AVAILABLE', 'CONFIRMED')
GROUP BY a.id, a.status, a.current_participants, a.max_capacity
HAVING a.current_participants != COUNT(ac.id);

-- Si devuelve filas: hay inconsistencias (ejecutar corrección abajo)
-- Si está vacío: ✅ Todo consistente

-- ====================================================================
-- PASO 3: Verificar reglas de negocio
-- ====================================================================

-- 3.1: Appointments con status=AVAILABLE pero con participantes (INCORRECTO)
SELECT 
    a.id,
    a.status,
    a.current_participants,
    COUNT(ac.id) AS real_participants,
    '❌ Debe ser CONFIRMED' AS issue
FROM appointments a
LEFT JOIN appointment_clients ac ON ac.appointment_id = a.id
WHERE a.status = 'AVAILABLE'
  AND a.current_participants > 0
GROUP BY a.id, a.status, a.current_participants;

-- 3.2: Appointments con status=CONFIRMED pero sin participantes (INCORRECTO)
SELECT 
    a.id,
    a.status,
    a.current_participants,
    COUNT(ac.id) AS real_participants,
    '❌ Debe ser AVAILABLE' AS issue
FROM appointments a
LEFT JOIN appointment_clients ac ON ac.appointment_id = a.id
WHERE a.status = 'CONFIRMED'
  AND a.current_participants = 0
GROUP BY a.id, a.status, a.current_participants;

-- 3.3: Appointments con capacidad excedida (CRÍTICO)
SELECT 
    a.id,
    a.status,
    a.current_participants,
    a.max_capacity,
    a.current_participants - a.max_capacity AS exceeded_by,
    '🔴 CAPACIDAD EXCEDIDA' AS issue
FROM appointments a
WHERE a.current_participants > a.max_capacity;

-- ====================================================================
-- PASO 4: Verificar lógica de disponibilidad (query patterns)
-- ====================================================================

-- 4.1: Appointments "disponibles para reserva" (según query patterns V20)
SELECT 
    a.id,
    a.date,
    a.start_time,
    a.end_time,
    a.status,
    a.current_participants,
    a.max_capacity,
    (a.max_capacity - a.current_participants) AS available_spaces,
    CASE 
        WHEN a.status = 'AVAILABLE' THEN '✅ Disponible (vacío)'
        WHEN a.status = 'CONFIRMED' AND a.current_participants < a.max_capacity THEN '✅ Disponible (grupal con espacio)'
        ELSE '❌ NO disponible'
    END AS availability_status
FROM appointments a
WHERE a.date >= CURDATE()
  AND a.room_id IS NOT NULL
  -- Aplicar filtro de disponibilidad V20
  AND (
    (a.status = 'AVAILABLE') OR 
    (a.status = 'CONFIRMED' AND a.current_participants < a.max_capacity)
  )
ORDER BY a.date, a.start_time
LIMIT 20;

-- ====================================================================
-- PASO 5: Corrección de inconsistencias (SI ES NECESARIO)
-- ====================================================================

-- ⚠️ SOLO EJECUTAR SI LOS PASOS ANTERIORES MOSTRARON ERRORES

-- 5.1: Corregir currentParticipants a partir de appointment_clients
UPDATE appointments a
LEFT JOIN (
    SELECT appointment_id, COUNT(*) AS count
    FROM appointment_clients
    GROUP BY appointment_id
) ac ON ac.appointment_id = a.id
SET a.current_participants = COALESCE(ac.count, 0)
WHERE a.current_participants != COALESCE(ac.count, 0);

-- 5.2: Corregir status AVAILABLE → CONFIRMED (si tiene participantes)
UPDATE appointments
SET status = 'CONFIRMED'
WHERE status = 'AVAILABLE' 
  AND current_participants > 0;

-- 5.3: Corregir status CONFIRMED → AVAILABLE (si NO tiene participantes)
UPDATE appointments
SET status = 'AVAILABLE'
WHERE status = 'CONFIRMED' 
  AND current_participants = 0;

-- ====================================================================
-- PASO 6: Verificación final
-- ====================================================================

-- Contar appointments por status y capacidad
SELECT 
    a.status,
    SUM(CASE WHEN a.current_participants = 0 THEN 1 ELSE 0 END) AS empty_slots,
    SUM(CASE WHEN a.current_participants > 0 AND a.current_participants < a.max_capacity THEN 1 ELSE 0 END) AS partial_slots,
    SUM(CASE WHEN a.current_participants >= a.max_capacity THEN 1 ELSE 0 END) AS full_slots,
    COUNT(*) AS total
FROM appointments a
WHERE a.date >= CURDATE()
GROUP BY a.status
ORDER BY a.status;

-- Resultado esperado:
-- AVAILABLE: empty_slots = total, partial_slots = 0, full_slots = 0
-- CONFIRMED: empty_slots = 0, partial_slots + full_slots = total

SELECT CONCAT('✅ Validación completada: ', NOW()) AS result;

-- ====================================================================
-- FIN DE VALIDACIÓN
-- ====================================================================

