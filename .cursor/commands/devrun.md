# @devrun - Levantar Backend + Frontend

Ejecuta backend y frontend en modo desarrollo.

## Uso
```
@devrun
```

## Acciones

### 1. Verificar terminales existentes
Revisar `.cursor/terminals/` para evitar duplicados.

### 2. Levantar Backend (terminal 1)
```powershell
cd backend
mvn spring-boot:run
```
Puerto: 8080

### 3. Levantar Frontend (terminal 2)
```powershell
cd frontend
npm run dev
```
Puerto: 5173

## Verificación
- Backend: `http://localhost:8080/api/health` (o endpoint disponible)
- Frontend: `http://localhost:5173`

## Notas
- NO usar `&&` (PowerShell 5.1)
- Cada comando en terminal separado
- Los terminales quedarán corriendo en background

