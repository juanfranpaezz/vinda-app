# ⚡ Comando: Quick Fix

## Propósito
Resolver bugs o ajustes chicos rápidamente sin crear plan formal.

## Cuándo Usar
- Bugs aislados en 1-2 archivos
- Typos, ajustes de UI menores
- Correcciones de lógica simple
- Cuando el usuario dice "arreglá X rápido"

## Ejecución

### 1. Identificar archivo(s) afectado(s)
- Usar búsqueda rápida (grep/find)
- Abrir archivo relevante

### 2. Aplicar fix
- Editar código directamente
- No crear abstracción innecesaria
- Mantener estilo consistente con archivo existente

### 3. Verificación mínima
```bash
# Si es backend:
./mvnw compile  # verificar que compila

# Si es frontend:
npm run build  # verificar que no rompe build
```

### 4. Opcional: test rápido
Si hay test específico para el área tocada:
```bash
./mvnw test -Dtest=NombreDelTest  # Java
npm run test -- nombre-del-test   # JavaScript
```

### 5. Actualizar STATE.md (mini-update)
Agregar 2-4 líneas en "✅ Último Hecho":
```markdown
- Fix: [descripción corta del bug]
- Archivos: `ruta/archivo.ext`
- Verificado: [compilación OK / test X pasa]
```

## Restricciones
- **NO** usar quick-fix para:
  - Cambios de arquitectura
  - Modificaciones de BD
  - Features nuevas (> 3 archivos)
  - Refactoring grande

Si el fix crece, detener y crear plan formal.

## Verificación
- [ ] Fix aplicado en <= 3 archivos
- [ ] Compilación/build exitoso
- [ ] STATE.md actualizado
- [ ] Usuario sabe cómo verificar el fix

## Salida Esperada
```markdown
✅ Fix aplicado: [descripción]

Archivos modificados:
- `src/main/java/.../Service.java` - corregida validación null

Verificar con:
[comando específico o descripción de cómo probar]
```

