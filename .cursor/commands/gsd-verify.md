# 🧪 Comando: Verificar

## Propósito
Ejecutar verificaciones completas después de cambios para asegurar calidad.

## Cuándo Usar
- Después de implementar una feature
- Antes de considerar una fase completada
- Cuando el usuario pide "verificá que todo funcione"
- Después de merge/rebase

## Ejecución

### 1. Identificar tipo de proyecto

#### Backend Java (Maven)
```bash
cd backend
./mvnw clean verify
./mvnw test
```

#### Backend Java (Gradle)
```bash
cd backend
./gradlew clean build
./gradlew test
```

#### Frontend Node.js
```bash
cd frontend
npm run build
npm run test
npm run lint  # si existe
```

#### Full-stack
Ejecutar backend + frontend en orden

### 2. Verificar base de datos (si aplica)

#### Para VINDA específicamente:
```bash
mysql -u root -p vinda_db < backend/VERIFICACION_BD_V1.0.sql
```

#### General:
- Verificar migraciones aplicadas
- Contar tablas esperadas
- Verificar constraints críticas

### 3. Verificar archivos críticos

#### Backend:
- [ ] Todos los Controllers compilan
- [ ] Todos los Services tienen tests (o están documentados)
- [ ] DTOs están mapeados correctamente
- [ ] No hay TODOs críticos sin ticket

#### Frontend:
- [ ] Componentes principales renderizan sin error
- [ ] Rutas están definidas correctamente
- [ ] APIs están conectadas (verificar servicios)
- [ ] No hay console.errors en build

### 4. Linter y formato
```bash
# Java
./mvnw checkstyle:check  # si está configurado

# JavaScript/React
npm run lint
npm run format  # si existe
```

### 5. Build de producción
```bash
# Backend
./mvnw clean package -DskipTests

# Frontend
npm run build
# Verificar que dist/ se genera correctamente
```

### 6. Generar reporte de verificación

Crear checklist con resultados:
```markdown
## 🧪 Reporte de Verificación - [Fecha]

### Backend
- [x] Tests unitarios: 45/50 passing (90%)
- [x] Build: exitoso
- [ ] Checkstyle: 2 warnings menores

### Frontend
- [x] Build: exitoso (dist/ 1.2MB)
- [x] Lint: sin errores
- [x] Tests: 12/12 passing

### Base de Datos
- [x] Verificación SQL: todas las tablas OK
- [x] Constraints: verificadas

### Conclusión
✅ Sistema verificado y funcional
⚠️ 2 warnings de checkstyle (no bloqueantes)
```

### 7. Actualizar STATE.md
Agregar sección con fecha de última verificación.

## Verificación del Verificador (Meta)
- [ ] Al menos 3 tipos de verificaciones ejecutadas
- [ ] Reporte generado con resultados
- [ ] Errores críticos resueltos o documentados
- [ ] STATE.md actualizado

## Salida Esperada
Reporte claro de:
- Qué se verificó
- Qué pasó ✅
- Qué falló ❌ (con detalles)
- Próximas acciones si hay fallos

