package com.diariofinanciero.gatling;

import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.http.HttpProtocolBuilder;

import static io.gatling.javaapi.core.CoreDsl.*;
import static io.gatling.javaapi.http.HttpDsl.*;

/**
 * Configuración compartida para simulaciones Gatling contra Diario Financiero:
 * lectura segura de credenciales por variables de entorno/propiedades y flujo CSRF real.
 */
final class DiarioAuthSupport {

    private DiarioAuthSupport() {
    }

    static String baseUrl() {
        return leerConfig("BASE_URL", "http://127.0.0.1:8080").replaceAll("/+$", "");
    }

    static String email() {
        return leerConfig("QA_USER_EMAIL", "usuario@diario.qa");
    }

    static String password() {
        String valor = leerConfig("QA_USER_PASSWORD", "");
        if (valor.isBlank()) {
            throw new IllegalStateException(
                    "Falta QA_USER_PASSWORD. Pásala por variable de entorno o -DQA_USER_PASSWORD=..."
            );
        }
        return valor;
    }

    static boolean expectAdmin() {
        return Boolean.parseBoolean(leerConfig("EXPECT_ADMIN", "false"));
    }

    static HttpProtocolBuilder protocoloHttp() {
        return http
                .baseUrl(baseUrl())
                .acceptHeader("text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
                .acceptLanguageHeader("es-MX,es;q=0.9")
                .disableFollowRedirect();
    }

    static ChainBuilder iniciarSesion(String email, String password) {
        return exec(
                http("GET /login (obtener _csrf)")
                        .get("/login")
                        .check(
                                status().is(200),
                                css("input[name='_csrf']", "value").saveAs("csrfToken")
                        )
        ).exec(
                http("POST /login (autenticar)")
                        .post("/login")
                        .formParam("email", email)
                        .formParam("password", password)
                        .formParam("_csrf", "#{csrfToken}")
                        .check(
                                status().is(302),
                                header("Location").not("/login?error"),
                                header("Location").saveAs("loginLocation")
                        )
        );
    }

    static ChainBuilder cerrarSesion() {
        return exec(
                http("GET /movimientos (renovar _csrf)")
                        .get("/movimientos")
                        .check(
                                status().is(200),
                                css("input[name='_csrf']", "value").saveAs("csrfToken")
                        )
        ).exec(
                http("POST /logout")
                        .post("/logout")
                        .formParam("_csrf", "#{csrfToken}")
                        .check(
                                status().is(302),
                                header("Location").transform(loc -> loc.contains("/login?logout")).is(true)
                        )
        );
    }

    private static String leerConfig(String clave, String defecto) {
        String prop = System.getProperty(clave);
        if (prop != null && !prop.isBlank()) {
            return prop.trim();
        }
        String env = System.getenv(clave);
        if (env != null && !env.isBlank()) {
            return env.trim();
        }
        return defecto;
    }
}
