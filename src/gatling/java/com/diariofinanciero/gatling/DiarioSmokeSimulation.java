package com.diariofinanciero.gatling;

import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Simulation;

import java.time.Duration;

import static io.gatling.javaapi.core.CoreDsl.*;
import static io.gatling.javaapi.http.HttpDsl.*;

/**
 * Simulación Smoke en Gatling: verifica flujo completo con 1 usuario virtual,
 * vistas Thymeleaf principales, API REST /api/graficas, regla RBAC en /respaldo y logout.
 */
public class DiarioSmokeSimulation extends Simulation {

    private final String email = DiarioAuthSupport.email();
    private final String password = DiarioAuthSupport.password();
    private final int estadoRespaldoEsperado = DiarioAuthSupport.expectAdmin() ? 200 : 403;

    private final ScenarioBuilder escenarioSmoke = scenario("Smoke RBAC y Vistas Principales")
            .exec(DiarioAuthSupport.iniciarSesion(email, password))
            .pause(Duration.ofMillis(200))
            .exec(http("GET /").get("/").check(status().is(200)))
            .pause(Duration.ofMillis(200))
            .exec(http("GET /movimientos").get("/movimientos").check(status().is(200)))
            .pause(Duration.ofMillis(200))
            .exec(http("GET /graficas").get("/graficas").check(status().is(200)))
            .pause(Duration.ofMillis(200))
            .exec(
                    http("GET /api/graficas")
                            .get("/api/graficas?meses=6")
                            .header("Accept", "application/json")
                            .check(
                                    status().is(200),
                                    jsonPath("$.mes").exists(),
                                    jsonPath("$.gastoPorCategoria").exists()
                            )
            )
            .pause(Duration.ofMillis(200))
            .exec(http("GET /presupuestos").get("/presupuestos").check(status().is(200)))
            .pause(Duration.ofMillis(200))
            .exec(http("GET /tarjetas").get("/tarjetas").check(status().is(200)))
            .pause(Duration.ofMillis(200))
            .exec(http("GET /diario").get("/diario").check(status().is(200)))
            .pause(Duration.ofMillis(200))
            .exec(http("GET /recurrentes").get("/recurrentes").check(status().is(200)))
            .pause(Duration.ofMillis(200))
            .exec(
                    http("GET /respaldo (RBAC)")
                            .get("/respaldo")
                            .check(status().is(estadoRespaldoEsperado))
            )
            .pause(Duration.ofMillis(200))
            .exec(DiarioAuthSupport.cerrarSesion());

    {
        setUp(
                escenarioSmoke.injectOpen(atOnceUsers(1))
        ).protocols(DiarioAuthSupport.protocoloHttp())
                .assertions(
                        global().successfulRequests().percent().is(100.0),
                        global().responseTime().percentile(95.0).lt(800)
                );
    }
}
