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
