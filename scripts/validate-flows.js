#!/usr/bin/env node
/**
 * validate-flows.js — Linter del sistema VINDA program-flow-graph (v1.0)
 *
 * SPIKE 2026-05-23: dependencias zero (sin js-yaml). Parser YAML inline
 * suficiente para el schema documentado en SCHEMA.md. Si el schema crece
 * fuera de capabilities del mini-parser, migrar a `npm install js-yaml`.
 *
 * Usage:
 *   node scripts/validate-flows.js
 *
 * Exit codes:
 *   0 → PASS (warnings posibles a stderr)
 *   1 → FAIL (route nueva sin flow, detail file missing, frontmatter drift, etc.)
 *
 * Verificaciones implementadas:
 *   1. INDEX.yaml parsea correctamente
 *   2. Cada flow tiene detail_file que existe
 *   3. Frontmatter de cada detail file matchea INDEX entry (id + name + domain)
 *   4. App.jsx routes → INDEX entry_route (warning si route sin flow, expected post-spike)
 *   5. INDEX entry_route → existe en App.jsx (orphan warning si flow apunta a route inexistente)
 *   6. total_flows declarativo == len(flows)
 *   7. flows[].domain ∈ domains[].id (referential integrity)
 *
 * Validaciones NO implementadas (POST-BATCH si CEO confirma):
 *   - file:line resolvability (verificar lines del Mermaid pointers existen)
 *   - Mermaid syntax validation (parse Mermaid grammar)
 *   - Entity existence cross-check vs backend entities folder
 *
 * Sentinel: VALIDATE_FLOWS_2026_05_23_SPIKE_AGENT_C
 */

const fs = require('fs');
const path = require('path');

// Paths absolutos para evitar bugs por CWD
// __dirname termina en scripts/. La raíz del repo es el parent.
const REPO_ROOT = path.resolve(__dirname, '..');
const PROGRAM_FLOWS_DIR = path.join(REPO_ROOT, '.claude', 'program-flows');
const INDEX_YAML_PATH = path.join(PROGRAM_FLOWS_DIR, 'INDEX.yaml');
const APP_JSX_PATH = path.join(REPO_ROOT, 'frontend', 'src', 'App.jsx');

// Counters globales — usados en el report final
let errorCount = 0;
let warnCount = 0;

function log(msg) {
  // stdout — info normal del progreso
  process.stdout.write(`[validate-flows] ${msg}\n`);
}

function error(msg) {
  // stderr + counter — bloquea el exit 1
  process.stderr.write(`[validate-flows] ERROR: ${msg}\n`);
  errorCount++;
}

function warn(msg) {
  // stderr + counter — soft warning, no bloquea
  process.stderr.write(`[validate-flows] WARN: ${msg}\n`);
  warnCount++;
}

/**
 * Mini-parser YAML específico para el schema VINDA flow-graph.
 *
 * Soporta:
 * - top-level keys (schema_version, last_updated, total_flows)
 * - arrays con `- id: foo` style
 * - nested objects con indentación 2 spaces
 * - strings con o sin quotes (single + double)
 * - integers + booleans + null literals
 * - inline arrays `[a, b, c]` y `[]`
 *
 * NO soporta:
 * - YAML refs / anchors
 * - multi-line strings (>, |, etc.)
 * - Nested deeper than 4 levels (no es necesario para el schema actual)
 *
 * Decisión deliberada: keep it simple — el INDEX.yaml está bajo nuestro control
 * total y seguimos un schema estricto documentado.
 */
function parseYaml(content) {
  // Strip comments + empty lines preservando estructura para line tracking
  const lines = content.split('\n');
  const result = {};

  // Estado del parser
  let currentArray = null;       // ref al array activo (flows: o domains:)
  let currentItem = null;        // ref al item dict del array que estamos llenando
  let currentArrayKey = null;    // 'flows' | 'domains' | null
  let currentSubArray = null;    // ref a sub-array dentro del item (actors, entities_touched, etc.)
  let currentSubArrayKey = null; // name of the sub-array field

  for (let i = 0; i < lines.length; i++) {
    const rawLine = lines[i];
    const line = rawLine.replace(/\s+$/, ''); // trim right only — preservar indent left
    if (!line.trim() || line.trim().startsWith('#')) continue; // skip comments + blank

    // Detectar indentación
    const indent = line.length - line.replace(/^ +/, '').length;
    const content = line.trim();

    // Línea de top-level array start: `flows:` o `domains:` con indent 0
    if (indent === 0 && content.endsWith(':') && !content.includes(' ')) {
      const key = content.slice(0, -1);
      result[key] = [];
      currentArray = result[key];
      currentArrayKey = key;
      currentItem = null;
      currentSubArray = null;
      continue;
    }

    // Línea de top-level key:value
    if (indent === 0 && content.includes(':')) {
      const idx = content.indexOf(':');
      const key = content.slice(0, idx).trim();
      const val = stripInlineComment(content.slice(idx + 1)).trim();
      result[key] = parseValue(val);
      currentArray = null;
      currentItem = null;
      continue;
    }

    // Línea de array item start: `  - id: F-AUTH-001`
    if (currentArray && indent === 2 && content.startsWith('- ')) {
      currentItem = {};
      currentArray.push(currentItem);
      currentSubArray = null;
      const rest = content.slice(2);
      if (rest.includes(':')) {
        const idx = rest.indexOf(':');
        const key = rest.slice(0, idx).trim();
        const val = stripInlineComment(rest.slice(idx + 1)).trim();
        currentItem[key] = parseValue(val);
      }
      continue;
    }

    // Línea de nested key:value dentro de un array item (indent 4)
    if (currentItem && indent === 4 && content.includes(':')) {
      const idx = content.indexOf(':');
      const key = content.slice(0, idx).trim();
      const val = stripInlineComment(content.slice(idx + 1)).trim();

      if (val === '' || val === '[]') {
        // Empty array marker — sub-array start o explicit []
        if (val === '[]') {
          currentItem[key] = [];
          currentSubArray = null;
        } else {
          currentItem[key] = [];
          currentSubArray = currentItem[key];
          currentSubArrayKey = key;
        }
      } else {
        currentItem[key] = parseValue(val);
        currentSubArray = null;
      }
      continue;
    }

    // Línea de sub-array item (indent 6): `      - F-AUTH-001-google` o `      - decision: ...`
    if (currentSubArray && indent === 6 && content.startsWith('- ')) {
      const rest = content.slice(2);
      if (rest.includes(':') && !rest.match(/^[^:]+:\s*$/)) {
        // Sub-array de objetos (po_locked, variants con metadata)
        const idx = rest.indexOf(':');
        const key = rest.slice(0, idx).trim();
        const val = stripInlineComment(rest.slice(idx + 1)).trim();
        const obj = {};
        obj[key] = parseValue(val);
        currentSubArray.push(obj);
      } else {
        // Sub-array de strings simples (actors, entities_touched, etc.)
        currentSubArray.push(parseValue(stripInlineComment(rest)));
      }
      continue;
    }

    // Línea de sub-array OBJECT item field (indent 8): `        date: 2026-04-06`
    if (currentSubArray && indent === 8 && content.includes(':')) {
      const idx = content.indexOf(':');
      const key = content.slice(0, idx).trim();
      const val = stripInlineComment(content.slice(idx + 1)).trim();
      // Asignar al último objeto del sub-array
      const lastObj = currentSubArray[currentSubArray.length - 1];
      if (lastObj && typeof lastObj === 'object' && !Array.isArray(lastObj)) {
        lastObj[key] = parseValue(val);
      }
      continue;
    }

    // Líneas no matched: skip silently (defensive — el parser puede no cubrir 100%
    // del YAML válido, pero NO queremos fallar por casos edge).
  }

  return result;
}

/**
 * Strip inline comment from a YAML value. Respeta `#` solo cuando está
 * separado por whitespace (no rompe URLs como `http://example.com#anchor`).
 * Ejemplos:
 *   "5  # SPIKE comment"   → "5"
 *   "https://x.com/#foo"   → "https://x.com/#foo"
 *   "value with #not-comment" → "value with"  (TODO: ambiguous — el YAML spec
 *                                              dice que `#` siempre comienza
 *                                              comment si está unquoted; nuestros
 *                                              valores no contienen `#` literal
 *                                              en strings unquoted del schema,
 *                                              así que esto es safe).
 */
function stripInlineComment(s) {
  // Buscar `#` precedido por whitespace (o al start) y no dentro de quotes.
  // Implementación simple: split por `' #'` o `' \t#'` y tomar la primera parte.
  const m = s.match(/^(.*?)\s+#/);
  if (m) return m[1];
  return s;
}

/**
 * Parse YAML scalar value: int, bool, null, string (con o sin quotes), inline array.
 */
function parseValue(val) {
  if (val === '' || val === '~' || val === 'null') return null;
  if (val === 'true') return true;
  if (val === 'false') return false;
  if (val === '[]') return [];
  // Integer
  if (/^-?\d+$/.test(val)) return parseInt(val, 10);
  // Float
  if (/^-?\d+\.\d+$/.test(val)) return parseFloat(val);
  // Quoted string
  if ((val.startsWith('"') && val.endsWith('"')) || (val.startsWith("'") && val.endsWith("'"))) {
    return val.slice(1, -1);
  }
  // Inline array [a, b, c]
  if (val.startsWith('[') && val.endsWith(']')) {
    const inner = val.slice(1, -1).trim();
    if (inner === '') return [];
    return inner.split(',').map(s => parseValue(s.trim()));
  }
  // Plain string (no quotes)
  return val;
}

/**
 * Extract frontmatter (delimited by ---) from un .md file.
 * Devuelve { id, name, domain, last_verified } o null si no hay frontmatter.
 */
function extractFrontmatter(mdContent) {
  const lines = mdContent.split('\n');
  if (lines[0].trim() !== '---') return null;
  let endIdx = -1;
  for (let i = 1; i < lines.length; i++) {
    if (lines[i].trim() === '---') {
      endIdx = i;
      break;
    }
  }
  if (endIdx === -1) return null;
  const fmLines = lines.slice(1, endIdx);
  const result = {};
  for (const line of fmLines) {
    if (line.trim() === '' || line.trim().startsWith('#')) continue;
    const idx = line.indexOf(':');
    if (idx === -1) continue;
    const key = line.slice(0, idx).trim();
    const val = line.slice(idx + 1).trim();
    result[key] = parseValue(val);
  }
  return result;
}

/**
 * Extract todas las routes de App.jsx parseando los `<Route path="X">` declarations.
 * Soporta paths estáticos (`/login`), con params (`/reservar/:companyId`), y splats (`*`).
 * Ignora rutas en `<Navigate to="X">` (esos son redirects, no entry points).
 */
function extractRoutesFromAppJsx(content) {
  const routes = [];
  // Regex: <Route ... path="X" ... or path={...} (skip dynamic — el linter no parsea JSX expressions)
  // Match comments out — regex ignora JSX en comentarios? No, así que filtramos por preverificar líneas no comentadas
  const regex = /<Route\s+[^>]*?path=["']([^"']+)["']/g;
  let match;
  while ((match = regex.exec(content)) !== null) {
    const route = match[1];
    // Skip catch-all
    if (route === '*') continue;
    if (!routes.includes(route)) {
      routes.push(route);
    }
  }
  return routes;
}

// ── Main ──────────────────────────────────────────────────────────────────────

function main() {
  log('Reading INDEX.yaml...');
  if (!fs.existsSync(INDEX_YAML_PATH)) {
    error(`INDEX.yaml not found at ${INDEX_YAML_PATH}`);
    process.exit(1);
  }
  const indexRaw = fs.readFileSync(INDEX_YAML_PATH, 'utf8');
  let index;
  try {
    index = parseYaml(indexRaw);
  } catch (e) {
    error(`Failed to parse INDEX.yaml: ${e.message}`);
    process.exit(1);
  }

  // Check 1 — schema_version
  if (!index.schema_version) {
    error('INDEX.yaml missing schema_version');
  } else {
    log(`Schema version: ${index.schema_version}`);
  }

  // Check 6 — total_flows declarativo
  const flows = index.flows || [];
  const declaredTotal = index.total_flows;
  if (declaredTotal !== flows.length) {
    error(`total_flows declared ${declaredTotal}, but flows.length is ${flows.length}`);
  } else {
    log(`Total flows: ${flows.length} (matches declared)`);
  }

  // Check 7 — domain referential integrity
  const domainIds = (index.domains || []).map(d => d.id);
  log(`Domains: ${domainIds.join(', ')}`);

  // Check 2 — detail files exist
  // Check 3 — frontmatter consistency
  log('Checking detail files + frontmatter...');
  let detailExistsCount = 0;
  let frontmatterOkCount = 0;
  const indexEntryRoutes = new Set();

  for (const flow of flows) {
    if (!flow.id) {
      error(`Flow entry missing id field`);
      continue;
    }

    // Domain check
    if (flow.domain && !domainIds.includes(flow.domain)) {
      error(`Flow ${flow.id}: domain '${flow.domain}' not in domains[]`);
    }

    // Detail file exists
    if (!flow.detail_file) {
      error(`Flow ${flow.id}: missing detail_file field`);
      continue;
    }
    const detailPath = path.join(PROGRAM_FLOWS_DIR, flow.detail_file);
    if (!fs.existsSync(detailPath)) {
      error(`Flow ${flow.id}: detail_file ${flow.detail_file} does not exist`);
      continue;
    }
    detailExistsCount++;

    // Frontmatter check
    const mdContent = fs.readFileSync(detailPath, 'utf8');
    const fm = extractFrontmatter(mdContent);
    if (!fm) {
      error(`Flow ${flow.id}: detail file has no frontmatter`);
      continue;
    }
    if (fm.id !== flow.id) {
      error(`Flow ${flow.id}: detail frontmatter id='${fm.id}' mismatch INDEX id='${flow.id}'`);
    }
    if (fm.name !== flow.name) {
      error(`Flow ${flow.id}: detail frontmatter name='${fm.name}' mismatch INDEX name='${flow.name}'`);
    }
    if (fm.domain !== flow.domain) {
      error(`Flow ${flow.id}: detail frontmatter domain='${fm.domain}' mismatch INDEX domain='${flow.domain}'`);
    }
    frontmatterOkCount++;

    // Collect entry_routes for App.jsx coverage check
    if (flow.entry_route) {
      indexEntryRoutes.add(flow.entry_route);
    }
  }

  log(`Detail files: ${detailExistsCount}/${flows.length} exist OK`);
  log(`Frontmatter: ${frontmatterOkCount}/${flows.length} consistent with INDEX`);

  // Check 4 + 5 — App.jsx routes vs INDEX entry_routes
  log('Parsing frontend/src/App.jsx for routes...');
  if (!fs.existsSync(APP_JSX_PATH)) {
    error(`App.jsx not found at ${APP_JSX_PATH}`);
    process.exit(1);
  }
  const appJsxContent = fs.readFileSync(APP_JSX_PATH, 'utf8');
  const appRoutes = extractRoutesFromAppJsx(appJsxContent);
  log(`Found ${appRoutes.length} routes in App.jsx, ${indexEntryRoutes.size} unique entry_routes in INDEX.`);

  // Routes uncovered (warning post-spike — expected)
  const uncoveredRoutes = appRoutes.filter(r => !indexEntryRoutes.has(r));
  if (uncoveredRoutes.length > 0) {
    // SPIKE 2026-05-23: solo AUTH mapeado. Esperamos ~114 routes uncovered.
    // Post-batch debería ser 0.
    warn(`${uncoveredRoutes.length} routes in App.jsx without flow in INDEX (POST-SPIKE: expected — batch will cover).`);
    if (process.env.VINDA_FLOW_VERBOSE) {
      for (const r of uncoveredRoutes) {
        process.stderr.write(`  uncovered: ${r}\n`);
      }
    }
  }

  // Orphan flows (flow apunta a route inexistente en App.jsx)
  // Algunos flows tendrán entry_route=null (webhooks, schedulers) — skip esos
  let orphanCount = 0;
  for (const flow of flows) {
    if (!flow.entry_route) continue;
    // Permitir matching loose para routes parametrizadas: /reservar/:companyId
    // matchea /reservar/:companyId literal. Si difiere, es orphan.
    if (!appRoutes.includes(flow.entry_route)) {
      warn(`Flow ${flow.id}: entry_route '${flow.entry_route}' not found in App.jsx (possible orphan o legacy redirect)`);
      orphanCount++;
    }
  }
  if (orphanCount === 0) {
    log('Orphan flows: 0');
  } else {
    log(`Orphan flows: ${orphanCount} (warnings above)`);
  }

  // ── Final report ────────────────────────────────────────────────────────────
  log('');
  if (errorCount === 0) {
    log(`PASS — 0 errors, ${warnCount} warnings (warnings to stderr)`);
    process.exit(0);
  } else {
    log(`FAIL — ${errorCount} errors, ${warnCount} warnings`);
    process.exit(1);
  }
}

main();
