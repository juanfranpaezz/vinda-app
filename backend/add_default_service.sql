-- Script para agregar servicio por defecto a empresas existentes sin servicios
-- Ejecutar SOLO si ya tienes empresas creadas sin servicios

-- Agregar servicio por defecto a la empresa con ID 1 (empresa A)
INSERT INTO services (company_id, name, description, duration_minutes, break_after_minutes, max_capacity, price, currency, is_active, created_at, updated_at)
VALUES 
(1, 'Consulta General', 'Servicio por defecto - Puede ser editado o eliminado', 60, 15, 1, NULL, NULL, TRUE, NOW(), NOW());

-- Verificar que se creó correctamente
SELECT * FROM services WHERE company_id = 1;

