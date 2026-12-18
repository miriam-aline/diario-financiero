import http from 'k6/http';
import { check, fail } from 'k6';

/**
 * Extrae el token CSRF oculto generado por Spring Security / Thymeleaf.
 * Soporta distintos órdenes de atributos en el elemento <input>.
 */
export function extraerCsrf(html) {
    if (!html) {
        return null;
    }
    const matchDirecto = html.match(/name="_csrf"[^>]*value="([^"]+)"/);
    if (matchDirecto) {
        return matchDirecto[1];
    }
    const matchInvertido = html.match(/value="([^"]+)"[^>]*name="_csrf"/);
    return matchInvertido ? matchInvertido[1] : null;
}

/**
 * Obtiene la URL base normalizada sin barra final.
 */
export function obtenerBaseUrl() {
    return (__ENV.BASE_URL || 'http://127.0.0.1:8080').replace(/\/+$/, '');
}

/**
 * Valida que las credenciales requeridas estén presentes por variable de entorno (-e).
 */
export function obtenerCredenciales() {
    const email = __ENV.QA_USER_EMAIL || 'usuario@diario.qa';
    const password = __ENV.QA_USER_PASSWORD || '';
    if (!password) {
        fail(
            'Falta QA_USER_PASSWORD. Pásala por variable de entorno: k6 run -e QA_USER_PASSWORD="..." ...'
        );
    }
    return { email, password };
}

/**
 * Ejecuta el flujo real de autenticación en Spring Security:
 * 1) GET /login para obtener JSESSIONID inicial y token _csrf.
 * 2) POST /login con credenciales y _csrf, validando redirección a '/' (sin ?error).
 */
export function iniciarSesion(baseUrl, email, password) {
    const resForm = http.get(`${baseUrl}/login`, {
        tags: { name: 'GET /login', tipo: 'auth' }
    });

    const formOk = check(resForm, {
        'GET /login responde 200': (r) => r.status === 200
    });
    if (!formOk) {
        fail(`GET /login devolvió estado inesperado: ${resForm.status}`);
    }

    const csrf = extraerCsrf(resForm.body);
    if (!csrf) {
        fail('No se encontró token _csrf en la página /login.');
    }

    const resLogin = http.post(
        `${baseUrl}/login`,
        {
            email,
            password,
            _csrf: csrf
        },
        {
            redirects: 0,
            tags: { name: 'POST /login', tipo: 'auth' }
        }
    );

    const location = resLogin.headers.Location || resLogin.headers.location || '';
    const loginOk = check(resLogin, {
        'POST /login redirige 302': (r) => r.status === 302,
        'POST /login no redirige a error': () => !location.includes('/login?error')
    });

    if (!loginOk) {
        fail(`Autenticación fallida para ${email} (status=${resLogin.status}, location=${location})`);
    }
}

/**
 * Cierra sesión limpiamente enviando POST /logout con token _csrf válido.
 */
export function cerrarSesion(baseUrl) {
    const resVista = http.get(`${baseUrl}/movimientos`, {
        tags: { name: 'GET /movimientos (csrf)', tipo: 'auth' }
    });
    const csrf = extraerCsrf(resVista.body);
    if (!csrf) {
        return;
    }

    const resLogout = http.post(
        `${baseUrl}/logout`,
        { _csrf: csrf },
        {
            redirects: 0,
            tags: { name: 'POST /logout', tipo: 'auth' }
        }
    );

    check(resLogout, {
        'POST /logout redirige a /login?logout': (r) => {
            const loc = r.headers.Location || r.headers.location || '';
            return r.status === 302 && loc.includes('/login?logout');
        }
    });
}
