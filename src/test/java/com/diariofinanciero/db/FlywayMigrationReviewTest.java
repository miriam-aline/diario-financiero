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
 * 3) Ejecución limpia desde cero sobre H2 en memoria y validación estricta de checksums.
 */
class FlywayMigrationReviewTest {

    private static final Path MIGRACIONES_DIR = Path.of("src/main/resources/db/migration");
    private static final Pattern PATRON_ARCHIVO = Pattern.compile("^V(\\d+)__([a-z0-9_]+)\\.sql$");
    private static final List<Pattern> PATRONES_PROHIBIDOS = List.of(
            Pattern.compile("\\bDROP\\s+TABLE\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\bDROP\\s+DATABASE\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\bTRUNCATE\\s+TABLE\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\bINSERT\\s+INTO\\s+app_users\\b", Pattern.CASE_INSENSITIVE)
    );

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
    @DisplayName("Flyway aplica todas las migraciones en limpio y valida checksums sin incidencias")
    void flywayMigraYValidaDesdeCero() throws IOException {
        int totalArchivos = listarMigraciones().size();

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
