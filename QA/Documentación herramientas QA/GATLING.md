# 🚀 Pruebas de Carga y Auditoría con Gatling — `diario-financiero`

> Esta guía documenta la integración opcional de **Gatling (`3.16.0`)** en Java dentro de [`pom.xml`](../../pom.xml) (perfil `-Pgatling`), cómo ejecutar las simulaciones en **macOS** y **Windows**, dónde consultar los reportes HTML y qué aporta frente a **k6** en una auditoría.

---

## 1. Diseño en Maven (aislamiento de CI y SBOM)

La integración se configuró mediante un **perfil Maven opcional (`<id>gatling</id>`)** inactivo por defecto:

- **Cuando ejecutas `./mvnw test` o `./mvnw verify`:** Maven **no** incluye dependencias de Gatling ni compila `src/gatling/java`, manteniendo intactos `ArquitecturaTest`, JaCoCo, SpotBugs/FindSecBugs y el SBOM CycloneDX.
- **Cuando ejecutas con `-Pgatling`:** `build-helper-maven-plugin` agrega [`src/gatling/java`](../../src/gatling/java/com/diariofinanciero/gatling/) como fuente de pruebas y `gatling-maven-plugin` ejecuta la simulación elegida generando el reporte HTML en `target/gatling/`.

---

## 2. Simulaciones incluidas

En [`src/gatling/java/com/diariofinanciero/gatling/`](../../src/gatling/java/com/diariofinanciero/gatling/):

- [`DiarioAuthSupport.java`](../../src/gatling/java/com/diariofinanciero/gatling/DiarioAuthSupport.java): helper compartido que lee `BASE_URL`, `QA_USER_EMAIL`, `QA_USER_PASSWORD` y `EXPECT_ADMIN` desde propiedades JVM (`-D...`) o variables de entorno (sin contraseñas en código), extrae `_csrf` con selector CSS de `GET /login`, autentica con `POST /login` y cierra sesión con `POST /logout`.
- [`DiarioSmokeSimulation.java`](../../src/gatling/java/com/diariofinanciero/gatling/DiarioSmokeSimulation.java): equivalente a [`QA/k6/smoke.js`](../k6/smoke.js) (`1` usuario virtual, login CSRF, vistas SSR principales, `GET /api/graficas?meses=6`, validación RBAC en `GET /respaldo` y logout). Exige `100 %` de éxito y `p(95) < 800 ms`.
- [`DiarioLoadSimulation.java`](../../src/gatling/java/com/diariofinanciero/gatling/DiarioLoadSimulation.java): equivalente a [`QA/k6/load-test.js`](../k6/load-test.js) (modelo cerrado: `0 → 5` usuarios en `15s`, `5 → 10` en `15s`, `10` usuarios sostenidos `30s`, con sesión reutilizada por usuario virtual). Exige `> 99 %` de éxito, `p(95) < 500 ms` global y `p(95) < 250 ms` específico en `GET /api/graficas`.

---

## 3. Cómo ejecutarlo

> Requiere únicamente **Java 21** y `./mvnw` (no necesitas instalar herramientas externas).

### Paso 1: Arrancar la aplicación en perfil `qa` (Terminal 1)

**macOS / Linux (`zsh` / `bash`):**

```zsh
SPRING_PROFILES_ACTIVE=qa \
QA_ADMIN_PASSWORD="QaAdmin_ChangeMe123!" \
QA_USER_PASSWORD="QaUser_ChangeMe123!" \
QA_AUDITOR_PASSWORD="QaAudit_ChangeMe123!" \
./mvnw spring-boot:run
```

**Windows PowerShell:**

```powershell
$env:SPRING_PROFILES_ACTIVE = "qa"
$env:QA_ADMIN_PASSWORD = "QaAdmin_ChangeMe123!"
$env:QA_USER_PASSWORD = "QaUser_ChangeMe123!"
$env:QA_AUDITOR_PASSWORD = "QaAudit_ChangeMe123!"
.\mvnw.cmd spring-boot:run
```

### Paso 2: Ejecutar simulación Smoke o Carga (Terminal 2)

#### Simulación Smoke (`DiarioSmokeSimulation`)

**macOS / Linux:**

```zsh
QA_USER_PASSWORD="QaUser_ChangeMe123!" \
./mvnw -Pgatling test-compile gatling:test
```

**Windows PowerShell:**

```powershell
$env:QA_USER_PASSWORD = "QaUser_ChangeMe123!"
.\mvnw.cmd -Pgatling test-compile gatling:test
```

*(Para probar con `ADMIN`: agrega `QA_USER_EMAIL="admin@diario.qa"`, `QA_USER_PASSWORD="QaAdmin_ChangeMe123!"` y `EXPECT_ADMIN=true`.)*

#### Simulación de Carga (`DiarioLoadSimulation`)

**macOS / Linux:**

```zsh
QA_USER_PASSWORD="QaUser_ChangeMe123!" \
./mvnw -Pgatling test-compile gatling:test \
  -Dgatling.simulationClass=com.diariofinanciero.gatling.DiarioLoadSimulation
```

**Windows PowerShell:**

```powershell
$env:QA_USER_PASSWORD = "QaUser_ChangeMe123!"
.\mvnw.cmd -Pgatling test-compile gatling:test `
  "-Dgatling.simulationClass=com.diariofinanciero.gatling.DiarioLoadSimulation"
```

### Paso 3: Abrir el reporte visual de auditoría

Al finalizar, Gatling imprime la ruta exacta del reporte HTML, por ejemplo:

`target/gatling/diarioloadsimulation-<timestamp>/index.html`

Ábrelo directamente en tu navegador para inspeccionar percentiles (`p50`, `p75`, `p95`, `p99`), distribución de tiempos de respuesta, peticiones por segundo y errores por cada endpoint.

---

## 4. Comparativa práctica para auditar: k6 vs Gatling

| Dimensión de auditoría | k6 ([`QA/k6/`](../k6/)) | Gatling ([`src/gatling/java/`](../../src/gatling/java/com/diariofinanciero/gatling/)) |
|---|---|---|
| **Evidencia visual para entregables** | Resumen numérico en consola + JSON (`--summary-export`) | **Reporte HTML interactivo completo** (`index.html`) con gráficas por endpoint |
| **Aserciones automáticas (pass/fail)** | `thresholds` globales y por etiqueta (`tipo:vista`, `tipo:api`) | `assertions` por percentil global y por petición (`details("GET /api/graficas")`) |
| **Integración con proyecto Java** | Binario CLI externo (`brew`/`winget`), sin Maven | Nativo en Maven (`-Pgatling`) y Java 21 |
| **Velocidad en CI (GitHub Actions)** | Muy rápida y liviana (~MB en runner, sin JVM extra) | Más pesada en compilación/dependencias JVM |
| **Recomendación de uso conjunto** | **k6** para validación ágil y automatización continua en CI | **Gatling** cuando necesites generar **evidencia gráfica auditable** en HTML |
