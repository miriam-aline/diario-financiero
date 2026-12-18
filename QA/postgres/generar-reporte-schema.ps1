<#
.SYNOPSIS
    Genera un reporte HTML visual de auditoría del esquema PostgreSQL (tablas, columnas,
    restricciones, índices, permisos y flyway_schema_history) en QA/postgres/schema-audit.html.
#>
param(
    [string]$PgHost = $(if ($env:POSTGRES_HOST) { $env:POSTGRES_HOST } else { "127.0.0.1" }),
    [string]$PgPort = $(if ($env:POSTGRES_PORT) { $env:POSTGRES_PORT } else { "5432" }),
    [string]$PgDb = $(if ($env:POSTGRES_DB) { $env:POSTGRES_DB } else { "diario_financiero" }),
    [string]$PgUser = $(if ($env:POSTGRES_USER) { $env:POSTGRES_USER } else { "diario_app" }),
    [string]$SalidaHtml = "QA\postgres\schema-audit.html"
)

$ErrorActionPreference = "Stop"

# Agrega psql al PATH automáticamente en Windows si no está registrado
if (-not (Get-Command psql -ErrorAction SilentlyContinue)) {
    foreach ($ver in @("17", "18", "16", "15")) {
        $binDir = "C:\Program Files\PostgreSQL\$ver\bin"
        if (Test-Path (Join-Path $binDir "psql.exe")) {
            $env:Path = "$binDir;$env:Path"
            break
        }
    }
}

if (-not (Get-Command psql -ErrorAction SilentlyContinue)) {
    throw "No se encontró 'psql'. Instala PostgreSQL o agrega su carpeta bin al PATH."
}

$limpiarPgPassword = $false
if (-not $env:PGPASSWORD) {
    if ($env:POSTGRES_PASSWORD) {
        $env:PGPASSWORD = $env:POSTGRES_PASSWORD
        $limpiarPgPassword = $true
    } else {
        $secPass = Read-Host "Contraseña de PostgreSQL para $PgUser" -AsSecureString
        $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secPass)
        try {
            $env:PGPASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringAuto($bstr)
            $limpiarPgPassword = $true
        } finally {
            [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
        }
    }
}

$tempSql = [System.IO.Path]::GetTempFileName()
$tempJson = [System.IO.Path]::GetTempFileName()
$anteriorEncoding = $env:PGCLIENTENCODING

try {
    $env:PGCLIENTENCODING = "UTF8"

    $sql = @'
SELECT json_build_object(
    'motor', version(),
    'baseDatos', current_database(),
    'usuario', current_user,
    'fechaGeneracion', to_char(now(), 'YYYY-MM-DD HH24:MI:SS'),
    'tablas', COALESCE((
        SELECT json_agg(row_to_json(t)) FROM (
            SELECT tablename AS nombre,
                   tableowner AS dueno,
                   COALESCE((
                       SELECT c.reltuples::bigint
                       FROM pg_class c
                       JOIN pg_namespace n ON n.oid = c.relnamespace
                       WHERE n.nspname = 'public' AND c.relname = pt.tablename
                   ), 0) AS filas_est
            FROM pg_tables pt
            WHERE schemaname = 'public'
            ORDER BY tablename
        ) t
    ), '[]'::json),
    'columnas', COALESCE((
        SELECT json_agg(row_to_json(c)) FROM (
            SELECT table_name AS tabla,
                   ordinal_position AS posicion,
                   column_name AS columna,
                   CASE
                       WHEN data_type = 'numeric' AND numeric_precision IS NOT NULL
                           THEN 'numeric(' || numeric_precision || ',' || numeric_scale || ')'
                       WHEN character_maximum_length IS NOT NULL
                           THEN udt_name || '(' || character_maximum_length || ')'
                       ELSE udt_name
                   END AS tipo,
                   is_nullable AS anulable,
                   COALESCE(column_default, '') AS valor_defecto
            FROM information_schema.columns
            WHERE table_schema = 'public'
            ORDER BY table_name, ordinal_position
        ) c
    ), '[]'::json),
    'restricciones', COALESCE((
        SELECT json_agg(row_to_json(r)) FROM (
            SELECT conrelid::regclass::text AS tabla,
                   conname AS nombre,
                   CASE contype::text
                       WHEN 'p' THEN 'PRIMARY KEY'
                       WHEN 'f' THEN 'FOREIGN KEY'
                       WHEN 'u' THEN 'UNIQUE'
                       WHEN 'c' THEN 'CHECK'
                       ELSE contype::text
                   END AS tipo,
                   pg_get_constraintdef(oid) AS definicion
            FROM pg_constraint
            WHERE connamespace = 'public'::regnamespace
            ORDER BY conrelid::regclass::text, contype, conname
        ) r
    ), '[]'::json),
    'indices', COALESCE((
        SELECT json_agg(row_to_json(i)) FROM (
            SELECT tablename AS tabla,
                   indexname AS nombre,
                   indexdef AS definicion
            FROM pg_indexes
            WHERE schemaname = 'public'
            ORDER BY tablename, indexname
        ) i
    ), '[]'::json),
    'permisos', COALESCE((
        SELECT json_agg(row_to_json(p)) FROM (
            SELECT grantee AS rol,
                   table_name AS tabla,
                   privilege_type AS privilegio,
                   is_grantable AS delegable
            FROM information_schema.role_table_grants
            WHERE table_schema = 'public'
            ORDER BY table_name, grantee, privilege_type
        ) p
    ), '[]'::json),
    'flyway', COALESCE((
        SELECT json_agg(row_to_json(f)) FROM (
            SELECT installed_rank AS orden,
                   version AS version,
                   description AS descripcion,
                   script AS script,
                   checksum AS checksum,
                   execution_time AS duracion_ms,
                   success AS exito,
                   to_char(installed_on, 'YYYY-MM-DD HH24:MI:SS') AS fecha
            FROM flyway_schema_history
            ORDER BY installed_rank
        ) f
    ), '[]'::json)
)::text;
'@

    $utf8SinBom = New-Object System.Text.UTF8Encoding $false
    [System.IO.File]::WriteAllText($tempSql, $sql, $utf8SinBom)

    & psql -X -q -t -A -U $PgUser -h $PgHost -p $PgPort -d $PgDb -v ON_ERROR_STOP=1 -f $tempSql -o $tempJson
    if ($LASTEXITCODE -ne 0) {
        throw "Error al consultar PostgreSQL con psql (código $LASTEXITCODE)."
    }

    $jsonCrudo = [System.IO.File]::ReadAllText($tempJson, $utf8SinBom).Trim()
    if ([string]::IsNullOrWhiteSpace($jsonCrudo)) {
        throw "PostgreSQL devolvió una respuesta vacía."
    }

    # Neutraliza secuencias de cierre HTML dentro del JSON incrustado
    $jsonSeguro = $jsonCrudo -replace '</', '<\/'

    $carpetaSalida = Split-Path -Parent $SalidaHtml
    if ($carpetaSalida) {
        New-Item -ItemType Directory -Force $carpetaSalida | Out-Null
    }

    $plantillaHtml = @'
<!DOCTYPE html>
<html lang="es">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Auditor&iacute;a PostgreSQL Schema &middot; Diario Financiero</title>
    <style>
        :root {
            --bg: #faf7fc; --surface: #ffffff; --border: #e9dff5;
            --text: #221333; --muted: #6b5882; --brand: #7e22ce;
            --ok-bg: #d1fae5; --ok-fg: #065f46;
            --warn-bg: #fef3c7; --warn-fg: #92400e;
            --ko-bg: #ffe4e6; --ko-fg: #9f1239;
        }
        * { box-sizing: border-box; }
        body {
            margin: 0; padding: 28px 18px; background: var(--bg); color: var(--text);
            font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Inter, sans-serif;
        }
        .wrap { max-width: 1180px; margin: 0 auto; }
        .hero {
            background: linear-gradient(135deg, #1e1b4b 0%, #6d28d9 100%);
            color: #ffffff; border-radius: 18px; padding: 24px 28px; margin-bottom: 18px;
            display: flex; justify-content: space-between; align-items: center; gap: 16px; flex-wrap: wrap;
        }
        .hero h1 { margin: 0 0 6px; font-size: 1.5rem; }
        .hero p { margin: 0; opacity: 0.9; font-size: 0.92rem; }
        .kpis { display: grid; grid-template-columns: repeat(auto-fit, minmax(170px, 1fr)); gap: 12px; margin-bottom: 18px; }
        .kpi { background: var(--surface); border: 1px solid var(--border); border-radius: 14px; padding: 14px 16px; }
        .kpi-label { font-size: 0.76rem; text-transform: uppercase; letter-spacing: .04em; color: var(--muted); }
        .kpi-val { font-size: 1.4rem; font-weight: 700; margin-top: 4px; color: var(--brand); }
        .card {
            background: var(--surface); border: 1px solid var(--border); border-radius: 16px;
            padding: 18px 20px; margin-bottom: 16px; box-shadow: 0 4px 16px rgba(88, 28, 135, 0.05);
            overflow-x: auto;
        }
        .card h2 { margin: 0 0 12px; font-size: 1.08rem; display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 10px; }
        .card h2 .title-group { display: inline-flex; align-items: center; gap: 6px; flex-wrap: wrap; }
        .tabs { display: flex; gap: 8px; flex-wrap: wrap; margin-bottom: 14px; }
        .tab-btn {
            border: 1px solid var(--border); background: var(--surface); color: var(--text);
            padding: 8px 14px; border-radius: 10px; cursor: pointer; font-weight: 600; font-size: 0.88rem;
        }
        .tab-btn.active { background: var(--brand); color: #fff; border-color: var(--brand); }
        .panel.hidden { display: none; }
        table { width: 100%; border-collapse: collapse; font-size: 0.88rem; }
        th, td { text-align: left; padding: 9px 10px; border-bottom: 1px solid var(--border); vertical-align: top; }
        th { font-size: 0.75rem; text-transform: uppercase; letter-spacing: .03em; color: var(--muted); }
        tr:last-child td { border-bottom: none; }
        code { background: #f4eefc; padding: 2px 6px; border-radius: 6px; font-size: 0.84em; word-break: break-word; }
        .badge { display: inline-block; padding: 3px 9px; border-radius: 999px; font-size: 0.75rem; font-weight: 700; }
        .badge-ok { background: var(--ok-bg); color: var(--ok-fg); }
        .badge-warn { background: var(--warn-bg); color: var(--warn-fg); }
        .badge-ko { background: var(--ko-bg); color: var(--ko-fg); }
        .search {
            padding: 8px 12px; border: 1px solid var(--border); border-radius: 10px;
            font-size: 0.88rem; min-width: 240px; margin-bottom: 10px;
        }
        .foot { text-align: center; color: var(--muted); font-size: 0.82rem; margin-top: 10px; }
    </style>
</head>
<body>
<div class="wrap">
    <header class="hero">
        <div>
            <h1>Auditor&iacute;a PostgreSQL Schema &middot; Diario Financiero</h1>
            <p id="meta-subtitulo">Cargando metadatos...</p>
        </div>
        <div id="badge-general"></div>
    </header>

    <section class="kpis" id="kpis"></section>

    <section class="card" id="hallazgos-card">
        <h2>Hallazgos autom&aacute;ticos de dise&ntilde;o y consistencia</h2>
        <div id="hallazgos-body"></div>
    </section>

    <div class="tabs">
        <button class="tab-btn active" data-tab="tablas">Tablas y Flyway</button>
        <button class="tab-btn" data-tab="columnas">Columnas</button>
        <button class="tab-btn" data-tab="restricciones">Restricciones (PK/FK/CHECK)</button>
        <button class="tab-btn" data-tab="indices">&Iacute;ndices</button>
        <button class="tab-btn" data-tab="permisos">Permisos</button>
    </div>

    <section class="card panel" data-panel="tablas">
        <h2><span class="title-group">Inventario de tablas en <code>public</code></span></h2>
        <table id="tbl-tablas"><thead><tr><th>Tabla</th><th>Due&ntilde;o</th><th>Filas aprox.</th></tr></thead><tbody></tbody></table>
        <h2 style="margin-top:22px;"><span class="title-group">Historial Flyway (<code>flyway_schema_history</code>)</span></h2>
        <table id="tbl-flyway"><thead><tr><th>Orden</th><th>Versi&oacute;n</th><th>Descripci&oacute;n</th><th>Script</th><th>Checksum CRC32</th><th>Duraci&oacute;n</th><th>Estado</th></tr></thead><tbody></tbody></table>
    </section>

    <section class="card panel hidden" data-panel="columnas">
        <h2><span>Columnas y tipos</span> <input class="search" id="filtro-col" type="search" placeholder="Filtrar por tabla o columna..."></h2>
        <table id="tbl-columnas"><thead><tr><th>Tabla</th><th>#</th><th>Columna</th><th>Tipo</th><th>Anulable</th><th>Default</th></tr></thead><tbody></tbody></table>
    </section>

    <section class="card panel hidden" data-panel="restricciones">
        <h2><span>Restricciones registradas</span> <input class="search" id="filtro-res" type="search" placeholder="Filtrar por tabla, tipo o nombre..."></h2>
        <table id="tbl-restricciones"><thead><tr><th>Tabla</th><th>Nombre</th><th>Tipo</th><th>Definici&oacute;n</th></tr></thead><tbody></tbody></table>
    </section>

    <section class="card panel hidden" data-panel="indices">
        <h2><span class="title-group">&Iacute;ndices en <code>public</code></span></h2>
        <table id="tbl-indices"><thead><tr><th>Tabla</th><th>&Iacute;ndice</th><th>Definici&oacute;n</th></tr></thead><tbody></tbody></table>
    </section>

    <section class="card panel hidden" data-panel="permisos">
        <h2><span class="title-group">Permisos (<code>role_table_grants</code>)</span></h2>
        <table id="tbl-permisos"><thead><tr><th>Rol / Usuario</th><th>Tabla</th><th>Privilegio</th><th>Delegable</th></tr></thead><tbody></tbody></table>
    </section>

    <p class="foot">Generado con QA/postgres/generar-reporte-schema.ps1 desde metadatos reales de PostgreSQL</p>
</div>

<script id="pg-audit-data" type="application/json">__JSON_DATA__</script>
<script>
(() => {
    const data = JSON.parse(document.getElementById('pg-audit-data').textContent);

    const crearCelda = (texto, esCode = false) => {
        const td = document.createElement('td');
        if (esCode) {
            const code = document.createElement('code');
            code.textContent = texto ?? '';
            td.appendChild(code);
        } else {
            td.textContent = texto ?? '';
        }
        return td;
    };

    const crearBadge = (texto, clase) => {
        const span = document.createElement('span');
        span.className = 'badge ' + clase;
        span.textContent = texto;
        return span;
    };

    document.getElementById('meta-subtitulo').textContent =
        `BD: ${data.baseDatos} \u00b7 Usuario: ${data.usuario} \u00b7 Generado: ${data.fechaGeneracion} \u00b7 ${(data.motor || '').split(',')[0]}`;

    const flywayOk = data.flyway.length > 0 && data.flyway.every((f) => f.exito === true);
    document.getElementById('badge-general').appendChild(
        crearBadge(flywayOk ? 'FLYWAY CONSISTENTE' : 'REVISAR FLYWAY', flywayOk ? 'badge-ok' : 'badge-ko')
    );

    // Deteccion automatica de indices redundantes (misma tabla y misma firma de columnas)
    const mapaIndices = new Map();
    for (const idx of data.indices) {
        const m = (idx.definicion || '').match(/\(([^)]+)\)\s*$/);
        if (!m) { continue; }
        const clave = `${idx.tabla}::${m[1].trim()}`;
        if (!mapaIndices.has(clave)) { mapaIndices.set(clave, []); }
        mapaIndices.get(clave).push(idx.nombre);
    }
    const redundantes = [...mapaIndices.entries()].filter(([, nombres]) => nombres.length > 1);

    const kpis = [
        ['Tablas en public', data.tablas.length],
        ['Columnas totales', data.columnas.length],
        ['Restricciones (PK/FK/CHECK)', data.restricciones.length],
        ['\u00cdndices totales', data.indices.length],
        ['\u00cdndices redundantes', redundantes.length],
        ['Migraciones Flyway', `${data.flyway.filter((f) => f.exito).length} / ${data.flyway.length}`]
    ];
    const kpisEl = document.getElementById('kpis');
    for (const [label, val] of kpis) {
        const div = document.createElement('div');
        div.className = 'kpi';
        const l = document.createElement('div');
        l.className = 'kpi-label';
        l.textContent = label;
        const v = document.createElement('div');
        v.className = 'kpi-val';
        v.textContent = String(val);
        div.append(l, v);
        kpisEl.appendChild(div);
    }

    const hallazgosEl = document.getElementById('hallazgos-body');
    const lista = document.createElement('ul');
    const agregarHallazgo = (badgeTxt, clase, msg) => {
        const li = document.createElement('li');
        li.style.marginBottom = '8px';
        li.appendChild(crearBadge(badgeTxt, clase));
        li.appendChild(document.createTextNode(' ' + msg));
        lista.appendChild(li);
    };
    agregarHallazgo(flywayOk ? 'PASS' : 'FAIL', flywayOk ? 'badge-ok' : 'badge-ko',
        `Migraciones Flyway verificadas: ${data.flyway.length} aplicadas.`);
    if (redundantes.length === 0) {
        agregarHallazgo('PASS', 'badge-ok', 'Sin \u00edndices B-tree duplicados sobre las mismas columnas.');
    } else {
        for (const [clave, nombres] of redundantes) {
            agregarHallazgo('AVISO', 'badge-warn',
                `\u00cdndices redundantes en (${clave}): ${nombres.join(' y ')}.`);
        }
    }
    hallazgosEl.appendChild(lista);

    const tbodyTablas = document.querySelector('#tbl-tablas tbody');
    for (const t of data.tablas) {
        const tr = document.createElement('tr');
        tr.append(crearCelda(t.nombre, true), crearCelda(t.dueno), crearCelda(String(t.filas_est)));
        tbodyTablas.appendChild(tr);
    }

    const tbodyFlyway = document.querySelector('#tbl-flyway tbody');
    for (const f of data.flyway) {
        const tr = document.createElement('tr');
        const tdEstado = document.createElement('td');
        tdEstado.appendChild(crearBadge(f.exito ? 'Success' : 'Failed', f.exito ? 'badge-ok' : 'badge-ko'));
        tr.append(
            crearCelda(String(f.orden)),
            crearCelda('V' + f.version),
            crearCelda(f.descripcion),
            crearCelda(f.script, true),
            crearCelda(String(f.checksum ?? ''), true),
            crearCelda((f.duracion_ms ?? 0) + ' ms'),
            tdEstado
        );
        tbodyFlyway.appendChild(tr);
    }

    const tbodyCol = document.querySelector('#tbl-columnas tbody');
    for (const c of data.columnas) {
        const tr = document.createElement('tr');
        tr.append(
            crearCelda(c.tabla, true),
            crearCelda(String(c.posicion)),
            crearCelda(c.columna),
            crearCelda(c.tipo, true),
            crearCelda(c.anulable),
            crearCelda(c.valor_defecto, Boolean(c.valor_defecto))
        );
        tbodyCol.appendChild(tr);
    }

    const tbodyRes = document.querySelector('#tbl-restricciones tbody');
    for (const r of data.restricciones) {
        const tr = document.createElement('tr');
        const tdTipo = document.createElement('td');
        tdTipo.appendChild(crearBadge(r.tipo, 'badge-ok'));
        tr.append(crearCelda(r.tabla, true), crearCelda(r.nombre, true), tdTipo, crearCelda(r.definicion, true));
        tbodyRes.appendChild(tr);
    }

    const tbodyIdx = document.querySelector('#tbl-indices tbody');
    for (const i of data.indices) {
        const tr = document.createElement('tr');
        tr.append(crearCelda(i.tabla, true), crearCelda(i.nombre, true), crearCelda(i.definicion, true));
        tbodyIdx.appendChild(tr);
    }

    const tbodyPerm = document.querySelector('#tbl-permisos tbody');
    for (const p of data.permisos) {
        const tr = document.createElement('tr');
        tr.append(crearCelda(p.rol), crearCelda(p.tabla, true), crearCelda(p.privilegio), crearCelda(p.delegable));
        tbodyPerm.appendChild(tr);
    }

    // Pestañas y filtros
    document.querySelectorAll('.tab-btn').forEach((btn) => {
        btn.addEventListener('click', () => {
            const target = btn.getAttribute('data-tab');
            document.querySelectorAll('.tab-btn').forEach((b) => b.classList.toggle('active', b === btn));
            document.querySelectorAll('.panel').forEach((p) =>
                p.classList.toggle('hidden', p.getAttribute('data-panel') !== target)
            );
        });
    });

    const conectarFiltro = (inputId, tableSelector) => {
        const input = document.getElementById(inputId);
        if (!input) { return; }
        input.addEventListener('input', () => {
            const q = input.value.trim().toLowerCase();
            document.querySelectorAll(tableSelector + ' tbody tr').forEach((tr) => {
                tr.style.display = tr.textContent.toLowerCase().includes(q) ? '' : 'none';
            });
        });
    };
    conectarFiltro('filtro-col', '#tbl-columnas');
    conectarFiltro('filtro-res', '#tbl-restricciones');
})();
</script>
</body>
</html>
'@

    $htmlFinal = $plantillaHtml.Replace('__JSON_DATA__', $jsonSeguro)
    [System.IO.File]::WriteAllText($SalidaHtml, $htmlFinal, $utf8SinBom)
    Write-Host "Reporte HTML generado correctamente en: $SalidaHtml"
} finally {
    if ($limpiarPgPassword) {
        Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
    }
    if ($null -eq $anteriorEncoding) {
        Remove-Item Env:PGCLIENTENCODING -ErrorAction SilentlyContinue
    } else {
        $env:PGCLIENTENCODING = $anteriorEncoding
    }
    Remove-Item $tempSql, $tempJson -ErrorAction SilentlyContinue
}
