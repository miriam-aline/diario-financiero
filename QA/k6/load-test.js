import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { iniciarSesion, obtenerBaseUrl, obtenerCredenciales } from './lib/auth.js';

/**
 * Prueba de carga progresiva (ramping VUs) sobre las pantallas de consulta y /api/graficas.
 *
 * Cada VU inicia sesión una sola vez y reutiliza su cookie JSESSIONID en las iteraciones
 * siguientes, evitando que el costo intencional de BCrypt en /login distorsione las métricas
 * de navegación real de los usuarios.
 *
 * Uso:
 *   k6 run -e QA_USER_PASSWORD="QaUser_ChangeMe123!" QA/k6/load-test.js
 */
export const options = {
    noCookiesReset: true,
    stages: [
        { duration: '15s', target: 5 },
        { duration: '30s', target: 10 },
        { duration: '15s', target: 0 }
    ],
    thresholds: {
        http_req_duration: ['p(95)<500'],
        http_req_failed: ['rate<0.01'],
        'http_req_duration{tipo:vista}': ['p(95)<500'],
        'http_req_duration{tipo:api}': ['p(95)<250'],
        checks: ['rate>0.99']
    }
};

let sesionIniciada = false;

export default function () {
    const baseUrl = obtenerBaseUrl();

    if (!sesionIniciada) {
        const { email, password } = obtenerCredenciales();
        iniciarSesion(baseUrl, email, password);
        sesionIniciada = true;
    }

    group('Navegación principal', () => {
        const resInicio = http.get(`${baseUrl}/`, {
            redirects: 0,
            tags: { name: 'GET /', tipo: 'vista' }
        });
        check(resInicio, {
            'GET / responde 200': (r) => r.status === 200
        });

        sleep(0.3);

        const resMovimientos = http.get(`${baseUrl}/movimientos`, {
            redirects: 0,
            tags: { name: 'GET /movimientos', tipo: 'vista' }
        });
        check(resMovimientos, {
            'GET /movimientos responde 200': (r) => r.status === 200
        });

        sleep(0.3);

        const resPresupuestos = http.get(`${baseUrl}/presupuestos`, {
            redirects: 0,
            tags: { name: 'GET /presupuestos', tipo: 'vista' }
        });
        check(resPresupuestos, {
            'GET /presupuestos responde 200': (r) => r.status === 200
        });
    });

    group('Dashboard de gráficas (SSR + JSON)', () => {
        const resVistaGraficas = http.get(`${baseUrl}/graficas`, {
            redirects: 0,
            tags: { name: 'GET /graficas', tipo: 'vista' }
        });
        check(resVistaGraficas, {
            'GET /graficas responde 200': (r) => r.status === 200
        });

        const resApiGraficas = http.get(`${baseUrl}/api/graficas?meses=6`, {
            headers: { Accept: 'application/json' },
            redirects: 0,
            tags: { name: 'GET /api/graficas', tipo: 'api' }
        });
        check(resApiGraficas, {
            'GET /api/graficas responde 200': (r) => r.status === 200,
            'GET /api/graficas incluye ingresosVsGastosMensual': (r) => {
                try {
                    const data = r.json();
                    return data && Array.isArray(data.ingresosVsGastosMensual);
                } catch {
                    return false;
                }
            }
        });
    });

    sleep(0.5);
}

const DESCRIPCIONES_METRICAS = {
    checks: {
        titulo: 'Pantallas y datos funcionando',
        detalle: 'Porcentaje de vistas y JSON que respondieron exactamente lo esperado.'
    },
    http_req_failed: {
        titulo: 'Peticiones con error',
        detalle: 'Porcentaje de solicitudes HTTP que fallaron o devolvieron error inesperado.'
    },
    http_req_duration: {
        titulo: 'Velocidad general de respuesta',
        detalle: 'Tiempo máximo que esperó el 95 % de todas las solicitudes.'
    },
    'http_req_duration{tipo:vista}': {
        titulo: 'Velocidad de pantallas HTML',
        detalle: 'Carga de Inicio, Movimientos, Presupuestos y Gráficas.'
    },
    'http_req_duration{tipo:api}': {
        titulo: 'Velocidad de datos de gráficas (API)',
        detalle: 'Respuesta del endpoint JSON GET /api/graficas.'
    }
};

function escaparHtml(texto) {
    return String(texto)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;');
}

function formatearValorMetrica(metrica, regla) {
    const v = metrica.values || {};
    if (metrica.type === 'rate') {
        return ((v.rate ?? 0) * 100).toFixed(2) + ' %';
    }
    const coincidencia = regla.match(/\b(avg|med|min|max|p\(\d+\))/);
    const clave = coincidencia ? coincidencia[1] : 'p(95)';
    const numero = v[clave];
    return typeof numero === 'number' ? numero.toFixed(1) + ' ms' : 'N/D';
}

function traducirRegla(regla, esPorcentaje) {
    const m = regla.match(/^(rate|avg|med|min|max|p\(\d+\))\s*(<=|>=|==|<|>)\s*([\d.]+)$/);
    if (!m) {
        return regla;
    }
    const [, , operador, numeroStr] = m;
    const numero = parseFloat(numeroStr);
    const valorLegible = esPorcentaje ? (numero * 100).toFixed(0) + ' %' : numero + ' ms';
    const frases = {
        '<': 'Menos de ',
        '<=': 'Máximo ',
        '>': 'Más de ',
        '>=': 'Al menos ',
        '==': 'Exactamente '
    };
    return (frases[operador] || '') + valorLegible;
}

export function handleSummary(data) {
    let filas = '';
    let texto = '\nTHRESHOLDS\n';
    let totalReglas = 0;
    let reglasCumplidas = 0;

    for (const [nombre, metrica] of Object.entries(data.metrics)) {
        for (const [regla, res] of Object.entries(metrica.thresholds || {})) {
            totalReglas++;
            if (res.ok) {
                reglasCumplidas++;
            }

            const valor = formatearValorMetrica(metrica, regla);
            const info = DESCRIPCIONES_METRICAS[nombre] || {
                titulo: nombre,
                detalle: 'Regla de rendimiento configurada en la prueba.'
            };
            const reglaHumana = traducirRegla(regla, metrica.type === 'rate');
            const badgeClase = res.ok ? 'badge-ok' : 'badge-ko';
            const badgeTexto = res.ok ? 'Cumple' : 'No cumple';
            const textoMarca = res.ok ? 'OK' : 'FAIL';

            filas += `<tr>
                <td>
                    <strong>${escaparHtml(info.titulo)}</strong>
                    <div class="sub">${escaparHtml(info.detalle)}</div>
                </td>
                <td>
                    <span>${escaparHtml(reglaHumana)}</span>
                    <div class="code-sub"><code>${escaparHtml(nombre)} · ${escaparHtml(regla)}</code></div>
                </td>
                <td class="num"><strong>${escaparHtml(valor)}</strong></td>
                <td><span class="badge ${badgeClase}">${badgeTexto}</span></td>
            </tr>`;

            texto += `${textoMarca}  ${info.titulo} [${nombre}: ${regla}]  (${valor})\n`;
        }
    }

    const aprobada = totalReglas > 0 && reglasCumplidas === totalReglas;
    const totalPeticiones = data.metrics.http_reqs?.values?.count ?? 0;
    const pctChecks = ((data.metrics.checks?.values?.rate ?? 0) * 100).toFixed(2) + ' %';
    const p95Global = (data.metrics.http_req_duration?.values?.['p(95)'] ?? 0).toFixed(1) + ' ms';
    const fecha = new Date().toLocaleString('es-MX', {
        dateStyle: 'medium',
        timeStyle: 'short'
    });

    const html = `<!DOCTYPE html>
<html lang="es">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Reporte de Thresholds (k6) · Diario Financiero</title>
    <style>
        :root {
            --bg: #f5f6f8;
            --surface: #ffffff;
            --border: #dcdfe4;
            --text: #111827;
            --muted: #4b5563;
            --subtle: #f9fafb;
            --ok-bg: #eef2f6;
            --ok-fg: #1f2937;
            --ko-bg: #f3f4f6;
            --ko-fg: #111827;
        }
        * { box-sizing: border-box; }
        body {
            margin: 0;
            padding: 36px 20px;
            background: var(--bg);
            color: var(--text);
            font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Inter, sans-serif;
            line-height: 1.5;
        }
        .wrap { max-width: 960px; margin: 0 auto; }
        .hero {
            background: var(--surface);
            color: var(--text);
            border: 1px solid var(--border);
            border-top: 3px solid #1f2937;
            border-radius: 6px;
            padding: 22px 24px;
            margin-bottom: 18px;
            display: flex;
            justify-content: space-between;
            align-items: center;
            gap: 16px;
            flex-wrap: wrap;
        }
        .hero h1 { margin: 0 0 4px; font-size: 1.32rem; font-weight: 700; color: var(--text); }
        .hero p { margin: 0; color: var(--muted); font-size: 0.9rem; }
        .hero-badge {
            padding: 6px 14px;
            border-radius: 4px;
            font-weight: 700;
            font-size: 0.82rem;
            letter-spacing: 0.04em;
            border: 1px solid #1f2937;
        }
        .hero-badge.ok { background: #1f2937; color: #ffffff; }
        .hero-badge.ko { background: #ffffff; color: #111827; border-width: 2px; }
        .kpis {
            display: grid;
            grid-template-columns: repeat(auto-fit, minmax(190px, 1fr));
            gap: 12px;
            margin-bottom: 18px;
        }
        .kpi {
            background: var(--surface);
            border: 1px solid var(--border);
            border-radius: 6px;
            padding: 14px 16px;
        }
        .kpi-label {
            font-size: 0.74rem;
            text-transform: uppercase;
            letter-spacing: 0.04em;
            color: var(--muted);
            font-weight: 600;
        }
        .kpi-val { font-size: 1.38rem; font-weight: 700; margin-top: 4px; color: var(--text); }
        .card {
            background: var(--surface);
            border: 1px solid var(--border);
            border-radius: 6px;
            padding: 20px 22px;
            margin-bottom: 16px;
        }
        .card h2 { margin: 0 0 12px; font-size: 1.02rem; font-weight: 700; }
        table { width: 100%; border-collapse: collapse; font-size: 0.91rem; }
        th, td {
            text-align: left;
            padding: 11px 10px;
            border-bottom: 1px solid var(--border);
            vertical-align: middle;
        }
        th {
            font-size: 0.74rem;
            text-transform: uppercase;
            letter-spacing: 0.04em;
            color: var(--muted);
            background: var(--subtle);
            border-top: 1px solid var(--border);
        }
        tr:last-child td { border-bottom: none; }
        .sub { font-size: 0.82rem; color: var(--muted); margin-top: 2px; }
        .code-sub { margin-top: 3px; }
        code {
            background: #f3f4f6;
            color: #374151;
            padding: 2px 6px;
            border-radius: 4px;
            font-size: 0.75rem;
        }
        .num { font-size: 0.98rem; white-space: nowrap; font-variant-numeric: tabular-nums; }
        .badge {
            display: inline-block;
            padding: 3px 10px;
            border-radius: 4px;
            font-size: 0.78rem;
            font-weight: 600;
            white-space: nowrap;
            border: 1px solid var(--border);
        }
        .badge-ok { background: var(--ok-bg); color: var(--ok-fg); }
        .badge-ko { background: #111827; color: #ffffff; border-color: #111827; }
        .guide {
            background: var(--surface);
            border: 1px solid var(--border);
            border-radius: 6px;
            padding: 14px 18px;
            font-size: 0.85rem;
            color: var(--muted);
        }
        .guide strong { color: var(--text); }
        .foot { text-align: center; color: var(--muted); font-size: 0.78rem; margin-top: 14px; }
    </style>
</head>
<body>
<div class="wrap">
    <header class="hero">
        <div>
            <h1>Reporte de Prueba de Carga (k6) · Diario Financiero</h1>
            <p>Evaluación de estabilidad y tiempos de respuesta con hasta 10 usuarios concurrentes</p>
        </div>
        <span class="hero-badge ${aprobada ? 'ok' : 'ko'}">${aprobada ? 'PRUEBA APROBADA' : 'PRUEBA NO APROBADA'}</span>
    </header>

    <section class="kpis">
        <div class="kpi"><div class="kpi-label">Reglas cumplidas</div><div class="kpi-val">${reglasCumplidas} / ${totalReglas}</div></div>
        <div class="kpi"><div class="kpi-label">Solicitudes procesadas</div><div class="kpi-val">${totalPeticiones}</div></div>
        <div class="kpi"><div class="kpi-label">Validaciones exitosas</div><div class="kpi-val">${pctChecks}</div></div>
        <div class="kpi"><div class="kpi-label">Velocidad típica (p95)</div><div class="kpi-val">${p95Global}</div></div>
    </section>

    <section class="card">
        <h2>Detalle de objetivos evaluados</h2>
        <table>
            <thead>
                <tr><th>Qué se evaluó</th><th>Límite esperado</th><th>Resultado obtenido</th><th>Estado</th></tr>
            </thead>
            <tbody>${filas}</tbody>
        </table>
    </section>

    <section class="guide">
        <strong>¿Cómo se lee este reporte?</strong><br>
        • <strong>p(95)</strong> significa que el 95 % de los usuarios recibió respuesta en ese tiempo o menos (ignorando picos aislados del arranque inicial).<br>
        • Si quieres ver las gráficas minuto a minuto de usuarios y latencias, abre el archivo hermano <code>k6-carga.html</code>.
    </section>

    <p class="foot">Generado automáticamente por k6 (<code>QA/k6/load-test.js</code>) · ${escaparHtml(fecha)}</p>
</div>
</body>
</html>`;

    return {
        'QA/k6/reports/k6-thresholds.html': html,
        stdout: texto
    };
}
