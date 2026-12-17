-- Script de Backup antes de Migración Multi-Empresa
-- Ejecutar este script ANTES de iniciar la migración
-- 
-- IMPORTANTE: Este script crea un backup de todas las tablas existentes
-- Ejecutar con: mysqldump -u [usuario] -p [database] > backup_before_migration.sql

-- Tablas a respaldar:
-- - user_accounts
-- - professional_profiles
-- - patient_profiles
-- - professional_patient_links
-- - professional_schedules
-- - appointments
-- - schedule_exceptions
-- - refresh_tokens

-- Para restaurar después (si es necesario):
-- mysql -u [usuario] -p [database] < backup_before_migration.sql

-- NOTA: Este es un template. Ejecutar mysqldump manualmente o usar herramienta de backup.

SELECT 'Backup debe ser ejecutado usando mysqldump antes de la migración' AS message;

