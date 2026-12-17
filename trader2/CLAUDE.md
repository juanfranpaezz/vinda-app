# Trader 2 — Instrucciones para Claude (Claude Code / CLI)

**Este directorio NO es el producto VINDA.** Es investigación y MVP de trading (Python). No comparte backend, frontend ni base de datos con `backend/`, `frontend/`, `mobile/`.

---

## Alcance

| Hacé acá | No hagas acá (salvo orden explícita del usuario) |
|----------|--------------------------------------------------|
| Código y scripts en `trader2/` | Tocar `backend/`, `frontend/`, `mobile/`, `e2e/` |
| Docs de investigación enlazados abajo | Mezclar imports o APIs con VINDA |
| `py`, configs locales, resultados ignorados por git | Cambiar cola autopilot de VINDA en `.planning/AUTO_TASK_QUEUE.md` sin contexto |

---

## Lectura mínima al arrancar

1. `trader2/README.md` — cómo correr el pipeline.
2. `trader2/VALIDACION_Y_FASES.md` — fases y comandos.
3. `trader2/RESEARCH_DOCS.md` — índice a `.planning/trader2_research/` (SNAPSHOT).
4. **Si el usuario sigue con investigación (no código):** leer `.planning/STATE.md` bloque **Handoff continuidad — Trader 2** y el plan `.planning/trader2_research/PLAN_INVESTIGACION_SENTIMIENTO_SOCIAL_2026-03-26.md`. Próximo paso acordado: **Fase 1 dominio A1** (crowd psychology cuantificado); entregable nuevo SNAPSHOT en `trader2_research/` con prefijo sugerido `TRADER2_FASE1_A1_CROWD_PSYCHOLOGY_*.md`.

Si el usuario pide algo que cruza VINDA + Trader 2, **preguntá o documentá** el límite en `STATE.md` con fecha.

---

## Stack

- **Python 3** (ver `requirements.txt` o equivalente en el repo).
- Entorno: `.env` en `trader2/` (no commitear secretos).
- Datos cache / resultados: rutas en `.gitignore` de esta carpeta.

---

## Comandos típicos (PowerShell)

Desde la raíz del repo:

```powershell
cd trader2
# Activar venv si usás uno, luego por ejemplo:
python -m py_compile execution/broker.py 2>$null; if (-not $?) { exit 1 }
```

Ajustá según `README.md` del proyecto (backtest, `run_walkforward`, etc.).

---

## Relación con el repo padre

- **Monorepo:** el git es único; los commits pueden mezclar carpetas. Preferí **commits enfocados** solo en `trader2/` cuando el cambio es solo trading.
- **CI:** no hay workflow dedicado a `trader2/` en la raíz; cambios aquí **no deben** disparar deploy de VINDA (ver `.github/workflows/deploy.yml`).

---

*Última revisión: 2026-03-30*
