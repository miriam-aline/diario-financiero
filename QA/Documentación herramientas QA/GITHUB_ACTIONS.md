# ⚙️ Arquitectura y Diseño de Flujos de GitHub Actions — `diario-financiero`

> Este documento describe cómo funcionan, cómo se activan y cómo están diseñados los flujos de **CI/CD, QA y seguridad** configurados en [`.github/workflows/`](../../.github/workflows/).  
> Para guías específicas de herramientas consulta [`TESTING.md`](../TESTING.md), [`CYCLONEDX.md`](./CYCLONEDX.md), [`JACOCO.md`](./JACOCO.md) y [`QA/openapi/README.md`](../openapi/README.md).

---

## Índice

1. [Mapa general de workflows](#1-mapa-general-de-workflows)
2. [Principios transversales de diseño](#2-principios-transversales-de-diseño)
3. [Detalle por workflow](#3-detalle-por-workflow)
   - [3.1 `ci.yml` — Compilación, pruebas, arquitectura, cobertura, SBOM y análisis estático](#31-ciyml--compilación-pruebas-arquitectura-cobertura-sbom-y-análisis-estático)
   - [3.2 `openapi-diff.yml` — Validación de contrato OpenAPI y detección de cambios incompatibles](#32-openapi-diffyml--validación-de-contrato-openapi-y-detección-de-cambios-incompatibles)
   - [3.3 `dependencias.yml` — Vulnerabilidades en dependencias y licencias](#33-dependenciasyml--vulnerabilidades-en-dependencias-y-licencias)
   - [3.4 `gitleaks.yml` — Detección de secretos en el historial](#34-gitleaksyml--detección-de-secretos-en-el-historial)
   - [3.5 `semgrep.yml` — Análisis estático de seguridad (SAST)](#35-semgrepyml--análisis-estático-de-seguridad-sast)
   - [3.6 `rbac-newman.yml` — Validación RBAC y CSRF con Postman/Newman](#36-rbac-newmanyml--validación-rbac-y-csrf-con-postmannewman)
   - [3.7 `calidad-frontend.yml` — ESLint y Prettier en recursos estáticos](#37-calidad-frontendyml--eslint-y-prettier-en-recursos-estáticos)
   - [3.8 `k8s-audit.yml` — Validación YAML y seguridad Kubernetes (yamllint + Checkov)](#38-k8s-audityml--validación-yaml-y-seguridad-kubernetes-yamllint--checkov)
4. [Secretos requeridos en GitHub](#4-secretos-requeridos-en-github)
5. [Observaciones técnicas y mantenimiento](#5-observaciones-técnicas-y-mantenimiento)

---

## 1. Mapa general de workflows

El repositorio cuenta con **8 workflows independientes**, separados por responsabilidad para mantener ejecuciones rápidas, aislar secretos y permitir reintentos o ejecuciones manuales selectivas:

| Archivo | Nombre | Disparadores (`on`) | Permisos | Concurrencia | Artefactos generados |
|---|---|---|---|---|---|
| [`ci.yml`](../../.github/workflows/ci.yml) | `ci` | `pull_request`, `workflow_dispatch` | `contents: read` | Sí | `cyclonedx-sbom`, `jacoco-report`, `reportes-ci` |
| [`openapi-diff.yml`](../../.github/workflows/openapi-diff.yml) | `openapi-diff` | `pull_request` (`main`), `workflow_dispatch` | `contents: read` | Sí | `openapi-qa-reports` (retención: 30 días) |
| [`rbac-newman.yml`](../../.github/workflows/rbac-newman.yml) | `rbac-newman` | `pull_request` (`main`), `workflow_dispatch` | `contents: read` | Sí | `rbac-newman-report` (retención: 30 días) |
| [`calidad-frontend.yml`](../../.github/workflows/calidad-frontend.yml) | `calidad-frontend` | `pull_request`, `workflow_dispatch` | `contents: read` | Sí | Logs de ESLint y Prettier |
| [`k8s-audit.yml`](../../.github/workflows/k8s-audit.yml) | `k8s-audit` | `pull_request`, `workflow_dispatch` | `contents: read` | Sí | `k8s-audit-report` (retención: 30 días) |
| [`dependencias.yml`](../../.github/workflows/dependencias.yml) | `dependencias` | `schedule` (`0 12 * * 1`), `workflow_dispatch` | `contents: read` | Sí | `dependency-check-report` |
| [`gitleaks.yml`](../../.github/workflows/gitleaks.yml) | `gitleaks` | `pull_request`, `workflow_dispatch` | `contents: read` | No | Resumen en Security/Logs de GitHub |
| [`semgrep.yml`](../../.github/workflows/semgrep.yml) | `semgrep` | `pull_request`, `workflow_dispatch` | `contents: read` | No | Resultados enviados a Semgrep / Logs |

```mermaid
flowchart TD
    EV["Eventos GitHub (PR / cron / manual)"]

    EV -->|"PR, manual"| CI["ci.yml (Tests, ArchUnit, JaCoCo, CycloneDX, SpotBugs/FSB, jdeps)"]
    EV -->|"PR a main, manual"| OAS["openapi-diff.yml (SpringDoc /v3/api-docs + OASDiff v1.43.0)"]
    EV -->|"PR a main, manual"| RBAC["rbac-newman.yml (Spring profile qa + Newman v6.2.3)"]
    EV -->|"PR, manual"| FE["calidad-frontend.yml (ESLint + Prettier)"]
    EV -->|"PR, manual"| K8S["k8s-audit.yml (yamllint + Checkov)"]
    EV -->|"PR, manual"| GIT["gitleaks.yml (Escaneo de secretos en historial)"]
    EV -->|"PR, manual"| SEM["semgrep.yml (SAST con Semgrep CI)"]
    EV -->|"Lunes 12:00 UTC, manual"| DEP["dependencias.yml (OWASP Dependency-Check + FOSSA)"]

    CI --> ART1["Artefactos: cyclonedx-sbom, jacoco-report, reportes-ci"]
    OAS --> ART2["Artefacto: openapi-qa-reports (30 dias)"]
    RBAC --> ART4["Artefacto: rbac-newman-report (30 dias)"]
    K8S --> ART5["Artefacto: k8s-audit-report (30 dias)"]
    DEP --> ART3["Artefacto: dependency-check-report"]
```

---

## 2. Principios transversales de diseño

1. **Mínimo privilegio (`permissions: contents: read`):**  
   Todos los workflows restringen explícitamente el `GITHUB_TOKEN` a lectura de contenido; ninguno modifica ni hace *push* automático al repositorio.
2. **Cancelación de ejecuciones obsoletas (`concurrency`):**  
   `ci.yml`, `openapi-diff.yml`, `rbac-newman.yml`, `calidad-frontend.yml` y `dependencias.yml` usan `group: ${{ github.workflow }}-${{ github.ref }}` con `cancel-in-progress: true` para cancelar corridas previas de la misma rama cuando llega un nuevo commit.
3. **Evidencias preservadas incluso ante fallos (`if: always()`):**  
   Los pasos de empaquetado de reportes y subida de artefactos corren con `if: always()`, garantizando diagnóstico completo aunque un *gate* falle.
4. **Separación por cadencia y costo:**  
   Las comprobaciones rápidas (pruebas unitarias, SAST, secretos, contrato OpenAPI, RBAC Newman y lint frontend) corren por evento de `pull_request` (y manualmente con `workflow_dispatch`), sin dispararse en `push`, mientras que la consulta pesada a NVD y licencias (`dependencias.yml`) corre semanalmente por `schedule`.
5. **Entorno Java homogéneo:**  
   Todos los flujos Maven configuran **Temurin Java 21** con caché de `~/.m2` mediante `actions/setup-java@v4` y ejecutan Maven en modo no interactivo (`mvn -B`).

---

## 3. Detalle por workflow

### 3.1 `ci.yml` — Compilación, pruebas, arquitectura, cobertura, SBOM y análisis estático

- **Archivo:** [`.github/workflows/ci.yml`](../../.github/workflows/ci.yml)
- **Runner:** `ubuntu-latest` (`job: build-test`)

#### Flujo de ejecución

1. **Checkout y Java 21:** Descarga el repositorio (`actions/checkout@v4`) y configura Temurin JDK 21 con caché de Maven.
2. **Gate principal (`mvn -B verify`, `id: verify`, `continue-on-error: true`):**  
   Ejecuta todo el ciclo Maven definido en [`pom.xml`](../../pom.xml):
   - Compilación Java 21.
   - Pruebas JUnit 5 y reglas de arquitectura ([`ArquitecturaTest.java`](../../src/test/java/com/diariofinanciero/ArquitecturaTest.java)).
   - Instrumentación y reporte de cobertura **JaCoCo** (`0.8.12`).
   - Generación de SBOM **CycloneDX** en `package`.
   - Análisis estático **SpotBugs (`4.8.6.0`) + FindSecBugs (`1.13.0`)** en `verify`.
   - Usa `continue-on-error: true` para que, aun si `verify` falla, se generen y publiquen los reportes HTML/XML antes de marcar el job como fallido.
3. **Generación y verificación explícita del SBOM:**  
   Ejecuta `org.cyclonedx:cyclonedx-maven-plugin:2.9.1:makeAggregateBom` hacia `target/bom.json` y `target/bom.xml`, y los publica como artefacto `cyclonedx-sbom` (`if-no-files-found: error`).
4. **Cobertura JaCoCo y SpotBugs HTML:**  
   Comprueba `target/jacoco.exec` y `target/site/jacoco/`, publica `jacoco-report` y genera adicionalmente el HTML de SpotBugs (`-Dspotbugs.htmlOutput=true`).
5. **Análisis modular con `jdeps`:**  
   Ejecuta `jdeps --ignore-missing-deps -verbose:class target/classes > reporte/jdeps.txt` para dejar trazabilidad de dependencias entre clases/paquetes del JDK.
6. **Publicación consolidada y gate final:**  
   Sube `reportes-ci` (JaCoCo, `bom.*`, `spotbugsXml.xml`, `spotbugs.html`, `reporte/`) y finalmente ejecuta `exit 1` si `steps.verify.outcome == 'failure'`.

---

### 3.2 `openapi-diff.yml` — Validación de contrato OpenAPI y detección de cambios incompatibles

- **Archivo:** [`.github/workflows/openapi-diff.yml`](../../.github/workflows/openapi-diff.yml)
- **Runner:** `ubuntu-latest` (`job: openapi-contract`)
- **Disparadores:** `pull_request` dirigido a `main` y `workflow_dispatch`.

#### Decisiones de seguridad y diseño

- **Sin desactivar Spring Security ni CSRF:**  
  [`SecurityConfig.java`](../../src/main/java/com/diariofinanciero/security/SecurityConfig.java) protege `/v3/api-docs` y exige sesión autenticada. El workflow no abre `/v3/api-docs` al público ni deshabilita CSRF; en su lugar, arranca la aplicación en loopback (`127.0.0.1:18080`) con BD en memoria y realiza el flujo real de registro + inicio de sesión extrayendo el token `_csrf`.
- **Deshabilitado por defecto en producción:**  
  En [`application.yml`](../../src/main/resources/application.yml), `springdoc.api-docs.enabled` depende de `SPRINGDOC_API_DOCS_ENABLED:false`, activándose solo durante la extracción en CI. Además, `springdoc.paths-to-match: /api/**` limita la documentación a endpoints REST bajo `/api/**` (actualmente `GET /api/graficas`), excluyendo vistas Thymeleaf y rutas de autenticación.
- **Cadena de suministro fijada:**  
  El binario `oasdiff v1.43.0` se descarga desde GitHub Releases y se valida obligatoriamente contra su hash `SHA256` (`bbea2c3c...`) antes de ejecutarse.
- **Sin BD TCP expuesta ni datos persistentes:**  
  Arranca con `SPRING_DATASOURCE_URL="jdbc:h2:mem:diario_ci;DB_CLOSE_DELAY=-1"` para evitar el servidor TCP automático (`AUTO_SERVER=TRUE`) de H2 y garantizar aislamiento total.

#### Secuencia del pipeline

```mermaid
sequenceDiagram
    participant GH as GitHub Actions
    participant GIT as Base Branch (main)
    participant APP as App Candidata (127.0.0.1:18080)
    participant OAS as OASDiff v1.43.0

    GH->>GH: checkout (fetch-depth: 0) + setup-java 21
    GH->>GH: mvn -B test (continue-on-error) + mvn -B -DskipTests package
    GH->>GH: Instalar oasdiff v1.43.0 + verificar SHA256
    GH->>GIT: Obtener origin/<base>:QA/openapi/openapi.json
    GH->>APP: java -jar target/*.jar (H2 mem, SPRINGDOC_API_DOCS_ENABLED=true)
    GH->>APP: Esperar GET /login -> 200
    GH->>APP: Verificar GET /v3/api-docs sin sesión != 200
    GH->>APP: POST /register + POST /login (con cookies y _csrf)
    GH->>APP: GET /v3/api-docs -> jq -S -> QA/openapi/openapi-current.json
    GH->>APP: always(): kill PID + borrar cookies y temporales
    GH->>GH: Validar JSON, OpenAPI 3.x, rutas /api/**, sin campos sensibles -> validation-report.txt
    GH->>OAS: changelog + breaking --fail-on ERR -> diff-report.md
    GH->>GH: always(): upload-artifact openapi-qa-reports (30 dias)
    GH->>GH: Fallar si steps.tests.outcome == failure
```

#### Política de especificación base y fallos

- **Si falta `QA/openapi/openapi.json` en la rama base:** el paso `Comparar contrato OpenAPI con OASDiff` escribe el motivo en `QA/openapi/diff-report.md`, sube los artefactos y falla (`exit 1`) sin simular éxito.
- **Si se detectan cambios incompatibles (`ERR`):** OASDiff termina con código distinto de `0`, registra el detalle en `QA/openapi/diff-report.md`, sube el artefacto `openapi-qa-reports` y falla el job.
- **Alcance de seguridad:** que `oasdiff breaking` pase sin errores valida únicamente compatibilidad del contrato OpenAPI, **no** ausencia de vulnerabilidades de seguridad.

---

### 3.3 `dependencias.yml` — Vulnerabilidades en dependencias y licencias

- **Archivo:** [`.github/workflows/dependencias.yml`](../../.github/workflows/dependencias.yml)
- **Disparadores:** cron semanal los lunes a las 12:00 UTC (`0 12 * * 1`) y `workflow_dispatch`.
- **Jobs en paralelo (`ubuntu-latest`):**
  1. **`dependency-check`:**
     - Configura Java 21 y restaura la base local de NVD en `~/.m2/repository/org/owasp/dependency-check-data` mediante `actions/cache@v4` (clave diaria por `github.run_id` con fallback `depcheck-data-`).
     - Ejecuta `mvn -B org.owasp:dependency-check-maven:check` pasando `NVD_API_KEY`, delay de `2000` ms y hasta `10` reintentos.
     - Sube `dependency-check-report` (`target/dependency-check-report.*`) con `if: always()`.
  2. **`fossa`:**
     - Ejecuta `fossas/fossa-action@v1` con `FOSSA_API_KEY` para analizar el grafo de dependencias y cumplimiento de licencias.

---

### 3.4 `gitleaks.yml` — Detección de secretos en el historial

- **Archivo:** [`.github/workflows/gitleaks.yml`](../../.github/workflows/gitleaks.yml)
- **Disparadores:** `pull_request` y `workflow_dispatch`.
- **Diseño:**
  - Realiza `actions/checkout@v4` con **`fetch-depth: 0`**, indispensable para que Gitleaks analice todo el historial de commits y no únicamente el último snapshot.
  - Ejecuta `gitleaks/gitleaks-action@v2` con `GITHUB_TOKEN`.

---

### 3.5 `semgrep.yml` — Análisis estático de seguridad (SAST)

- **Archivo:** [`.github/workflows/semgrep.yml`](../../.github/workflows/semgrep.yml)
- **Disparadores:** `pull_request` y `workflow_dispatch`.
- **Diseño:**
  - Corre dentro del contenedor oficial `semgrep/semgrep`.
  - Hace checkout del código y ejecuta `semgrep ci` autenticado con `SEMGREP_APP_TOKEN`.

---

### 3.6 `rbac-newman.yml` — Validación RBAC y CSRF con Postman/Newman

- **Archivo:** [`.github/workflows/rbac-newman.yml`](../../.github/workflows/rbac-newman.yml)
- **Disparadores:** `pull_request` (`main`) y `workflow_dispatch`.
- **Herramienta y versión fijada:** `newman@6.2.3` ejecutada sobre **Node.js 22** (`actions/setup-node@v4`), consumiendo [`QA/postman/diario-financiero-rbac.postman_collection.json`](../postman/diario-financiero-rbac.postman_collection.json).
- **Flujo detallado:**
  1. Configura **Java 21 (Temurin)** con caché Maven y **Node.js 22**.
  2. Empaqueta el JAR con `mvn -B -DskipTests package` (las pruebas unitarias/integración corren en `ci.yml`).
  3. Instala `newman@6.2.3` en `"$RUNNER_TEMP/newman-cli"` (fuera del repositorio).
  4. Genera contraseñas efímeras aleatorias desde `/dev/urandom` para `admin@diario.qa`, `usuario@diario.qa` y `auditor@diario.qa`, las guarda temporalmente con `chmod 600` en `"$RUNNER_TEMP/ci-qa-creds.env"` y arranca el JAR en `127.0.0.1:18080` con:
     - `SPRING_PROFILES_ACTIVE=qa`
     - `SPRING_DATASOURCE_URL="jdbc:h2:mem:diario_newman_ci;DB_CLOSE_DELAY=-1"` (H2 en memoria por corrida)
     - `SPRINGDOC_API_DOCS_ENABLED=true` y `SPRINGDOC_SWAGGER_UI_ENABLED=true` (para validar protección `ADMIN` sobre `/v3/api-docs` y `/swagger-ui.html`)
  5. Espera a que `http://127.0.0.1:18080/login` devuelva HTTP `200` (hasta 60 segundos).
  6. Ejecuta `newman run` pasando `base_url` y las contraseñas efímeras por `--env-var`, generando reporte `--reporters cli,junit` en `QA/postman/reports/newman-rbac-junit.xml`.
  7. **Seguridad del reporte:** no se utiliza el reporter `json` de Newman porque incluiría el cuerpo de `POST /login` con contraseñas; el reporte JUnit XML registra únicamente nombres de casos y resultados de aserciones.
  8. En `if: always()`, detiene el proceso Java (`kill`), elimina `"$RUNNER_TEMP/ci-qa-creds.env"` y `"$RUNNER_TEMP/ci-backups"`, y publica el artefacto `rbac-newman-report` con retención de **30 días**.

---

### 3.7 `calidad-frontend.yml` — ESLint y Prettier en recursos estáticos

- **Archivo:** [`.github/workflows/calidad-frontend.yml`](../../.github/workflows/calidad-frontend.yml)
- **Disparadores:** `pull_request` y `workflow_dispatch`.
- **Flujo detallado:**
  1. Configura **Node.js 22** (`actions/setup-node@v4`) con caché `npm`.
  2. Instala dependencias exactas mediante `npm ci` (requiere `package-lock.json` versionado).
  3. Ejecuta `npm run lint` (ESLint) y `npm run format:check` (Prettier).

---

### 3.8 `k8s-audit.yml` — Validación YAML y seguridad Kubernetes (yamllint + Checkov)

- **Archivo:** [`.github/workflows/k8s-audit.yml`](../../.github/workflows/k8s-audit.yml)
- **Disparadores:** `pull_request` y `workflow_dispatch`.
- **Flujo detallado:**
  1. Configura **Python 3.12** (`actions/setup-python@v5`) con caché `pip` sobre `QA/k8s/requirements.txt`.
  2. Instala `yamllint==1.38.0` y `checkov==3.4.15`.
  3. Ejecuta `python QA/k8s/generar-reporte-k8s.py` para validar los manifiestos de `k8s/`, generar `QA/k8s/reports/k8s-audit.html` + `QA/k8s/reports/checkov-junit.xml` y fallar si detecta errores.
  4. Publica un resumen en `$GITHUB_STEP_SUMMARY` y sube `k8s-audit-report` con retención de **30 días** (`if: always()`).

---

## 4. Secretos requeridos en GitHub

| Secreto | Workflow | Propósito | ¿Automático en GitHub? |
|---|---|---|---|
| `GITHUB_TOKEN` | `gitleaks.yml` | Comentarios/estado y lectura del repositorio para Gitleaks | Sí (provisto por Actions) |
| `NVD_API_KEY` | `dependencias.yml` | Autenticación y mayor cuota contra la API de NVD en OWASP Dependency-Check | No (configurar en Repository Secrets) |
| `FOSSA_API_KEY` | `dependencias.yml` | Subida y análisis de dependencias/licencias en FOSSA | No (configurar en Repository Secrets) |
| `SEMGREP_APP_TOKEN` | `semgrep.yml` | Conexión de `semgrep ci` con el proyecto/políticas en Semgrep Cloud | No (configurar en Repository Secrets) |

---

## 5. Observaciones técnicas y mantenimiento

- **Consistencia de versiones en `ci.yml` vs `pom.xml`:**  
  `pom.xml` declara `cyclonedx-maven-plugin` en versión `2.9.3`, mientras que `ci.yml` invoca explícitamente `2.9.1:makeAggregateBom` para generar `target/bom.*`. Conviene alinearlas cuando se actualice `ci.yml`.
- **Etiqueta de imagen en `semgrep.yml`:**  
  `semgrep.yml` usa `image: semgrep/semgrep` (etiqueta flotante); si se requiere reproducibilidad estricta en SAST, puede fijarse a una versión concreta (por ejemplo `semgrep/semgrep:<version>`).
- **Precondiciones de `ci.yml` y `openapi-diff.yml`:**  
  - Ambos ejecutan las pruebas Maven (incluyendo `ArquitecturaTest`).
  - `ci.yml` falla al final si `mvn -B verify` falla (incluyendo `spotbugs:check`).
  - `openapi-diff.yml` compara contra `origin/main:QA/openapi/openapi.json`; cuando un PR cambie intencionalmente la API bajo `/api/**`, la actualización de `QA/openapi/openapi.json` debe hacerse manualmente tras revisión siguiendo [`QA/openapi/README.md`](../openapi/README.md).
