
# ============================================
# ANALISIS AUTOMATIZADO: SCANCODE + FOSSA
# Proyecto: diario-financiero
# ============================================

$ErrorActionPreference = "Continue"

$proyecto = "C:\Users\Administrador\Documents\diario-financiero"
$qa = Join-Path $proyecto "qa"
$scDir = Join-Path $qa "scancode"
$fossaDir = Join-Path $qa "fossa"

New-Item -ItemType Directory -Force -Path $scDir, $fossaDir |
    Out-Null

$log = Join-Path $qa "resumen-general.txt"
$fecha = Get-Date -Format "yyyy-MM-dd HH:mm:ss"

@"
ANALISIS AUTOMATIZADO
Proyecto: diario-financiero
Fecha: $fecha
"@ | Set-Content $log -Encoding UTF8

# --------------------------------------------
# 1. SCANCODE
# --------------------------------------------

Add-Content $log "`n=== SCANCODE ==="

try {
    $json = Join-Path $scDir "scancode.json"
    $salidaSc = Join-Path $scDir "salida-scancode.txt"

    & scancode -lcp `
        --ignore "target" `
        --ignore "qa" `
        --json-pp $json `
        $proyecto 2>&1 |
        Tee-Object -FilePath $salidaSc

    $scExit = $LASTEXITCODE

    if ($scExit -eq 0 -and (Test-Path $json)) {
        $data = Get-Content $json -Raw | ConvertFrom-Json
        $deps = @($data.dependencies)
        $files = @($data.files)

        $compile = @($deps | Where-Object { $_.scope -eq "compile" }).Count
        $runtime = @($deps | Where-Object { $_.scope -eq "runtime" }).Count
        $test = @($deps | Where-Object { $_.scope -eq "test" }).Count
        $version = @($deps | Where-Object { $_.version }).Count

        @"
RESUMEN DEL ANALISIS SCANCODE
Fecha: $(Get-Date -Format "yyyy-MM-dd HH:mm:ss")
Proyecto: diario-financiero
Version ScanCode: $($data.headers[0].version)
Archivos registrados: $($files.Count)
Dependencias detectadas: $($deps.Count)
Dependencias compile: $compile
Dependencias runtime: $runtime
Dependencias test: $test
Dependencias con version identificada: $version
"@ | Set-Content (Join-Path $scDir "resumen-scancode.txt") -Encoding UTF8

        $deps |
            Select-Object purl, name, version, scope |
            Export-Csv (Join-Path $scDir "dependencias-scancode.csv") `
                -NoTypeInformation -Encoding UTF8

        Add-Content $log "ScanCode: OK"
        Add-Content $log "Dependencias detectadas: $($deps.Count)"
        Add-Content $log "Archivos registrados: $($files.Count)"
    }
    else {
        Add-Content $log "ScanCode: ERROR (codigo $scExit)"
    }
}
catch {
    Add-Content $log "ScanCode: ERROR - $($_.Exception.Message)"
}

# --------------------------------------------
# 2. FOSSA ANALYZE Y TEST
# --------------------------------------------

Add-Content $log "`n=== FOSSA ==="

Push-Location $proyecto

try {
    $salidaAnalyze = Join-Path $fossaDir "salida-analyze-fossa.txt"
    $salidaTest = Join-Path $fossaDir "resultado-test-fossa.txt"

    & fossa analyze 2>&1 |
        Tee-Object -FilePath $salidaAnalyze
    $analyzeExit = $LASTEXITCODE

    & fossa test 2>&1 |
        Tee-Object -FilePath $salidaTest
    $testExit = $LASTEXITCODE

    Add-Content $log "FOSSA analyze: codigo $analyzeExit"
    Add-Content $log "FOSSA test: codigo $testExit"
}
catch {
    Add-Content $log "FOSSA: ERROR - $($_.Exception.Message)"
}
finally {
    Pop-Location
}

# --------------------------------------------
# 3. EXPORTAR INCIDENCIAS DE FOSSA
# --------------------------------------------

Add-Content $log "`n=== EXPORTACION FOSSA ==="

$locator = "custom%2B65444%2Fgithub.com%2Fmiriam-aline%2Fdiario-financiero"
$revision = "b3ace8c711e3e9930a54a2ff1f3f97694f6bfdf3"
$archivoIssues = Join-Path $fossaDir "incidencias-fossa.json"
$resumenIssues = Join-Path $fossaDir "resumen-fossa.txt"

if (-not $env:FOSSA_API_KEY) {
    Add-Content $log "FOSSA exportacion: omitida; falta FOSSA_API_KEY"
}
else {
    try {
        $url = "https://app.fossa.com/api/projects/$locator/export-issues/json?revisionId=$revision&status=active"

        $headers = @{
            Authorization = "Bearer $env:FOSSA_API_KEY"
            Accept = "application/json"
        }

        $issues = Invoke-RestMethod -Uri $url `
            -Headers $headers -Method Get -ErrorAction Stop

        $issues |
            ConvertTo-Json -Depth 100 |
            Set-Content $archivoIssues -Encoding UTF8

        @"
RESUMEN DE INCIDENCIAS FOSSA
Fecha: $(Get-Date -Format "yyyy-MM-dd HH:mm:ss")
Proyecto: diario-financiero
Revision: $revision
Archivo de incidencias: incidencias-fossa.json

La exportacion se recibio correctamente.
Revisar el JSON para conocer las incidencias y su clasificacion.
"@ | Set-Content $resumenIssues -Encoding UTF8

        Add-Content $log "FOSSA exportacion: OK"
    }
    catch {
        Add-Content $log "FOSSA exportacion: ERROR - $($_.Exception.Message)"
    }
}

# --------------------------------------------
# 4. FINAL
# --------------------------------------------

Add-Content $log "`nFin: $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')"

Write-Host ""
Write-Host "Proceso terminado."
Write-Host "Resultados: $qa"
Write-Host "Resumen general: $log"

