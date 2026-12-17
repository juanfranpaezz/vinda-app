-- =============================================================================
-- VINDA — Demo Seed Data: "Pilates Soledad"
-- Mar del Plata, Buenos Aires, Argentina
--
-- Cómo cargar:
--   mysql -u root -p vinda_db < data-demo.sql
--
-- Idempotente: usa INSERT IGNORE / ON DUPLICATE KEY para poder correr N veces.
-- IDs: rango 9000+ para no colisionar con datos de producción / tests.
-- Contraseña demo (todos los usuarios): Vinda2026!
--   BCrypt hash: $2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He
--
-- Última actualización: 2026-04-06
-- =============================================================================

-- Deshabilitar checks de FK temporalmente para la carga
SET FOREIGN_KEY_CHECKS = 0;

-- =============================================================================
-- SECCIÓN 1: USER ACCOUNTS (owner + profesionales + clientes)
-- =============================================================================

-- 2026-04-27 refactor roles: CLIENT→USER, ADMINISTRATOR→ADMIN (AccountRole enum).
-- El valor 'CLIENT' dejó de existir en el enum Java con el refactor de ese día.
-- Si se carga este seed contra una DB con ENUM nativo MySQL y el esquema viejo,
-- falla. VARCHAR(20) en la entidad + 'USER' acá garantiza compatibilidad.

-- Owner: Soledad Rivas (dueña del estudio)
INSERT INTO user_accounts (id, email, password_hash, full_name, role, email_verified, email_verified_at, is_active, created_at, updated_at)
VALUES (9001, 'soledad@pilatessoledad.com.ar', '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'Soledad Rivas', 'USER', 1, '2025-06-01 10:00:00', 1, '2025-06-01 10:00:00', '2025-06-01 10:00:00')
ON DUPLICATE KEY UPDATE full_name = VALUES(full_name);

-- Profesional 2: María González (instructora de yoga)
INSERT INTO user_accounts (id, email, password_hash, full_name, role, email_verified, email_verified_at, is_active, created_at, updated_at)
VALUES (9002, 'maria.gonzalez@pilatessoledad.com.ar', '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'María González', 'USER', 1, '2025-06-15 10:00:00', 1, '2025-06-15 10:00:00', '2025-06-15 10:00:00')
ON DUPLICATE KEY UPDATE full_name = VALUES(full_name);

-- Profesional 3: Lucas Fernández (rehabilitación)
INSERT INTO user_accounts (id, email, password_hash, full_name, role, email_verified, email_verified_at, is_active, created_at, updated_at)
VALUES (9003, 'lucas.fernandez@pilatessoledad.com.ar', '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'Lucas Fernández', 'USER', 1, '2025-07-01 10:00:00', 1, '2025-07-01 10:00:00', '2025-07-01 10:00:00')
ON DUPLICATE KEY UPDATE full_name = VALUES(full_name);

-- Clientes (15 personas con nombres argentinos realistas)
INSERT INTO user_accounts (id, email, password_hash, full_name, role, email_verified, email_verified_at, is_active, created_at, updated_at) VALUES
(9010, 'valentina.torres@gmail.com',    '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'Valentina Torres',    'USER', 1, '2025-08-01 09:00:00', 1, '2025-08-01 09:00:00', '2025-08-01 09:00:00'),
(9011, 'camila.perez@gmail.com',        '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'Camila Pérez',        'USER', 1, '2025-08-03 09:00:00', 1, '2025-08-03 09:00:00', '2025-08-03 09:00:00'),
(9012, 'lucia.martinez@gmail.com',      '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'Lucía Martínez',      'USER', 1, '2025-08-05 09:00:00', 1, '2025-08-05 09:00:00', '2025-08-05 09:00:00'),
(9013, 'florencia.romero@gmail.com',    '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'Florencia Romero',    'USER', 1, '2025-08-10 09:00:00', 1, '2025-08-10 09:00:00', '2025-08-10 09:00:00'),
(9014, 'agustina.lopez@gmail.com',      '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'Agustina López',      'USER', 1, '2025-08-12 09:00:00', 1, '2025-08-12 09:00:00', '2025-08-12 09:00:00'),
(9015, 'natalia.garcia@gmail.com',      '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'Natalia García',      'USER', 1, '2025-08-15 09:00:00', 1, '2025-08-15 09:00:00', '2025-08-15 09:00:00'),
(9016, 'sofia.rodriguez@gmail.com',     '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'Sofía Rodríguez',     'USER', 1, '2025-08-20 09:00:00', 1, '2025-08-20 09:00:00', '2025-08-20 09:00:00'),
(9017, 'paula.sanchez@gmail.com',       '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'Paula Sánchez',       'USER', 1, '2025-08-22 09:00:00', 1, '2025-08-22 09:00:00', '2025-08-22 09:00:00'),
(9018, 'daniela.mendez@gmail.com',      '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'Daniela Méndez',      'USER', 1, '2025-09-01 09:00:00', 1, '2025-09-01 09:00:00', '2025-09-01 09:00:00'),
(9019, 'mariana.gutierrez@gmail.com',   '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'Mariana Gutiérrez',   'USER', 1, '2025-09-05 09:00:00', 1, '2025-09-05 09:00:00', '2025-09-05 09:00:00'),
(9020, 'carolina.herrera@gmail.com',    '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'Carolina Herrera',    'USER', 1, '2025-09-10 09:00:00', 1, '2025-09-10 09:00:00', '2025-09-10 09:00:00'),
(9021, 'rodrigo.diaz@gmail.com',        '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'Rodrigo Díaz',        'USER', 1, '2025-09-15 09:00:00', 1, '2025-09-15 09:00:00', '2025-09-15 09:00:00'),
(9022, 'martin.alvarez@gmail.com',      '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'Martín Álvarez',      'USER', 1, '2025-09-20 09:00:00', 1, '2025-09-20 09:00:00', '2025-09-20 09:00:00'),
(9023, 'juan.mora@gmail.com',           '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'Juan Mora',           'USER', 1, '2025-09-25 09:00:00', 1, '2025-09-25 09:00:00', '2025-09-25 09:00:00'),
(9024, 'sebastian.ruiz@gmail.com',      '$2a$10$xLRsHvIJwFQEKV7QJvE.O.IQC3TsIZJhiHR0AaRCBbj6dOy9Vg9He', 'Sebastián Ruiz',      'USER', 1, '2025-10-01 09:00:00', 1, '2025-10-01 09:00:00', '2025-10-01 09:00:00')
ON DUPLICATE KEY UPDATE full_name = VALUES(full_name);

-- =============================================================================
-- SECCIÓN 2: COMPANY — Pilates Soledad
-- =============================================================================

INSERT INTO companies (
    id, name, legal_name, tax_id,
    owner_id,
    configuration_preset,
    is_active, visible_in_public_search, category,
    min_hours_before_booking, max_days_before_booking,
    allow_emergency_booking, emergency_surcharge, emergency_auto_approve,
    description, profile_picture_url, cover_picture_url,
    website_url, phone, contact_email,
    is_temporarily_closed,
    social_links,
    allow_professional_stats,
    allow_duplicate_booking,
    subscription_plan, -- ESENCIAL | ASISTENTE | SECRETARIA | OFICINA
    min_professionals_required,
    created_at, updated_at
) VALUES (
    9001, 'Pilates Soledad', 'Soledad Rivas', '27-38291047-6',
    9001,
    '{"ownerType":"COMPANY_OWNER","ownerIsProfessional":true,"hasEmployees":true,"branchType":"SINGLE","hasMultipleRooms":false,"professionalsPerAppointment":"ONE","clientsPerAppointment":"ONE"}',
    1, 1, 'PILATES',
    12, 60,
    0, 0.00, 0,
    'Estudio de Pilates y Yoga en el corazón de Mar del Plata. Más de 5 años formando cuerpos y mentes en movimiento. Clases grupales e individuales para todos los niveles.',
    NULL, NULL,
    'https://www.pilatessoledad.com.ar', '+5492236110011', 'info@pilatessoledad.com.ar',
    0,
    '{"instagram":"https://www.instagram.com/pilatessoledad","facebook":"https://www.facebook.com/pilatessoledadmdp","whatsapp":"+5492236110011"}',
    1,
    0,
    'SECRETARIA',
    1,
    '2025-06-01 10:00:00', '2025-06-01 10:00:00'
) ON DUPLICATE KEY UPDATE name = VALUES(name);

-- =============================================================================
-- SECCIÓN 3: BRANCH — Sede principal
-- =============================================================================

INSERT INTO branches (id, company_id, name, address, country, state, city, phone, is_virtual, timezone, is_active, created_at, updated_at)
VALUES (9001, 9001, 'Sede Principal', 'Av. Colón 2847, Piso 1', 'Argentina', 'Buenos Aires', 'Mar del Plata', '+5492236110011', 0, 'America/Argentina/Buenos_Aires', 1, '2025-06-01 10:00:00', '2025-06-01 10:00:00')
ON DUPLICATE KEY UPDATE name = VALUES(name);

-- Actualizar defaultBranch en la empresa
UPDATE companies SET default_branch_id = 9001 WHERE id = 9001;

-- =============================================================================
-- SECCIÓN 4: PROFESSIONAL PROFILES
-- =============================================================================

INSERT INTO professional_profiles (id, user_account_id, is_independent, full_name, phone, bio, default_slot_minutes, timezone, min_hours_before_change_or_cancel, created_at, updated_at)
VALUES
(9001, 9001, 0, 'Soledad Rivas', '+5492236110011',
 'Instructora certificada de Pilates con más de 10 años de experiencia. Especialista en Pilates Mat y Reformer. Formada en el método Stott Pilates.',
 60, 'America/Argentina/Buenos_Aires', 12, '2025-06-01 10:00:00', '2025-06-01 10:00:00'),
(9002, 9002, 0, 'María González', '+5492236220022',
 'Instructora de Yoga con certificación RYT-500. Especialidad en Hatha Yoga y Yoga Flow. Formada en India y Argentina.',
 75, 'America/Argentina/Buenos_Aires', 12, '2025-06-15 10:00:00', '2025-06-15 10:00:00'),
(9003, 9003, 0, 'Lucas Fernández', '+5492236330033',
 'Lic. en Kinesiología (UNMdP). Especialista en rehabilitación deportiva y postural. Más de 7 años trabajando con deportistas y pacientes de todas las edades.',
 45, 'America/Argentina/Buenos_Aires', 24, '2025-07-01 10:00:00', '2025-07-01 10:00:00')
ON DUPLICATE KEY UPDATE full_name = VALUES(full_name);

-- =============================================================================
-- SECCIÓN 5: CLIENT PROFILES
-- =============================================================================

INSERT INTO client_profiles (id, user_account_id, full_name, phone, birth_date, created_at, updated_at) VALUES
(9010, 9010, 'Valentina Torres',    '+5492236401001', '1990-03-15', '2025-08-01 09:00:00', '2025-08-01 09:00:00'),
(9011, 9011, 'Camila Pérez',        '+5492236401002', '1995-07-22', '2025-08-03 09:00:00', '2025-08-03 09:00:00'),
(9012, 9012, 'Lucía Martínez',      '+5492236401003', '1988-11-08', '2025-08-05 09:00:00', '2025-08-05 09:00:00'),
(9013, 9013, 'Florencia Romero',    '+5492236401004', '1992-05-30', '2025-08-10 09:00:00', '2025-08-10 09:00:00'),
(9014, 9014, 'Agustina López',      '+5492236401005', '1998-01-17', '2025-08-12 09:00:00', '2025-08-12 09:00:00'),
(9015, 9015, 'Natalia García',      '+5492236401006', '1985-09-04', '2025-08-15 09:00:00', '2025-08-15 09:00:00'),
(9016, 9016, 'Sofía Rodríguez',     '+5492236401007', '1993-12-20', '2025-08-20 09:00:00', '2025-08-20 09:00:00'),
(9017, 9017, 'Paula Sánchez',       '+5492236401008', '1987-04-11', '2025-08-22 09:00:00', '2025-08-22 09:00:00'),
(9018, 9018, 'Daniela Méndez',      '+5492236401009', '1996-08-26', '2025-09-01 09:00:00', '2025-09-01 09:00:00'),
(9019, 9019, 'Mariana Gutiérrez',   '+5492236401010', '1991-02-14', '2025-09-05 09:00:00', '2025-09-05 09:00:00'),
(9020, 9020, 'Carolina Herrera',    '+5492236401011', '1994-06-03', '2025-09-10 09:00:00', '2025-09-10 09:00:00'),
(9021, 9021, 'Rodrigo Díaz',        '+5492236401012', '1989-10-19', '2025-09-15 09:00:00', '2025-09-15 09:00:00'),
(9022, 9022, 'Martín Álvarez',      '+5492236401013', '1997-03-07', '2025-09-20 09:00:00', '2025-09-20 09:00:00'),
(9023, 9023, 'Juan Mora',           '+5492236401014', '1983-07-28', '2025-09-25 09:00:00', '2025-09-25 09:00:00'),
(9024, 9024, 'Sebastián Ruiz',      '+5492236401015', '1990-12-05', '2025-10-01 09:00:00', '2025-10-01 09:00:00')
ON DUPLICATE KEY UPDATE full_name = VALUES(full_name);

-- =============================================================================
-- SECCIÓN 6: USER ROLE ASSIGNMENTS (OWNER para Soledad)
-- =============================================================================

INSERT INTO user_role_assignments (id, user_account_id, company_id, role, is_active, created_at, updated_at)
VALUES
(9001, 9001, 9001, 'OWNER',        1, '2025-06-01 10:00:00', '2025-06-01 10:00:00'),
(9002, 9002, 9001, 'PROFESSIONAL', 1, '2025-06-15 10:00:00', '2025-06-15 10:00:00'),
(9003, 9003, 9001, 'PROFESSIONAL', 1, '2025-07-01 10:00:00', '2025-07-01 10:00:00')
ON DUPLICATE KEY UPDATE role = VALUES(role);

-- =============================================================================
-- SECCIÓN 7: PROFESSIONAL COMPANY ASSIGNMENTS
-- =============================================================================

INSERT INTO professional_company_assignments (id, professional_id, company_id, branch_id, role, is_active, schedule_only, is_dynamic_slots, buffer_minutes_between_appointments, hired_at, created_at, updated_at)
VALUES
(9001, 9001, 9001, 9001, 'PROFESSIONAL', 1, 0, 0, 5, '2025-06-01 10:00:00', '2025-06-01 10:00:00', '2025-06-01 10:00:00'),
(9002, 9002, 9001, 9001, 'PROFESSIONAL', 1, 0, 0, 5, '2025-06-15 10:00:00', '2025-06-15 10:00:00', '2025-06-15 10:00:00'),
(9003, 9003, 9001, 9001, 'PROFESSIONAL', 1, 0, 0, 10, '2025-07-01 10:00:00', '2025-07-01 10:00:00', '2025-07-01 10:00:00')
ON DUPLICATE KEY UPDATE is_active = VALUES(is_active);

-- =============================================================================
-- SECCIÓN 8: SERVICES (6 servicios del estudio)
-- =============================================================================

INSERT INTO services (id, company_id, name, description, duration_minutes, max_capacity, price, currency, is_active, is_default_for_new_professionals, deposit_required, created_at, updated_at)
VALUES
(9001, 9001, 'Pilates Mat',
 'Clase individual de Pilates en el suelo. Trabajo de core, flexibilidad y alineación postural. Ideal para todas las edades y niveles.',
 60, 1, 8000.00, 'ARS', 1, 1, 0, '2025-06-01 10:00:00', '2025-06-01 10:00:00'),

(9002, 9001, 'Pilates Reformer',
 'Sesión individual en máquina Reformer. Mayor resistencia y rango de movimiento. Recomendado para quienes ya tienen base de Pilates Mat.',
 60, 1, 12000.00, 'ARS', 1, 0, 0, '2025-06-01 10:00:00', '2025-06-01 10:00:00'),

(9003, 9001, 'Yoga Flow',
 'Clase de Yoga dinámico con enfoque en la respiración y el flujo de movimiento. Apta para niveles intermedios. Ropa cómoda y mat propio.',
 75, 1, 7000.00, 'ARS', 1, 0, 0, '2025-06-15 10:00:00', '2025-06-15 10:00:00'),

(9004, 9001, 'Rehabilitación Kinesiológica',
 'Sesión individual de kinesioterapia y rehabilitación. Evaluación postural, ejercicio terapéutico y técnicas manuales. Requiere derivación o consulta previa.',
 45, 1, 15000.00, 'ARS', 1, 0, 0, '2025-07-01 10:00:00', '2025-07-01 10:00:00'),

(9005, 9001, 'Evaluación Postural',
 'Evaluación completa de postura, alineación y movimiento. Incluye informe personalizado y recomendaciones de ejercicios. Primera consulta con Lucas.',
 30, 1, 5000.00, 'ARS', 1, 0, 0, '2025-07-01 10:00:00', '2025-07-01 10:00:00'),

(9006, 9001, 'Clase Grupal de Pilates',
 'Clase grupal de Pilates Mat con hasta 8 participantes. Excelente opción para quienes buscan motivación grupal. Clases de lunes a viernes.',
 60, 8, 5000.00, 'ARS', 1, 0, 0, '2025-06-01 10:00:00', '2025-06-01 10:00:00')
ON DUPLICATE KEY UPDATE name = VALUES(name);

-- =============================================================================
-- SECCIÓN 9: PROFESSIONAL SERVICES (qué servicio da cada profesional)
-- =============================================================================

-- Soledad: Pilates Mat + Reformer + Clase Grupal
INSERT INTO professional_services (id, professional_id, service_id, assigned_by_user_id, is_active, assigned_at)
VALUES
(9001, 9001, 9001, 9001, 1, '2025-06-01 10:00:00'),
(9002, 9001, 9002, 9001, 1, '2025-06-01 10:00:00'),
(9003, 9001, 9006, 9001, 1, '2025-06-01 10:00:00'),
-- María: Yoga Flow
(9004, 9002, 9003, 9001, 1, '2025-06-15 10:00:00'),
-- Lucas: Rehabilitación + Evaluación Postural
(9005, 9003, 9004, 9001, 1, '2025-07-01 10:00:00'),
(9006, 9003, 9005, 9001, 1, '2025-07-01 10:00:00')
ON DUPLICATE KEY UPDATE is_active = VALUES(is_active);

-- =============================================================================
-- SECCIÓN 10: PROFESSIONAL SCHEDULES (Lun-Vie, horarios realistas)
-- =============================================================================

-- Soledad: Lunes a Viernes 8:00–12:00 y 15:00–19:00
INSERT INTO professional_schedules (id, professional_id, company_id, branch_id, weekday, start_time, end_time, is_active, source, is_editable)
VALUES
(9001, 9001, 9001, 9001, 'MONDAY',    '08:00:00', '12:00:00', 1, 'MANUAL', 1),
(9002, 9001, 9001, 9001, 'MONDAY',    '15:00:00', '19:00:00', 1, 'MANUAL', 1),
(9003, 9001, 9001, 9001, 'TUESDAY',   '08:00:00', '12:00:00', 1, 'MANUAL', 1),
(9004, 9001, 9001, 9001, 'TUESDAY',   '15:00:00', '19:00:00', 1, 'MANUAL', 1),
(9005, 9001, 9001, 9001, 'WEDNESDAY', '08:00:00', '12:00:00', 1, 'MANUAL', 1),
(9006, 9001, 9001, 9001, 'WEDNESDAY', '15:00:00', '19:00:00', 1, 'MANUAL', 1),
(9007, 9001, 9001, 9001, 'THURSDAY',  '08:00:00', '12:00:00', 1, 'MANUAL', 1),
(9008, 9001, 9001, 9001, 'THURSDAY',  '15:00:00', '19:00:00', 1, 'MANUAL', 1),
(9009, 9001, 9001, 9001, 'FRIDAY',    '08:00:00', '12:00:00', 1, 'MANUAL', 1),
(9010, 9001, 9001, 9001, 'FRIDAY',    '15:00:00', '18:00:00', 1, 'MANUAL', 1),

-- María: Lunes, Miércoles y Viernes 9:00–13:00
(9011, 9002, 9001, 9001, 'MONDAY',    '09:00:00', '13:00:00', 1, 'MANUAL', 1),
(9012, 9002, 9001, 9001, 'WEDNESDAY', '09:00:00', '13:00:00', 1, 'MANUAL', 1),
(9013, 9002, 9001, 9001, 'FRIDAY',    '09:00:00', '13:00:00', 1, 'MANUAL', 1),

-- Lucas: Martes, Jueves y Viernes 10:00–14:00 y 16:00–19:00
(9014, 9003, 9001, 9001, 'TUESDAY',   '10:00:00', '14:00:00', 1, 'MANUAL', 1),
(9015, 9003, 9001, 9001, 'TUESDAY',   '16:00:00', '19:00:00', 1, 'MANUAL', 1),
(9016, 9003, 9001, 9001, 'THURSDAY',  '10:00:00', '14:00:00', 1, 'MANUAL', 1),
(9017, 9003, 9001, 9001, 'THURSDAY',  '16:00:00', '19:00:00', 1, 'MANUAL', 1),
(9018, 9003, 9001, 9001, 'FRIDAY',    '10:00:00', '14:00:00', 1, 'MANUAL', 1)
ON DUPLICATE KEY UPDATE start_time = VALUES(start_time);

-- =============================================================================
-- SECCIÓN 11: APPOINTMENTS (próximas 2 semanas — mix de estados)
-- Fechas relativas: semana 1 = 2026-04-07 al 2026-04-11
--                   semana 2 = 2026-04-14 al 2026-04-18
-- Turno COMPLETADOS = semana pasada (2026-03-31 al 2026-04-04)
-- =============================================================================

-- ---- TURNOS COMPLETADOS (semana pasada) ----
INSERT INTO appointments (id, company_id, branch_id, professional_id, client_id, client_name, service_id, max_capacity, current_participants, date, start_time, end_time, status, modality, is_active, is_emergency, changes_count, needs_reassignment, version, created_at, updated_at)
VALUES
-- Soledad - Pilates Mat
(9001, 9001, 9001, 9001, 9010, 'Valentina Torres',  9001, 1, 1, '2026-03-31', '09:00:00', '10:00:00', 'COMPLETED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-03-25 10:00:00', '2026-03-31 10:15:00'),
(9002, 9001, 9001, 9001, 9011, 'Camila Pérez',      9001, 1, 1, '2026-03-31', '10:00:00', '11:00:00', 'COMPLETED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-03-25 10:05:00', '2026-03-31 11:15:00'),
(9003, 9001, 9001, 9001, 9012, 'Lucía Martínez',    9002, 1, 1, '2026-04-01', '09:00:00', '10:00:00', 'COMPLETED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-03-26 10:00:00', '2026-04-01 10:15:00'),
(9004, 9001, 9001, 9001, 9013, 'Florencia Romero',  9001, 1, 1, '2026-04-01', '10:00:00', '11:00:00', 'COMPLETED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-03-26 10:10:00', '2026-04-01 11:15:00'),
(9005, 9001, 9001, 9001, 9014, 'Agustina López',    9002, 1, 1, '2026-04-02', '09:00:00', '10:00:00', 'COMPLETED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-03-27 10:00:00', '2026-04-02 10:15:00'),
-- María - Yoga Flow
(9006, 9001, 9001, 9002, 9015, 'Natalia García',    9003, 1, 1, '2026-03-31', '09:00:00', '10:15:00', 'COMPLETED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-03-25 11:00:00', '2026-03-31 10:30:00'),
(9007, 9001, 9001, 9002, 9016, 'Sofía Rodríguez',   9003, 1, 1, '2026-04-02', '09:00:00', '10:15:00', 'COMPLETED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-03-27 11:00:00', '2026-04-02 10:30:00'),
(9008, 9001, 9001, 9002, 9017, 'Paula Sánchez',     9003, 1, 1, '2026-04-04', '09:00:00', '10:15:00', 'COMPLETED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-03-29 11:00:00', '2026-04-04 10:30:00'),
-- Lucas - Rehabilitación
(9009, 9001, 9001, 9003, 9018, 'Daniela Méndez',    9004, 1, 1, '2026-04-01', '10:00:00', '10:45:00', 'COMPLETED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-03-26 12:00:00', '2026-04-01 11:00:00'),
(9010, 9001, 9001, 9003, 9019, 'Mariana Gutiérrez', 9005, 1, 1, '2026-04-03', '10:00:00', '10:30:00', 'COMPLETED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-03-28 12:00:00', '2026-04-03 10:45:00'),
-- Turno cancelado (para mostrar historial)
(9011, 9001, 9001, 9001, 9020, 'Carolina Herrera',  9001, 1, 0, '2026-04-02', '11:00:00', '12:00:00', 'CANCELLED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-03-27 10:00:00', '2026-04-01 18:00:00'),

-- ---- TURNOS CONFIRMADOS (próxima semana — semana 1) ----
-- Soledad - Pilates Mat y Reformer
(9012, 9001, 9001, 9001, 9021, 'Rodrigo Díaz',      9001, 1, 1, '2026-04-07', '09:00:00', '10:00:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-01 10:00:00', '2026-04-01 10:00:00'),
(9013, 9001, 9001, 9001, 9010, 'Valentina Torres',  9002, 1, 1, '2026-04-07', '10:00:00', '11:00:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-01 10:05:00', '2026-04-01 10:05:00'),
(9014, 9001, 9001, 9001, 9011, 'Camila Pérez',      9001, 1, 1, '2026-04-08', '09:00:00', '10:00:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-02 10:00:00', '2026-04-02 10:00:00'),
(9015, 9001, 9001, 9001, 9012, 'Lucía Martínez',    9002, 1, 1, '2026-04-09', '09:00:00', '10:00:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-03 10:00:00', '2026-04-03 10:00:00'),
(9016, 9001, 9001, 9001, 9013, 'Florencia Romero',  9001, 1, 1, '2026-04-10', '09:00:00', '10:00:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-04 10:00:00', '2026-04-04 10:00:00'),
(9017, 9001, 9001, 9001, 9014, 'Agustina López',    9002, 1, 1, '2026-04-11', '09:00:00', '10:00:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-05 10:00:00', '2026-04-05 10:00:00'),
-- María - Yoga Flow
(9018, 9001, 9001, 9002, 9015, 'Natalia García',    9003, 1, 1, '2026-04-07', '09:00:00', '10:15:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-01 11:00:00', '2026-04-01 11:00:00'),
(9019, 9001, 9001, 9002, 9016, 'Sofía Rodríguez',   9003, 1, 1, '2026-04-09', '09:00:00', '10:15:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-03 11:00:00', '2026-04-03 11:00:00'),
(9020, 9001, 9001, 9002, 9022, 'Martín Álvarez',    9003, 1, 1, '2026-04-11', '09:00:00', '10:15:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-05 11:00:00', '2026-04-05 11:00:00'),
-- Lucas - Rehabilitación y Evaluación
(9021, 9001, 9001, 9003, 9018, 'Daniela Méndez',    9004, 1, 1, '2026-04-08', '10:00:00', '10:45:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-02 12:00:00', '2026-04-02 12:00:00'),
(9022, 9001, 9001, 9003, 9023, 'Juan Mora',         9005, 1, 1, '2026-04-10', '10:00:00', '10:30:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-04 12:00:00', '2026-04-04 12:00:00'),
(9023, 9001, 9001, 9003, 9024, 'Sebastián Ruiz',    9004, 1, 1, '2026-04-10', '11:00:00', '11:45:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-04 12:10:00', '2026-04-04 12:10:00'),

-- ---- TURNOS CONFIRMADOS (semana 2: 14–18 de abril) ----
(9024, 9001, 9001, 9001, 9019, 'Mariana Gutiérrez', 9001, 1, 1, '2026-04-14', '09:00:00', '10:00:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-06 10:00:00', '2026-04-06 10:00:00'),
(9025, 9001, 9001, 9001, 9020, 'Carolina Herrera',  9002, 1, 1, '2026-04-14', '10:00:00', '11:00:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-06 10:05:00', '2026-04-06 10:05:00'),
(9026, 9001, 9001, 9001, 9021, 'Rodrigo Díaz',      9001, 1, 1, '2026-04-15', '09:00:00', '10:00:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-06 10:10:00', '2026-04-06 10:10:00'),
(9027, 9001, 9001, 9002, 9017, 'Paula Sánchez',     9003, 1, 1, '2026-04-14', '09:00:00', '10:15:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-06 11:00:00', '2026-04-06 11:00:00'),
(9028, 9001, 9001, 9002, 9011, 'Camila Pérez',      9003, 1, 1, '2026-04-16', '09:00:00', '10:15:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-06 11:05:00', '2026-04-06 11:05:00'),
(9029, 9001, 9001, 9003, 9022, 'Martín Álvarez',    9004, 1, 1, '2026-04-15', '10:00:00', '10:45:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-06 12:00:00', '2026-04-06 12:00:00'),
(9030, 9001, 9001, 9003, 9023, 'Juan Mora',         9004, 1, 1, '2026-04-17', '10:00:00', '10:45:00', 'CONFIRMED', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-06 12:05:00', '2026-04-06 12:05:00'),

-- ---- TURNOS DISPONIBLES (slots abiertos para reservar) ----
(9031, 9001, 9001, 9001, NULL, NULL, 9001, 1, 0, '2026-04-07', '11:00:00', '12:00:00', 'AVAILABLE', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-06 08:00:00', '2026-04-06 08:00:00'),
(9032, 9001, 9001, 9001, NULL, NULL, 9002, 1, 0, '2026-04-08', '11:00:00', '12:00:00', 'AVAILABLE', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-06 08:00:00', '2026-04-06 08:00:00'),
(9033, 9001, 9001, 9002, NULL, NULL, 9003, 1, 0, '2026-04-07', '11:00:00', '12:15:00', 'AVAILABLE', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-06 08:00:00', '2026-04-06 08:00:00'),
(9034, 9001, 9001, 9003, NULL, NULL, 9005, 1, 0, '2026-04-08', '11:00:00', '11:30:00', 'AVAILABLE', 'IN_PERSON', 1, 0, 0, 0, 0, '2026-04-06 08:00:00', '2026-04-06 08:00:00')
ON DUPLICATE KEY UPDATE status = VALUES(status);

-- Turno cancelado: actualizar campo cancelled_at
UPDATE appointments SET cancelled_at = '2026-04-01 18:00:00', cancellation_reason = 'La cliente avisó con anticipación por compromisos personales', cancelled_within_policy = 1 WHERE id = 9011;

-- =============================================================================
-- SECCIÓN 12: APPOINTMENT CLIENTS (participantes de turnos reservados)
-- Solo para turnos que tienen current_participants > 0
-- =============================================================================

-- Turno 9001: Valentina Torres - Pilates Mat (COMPLETED)
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9001, 9001, 9010, '2026-03-25 10:00:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
-- Turno 9002: Camila Pérez - Pilates Mat (COMPLETED)
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9002, 9002, 9011, '2026-03-25 10:05:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
-- Turno 9003: Lucía Martínez - Pilates Reformer (COMPLETED)
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9003, 9003, 9012, '2026-03-26 10:00:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
-- Turno 9004: Florencia Romero - Pilates Mat (COMPLETED)
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9004, 9004, 9013, '2026-03-26 10:10:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
-- Turno 9005: Agustina López - Pilates Reformer (COMPLETED)
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9005, 9005, 9014, '2026-03-27 10:00:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
-- Turno 9006: Natalia García - Yoga Flow (COMPLETED)
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9006, 9006, 9015, '2026-03-25 11:00:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
-- Turno 9007: Sofía Rodríguez - Yoga Flow (COMPLETED)
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9007, 9007, 9016, '2026-03-27 11:00:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
-- Turno 9008: Paula Sánchez - Yoga Flow (COMPLETED)
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9008, 9008, 9017, '2026-03-29 11:00:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
-- Turno 9009: Daniela Méndez - Rehabilitación (COMPLETED)
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9009, 9009, 9018, '2026-03-26 12:00:00', 'Dolor lumbar crónico, evitar hiperextensión') ON DUPLICATE KEY UPDATE notes = VALUES(notes);
-- Turno 9010: Mariana Gutiérrez - Evaluación Postural (COMPLETED)
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9010, 9010, 9019, '2026-03-28 12:00:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
-- Turnos confirmados semana 1
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9012, 9012, 9021, '2026-04-01 10:00:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9013, 9013, 9010, '2026-04-01 10:05:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9014, 9014, 9011, '2026-04-02 10:00:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9015, 9015, 9012, '2026-04-03 10:00:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9016, 9016, 9013, '2026-04-04 10:00:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9017, 9017, 9014, '2026-04-05 10:00:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9018, 9018, 9015, '2026-04-01 11:00:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9019, 9019, 9016, '2026-04-03 11:00:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9020, 9020, 9022, '2026-04-05 11:00:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9021, 9021, 9018, '2026-04-02 12:00:00', 'Sesión de seguimiento, semana 3') ON DUPLICATE KEY UPDATE notes = VALUES(notes);
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9022, 9022, 9023, '2026-04-04 12:00:00', 'Evaluación inicial') ON DUPLICATE KEY UPDATE notes = VALUES(notes);
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9023, 9023, 9024, '2026-04-04 12:10:00', 'Lesión de rodilla derecha (ligamento cruzado)') ON DUPLICATE KEY UPDATE notes = VALUES(notes);
-- Turnos confirmados semana 2
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9024, 9024, 9019, '2026-04-06 10:00:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9025, 9025, 9020, '2026-04-06 10:05:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9026, 9026, 9021, '2026-04-06 10:10:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9027, 9027, 9017, '2026-04-06 11:00:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9028, 9028, 9011, '2026-04-06 11:05:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9029, 9029, 9022, '2026-04-06 12:00:00', 'Hernia de disco L4-L5, trabajo cuidadoso') ON DUPLICATE KEY UPDATE notes = VALUES(notes);
INSERT INTO appointment_clients (id, appointment_id, client_id, joined_at, notes) VALUES (9030, 9030, 9023, '2026-04-06 12:05:00', NULL) ON DUPLICATE KEY UPDATE notes = VALUES(notes);

-- =============================================================================
-- SECCIÓN 13: RATINGS / RESEÑAS (8 reseñas, mix 3-5 estrellas)
-- Solo para turnos COMPLETED
-- =============================================================================

INSERT INTO appointment_ratings (id, appointment_id, professional_rating, branch_rating, service_rating, comment, created_at)
VALUES
(9001, 9001, 5, 5, 5,
 'Llevo 3 meses con Soledad y cada clase es mejor que la anterior. Se nota la pasión y el conocimiento. El estudio es muy cómodo y luminoso.',
 '2026-03-31 11:00:00'),

(9002, 9002, 5, 4, 5,
 'Me encanta el Pilates Mat con Sole. Siempre corrige la técnica y se asegura de que hagamos todo bien. El lugar es divino, muy bien ubicado en el centro.',
 '2026-03-31 12:00:00'),

(9003, 9003, 5, 5, 4,
 'Soledad tiene una paciencia infinita. Llegué sin saber nada de Pilates y en 2 meses ya noto una diferencia enorme en mi postura. Muy recomendable.',
 '2026-04-01 11:00:00'),

(9004, 9004, 4, 4, 4,
 'Me gustó mucho el ritmo de la clase. Soledad explica todo con mucha claridad. El estudio tiene buena ventilación, importante para hacer ejercicio.',
 '2026-04-01 12:00:00'),

(9005, 9005, 3, 4, 3,
 'La clase estuvo bien pero sentí que faltó un poco más de variedad en los ejercicios. Soledad es muy amable y explica bien. Volvería de todas formas.',
 '2026-04-02 11:00:00'),

(9006, 9006, 5, 5, 5,
 'La clase de Yoga Flow con María fue transformadora. Tiene una energía muy especial y logra que te conectes con la respiración de manera natural. Vuelvo la próxima semana.',
 '2026-03-31 11:30:00'),

(9007, 9007, 5, 4, 5,
 'Llevo 1 mes haciendo Yoga con María y me cambió la vida. La clase es muy completa, trabaja fuerza, flexibilidad y meditación. El estudio está muy bien.',
 '2026-04-02 11:30:00'),

(9009, 9009, 5, 5, 5,
 'Llegué con un dolor de espalda de años y en 3 sesiones ya siento mejoría. Lucas tiene mucho conocimiento y te explica todo lo que hace. Totalmente recomendado.',
 '2026-04-01 12:00:00'),

(9010, 9010, 5, 5, 5,
 'Lucas me hizo una evaluación muy completa. Me explicó exactamente qué músculos tengo acortados y por qué me dolía la espalda. Un profesional de primera.',
 '2026-04-03 11:30:00'),

-- Reseña con 3 estrellas (para realismo)
(9008, 9008, 3, 5, 4,
 'La clase en sí estuvo buena pero llegué con retraso porque no encontré estacionamiento. María es muy profesional. El estudio está excelente. Solo mejoraría la comunicación de los horarios.',
 '2026-04-04 11:30:00')
ON DUPLICATE KEY UPDATE comment = VALUES(comment);

-- =============================================================================
-- SECCIÓN 14: CLIENT NOTES (notas privadas de profesionales sobre clientes)
-- =============================================================================

INSERT INTO client_notes (id, professional_id, client_id, company_id, appointment_id, content, created_at, updated_at)
VALUES
-- Soledad sobre Valentina Torres
(9001, 9001, 9010, 9001, 9001,
 'Valentina tiene muy buena técnica para ser nueva. Falta trabajar la fuerza de core. Recordar: tiene escoliosis leve en zona lumbar, adaptar ejercicios en consecuencia.',
 '2026-03-31 10:15:00', '2026-03-31 10:15:00'),

-- Soledad sobre Camila Pérez
(9002, 9001, 9011, 9001, 9002,
 'Camila progresa muy bien. Le recomendé pasar a Reformer en 1 mes. Muy consistente con la asistencia. Le cuesta el roll-up, trabajar eso.',
 '2026-03-31 11:15:00', '2026-03-31 11:15:00'),

-- Lucas sobre Daniela Méndez
(9003, 9003, 9018, 9001, 9009,
 'Diagnóstico: lumbalgia crónica con tensión muscular en paravertebrales L3-L5. Iniciar protocolo de 6 sesiones. Evitar ejercicios de flexión profunda de columna. Indicar ejercicios de estiramiento para realizar en casa.',
 '2026-04-01 11:00:00', '2026-04-01 11:00:00'),

-- Lucas sobre Sebastián Ruiz (quien viene la semana próxima)
(9004, 9003, 9024, 9001, NULL,
 'Derivado por traumatólogo por esguince de rodilla derecha (LCA). Rx e informe médico recibidos. Iniciar con crioterapia y electroterapia. Progresar a ejercicios en cadena cerrada en semana 2.',
 '2026-04-06 09:00:00', '2026-04-06 09:00:00'),

-- María sobre Natalia García
(9005, 9002, 9015, 9001, 9006,
 'Natalia tiene experiencia previa en Hatha Yoga. Puede avanzar a clases más exigentes. Trabaja muy bien la respiración. Le recomendé la clase de jueves también.',
 '2026-03-31 10:30:00', '2026-03-31 10:30:00'),

-- Soledad sobre Agustina López (nota de progreso)
(9006, 9001, 9014, 9001, NULL,
 'Agustina empezó en agosto. Progreso excelente en 8 meses. Pasó de no poder hacer 5 rep de hundred a completar la secuencia completa. Candidata para el taller avanzado de mayo.',
 '2026-04-05 12:00:00', '2026-04-05 12:00:00')
ON DUPLICATE KEY UPDATE content = VALUES(content);

-- =============================================================================
-- REHABILITAR checks de FK
-- =============================================================================

SET FOREIGN_KEY_CHECKS = 1;

-- =============================================================================
-- FIN DEL SCRIPT
-- Datos cargados:
--   1 empresa (Pilates Soledad)
--   1 sucursal
--   3 profesionales (Soledad, María, Lucas)
--   15 clientes
--   6 servicios
--   30 turnos (10 completed, 17 confirmed, 3 available, 1 cancelled)
--   9 ratings/reseñas
--   6 notas de clientes
-- =============================================================================
