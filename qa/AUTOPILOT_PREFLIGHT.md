# Checklist Pre-Autopilot (antes de irte)

Verificar **antes** de arrancar una sesión autopilot y dejar la PC sola.

---

## Obligatorio

- [ ] **MySQL corriendo** — `netstat -ano | findstr ":3306"` (debe mostrar LISTENING)
- [ ] **Puerto 8080 libre** — `netstat -ano | findstr ":8080"` (no debe mostrar nada)
- [ ] **Cursor abierto** con proyecto VINDA
- [ ] **Chat NUEVO** (no reutilizar chat viejo con mucho contexto)
- [ ] **Modo auto** seleccionado (no Opus)
- [ ] **Escribiste "autopilot"** y el agente empezó a trabajar
- [ ] **Script de continuación corriendo:**
  - **Opción A (recomendada):** doble-click en `qa/autopilot-loop.ahk` (necesita AutoHotKey v2)
  - **Opción B (fallback):** en terminal aparte: `.\qa\autopilot-loop.ps1`
- [ ] **Anti-suspensión:** en otra terminal: `.\qa\keep-awake.ps1` (o desactivar suspensión en Windows Settings → Energía)

## Opcional pero recomendado

- [ ] **Backend compilado** — `cd backend; mvn -DskipTests compile` (así el primer `mvn test` del agente no tarda tanto)
- [ ] **Frontend deps OK** — `cd frontend; npm install` (si hay cambios en package.json)
- [ ] **Escritorio virtual** — Win+Tab → nuevo escritorio → Cursor ahí → volvé al principal para tu uso normal

## Cuando volvés

1. Mirá `.planning/AUTO_REPORT.md` — resumen de lo que hizo
2. Mirá `.planning/AUTO_TASK_QUEUE.md` — qué quedó DONE, qué BLOCKED
3. Mirá `.planning/STATE.md` — entradas (autopilot) al final
4. Si querés otra ronda: cerrá el chat viejo, abrí uno nuevo, "autopilot", listo

## Para desactivar suspensión permanente (alternativa a keep-awake.ps1)

Windows Settings → Sistema → Energía → "Pantalla y suspensión" → poner "Nunca" en suspensión cuando está enchufado.
