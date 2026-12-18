package com.diariofinanciero.gatling;

import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Simulation;

import java.time.Duration;

import static io.gatling.javaapi.core.CoreDsl.*;
import static io.gatling.javaapi.http.HttpDsl.*;

/**
 * Simulación de carga progresiva en Gatling (modelo cerrado de usuarios concurrentes):
 * rampa de 0 a 5 usuarios (15s), subida a 10 usuarios (15s) y sostenimiento a 10 usuarios (30s).
 * Cada usuario inicia sesión una vez y recorre vistas SSR y /api/graficas en ciclo continuo.
 */
public class DiarioLoadSimulation extends Simulation {

    private final String email = DiarioAuthSupport.email();
    private final String password = DiarioAuthSupport.password();

    private final ScenarioBuilder escenarioCarga = scenario("Carga Navegación y API Gráficas")
            .exec(DiarioAuthSupport.iniciarSesion(email, password))
            .forever()
            .on(
                    exec(http("GET /").get("/").check(status().is(200)))
                            .pause(Duration.ofMillis(300))
                            .exec(http("GET /movimientos").get("/movimientos").check(status().is(200)))
                            .pause(Duration.ofMillis(300))
                            .exec(http("GET /presupuestos").get("/presupuestos").check(status().is(200)))
                            .pause(Duration.ofMillis(300))
                            .exec(http("GET /graficas").get("/graficas").check(status().is(200)))
                            .exec(
                                    http("GET /api/graficas")
                                            .get("/api/graficas?meses=6")
                                            .header("Accept", "application/json")
                                            .check(
                                                    status().is(200),
                                                    jsonPath("$.ingresosVsGastosMensual").exists()
                                            )
                            )
                            .pause(Duration.ofMillis(500))
            );

    {
        setUp(
                escenarioCarga.injectClosed(
                        rampConcurrentUsers(0).to(5).during(Duration.ofSeconds(15)),
                        rampConcurrentUsers(5).to(10).during(Duration.ofSeconds(15)),
                        constantConcurrentUsers(10).during(Duration.ofSeconds(30))
                )
        ).protocols(DiarioAuthSupport.protocoloHttp())
                .maxDuration(Duration.ofSeconds(65))
                .assertions(
                        global().successfulRequests().percent().gt(99.0),
                        global().responseTime().percentile(95.0).lt(500),
                        details("GET /api/graficas").responseTime().percentile(95.0).lt(250)
                );
    }
}
