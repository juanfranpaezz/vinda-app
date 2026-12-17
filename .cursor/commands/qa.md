# @qa - Quality Assurance Exhaustivo

Ejecuta testing completo (automático + manual) y documenta resultados.

## Uso
```
@qa
```

## Acciones
1. Tests automáticos backend:
   ```powershell
   cd backend
   mvn test
   ```

2. Tests automáticos frontend:
   ```powershell
   cd frontend
   npm run test
   ```

3. Validar builds:
   ```powershell
   cd backend
   mvn clean install
   
   cd frontend
   npm run build
   ```

4. Checklist manual (registrado en `.planning/qa.md`):
   - Flujos críticos end-to-end
   - Edge cases (multi-tenant, calendario, turnos)
   - Validaciones de negocio
   - UX/UI

5. Registrar en `.planning/qa.md`:
   - Comandos ejecutados
   - Resultados (pass/fail)
   - Fixes aplicados
   - Edge cases verificados

## Output
- Resumen: X/Y tests pasados
- Lista de issues encontrados
- Checklist manual completado

