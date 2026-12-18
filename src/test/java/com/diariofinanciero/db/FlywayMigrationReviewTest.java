package com.diariofinanciero.db;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.flywaydb.core.api.output.MigrateResult;
import org.flywaydb.core.api.output.ValidateResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Revisión automatizada (Flyway Review) de las migraciones SQL:
 * 1) Convención de nombres y secuencia sin huecos ni duplicados.
 * 2) Reglas básicas de revisión estática SQL (sin sentencias destructivas ni credenciales sembradas).
 * 3) Ejecución limpia desde cero sobre H2 en memoria, validación de checksums y generación de reportes HTML/Markdown.
 */
class FlywayMigrationReviewTest {

    private static final Path MIGRACIONES_DIR = Path.of("src/main/resources/db/migration");
    private static final Path REPORTE_DIR = Path.of("target/flyway-review");
    private static final Pattern PATRON_ARCHIVO = Pattern.compile("^V(\\d+)__([a-z0-9_]+)\\.sql$");
    private static final List<Pattern> PATRONES_PROHIBIDOS = List.of(
            Pattern.compile("\\bDROP\\s+TABLE\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\bDROP\\s+DATABASE\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\bTRUNCATE\\s+TABLE\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\bINSERT\\s+INTO\\s+app_users\\b", Pattern.CASE_INSENSITIVE)
    );

    private record ReglaRevision(String nombre, boolean aprobada, String detalle) {
    }

    @Test
    @DisplayName("Migraciones cumplen convención V<n>__<nombre>.sql y orden consecutivo sin huecos")
    void migracionesCumplenConvencionYSecuencia() throws IOException {
        List<Path> archivos = listarMigraciones();
        assertFalse(archivos.isEmpty(), "Debe existir al menos una migración Flyway");

        for (int i = 0; i < archivos.size(); i++) {
            String nombre = archivos.get(i).getFileName().toString();
            Matcher matcher = PATRON_ARCHIVO.matcher(nombre);
            assertTrue(matcher.matches(), "Nombre de migración inválido (usa V<n>__snake_case.sql): " + nombre);

            int versionEsperada = i + 1;
            int versionReal = Integer.parseInt(matcher.group(1));
            assertEquals(versionEsperada, versionReal,
                    "Se esperaba secuencia consecutiva V" + versionEsperada + " pero se encontró: " + nombre);
        }
    }

    @Test
    @DisplayName("Revisión estática SQL: sin sentencias destructivas ni usuarios con contraseña en migraciones")
    void migracionesSinPatronesPeligrosos() throws IOException {
        for (Path archivo : listarMigraciones()) {
            String contenido = Files.readString(archivo, StandardCharsets.UTF_8);
            String nombre = archivo.getFileName().toString();
            assertFalse(contenido.isBlank(), "Migración vacía: " + nombre);

            for (Pattern prohibido : PATRONES_PROHIBIDOS) {
                assertFalse(prohibido.matcher(contenido).find(),
                        "Patrón bloqueado en revisión SQL (" + prohibido.pattern() + ") dentro de " + nombre);
            }

            if (contenido.toUpperCase(Locale.ROOT).contains("DELETE FROM")) {
                assertTrue(contenido.toUpperCase(Locale.ROOT).contains("WHERE"),
                        "DELETE FROM sin cláusula WHERE en " + nombre);
            }
        }
    }

    @Test
    @DisplayName("Flyway aplica todas las migraciones en limpio, valida checksums y exporta reporte HTML/MD")
    void flywayMigraYValidaDesdeCero() throws IOException {
        List<Path> archivos = listarMigraciones();
        int totalArchivos = archivos.size();

        Flyway flyway = Flyway.configure()
                .dataSource("jdbc:h2:mem:flyway_review_test;DB_CLOSE_DELAY=-1", "sa", "")
                .locations("classpath:db/migration")
                .validateOnMigrate(true)
                .load();

        MigrateResult resultadoMigracion = flyway.migrate();
        assertEquals(totalArchivos, resultadoMigracion.migrationsExecuted,
                "Deben ejecutarse todas las migraciones detectadas en db/migration");

        ValidateResult resultadoValidacion = flyway.validateWithResult();
        assertTrue(resultadoValidacion.validationSuccessful,
                "Falló flyway validate: " + resultadoValidacion.getAllErrorMessages());

        MigrationInfo[] info = flyway.info().all();
        assertEquals(totalArchivos, info.length);
        for (MigrationInfo item : info) {
            assertEquals(MigrationState.SUCCESS, item.getState(),
                    "Migración en estado inesperado: " + item.getScript());
        }

        List<ReglaRevision> reglas = evaluarReglas(archivos, resultadoValidacion);
        generarReportes(info, reglas, resultadoMigracion, resultadoValidacion);
    }

    @Test
    @DisplayName("Migraciones V1..V6 son compatibles en modo PostgreSQL (H2 MODE=PostgreSQL)")
    void flywayCompatibleConModoPostgreSql() throws IOException {
        int totalArchivos = listarMigraciones().size();

        Flyway flywayPg = Flyway.configure()
                .dataSource(
                        "jdbc:h2:mem:flyway_pg_compat;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
                        "sa",
                        ""
                )
                .locations("classpath:db/migration")
                .validateOnMigrate(true)
                .load();

        MigrateResult resultado = flywayPg.migrate();
        assertEquals(totalArchivos, resultado.migrationsExecuted);
        assertTrue(flywayPg.validateWithResult().validationSuccessful);
    }

    private List<ReglaRevision> evaluarReglas(List<Path> archivos, ValidateResult validacion) throws IOException {
        boolean nombresOk = true;
        boolean sqlSeguro = true;

        for (int i = 0; i < archivos.size(); i++) {
            String nombre = archivos.get(i).getFileName().toString();
            Matcher matcher = PATRON_ARCHIVO.matcher(nombre);
            if (!matcher.matches() || Integer.parseInt(matcher.group(1)) != i + 1) {
                nombresOk = false;
            }
            String sql = Files.readString(archivos.get(i), StandardCharsets.UTF_8);
            for (Pattern prohibido : PATRONES_PROHIBIDOS) {
                if (prohibido.matcher(sql).find()) {
                    sqlSeguro = false;
                }
            }
            if (sql.toUpperCase(Locale.ROOT).contains("DELETE FROM")
                    && !sql.toUpperCase(Locale.ROOT).contains("WHERE")) {
                sqlSeguro = false;
            }
        }

        return List.of(
                new ReglaRevision("Convención V<n>__snake_case.sql y secuencia sin huecos", nombresOk,
                        archivos.size() + " archivos verificados (V1..V" + archivos.size() + ")"),
                new ReglaRevision("Revisión estática SQL (sin DROP/TRUNCATE/DELETE sin WHERE ni credenciales)", sqlSeguro,
                        "Sin sentencias destructivas ni siembra de contraseñas"),
                new ReglaRevision("Validación de integridad y checksums CRC32 (Flyway validate)",
                        validacion.validationSuccessful,
                        validacion.validationSuccessful ? "Checksums y esquema consistentes" : validacion.getAllErrorMessages())
        );
    }

    private void generarReportes(
            MigrationInfo[] migraciones,
            List<ReglaRevision> reglas,
            MigrateResult migracion,
            ValidateResult validacion
    ) throws IOException {
        Files.createDirectories(REPORTE_DIR);
        Files.writeString(REPORTE_DIR.resolve("flyway-review.md"),
                construirMarkdown(migraciones, reglas, migracion, validacion), StandardCharsets.UTF_8);
        Files.writeString(REPORTE_DIR.resolve("index.html"),
                construirHtml(migraciones, reglas, migracion, validacion), StandardCharsets.UTF_8);
    }

    private String construirMarkdown(
            MigrationInfo[] migraciones,
            List<ReglaRevision> reglas,
            MigrateResult migracion,
            ValidateResult validacion
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Flyway Review — Diario Financiero\n\n");
        sb.append("- **Estado general:** ").append(validacion.validationSuccessful ? "APROBADO" : "CON ERRORES").append('\n');
        sb.append("- **Versión objetivo de esquema:** `v").append(migracion.targetSchemaVersion).append("`\n");
        sb.append("- **Migraciones ejecutadas y validadas:** ").append(migraciones.length).append('\n');
        sb.append("- **Motor probado:** H2 en memoria (`flyway_review_test`)\n\n");

        sb.append("## Controles de auditoría\n\n");
        sb.append("| Regla | Estado | Detalle |\n|---|---|---|\n");
        for (ReglaRevision r : reglas) {
            sb.append("| ").append(r.nombre())
                    .append(" | ").append(r.aprobada() ? "PASS" : "FAIL")
                    .append(" | ").append(r.detalle()).append(" |\n");
        }

        sb.append("\n## Inventario de migraciones\n\n");
        sb.append("| Versión | Descripción | Script | Checksum CRC32 | Duración (ms) | Estado |\n");
        sb.append("|---|---|---|---|---|---|\n");
        for (MigrationInfo m : migraciones) {
            sb.append("| V").append(m.getVersion().getVersion())
                    .append(" | ").append(m.getDescription())
                    .append(" | `").append(m.getScript()).append('`')
                    .append(" | `").append(m.getChecksum()).append('`')
                    .append(" | ").append(m.getExecutionTime())
                    .append(" | ").append(m.getState().getDisplayName()).append(" |\n");
        }
        return sb.toString();
    }

    private String construirHtml(
            MigrationInfo[] migraciones,
            List<ReglaRevision> reglas,
            MigrateResult migracion,
            ValidateResult validacion
    ) {
        long tiempoTotalMs = 0;
        StringBuilder filasMigraciones = new StringBuilder();
        for (MigrationInfo m : migraciones) {
            tiempoTotalMs += Math.max(0, m.getExecutionTime());
            boolean ok = m.getState() == MigrationState.SUCCESS;
            filasMigraciones.append("<tr>")
                    .append("<td><strong>V").append(escaparHtml(m.getVersion().getVersion())).append("</strong></td>")
                    .append("<td>").append(escaparHtml(m.getDescription())).append("</td>")
                    .append("<td><code>").append(escaparHtml(m.getScript())).append("</code></td>")
                    .append("<td><code>").append(escaparHtml(String.valueOf(m.getChecksum()))).append("</code></td>")
                    .append("<td>").append(m.getExecutionTime()).append(" ms</td>")
                    .append("<td><span class=\"badge ").append(ok ? "badge-ok" : "badge-ko").append("\">")
                    .append(escaparHtml(m.getState().getDisplayName())).append("</span></td>")
                    .append("</tr>\n");
        }

        StringBuilder filasReglas = new StringBuilder();
        for (ReglaRevision r : reglas) {
            filasReglas.append("<tr>")
                    .append("<td>").append(escaparHtml(r.nombre())).append("</td>")
                    .append("<td><span class=\"badge ").append(r.aprobada() ? "badge-ok" : "badge-ko").append("\">")
                    .append(r.aprobada() ? "PASS" : "FAIL").append("</span></td>")
                    .append("<td>").append(escaparHtml(r.detalle())).append("</td>")
                    .append("</tr>\n");
        }

        String estadoBadge = validacion.validationSuccessful
                ? "<span class=\"badge badge-ok\">APROBADO</span>"
                : "<span class=\"badge badge-ko\">CON FALLOS</span>";

        return """
                <!DOCTYPE html>
                <html lang="es">
                <head>
                    <meta charset="UTF-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1.0">
                    <title>Flyway Review · Diario Financiero</title>
                    <style>
                        :root {
                            --bg: #faf7fc; --surface: #ffffff; --border: #e9dff5;
                            --text: #221333; --muted: #6b5882; --brand: #7e22ce;
                            --ok-bg: #d1fae5; --ok-fg: #065f46;
                            --ko-bg: #ffe4e6; --ko-fg: #9f1239;
                        }
                        * { box-sizing: border-box; }
                        body {
                            margin: 0; padding: 32px 20px; background: var(--bg); color: var(--text);
                            font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Inter, sans-serif;
                        }
                        .wrap { max-width: 1020px; margin: 0 auto; }
                        .hero {
                            background: linear-gradient(135deg, #241436 0%, #5b21b6 100%);
                            color: #ffffff; border-radius: 18px; padding: 26px 28px; margin-bottom: 20px;
                            display: flex; justify-content: space-between; align-items: center; gap: 16px; flex-wrap: wrap;
                        }
                        .hero h1 { margin: 0 0 6px; font-size: 1.5rem; }
                        .hero p { margin: 0; opacity: 0.86; font-size: 0.94rem; }
                        .kpis { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 14px; margin-bottom: 20px; }
                        .kpi {
                            background: var(--surface); border: 1px solid var(--border); border-radius: 14px; padding: 16px 18px;
                        }
                        .kpi-label { font-size: 0.78rem; text-transform: uppercase; letter-spacing: .04em; color: var(--muted); }
                        .kpi-val { font-size: 1.45rem; font-weight: 700; margin-top: 4px; color: var(--brand); }
                        .card {
                            background: var(--surface); border: 1px solid var(--border); border-radius: 16px;
                            padding: 20px 22px; margin-bottom: 18px; box-shadow: 0 4px 16px rgba(88, 28, 135, 0.05);
                        }
                        .card h2 { margin: 0 0 14px; font-size: 1.1rem; }
                        table { width: 100%; border-collapse: collapse; font-size: 0.92rem; }
                        th, td { text-align: left; padding: 10px 12px; border-bottom: 1px solid var(--border); }
                        th { font-size: 0.78rem; text-transform: uppercase; letter-spacing: .03em; color: var(--muted); }
                        tr:last-child td { border-bottom: none; }
                        code { background: #f4eefc; padding: 2px 6px; border-radius: 6px; font-size: 0.85em; }
                        .badge { display: inline-block; padding: 3px 10px; border-radius: 999px; font-size: 0.78rem; font-weight: 700; }
                        .badge-ok { background: var(--ok-bg); color: var(--ok-fg); }
                        .badge-ko { background: var(--ko-bg); color: var(--ko-fg); }
                        .foot { text-align: center; color: var(--muted); font-size: 0.82rem; margin-top: 12px; }
                    </style>
                </head>
                <body>
                <div class="wrap">
                    <header class="hero">
                        <div>
                            <h1>Flyway Review · Diario Financiero</h1>
                            <p>Auditoría automatizada de migraciones SQL, secuencia, reglas estáticas y checksums CRC32</p>
                        </div>
                        <div>{{ESTADO_BADGE}}</div>
                    </header>

                    <section class="kpis">
                        <div class="kpi"><div class="kpi-label">Versión de esquema</div><div class="kpi-val">v{{TARGET_VERSION}}</div></div>
                        <div class="kpi"><div class="kpi-label">Migraciones validadas</div><div class="kpi-val">{{MIGRACIONES_OK}} / {{MIGRACIONES_TOTAL}}</div></div>
                        <div class="kpi"><div class="kpi-label">Reglas aprobadas</div><div class="kpi-val">{{REGLAS_OK}} / {{REGLAS_TOTAL}}</div></div>
                        <div class="kpi"><div class="kpi-label">Tiempo total SQL</div><div class="kpi-val">{{TIEMPO_TOTAL}} ms</div></div>
                    </section>

                    <section class="card">
                        <h2>Controles de auditoría</h2>
                        <table>
                            <thead><tr><th>Control</th><th>Resultado</th><th>Detalle</th></tr></thead>
                            <tbody>{{FILAS_REGLAS}}</tbody>
                        </table>
                    </section>

                    <section class="card">
                        <h2>Inventario de migraciones</h2>
                        <table>
                            <thead><tr><th>Versión</th><th>Descripción</th><th>Script</th><th>Checksum CRC32</th><th>Duración</th><th>Estado</th></tr></thead>
                            <tbody>{{FILAS_MIGRACIONES}}</tbody>
                        </table>
                    </section>

                    <p class="foot">Generado automáticamente por FlywayMigrationReviewTest · Base validada en H2 en memoria</p>
                </div>
                </body>
                </html>
                """
                .replace("{{ESTADO_BADGE}}", estadoBadge)
                .replace("{{TARGET_VERSION}}", escaparHtml(migracion.targetSchemaVersion))
                .replace("{{MIGRACIONES_OK}}", String.valueOf(migraciones.length))
                .replace("{{MIGRACIONES_TOTAL}}", String.valueOf(migraciones.length))
                .replace("{{REGLAS_OK}}", String.valueOf(reglas.stream().filter(ReglaRevision::aprobada).count()))
                .replace("{{REGLAS_TOTAL}}", String.valueOf(reglas.size()))
                .replace("{{TIEMPO_TOTAL}}", String.valueOf(tiempoTotalMs))
                .replace("{{FILAS_REGLAS}}", filasReglas.toString())
                .replace("{{FILAS_MIGRACIONES}}", filasMigraciones.toString());
    }

    private String escaparHtml(String texto) {
        if (texto == null) {
            return "";
        }
        return texto
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private List<Path> listarMigraciones() throws IOException {
        try (var stream = Files.list(MIGRACIONES_DIR)) {
            return stream
                    .filter(Files::isRegularFile)
                    .sorted(Comparator.comparingInt(this::extraerNumeroVersion))
                    .toList();
        }
    }

    private int extraerNumeroVersion(Path path) {
        Matcher matcher = PATRON_ARCHIVO.matcher(path.getFileName().toString());
        return matcher.matches() ? Integer.parseInt(matcher.group(1)) : Integer.MAX_VALUE;
    }
}
