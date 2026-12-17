import http from 'k6/http';
import { check, group, sleep } from 'k6';
import {
    cerrarSesion,
    iniciarSesion,
    obtenerBaseUrl,
    obtenerCredenciales
} from './lib/auth.js';

/**
 * Prueba Smoke (humo) para verificar disponibilidad, autenticación con CSRF,
 * rutas HTML principales, endpoint REST /api/graficas y regla RBAC en /respaldo.
 *
 * Uso:
 *   k6 run -e QA_USER_PASSWORD="QaUser_ChangeMe123!" QA/k6/smoke.js
 */
export const options = {
    vus: 1,
    iterations: 1,
    thresholds: {
        http_req_duration: ['p(95)<800'],
        http_req_failed: ['rate==0'],
        'http_req_duration{tipo:vista}': ['p(95)<800'],
        'http_req_duration{tipo:api}': ['p(95)<400'],
        checks: ['rate==1']
    }
};

export default function () {
    const baseUrl = obtenerBaseUrl();
    const { email, password } = obtenerCredenciales();
    const expectAdmin = (__ENV.EXPECT_ADMIN || 'false').toLowerCase() === 'true';

    group('01. Sesión autenticada con CSRF', () => {
        iniciarSesion(baseUrl, email, password);
    });

    group('02. Vistas principales SSR', () => {
        const rutas = ['/', '/movimientos', '/graficas', '/presupuestos', '/tarjetas', '/diario', '/recurrentes'];
        for (const ruta of rutas) {
            const res = http.get(`${baseUrl}${ruta}`, {
                redirects: 0,
                tags: { name: `GET ${ruta}`, tipo: 'vista' }
            });
            check(res, {
                [`GET ${ruta} responde 200`]: (r) => r.status === 200
            });
            sleep(0.2);
        }
    });

    group('03. API REST /api/graficas', () => {
        const resApi = http.get(`${baseUrl}/api/graficas?meses=6`, {
            headers: { Accept: 'application/json' },
            redirects: 0,
            tags: { name: 'GET /api/graficas', tipo: 'api' }
        });

        check(resApi, {
            'GET /api/graficas responde 200': (r) => r.status === 200,
            'GET /api/graficas devuelve JSON válido': (r) => {
                try {
                    const body = r.json();
                    return body && typeof body.mes === 'string' && Array.isArray(body.gastoPorCategoria);
                } catch {
                    return false;
                }
            }
        });
    });

    group('04. Control RBAC en /respaldo', () => {
        const resRespaldo = http.get(`${baseUrl}/respaldo`, {
            redirects: 0,
            // 403 esperado para roles USER/AUDITOR: evita contar como fallo HTTP de transporte
            responseCallback: expectAdmin ? http.expectedStatuses(200) : http.expectedStatuses(403),
            tags: { name: 'GET /respaldo', tipo: 'rbac' }
        });

        check(resRespaldo, {
            [expectAdmin ? 'ADMIN accede a /respaldo (200)' : 'No ADMIN recibe 403 en /respaldo']: (
                r
            ) => r.status === (expectAdmin ? 200 : 403)
        });
    });

    group('05. Cierre de sesión', () => {
        cerrarSesion(baseUrl);
    });
}
