-- DATOS DE PRUEBA - VINDA V1.0
-- Ejecutar DESPUÉS de verificar que las migraciones se aplicaron correctamente
-- Propósito: Crear datos mínimos para testing funcional de las nuevas features

SET @test_company_id = 1;
SET @test_branch_id = 1;
SET @test_room_id = 1;
SET @test_owner_id = 1;
SET @test_professional_id = 1;
SET @test_client_id = 1;

-- ============================================
-- 1. SERVICIOS (Services)
-- ============================================

-- Servicio individual (1 persona)
INSERT INTO services (company_id, name, description, duration_minutes, break_after_minutes, max_capacity, price, is_active)
VALUES 
(@test_company_id, 'Consulta Individual', 'Sesión 1-a-1 con profesional', 45, 15, 1, 50.00, TRUE);

SET @service_individual_id = LAST_INSERT_ID();

-- Servicio grupal (hasta 10 personas)
INSERT INTO services (company_id, name, description, duration_minutes, break_after_minutes, max_capacity, price, is_active)
VALUES 
(@test_company_id, 'Clase Grupal', 'Sesión grupal con múltiples participantes', 60, 10, 10, 20.00, TRUE);

SET @service_grupal_id = LAST_INSERT_ID();

-- Servicio largo (90 min)
INSERT INTO services (company_id, name, description, duration_minutes, break_after_minutes, max_capacity, price, is_active)
VALUES 
(@test_company_id, 'Sesión Extendida', 'Sesión larga con más tiempo', 90, 20, 1, 80.00, TRUE);

SET @service_largo_id = LAST_INSERT_ID();

-- Servicio sin descanso
INSERT INTO services (company_id, name, description, duration_minutes, break_after_minutes, max_capacity, price, is_active)
VALUES 
(@test_company_id, 'Consulta Express', 'Consulta rápida sin descanso', 30, 0, 1, 30.00, TRUE);

SET @service_express_id = LAST_INSERT_ID();

-- ============================================
-- 2. POLÍTICA DE STRIKES
-- ============================================

INSERT INTO strike_policies (company_id, max_strikes, min_hours_before_cancel, auto_pending_approval)
VALUES 
(@test_company_id, 3, 24, TRUE)
ON DUPLICATE KEY UPDATE 
  max_strikes = 3,
  min_hours_before_cancel = 24,
  auto_pending_approval = TRUE;

-- ============================================
-- 3. STRIKES DE CLIENTES (ejemplos)
-- ============================================

-- Cliente sin strikes (comportamiento perfecto)
INSERT INTO client_strikes (client_id, company_id, strike_count, last_strike_at, notes)
VALUES 
(@test_client_id, @test_company_id, 0, NULL, 'Cliente nuevo sin historial')
ON DUPLICATE KEY UPDATE strike_count = 0;

-- Cliente con 1 strike (aviso)
INSERT INTO client_strikes (client_id, company_id, strike_count, last_strike_at, notes)
VALUES 
(@test_client_id + 1, @test_company_id, 1, NOW() - INTERVAL 7 DAY, 'Canceló turno con 12 horas de anticipación')
ON DUPLICATE KEY UPDATE strike_count = 1;

-- Cliente con 2 strikes (advertencia seria)
INSERT INTO client_strikes (client_id, company_id, strike_count, last_strike_at, notes)
VALUES 
(@test_client_id + 2, @test_company_id, 2, NOW() - INTERVAL 3 DAY, 'Segunda cancelación tardía')
ON DUPLICATE KEY UPDATE strike_count = 2;

-- Cliente en límite (3 strikes = pendiente aprobación)
INSERT INTO client_strikes (client_id, company_id, strike_count, last_strike_at, notes)
VALUES 
(@test_client_id + 3, @test_company_id, 3, NOW() - INTERVAL 1 DAY, 'Cliente en límite - requiere aprobación manual')
ON DUPLICATE KEY UPDATE strike_count = 3;

-- ============================================
-- 4. APPOINTMENTS CON SERVICIOS Y CAPACIDAD
-- ============================================

-- Appointment individual con servicio
INSERT INTO appointments (
  company_id, branch_id, room_id, professional_id, 
  service_id, date, start_time, end_time, 
  status, modality, max_capacity, current_participants
)
VALUES (
  @test_company_id, @test_branch_id, @test_room_id, @test_professional_id,
  @service_individual_id, CURDATE() + INTERVAL 1 DAY, '09:00:00', '09:45:00',
  'AVAILABLE', 'PRESENCIAL', 1, 0
);

SET @appt_individual_id = LAST_INSERT_ID();

-- Appointment grupal con servicio (capacidad 10)
INSERT INTO appointments (
  company_id, branch_id, room_id, professional_id, 
  service_id, date, start_time, end_time, 
  status, modality, max_capacity, current_participants
)
VALUES (
  @test_company_id, @test_branch_id, @test_room_id, @test_professional_id,
  @service_grupal_id, CURDATE() + INTERVAL 2 DAY, '10:00:00', '11:00:00',
  'AVAILABLE', 'PRESENCIAL', 10, 0
);

SET @appt_grupal_id = LAST_INSERT_ID();

-- Appointment grupal con 3 participantes ya reservados
INSERT INTO appointments (
  company_id, branch_id, room_id, professional_id, 
  service_id, date, start_time, end_time, 
  status, modality, max_capacity, current_participants
)
VALUES (
  @test_company_id, @test_branch_id, @test_room_id, @test_professional_id,
  @service_grupal_id, CURDATE() + INTERVAL 3 DAY, '14:00:00', '15:00:00',
  'RESERVED', 'PRESENCIAL', 10, 3
);

SET @appt_grupal_parcial_id = LAST_INSERT_ID();

-- Appointment con PENDING_APPROVAL (cliente con strikes)
INSERT INTO appointments (
  company_id, branch_id, room_id, professional_id, 
  service_id, date, start_time, end_time, 
  status, modality, max_capacity, current_participants
)
VALUES (
  @test_company_id, @test_branch_id, @test_room_id, @test_professional_id,
  @service_individual_id, CURDATE() + INTERVAL 4 DAY, '11:00:00', '11:45:00',
  'PENDING_APPROVAL', 'PRESENCIAL', 1, 0
);

SET @appt_pending_id = LAST_INSERT_ID();

-- ============================================
-- 5. APPOINTMENT_CLIENTS (múltiples clientes)
-- ============================================

-- Appointment grupal parcial - 3 clientes confirmados
INSERT INTO appointment_clients (appointment_id, client_id, joined_at)
VALUES 
(@appt_grupal_parcial_id, @test_client_id, NOW() - INTERVAL 2 DAY),
(@appt_grupal_parcial_id, @test_client_id + 1, NOW() - INTERVAL 1 DAY),
(@appt_grupal_parcial_id, @test_client_id + 2, NOW() - INTERVAL 1 HOUR);

-- Appointment individual - 1 cliente
INSERT INTO appointment_clients (appointment_id, client_id, joined_at)
VALUES 
(@appt_individual_id, @test_client_id, NOW());

-- Appointment pending - cliente con strikes
INSERT INTO appointment_clients (appointment_id, client_id, joined_at)
VALUES 
(@appt_pending_id, @test_client_id + 3, NOW());

-- ============================================
-- 6. CHAT ROOMS
-- ============================================

-- Chat activo entre cliente y sucursal
INSERT INTO chat_rooms (client_id, branch_id, last_message_at, last_message_preview, unread_by_client, unread_by_branch, is_active)
VALUES 
(@test_client_id, @test_branch_id, NOW() - INTERVAL 30 MINUTE, 'Hola, quisiera consultar sobre los horarios', 0, 1, TRUE);

SET @chat_room_1 = LAST_INSERT_ID();

-- Chat con historial más antiguo
INSERT INTO chat_rooms (client_id, branch_id, last_message_at, last_message_preview, unread_by_client, unread_by_branch, is_active)
VALUES 
(@test_client_id + 1, @test_branch_id, NOW() - INTERVAL 2 DAY, 'Gracias por la información', 0, 0, TRUE);

SET @chat_room_2 = LAST_INSERT_ID();

-- ============================================
-- 7. CHAT MESSAGES
-- ============================================

-- Conversación en chat_room_1
INSERT INTO chat_messages (chat_room_id, sender_user_id, message_text, is_read, read_at)
VALUES 
(@chat_room_1, @test_client_id, 'Hola, quisiera consultar sobre los horarios disponibles', TRUE, NOW() - INTERVAL 25 MINUTE),
(@chat_room_1, @test_owner_id, 'Hola! Con gusto te ayudo. ¿Para qué servicio?', TRUE, NOW() - INTERVAL 20 MINUTE),
(@chat_room_1, @test_client_id, '¿Tienen disponibilidad para consulta individual?', FALSE, NULL);

-- Conversación en chat_room_2
INSERT INTO chat_messages (chat_room_id, sender_user_id, message_text, is_read, read_at)
VALUES 
(@chat_room_2, @test_client_id + 1, '¿Cuál es el precio de la clase grupal?', TRUE, NOW() - INTERVAL 2 DAY),
(@chat_room_2, @test_owner_id, 'El precio es $20 por persona', TRUE, NOW() - INTERVAL 2 DAY),
(@chat_room_2, @test_client_id + 1, 'Gracias por la información', TRUE, NOW() - INTERVAL 2 DAY);

-- ============================================
-- VERIFICACIÓN DE DATOS INSERTADOS
-- ============================================

SELECT '✅ DATOS DE PRUEBA INSERTADOS EXITOSAMENTE' AS resultado;

-- Conteo de registros
SELECT 'Services' AS tabla, COUNT(*) AS registros FROM services WHERE company_id = @test_company_id
UNION ALL
SELECT 'Strike Policies', COUNT(*) FROM strike_policies WHERE company_id = @test_company_id
UNION ALL
SELECT 'Client Strikes', COUNT(*) FROM client_strikes WHERE company_id = @test_company_id
UNION ALL
SELECT 'Appointments con service', COUNT(*) FROM appointments WHERE service_id IS NOT NULL
UNION ALL
SELECT 'Appointment Clients', COUNT(*) FROM appointment_clients
UNION ALL
SELECT 'Chat Rooms', COUNT(*) FROM chat_rooms WHERE branch_id = @test_branch_id
UNION ALL
SELECT 'Chat Messages', COUNT(*) FROM chat_messages;

-- Verificar capacidad actualizada por triggers
SELECT 
  a.id AS appointment_id,
  s.name AS service_name,
  a.max_capacity,
  a.current_participants,
  a.status,
  CONCAT(a.current_participants, '/', a.max_capacity) AS ocupacion
FROM appointments a
JOIN services s ON a.service_id = s.id
WHERE a.service_id IS NOT NULL
ORDER BY a.date, a.start_time;

-- Verificar strikes
SELECT 
  cs.client_id,
  cs.strike_count,
  sp.max_strikes,
  CASE 
    WHEN cs.strike_count >= sp.max_strikes THEN '⚠️ En límite - requiere aprobación'
    WHEN cs.strike_count >= sp.max_strikes - 1 THEN '⚠️ Advertencia'
    ELSE '✅ OK'
  END AS estado
FROM client_strikes cs
JOIN strike_policies sp ON cs.company_id = sp.company_id
WHERE cs.company_id = @test_company_id;

-- Verificar chat rooms con mensajes
SELECT 
  cr.id AS room_id,
  cr.client_id,
  cr.branch_id,
  cr.unread_by_branch,
  cr.last_message_preview,
  COUNT(cm.id) AS total_messages
FROM chat_rooms cr
LEFT JOIN chat_messages cm ON cr.id = cm.chat_room_id
WHERE cr.branch_id = @test_branch_id
GROUP BY cr.id;

SELECT '🎉 DATOS DE PRUEBA LISTOS PARA TESTING' AS resultado;

