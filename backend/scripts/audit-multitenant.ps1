# ============================================================
# VINDA - Auditoría Multi-tenant: findAll() sin filtro companyId
# ============================================================
# Propósito: Detectar llamadas a findAll() sin filtro de empresa
#            en la capa de servicios, que pueden causar data leak
#            cross-tenant (confirmado en CHANGELOG Sprint 3: 4 instancias)
#
# Uso:
#   .\backend\scripts\audit-multitenant.ps1
#   .\backend\scripts\audit-multitenant.ps1 -Verbose
#   .\backend\scripts\audit-multitenant.ps1 -FailOnFound
#
# Parámetros:
#   -Verbose     : Muestra contexto adicional de cada coincidencia
#   -FailOnFound : Sale con exit code 1 si encuentra coincidencias
#                  (útil para pre-commit hook o CI)
# ============================================================

param(
    [switch]$FailOnFound = $false
)

$baseDir = Join-Path $PSScriptRoot "..\..\backend\src\main\java\com\vinda\vinda"
$serviceDir = Join-Path $baseDir "service\impl"

Write-Host ""
Write-Host "=========================================" -ForegroundColor Cyan
Write-Host " VINDA - Auditoría Multi-tenant" -ForegroundColor Cyan
Write-Host " Verificando: findAll() sin companyId" -ForegroundColor Cyan
Write-Host "=========================================" -ForegroundColor Cyan
Write-Host ""

$issues = @()
$warnings = @()

# ---- PASO 1: Buscar findAll() llamados desde servicios ----
Write-Host "Escaneando servicios..." -ForegroundColor Yellow

if (-not (Test-Path $serviceDir)) {
    Write-Host "ADVERTENCIA: No se encontró el directorio de servicios: $serviceDir" -ForegroundColor Yellow
    Write-Host "Ajustá el path si la estructura cambió." -ForegroundColor Yellow
    exit 0
}

$serviceFiles = Get-ChildItem -Path $serviceDir -Filter "*.java" -Recurse

foreach ($file in $serviceFiles) {
    $content = Get-Content $file.FullName
    $lineNumber = 0

    foreach ($line in $content) {
        $lineNumber++

        # Detectar .findAll() — peligroso sin filtro
        if ($line -match "\.findAll\(\)" -and $line -notmatch "//") {
            $issues += [PSCustomObject]@{
                File    = $file.Name
                Path    = $file.FullName
                Line    = $lineNumber
                Content = $line.Trim()
                Severity = "CRÍTICO"
            }
        }

        # Detectar findAll con Pageable pero sin companyId (menos grave, advertencia)
        if ($line -match "\.findAll\(pageable\)" -and $line -notmatch "//") {
            $warnings += [PSCustomObject]@{
                File    = $file.Name
                Path    = $file.FullName
                Line    = $lineNumber
                Content = $line.Trim()
                Severity = "ADVERTENCIA"
            }
        }
    }
}

# ---- PASO 2: Buscar también en repositorios llamados desde controladores ----
$controllerDir = Join-Path $baseDir "controller"
if (Test-Path $controllerDir) {
    $controllerFiles = Get-ChildItem -Path $controllerDir -Filter "*.java" -Recurse
    foreach ($file in $controllerFiles) {
        $content = Get-Content $file.FullName
        $lineNumber = 0
        foreach ($line in $content) {
            $lineNumber++
            if ($line -match "Repository\.findAll\(\)" -and $line -notmatch "//") {
                $issues += [PSCustomObject]@{
                    File     = $file.Name
                    Path     = $file.FullName
                    Line     = $lineNumber
                    Content  = $line.Trim()
                    Severity = "CRÍTICO (controller accede directo al repo)"
                }
            }
        }
    }
}

# ---- PASO 3: Reportar resultados ----
Write-Host ""

if ($issues.Count -eq 0 -and $warnings.Count -eq 0) {
    Write-Host "✅ LIMPIO: No se encontraron findAll() sin filtro de companyId." -ForegroundColor Green
    Write-Host ""
    exit 0
}

if ($issues.Count -gt 0) {
    Write-Host "❌ PROBLEMAS CRÍTICOS ENCONTRADOS: $($issues.Count)" -ForegroundColor Red
    Write-Host ""
    foreach ($issue in $issues) {
        Write-Host "  Archivo : $($issue.File)" -ForegroundColor Red
        Write-Host "  Línea   : $($issue.Line)" -ForegroundColor Red
        Write-Host "  Código  : $($issue.Content)" -ForegroundColor Yellow
        Write-Host "  Riesgo  : $($issue.Severity)" -ForegroundColor Red
        Write-Host "  Path    : $($issue.Path)" -ForegroundColor DarkGray
        Write-Host ""
    }

    Write-Host "CÓMO CORREGIR:" -ForegroundColor Cyan
    Write-Host "  Reemplazar repository.findAll() por queries filtradas por companyId." -ForegroundColor Cyan
    Write-Host "  Ejemplo incorrecto: serviceRepository.findAll()" -ForegroundColor Yellow
    Write-Host "  Ejemplo correcto:   serviceRepository.findByCompanyIdAndIsActive(companyId, true)" -ForegroundColor Green
    Write-Host ""
    Write-Host "  Ver: .planning/errors.md #4 (Multi-tenant: Filtrar SIEMPRE por companyId)" -ForegroundColor DarkGray
    Write-Host ""
}

if ($warnings.Count -gt 0) {
    Write-Host "⚠️  ADVERTENCIAS (revisar): $($warnings.Count)" -ForegroundColor Yellow
    Write-Host ""
    foreach ($w in $warnings) {
        Write-Host "  Archivo : $($w.File)" -ForegroundColor Yellow
        Write-Host "  Línea   : $($w.Line)" -ForegroundColor Yellow
        Write-Host "  Código  : $($w.Content)" -ForegroundColor DarkYellow
        Write-Host ""
    }
}

# ---- Resumen ----
Write-Host "=========================================" -ForegroundColor Cyan
Write-Host " Resumen" -ForegroundColor Cyan
Write-Host "=========================================" -ForegroundColor Cyan
Write-Host "  Archivos escaneados  : $($serviceFiles.Count)" -ForegroundColor White
Write-Host "  Problemas críticos   : $($issues.Count)" -ForegroundColor $(if ($issues.Count -gt 0) { "Red" } else { "Green" })
Write-Host "  Advertencias         : $($warnings.Count)" -ForegroundColor $(if ($warnings.Count -gt 0) { "Yellow" } else { "Green" })
Write-Host ""

if ($FailOnFound -and $issues.Count -gt 0) {
    Write-Host "Saliendo con código de error 1 (-FailOnFound activo)." -ForegroundColor Red
    exit 1
}
