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
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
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
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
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
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:QA_USER_PASSWORD = "QaUser_ChangeMe123!"
.\mvnw.cmd -Pgatling test-compile gatling:test `
  "-Dgatling.simulationClass=com.diariofinanciero.gatling.DiarioLoadSimulation"
```

### Paso 3: Abrir y archivar el reporte visual de auditoría

Al finalizar, Gatling imprime la ruta exacta del reporte HTML, por ejemplo:

`target/gatling/diarioloadsimulation-<timestamp>/index.html`

Para abrir el último reporte generado automáticamente y opcionalmente copiarlo como entregable a `QA/gatling/reporte/`:

**macOS (`zsh`):**

```zsh
open "$(ls -dt target/gatling/*/index.html | head -n 1)"
```

**Windows PowerShell:**

```powershell
$ultimo = Get-ChildItem target\gatling -Directory | Sort-Object LastWriteTime -Descending | Select-Object -First 1
Start-Process "$($ultimo.FullName)\index.html"

# Opcional: copiar carpeta autocontenida como entregable fuera de target/
New-Item -ItemType Directory -Force QA\gatling\reporte | Out-Null
Copy-Item "$($ultimo.FullName)\*" QA\gatling\reporte\ -Recurse -Force
```

---

## 4. Comparativa práctica para auditar: k6 vs Gatling

| Dimensión de auditoría | k6 ([`QA/k6/`](../k6/)) | Gatling ([`src/gatling/java/`](../../src/gatling/java/com/diariofinanciero/gatling/)) |
|---|---|---|
| **Evidencia visual para entregables** | Resumen numérico en consola + JSON (`--summary-export`) | **Reporte HTML interactivo completo** (`index.html`) con gráficas por endpoint |
| **Aserciones automáticas (pass/fail)** | `thresholds` globales y por etiqueta (`tipo:vista`, `tipo:api`) | `assertions` por percentil global y por petición (`details("GET /api/graficas")`) |
| **Integración con proyecto Java** | Binario CLI externo (`brew`/`winget`), sin Maven | Nativo en Maven (`-Pgatling`) y Java 21 |
| **Velocidad en CI (GitHub Actions)** | Muy rápida y liviana (~MB en runner, sin JVM extra) | Más pesada en compilación/dependencias JVM |
| **Recomendación de uso conjunto** | **k6** para validación ágil y automatización continua en CI | **Gatling** cuando necesites generar **evidencia gráfica auditable** en HTML |

---

## 5. Cómo leer e interpretar el reporte en auditoría

- **`OK` vs `KO` (`% KO`):** `OK` son peticiones exitosas dentro del contrato esperado (incluyendo `403` esperado en `GET /respaldo` para roles no `ADMIN`); `KO` indica errores reales o aserciones fallidas.
- **`Cnt/s` (*Throughput*):** peticiones por segundo procesadas por el servidor.
- **`50th pct` (`p50` / mediana) vs `Mean` (promedio):** `p50` representa la experiencia típica sin distorsión por valores extremos aislados.
- **`95th pct` (`p95`) y `99th pct` (`p99`):** el `95 %` (o `99 %`) de las peticiones respondieron en ese tiempo o menos; es la métrica estándar para definir SLAs.
- **`Std Dev`:** estabilidad de los tiempos (menor desviación = comportamiento más uniforme).
- **Arranque en frío (*Cold Start*) vs En caliente (*Warm-up*):** la 1.ª petición tras arrancar (`GET /login`) suele tardar más por inicialización de Tomcat, Hibernate y compilación Thymeleaf (`spring.thymeleaf.cache: false` en desarrollo), estabilizándose desde la 2.ª corrida.
- **Costo intencional de `BCrypt` en `POST /login`:** la autenticación es deliberadamente más lenta por seguridad contra fuerza bruta; por eso las pruebas de carga inician sesión **una vez por usuario virtual** y reutilizan la sesión (`JSESSIONID`).
