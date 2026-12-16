# 🗄️ Flyway Review (Revisión e Integridad de Migraciones SQL) — `diario-financiero`

> Esta guía documenta cómo se auditan y validan las migraciones SQL de [`src/main/resources/db/migration/`](../../src/main/resources/db/migration/) (`V1`–`V6`) mediante **3 capas complementarias**: prueba automatizada en JUnit, perfil Maven `-Pflyway` (`flyway:info` / `flyway:validate`) y linting SQL estático con **SQLFluff**.

---

## 1. Arquitectura implementada

1. **Validación automática en cada `mvn test` / CI ([`FlywayMigrationReviewTest.java`](../../src/test/java/com/diariofinanciero/db/FlywayMigrationReviewTest.java)):**
   - **Convención y secuencia:** exige formato `V<numero>__<snake_case>.sql` sin huecos ni duplicados (`1..N`).
   - **Revisión estática de seguridad SQL:** bloquea operaciones destructivas sin guardia (`DROP TABLE`, `DROP DATABASE`, `TRUNCATE TABLE`, `DELETE FROM` sin `WHERE`) y prohíbe sembrar usuarios con contraseña dentro de migraciones (`INSERT INTO app_users`).
   - **Ejecución limpia + checksums + entregables visuales:** levanta una BD H2 en memoria desde cero, aplica todas las migraciones, verifica `flyway.validateWithResult()` (`MigrationState.SUCCESS` en todas) y genera automáticamente dos reportes listos para auditoría:
     - **HTML visual autocontenido:** `target/flyway-review/index.html` (tarjetas KPI, controles de auditoría, tabla de `V1`–`V6` con checksums CRC32 y duración).
     - **Markdown resumido:** `target/flyway-review/flyway-review.md`.
   - Complementa la regla `spring.jpa.hibernate.ddl-auto: validate` de [`application.yml`](../../src/main/resources/application.yml) en las pruebas JPA/Spring Boot.
2. **Perfil Maven opcional `-Pflyway` ([`pom.xml`](../../pom.xml)):**
   - Inactivo por defecto para no afectar compilación normal ni el SBOM CycloneDX.
   - Configura `org.flywaydb:flyway-maven-plugin` (`12.11.0`, misma versión que gestiona Spring Boot `4.2.0`) con el driver H2 (`2.5.252`) apuntando por defecto a `./data/diario-financiero;IFEXISTS=TRUE`.
3. **Configuración SQLFluff ([`.sqlfluff`](../../.sqlfluff)):**
   - Configura reglas base de estilo SQL (`dialect = ansi`, `indent_unit = space`, `tab_space_size = 4`, palabras clave en mayúsculas) compatibles con las migraciones H2 del proyecto.

> **Nota sobre Redgate `flyway check -code` / `-report`:** los comandos oficiales `flyway check -code` y `flyway check -report` (HTML de Redgate) requieren licencia **Flyway Enterprise**. En este proyecto se cubren gratis la revisión SQL estática y el reporte HTML visual mediante `FlywayMigrationReviewTest` + `SQLFluff`, y la integridad/checksums con **Flyway Community**.

---

## 2. Comandos de uso

### A. Revisión automática completa en Java/Maven (recomendada en local y CI)

**macOS / Linux:**

```zsh
./mvnw test -Dtest=FlywayMigrationReviewTest
```

**Windows PowerShell:**

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\mvnw.cmd test -Dtest=FlywayMigrationReviewTest

# Abrir el reporte HTML visual generado
Start-Process target\flyway-review\index.html
```

*(También se ejecuta automáticamente dentro de `./mvnw test` / `./mvnw.cmd test`, y en macOS puedes abrirlo con `open target/flyway-review/index.html`. Si quieres archivarlo fuera de `target/`, cópialo a `QA/flyway/`.)*

---

### B. Auditar estado e integridad contra la base de datos local (`-Pflyway`)

> [!IMPORTANT]
> Si vas a inspeccionar el archivo real `./data/diario-financiero.mv.db`, detén primero la aplicación para evitar bloqueo de archivo H2 (o pasa `-Dflyway.url="jdbc:h2:mem:flyway_cli_check;DB_CLOSE_DELAY=-1"` para probar en memoria).

**macOS / Linux (`zsh` / `bash`):**

```zsh
# Ver historial y estado (Applied / Pending / Missing) contra BD local
./mvnw -Pflyway flyway:info

# Validar checksums CRC32 entre scripts locales y flyway_schema_history
./mvnw -Pflyway flyway:validate
```

**Windows PowerShell:**

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"

# Ver historial y estado
.\mvnw.cmd -Pflyway flyway:info

# Validar checksums CRC32
.\mvnw.cmd -Pflyway flyway:validate
```

---

### C. Linting estático de SQL con SQLFluff (opcional, sin conexión a BD)

1. **Instalar SQLFluff:**
   - macOS: `brew install sqlfluff` (o `pip install sqlfluff`)
   - Windows PowerShell: `pip install sqlfluff`
2. **Analizar las migraciones:**

```zsh
sqlfluff lint src/main/resources/db/migration
```

---

## 3. Reglas de oro al crear una nueva migración (`V7__...`)

1. **Nunca modifiques una migración ya aplicada** (`V1`–`V6`): cambiaría su checksum CRC32 y `flyway:validate` bloqueará el arranque.
2. **Crea siempre un archivo nuevo** con el siguiente número consecutivo (`V7__descripcion_corta.sql`).
3. **Usa tipos monetarios exactos** (`DECIMAL(19, 2)`, nunca `FLOAT`/`DOUBLE`) y restricciones `CONSTRAINT ck_...` / `fk_...` explícitas como en [`V1__esquema_inicial.sql`](../../src/main/resources/db/migration/V1__esquema_inicial.sql).
4. **No metas credenciales ni usuarios reales en `db/migration/`** (para cuentas de prueba usa el perfil `qa` en [`QaSeedConfig.java`](../../src/main/java/com/diariofinanciero/config/QaSeedConfig.java)).
