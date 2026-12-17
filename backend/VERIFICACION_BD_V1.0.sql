-- SCRIPT DE VERIFICACIÓN DE BASE DE DATOS - VINDA V1.0
-- Ejecutar después de levantar el servidor y aplicar migraciones

-- ============================================
-- 1. VERIFICAR TABLAS NUEVAS
-- ============================================

-- Servicios
SELECT 'services' AS tabla, COUNT(*) AS existe FROM information_schema.tables 
WHERE table_schema = DATABASE() AND table_name = 'services';

-- Strikes
SELECT 'strike_policies' AS tabla, COUNT(*) AS existe FROM information_schema.tables 
WHERE table_schema = DATABASE() AND table_name = 'strike_policies';

SELECT 'client_strikes' AS tabla, COUNT(*) AS existe FROM information_schema.tables 
WHERE table_schema = DATABASE() AND table_name = 'client_strikes';

-- Chat
SELECT 'chat_rooms' AS tabla, COUNT(*) AS existe FROM information_schema.tables 
WHERE table_schema = DATABASE() AND table_name = 'chat_rooms';

SELECT 'chat_messages' AS tabla, COUNT(*) AS existe FROM information_schema.tables 
WHERE table_schema = DATABASE() AND table_name = 'chat_messages';

-- Clientes múltiples
SELECT 'appointment_clients' AS tabla, COUNT(*) AS existe FROM information_schema.tables 
WHERE table_schema = DATABASE() AND table_name = 'appointment_clients';

-- ============================================
-- 2. VERIFICAR COLUMNAS NUEVAS EN APPOINTMENTS
-- ============================================

SELECT COLUMN_NAME, DATA_TYPE, IS_NULLABLE, COLUMN_KEY, EXTRA
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() 
  AND TABLE_NAME = 'appointments'
  AND COLUMN_NAME IN ('service_id', 'max_capacity', 'current_participants', 'cancelled_at', 'cancelled_within_policy')
ORDER BY ORDINAL_POSITION;

-- ============================================
-- 3. VERIFICAR FOREIGN KEYS
-- ============================================

-- FK de services
SELECT CONSTRAINT_NAME, COLUMN_NAME, REFERENCED_TABLE_NAME, REFERENCED_COLUMN_NAME
FROM information_schema.KEY_COLUMN_USAGE
WHERE TABLE_SCHEMA = DATABASE() 
  AND TABLE_NAME = 'services'
  AND REFERENCED_TABLE_NAME IS NOT NULL;

-- FK de appointment_clients
SELECT CONSTRAINT_NAME, COLUMN_NAME, REFERENCED_TABLE_NAME, REFERENCED_COLUMN_NAME
FROM information_schema.KEY_COLUMN_USAGE
WHERE TABLE_SCHEMA = DATABASE() 
  AND TABLE_NAME = 'appointment_clients'
  AND REFERENCED_TABLE_NAME IS NOT NULL;

-- FK de client_strikes
SELECT CONSTRAINT_NAME, COLUMN_NAME, REFERENCED_TABLE_NAME, REFERENCED_COLUMN_NAME
FROM information_schema.KEY_COLUMN_USAGE
WHERE TABLE_SCHEMA = DATABASE() 
  AND TABLE_NAME = 'client_strikes'
  AND REFERENCED_TABLE_NAME IS NOT NULL;

-- FK de chat_rooms
SELECT CONSTRAINT_NAME, COLUMN_NAME, REFERENCED_TABLE_NAME, REFERENCED_COLUMN_NAME
FROM information_schema.KEY_COLUMN_USAGE
WHERE TABLE_SCHEMA = DATABASE() 
  AND TABLE_NAME = 'chat_rooms'
  AND REFERENCED_TABLE_NAME IS NOT NULL;

-- FK de chat_messages
SELECT CONSTRAINT_NAME, COLUMN_NAME, REFERENCED_TABLE_NAME, REFERENCED_COLUMN_NAME
FROM information_schema.KEY_COLUMN_USAGE
WHERE TABLE_SCHEMA = DATABASE() 
  AND TABLE_NAME = 'chat_messages'
  AND REFERENCED_TABLE_NAME IS NOT NULL;

-- ============================================
-- 4. VERIFICAR ÍNDICES
-- ============================================

-- Índices de services
SHOW INDEX FROM services;

-- Índices de appointment_clients
SHOW INDEX FROM appointment_clients;

-- Índices de client_strikes
SHOW INDEX FROM client_strikes;

-- Índices de strike_policies
SHOW INDEX FROM strike_policies;

-- Índices de chat_rooms
SHOW INDEX FROM chat_rooms;

-- Índices de chat_messages
SHOW INDEX FROM chat_messages;

-- ============================================
-- 5. VERIFICAR TRIGGERS
-- ============================================

SHOW TRIGGERS WHERE `table` = 'appointment_clients';

-- ============================================
-- 6. VERIFICAR CONSTRAINTS ÚNICOS
-- ============================================

-- services: company_id + name debe ser único
SELECT CONSTRAINT_NAME, CONSTRAINT_TYPE
FROM information_schema.TABLE_CONSTRAINTS
WHERE TABLE_SCHEMA = DATABASE() 
  AND TABLE_NAME = 'services'
  AND CONSTRAINT_TYPE = 'UNIQUE';

-- appointment_clients: appointment_id + client_id debe ser único
SELECT CONSTRAINT_NAME, CONSTRAINT_TYPE
FROM information_schema.TABLE_CONSTRAINTS
WHERE TABLE_SCHEMA = DATABASE() 
  AND TABLE_NAME = 'appointment_clients'
  AND CONSTRAINT_TYPE = 'UNIQUE';

-- client_strikes: client_id + company_id debe ser único
SELECT CONSTRAINT_NAME, CONSTRAINT_TYPE
FROM information_schema.TABLE_CONSTRAINTS
WHERE TABLE_SCHEMA = DATABASE() 
  AND TABLE_NAME = 'client_strikes'
  AND CONSTRAINT_TYPE = 'UNIQUE';

-- chat_rooms: client_id + branch_id debe ser único
SELECT CONSTRAINT_NAME, CONSTRAINT_TYPE
FROM information_schema.TABLE_CONSTRAINTS
WHERE TABLE_SCHEMA = DATABASE() 
  AND TABLE_NAME = 'chat_rooms'
  AND CONSTRAINT_TYPE = 'UNIQUE';

-- ============================================
-- 7. VERIFICAR ESTRUCTURA COMPLETA
-- ============================================

-- Descripción de services
DESC services;

-- Descripción de appointment_clients
DESC appointment_clients;

-- Descripción de client_strikes
DESC client_strikes;

-- Descripción de strike_policies
DESC strike_policies;

-- Descripción de chat_rooms
DESC chat_rooms;

-- Descripción de chat_messages
DESC chat_messages;

-- ============================================
-- 8. VERIFICAR VERSIONES DE FLYWAY
-- ============================================

SELECT version, description, type, script, installed_on, execution_time, success
FROM flyway_schema_history
WHERE version IN ('13', '14')
ORDER BY installed_rank DESC;

-- ============================================
-- 9. DATOS DE EJEMPLO (OPCIONAL)
-- ============================================

-- Contar registros en tablas nuevas
SELECT 'services' AS tabla, COUNT(*) AS registros FROM services
UNION ALL
SELECT 'appointment_clients', COUNT(*) FROM appointment_clients
UNION ALL
SELECT 'client_strikes', COUNT(*) FROM client_strikes
UNION ALL
SELECT 'strike_policies', COUNT(*) FROM strike_policies
UNION ALL
SELECT 'chat_rooms', COUNT(*) FROM chat_rooms
UNION ALL
SELECT 'chat_messages', COUNT(*) FROM chat_messages;

-- ============================================
-- 10. VERIFICAR INTEGRIDAD REFERENCIAL
-- ============================================

-- Appointments con service_id deben tener service válido
SELECT COUNT(*) AS appointments_con_service_invalido
FROM appointments a
LEFT JOIN services s ON a.service_id = s.id
WHERE a.service_id IS NOT NULL AND s.id IS NULL;

-- appointment_clients debe tener appointments y clients válidos
SELECT COUNT(*) AS appointment_clients_invalidos
FROM appointment_clients ac
LEFT JOIN appointments a ON ac.appointment_id = a.id
LEFT JOIN client_profiles c ON ac.client_id = c.id
WHERE a.id IS NULL OR c.id IS NULL;

-- client_strikes debe tener clients y companies válidos
SELECT COUNT(*) AS client_strikes_invalidos
FROM client_strikes cs
LEFT JOIN client_profiles c ON cs.client_id = c.id
LEFT JOIN companies co ON cs.company_id = co.id
WHERE c.id IS NULL OR co.id IS NULL;

-- chat_rooms debe tener clients y branches válidos
SELECT COUNT(*) AS chat_rooms_invalidos
FROM chat_rooms cr
LEFT JOIN client_profiles c ON cr.client_id = c.id
LEFT JOIN branches b ON cr.branch_id = b.id
WHERE c.id IS NULL OR b.id IS NULL;

-- chat_messages debe tener chat_rooms y users válidos
SELECT COUNT(*) AS chat_messages_invalidos
FROM chat_messages cm
LEFT JOIN chat_rooms cr ON cm.chat_room_id = cr.id
LEFT JOIN user_accounts u ON cm.sender_user_id = u.id
WHERE cr.id IS NULL OR u.id IS NULL;

-- ============================================
-- RESULTADO ESPERADO
-- ============================================

/*
TODAS las consultas de verificación deben retornar:
- Tablas existen: COUNT = 1
- FK correctas: Al menos 1 foreign key por tabla
- Índices: Al menos 2-3 índices por tabla
- Triggers: 2 triggers para appointment_clients
- Constraints únicos: Al menos 1 por tabla según diseño
- Integridad referencial: COUNT = 0 (sin registros huérfanos)
- Flyway: V13 y V14 con success = TRUE

Si alguna consulta falla o retorna valores incorrectos, revisar migraciones.
*/

