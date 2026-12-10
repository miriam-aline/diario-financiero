# 📘 Guía de SpringDoc OpenAPI, Swagger UI y OASDiff — `diario-financiero`

> Este documento explica las herramientas usadas para documentar y validar el contrato REST bajo `/api/**`, cómo están instaladas en el proyecto y cómo usarlas paso a paso en **Windows**, **macOS** y **Linux**.  
> Para el flujo automatizado en CI consulta [`GITHUB_ACTIONS.md`](./GITHUB_ACTIONS.md) y [`QA/openapi/README.md`](../openapi/README.md).

---

## Índice

1. [Herramientas utilizadas y compatibilidad](#1-herramientas-utilizadas-y-compatibilidad)
   - [Flujo completo de uso](#flujo-completo-de-uso)
2. [Instalación y configuración en el proyecto](#2-instalación-y-configuración-en-el-proyecto)
3. [Instalación de `oasdiff` por sistema operativo](#3-instalación-de-oasdiff-por-sistema-operativo)
4. [Cómo usar OpenAPI y Swagger UI en local según tu SO](#4-cómo-usar-openapi-y-swagger-ui-en-local-según-tu-so)
   - [4.1 Windows (PowerShell)](#41-windows-powershell)
   - [4.2 macOS y Linux (`zsh` / `bash`)](#42-macos-y-linux-zsh--bash)
5. [Cuándo usar cada comando de `oasdiff` (`breaking`, `changelog`, `diff`)](#5-cuándo-usar-cada-comando-de-oasdiff-breaking-changelog-diff)
6. [Seguridad y buenas prácticas](#6-seguridad-y-buenas-prácticas)

---

## 1. Herramientas utilizadas y compatibilidad

| Herramienta | Versión | Función |
|---|---|---|
| **SpringDoc OpenAPI (`springdoc-openapi-starter-webmvc-ui`)** | `3.2.1` | Genera la especificación **OpenAPI 3.1.0** (`/v3/api-docs`) e incluye **Swagger UI** (`/swagger-ui.html`) para probar endpoints desde el navegador. |
| **OASDiff** | `1.43.0` | Compara la especificación candidata contra la base aprobada ([`QA/openapi/openapi.json`](../openapi/openapi.json)) y detecta cambios incompatibles (*breaking changes*). |

### ¿Por qué SpringDoc `3.2.1` y no `2.8.9`?

- El proyecto usa **Spring Boot `4.2.0`** y **Java `21`** ([`pom.xml`](../../pom.xml)).
- La rama `2.x` de SpringDoc (`2.8.9`) está diseñada únicamente para Spring Boot `3.x` y falla con Spring Boot `4.x` (Spring Framework 7 y Jackson 3).
- La rama **`3.x` (`3.2.1`)** es la línea oficial compatible con Spring Boot `4.x`.

### Flujo completo de uso

```mermaid
flowchart TD
    A["1. Desarrollar o modificar endpoint bajo /api/** y DTO"] --> B["2. Arrancar local con SPRINGDOC_API_DOCS_ENABLED=true y SPRINGDOC_SWAGGER_UI_ENABLED=true"]
    B --> C["3. Login en /login y probar en /swagger-ui.html (Try it out)"]
    C --> D["4. Extraer /v3/api-docs a QA/openapi/openapi-current.json"]
    D --> E["5. Ejecutar oasdiff changelog y oasdiff breaking --fail-on ERR"]
    E --> F{"¿Exit code = 0?"}
    F -->|"1: Ruptura no intencional"| A
    F -->|"1: Cambio aprobado o compatible"| G{"¿Actualizar contrato base?"}
    G -->|"Si"| H["Copiar openapi-current.json a QA/openapi/openapi.json"]
    G -->|"No"| I["6. Ejecutar pruebas Maven (OpenApiContractTest + ArquitecturaTest)"]
    H --> I
    I --> J["7. Push y abrir PR hacia main"]
    J --> K["8. GitHub Actions: openapi-diff.yml + ci.yml + gitleaks.yml + semgrep.yml"]
    K --> L["9. Revisar artefacto openapi-qa-reports y aprobar merge a main"]
```

1. **Desarrollo e inspección interactiva:** arrancas con las variables de SpringDoc activas, haces login en `/login` y pruebas parámetros/respuestas en `/swagger-ui.html`.
2. **Validación local de contrato:** extraes `/v3/api-docs` en `QA/openapi/openapi-current.json`, revisas cambios con `oasdiff diff` / `oasdiff changelog` y verificas compatibilidad con `oasdiff breaking --fail-on ERR`.
3. **Actualización explícita de base:** solo si un cambio en `/api/**` es nuevo o fue revisado y aprobado, copias `QA/openapi/openapi-current.json` a `QA/openapi/openapi.json`.
4. **Automatización en PR:** al abrir PR a `main`, [`openapi-diff.yml`](../../.github/workflows/openapi-diff.yml) repite la verificación en un entorno limpio (`127.0.0.1:18080`, H2 en memoria y sesión CSRF) y adjunta el artefacto `openapi-qa-reports`.

---

## 2. Instalación y configuración en el proyecto

### 2.1 Dependencia en `pom.xml`

En [`pom.xml`](../../pom.xml) se configura la propiedad `<springdoc.version>3.2.1</springdoc.version>` y la dependencia:

```xml
<!-- Documentación OpenAPI 3 y Swagger UI (acotada a /api/**) -->
<dependency>
    <groupId>org.springdoc</groupId>
    <artifactId>springdoc-openapi-starter-webmvc-ui</artifactId>
    <version>${springdoc.version}</version>
</dependency>
```

No requiere instalar nada adicional en el sistema para SpringDoc: Maven Wrapper (`mvnw` / `mvnw.cmd`) descarga el artefacto automáticamente.

### 2.2 Configuración en `application.yml`

En [`application.yml`](../../src/main/resources/application.yml):

```yaml
springdoc:
  api-docs:
    enabled: ${SPRINGDOC_API_DOCS_ENABLED:false}
    path: /v3/api-docs
  paths-to-match: /api/**
  swagger-ui:
    enabled: ${SPRINGDOC_SWAGGER_UI_ENABLED:false}
    path: /swagger-ui.html
    operations-sorter: method
```

- **`api-docs.enabled` y `swagger-ui.enabled`:** permanecen en **`false` por defecto** (equivalente a desactivarlos en producción) y se activan bajo demanda mediante variables de entorno.
- **`paths-to-match: /api/**`:** restringe la documentación únicamente a endpoints REST bajo `/api/**` (como `GET /api/graficas` en [`GraficaController.java`](../../src/main/java/com/diariofinanciero/web/GraficaController.java)), dejando fuera las vistas HTML de Thymeleaf y los formularios SSR.
- **Metadatos OpenAPI:** definidos en [`OpenApiConfig.java`](../../src/main/java/com/diariofinanciero/config/OpenApiConfig.java) con servidor relativo `"/"` para obtener JSON determinista sin importar el puerto.

---

## 3. Instalación de `oasdiff` por sistema operativo

`oasdiff` solo es necesario en tu equipo si deseas ejecutar comparaciones de contrato localmente antes de subir un Pull Request (GitHub Actions ya lo descarga automáticamente en [`openapi-diff.yml`](../../.github/workflows/openapi-diff.yml)).

### Windows (PowerShell)

Descarga el binario oficial `v1.43.0` y verifica su hash `SHA256`:

```powershell
$version = "1.43.0"
$sha256Esperado = "f838d85b6619f8e2d057381520ae5d68c601300467d957231d91818b9f971360"
$dest = "$env:LOCALAPPDATA\oasdiff"
New-Item -ItemType Directory -Force -Path $dest | Out-Null

Invoke-WebRequest `
  -Uri "https://github.com/oasdiff/oasdiff/releases/download/v$version/oasdiff_${version}_windows_amd64.tar.gz" `
  -OutFile "$dest\oasdiff.tar.gz"

$hashActual = (Get-FileHash "$dest\oasdiff.tar.gz" -Algorithm SHA256).Hash.ToLower()
if ($hashActual -ne $sha256Esperado) { throw "SHA256 inválido: $hashActual" }

tar -xzf "$dest\oasdiff.tar.gz" -C $dest
$env:Path = "$dest;$env:Path"
oasdiff --version
```

### macOS

Con Homebrew:

```zsh
brew install oasdiff
oasdiff --version
```

*(O descargando `oasdiff_1.43.0_darwin_all.tar.gz` desde GitHub Releases, SHA256: `fa712c8034ed9acef1c38c14210369e1e5713ba7d9baadc2a94bf95a99973455`.)*

### Linux (`x86_64` / `amd64`)

```bash
OASDIFF_VERSION="1.43.0"
curl -fsSL -o /tmp/oasdiff.tar.gz \
  "https://github.com/oasdiff/oasdiff/releases/download/v${OASDIFF_VERSION}/oasdiff_${OASDIFF_VERSION}_linux_amd64.tar.gz"
echo "bbea2c3c731e5f68fca65d459a239cc8cd55b2e9a0b67322c001c0c2d1ffb4c5  /tmp/oasdiff.tar.gz" | sha256sum -c -
sudo tar -xzf /tmp/oasdiff.tar.gz -C /usr/local/bin oasdiff
rm -f /tmp/oasdiff.tar.gz
oasdiff --version
```

---

## 4. Cómo usar OpenAPI y Swagger UI en local según tu SO

### 4.1 Windows (PowerShell)

#### A. Configurar `JAVA_HOME` (si aún no está definido)

Verifica dónde está JDK 21:

```powershell
Get-ChildItem "C:\Program Files\Eclipse Adoptium", "C:\Program Files\Java", "C:\Program Files\Microsoft" -ErrorAction SilentlyContinue
```

Para configurarlo en la sesión actual (ajusta la ruta si tu versión difiere):

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
```

*(Opcional, permanente para el usuario en Windows:)*

```powershell
$jdk = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
[Environment]::SetEnvironmentVariable("JAVA_HOME", $jdk, "User")
$userPath = [Environment]::GetEnvironmentVariable("Path", "User")
if ($userPath -notlike "*$jdk\bin*") {
    [Environment]::SetEnvironmentVariable("Path", "$jdk\bin;$userPath", "User")
}
```

#### B. Arrancar con OpenAPI + Swagger UI habilitados

```powershell
$env:SPRINGDOC_API_DOCS_ENABLED = "true"
$env:SPRINGDOC_SWAGGER_UI_ENABLED = "true"
.\mvnw.cmd spring-boot:run
```

#### C. Consultar en el navegador

1. Inicia sesión en `http://127.0.0.1:8080/login` (o crea cuenta en `http://127.0.0.1:8080/register`).
2. En la misma sesión del navegador abre:
   - **Swagger UI:** `http://127.0.0.1:8080/swagger-ui.html`
   - **JSON OpenAPI:** `http://127.0.0.1:8080/v3/api-docs`

#### D. Extraer JSON y ejecutar `oasdiff` desde otra terminal PowerShell

```powershell
$base = "http://127.0.0.1:8080"
$loginPage = Invoke-WebRequest "$base/login" -SessionVariable sesion
$csrf = ([regex]::Match($loginPage.Content, 'name="_csrf"\s+value="([^"]+)"')).Groups[1].Value

Invoke-WebRequest "$base/login" -Method Post -WebSession $sesion -Body @{
    email    = "TU_CORREO"
    password = "TU_CONTRASENA"
    _csrf    = $csrf
} | Out-Null

Invoke-RestMethod "$base/v3/api-docs" -WebSession $sesion |
    ConvertTo-Json -Depth 20 |
    Set-Content -Encoding utf8 QA\openapi\openapi-current.json

oasdiff changelog QA\openapi\openapi.json QA\openapi\openapi-current.json --format markdown
oasdiff breaking QA\openapi\openapi.json QA\openapi\openapi-current.json --fail-on ERR --format text
```

#### E. Volver a modo normal al terminar

```powershell
# Detén la app con Ctrl + C y limpia las variables en la sesión actual:
Remove-Item Env:SPRINGDOC_API_DOCS_ENABLED -ErrorAction SilentlyContinue
Remove-Item Env:SPRINGDOC_SWAGGER_UI_ENABLED -ErrorAction SilentlyContinue
.\mvnw.cmd spring-boot:run
```

---

### 4.2 macOS y Linux (`zsh` / `bash`)

#### A. Arrancar con OpenAPI + Swagger UI habilitados

```bash
SPRINGDOC_API_DOCS_ENABLED=true SPRINGDOC_SWAGGER_UI_ENABLED=true ./mvnw spring-boot:run
```

#### B. Consultar en el navegador

1. Inicia sesión en `http://127.0.0.1:8080/login`.
2. En la misma sesión abre:
   - **Swagger UI:** `http://127.0.0.1:8080/swagger-ui.html`
   - **JSON OpenAPI:** `http://127.0.0.1:8080/v3/api-docs`

#### C. Extraer JSON y ejecutar `oasdiff` desde terminal

```bash
CSRF=$(curl -s -c /tmp/cookies.txt http://127.0.0.1:8080/login \
  | grep -o 'name="_csrf" value="[^"]*"' | head -n 1 | sed 's/.*value="\([^"]*\)".*/\1/')

curl -fsS -b /tmp/cookies.txt -c /tmp/cookies.txt -o /dev/null \
  -X POST http://127.0.0.1:8080/login \
  --data-urlencode "email=TU_CORREO" \
  --data-urlencode "password=TU_CONTRASENA" \
  --data-urlencode "_csrf=${CSRF}"

curl -fsS -b /tmp/cookies.txt http://127.0.0.1:8080/v3/api-docs | jq -S '.' > QA/openapi/openapi-current.json
rm -f /tmp/cookies.txt

oasdiff changelog QA/openapi/openapi.json QA/openapi/openapi-current.json --format markdown
oasdiff breaking QA/openapi/openapi.json QA/openapi/openapi-current.json --fail-on ERR --format text
```

---

## 5. Cuándo usar cada comando de `oasdiff` (`breaking`, `changelog`, `diff`)

Todos los comandos aceptan tanto archivos `.yaml` como `.json` (en este proyecto la base es `QA/openapi/openapi.json` y la candidata `QA/openapi/openapi-current.json`).

| Comando | Qué responde | Cuándo usarlo | Código de salida |
|---|---|---|---|
| `oasdiff breaking` | ¿Rompe clientes existentes? | Antes de abrir un PR o como *gate* en CI (`--fail-on ERR`) para bloquear cambios incompatibles. | Distinto de `0` si hay rupturas (`ERR` / `WARN` según `--fail-on`). |
| `oasdiff changelog` | ¿Qué cambió para quien consume la API? | Al redactar la descripción de un PR, notas de versión o revisar cambios compatibles e incompatibles de forma legible. | `0` salvo error de ejecución. |
| `oasdiff diff` | ¿Qué cambió exactamente en el documento OpenAPI? | Al depurar diferencias estructurales finas (metadatos `info`, `servers`, esquemas, propiedades o parámetros) que no necesariamente son *breaking*. | `0` salvo error de ejecución. |

### 5.1 `oasdiff breaking` — Validación de compatibilidad (Gate de PR / CI)

Úsalo siempre que modifiques un controlador o DTO bajo `/api/**` y quieras confirmar que **no rompes consumidores actuales** (como `graficas.js` u otros clientes):

- Detecta, entre otros: rutas o métodos eliminados, propiedades eliminadas en respuestas, parámetros opcionales que pasan a obligatorios o cambios incompatibles de tipo.
- En este proyecto se ejecuta automáticamente en [`openapi-diff.yml`](../../.github/workflows/openapi-diff.yml) con `--fail-on ERR`.

```bash
# macOS / Linux
oasdiff breaking QA/openapi/openapi.json QA/openapi/openapi-current.json --fail-on ERR --format text
echo $?
```
```powershell
# Windows PowerShell
oasdiff breaking QA\openapi\openapi.json QA\openapi\openapi-current.json --fail-on ERR --format text
echo $LASTEXITCODE
```

Salidas reales observadas con `oasdiff v1.43.0` (`--fail-on ERR`):

| Escenario | Salida resumida | Código (`$LASTEXITCODE` / `$?`) |
|---|---|---|
| Sin cambios | `No changes detected` | `0` |
| Cambio compatible (ej. nuevo parámetro opcional) | `No breaking changes to report, but the specs are different.` | `0` |
| Cambio incompatible (`error`) | `1 changes: 1 error, 0 warning, 0 info` + detalle (`error [...]`) | `1` |

### 5.2 `oasdiff changelog` — Resumen legible de cambios

Úsalo cuando quieras **entender o comunicar todos los cambios** entre la versión base y la nueva (incluidos cambios **compatibles**, como agregar un nuevo endpoint `/api/...` o un nuevo campo opcional):

- Ideal para pegar en la descripción de un Pull Request o en [`QA/openapi/diff-report.md`](../openapi/diff-report.md).

```bash
# macOS / Linux
oasdiff changelog QA/openapi/openapi.json QA/openapi/openapi-current.json --format markdown
```
```powershell
# Windows PowerShell
oasdiff changelog QA\openapi\openapi.json QA\openapi\openapi-current.json --format markdown
```

### 5.3 `oasdiff diff` — Diff estructural completo

Úsalo cuando estés **depurando la especificación OpenAPI generada** y quieras ver absolutamente cualquier variación en el árbol JSON/YAML (por ejemplo cambios en `info.description`, `servers`, `tags` o `operationId` que no afectan compatibilidad pero sí modificaron el archivo):

```bash
# macOS / Linux
oasdiff diff QA/openapi/openapi.json QA/openapi/openapi-current.json
```
```powershell
# Windows PowerShell
oasdiff diff QA\openapi\openapi.json QA\openapi\openapi-current.json
```

---

## 6. Seguridad y buenas prácticas

- **Protección por sesión y rol (`ADMIN`):** [`SecurityConfig.java`](../../src/main/java/com/diariofinanciero/security/SecurityConfig.java) mantiene `/v3/api-docs`, `/swagger-ui.html` y `/swagger-ui/**` protegidos por autenticación (`302 -> /login` sin sesión), restringidos al rol **`ADMIN`** (`403` para `USER`/`AUDITOR`) y con CSRF activo, validado en [`OpenApiContractTest.java`](../../src/test/java/com/diariofinanciero/web/OpenApiContractTest.java) y [`RBAC_POSTMAN.md`](./RBAC_POSTMAN.md).
- **Apagado por defecto:** sin variables de entorno, ni `/v3/api-docs` ni `/swagger-ui.html` se exponen.
- **No confundir contrato con seguridad:** `oasdiff` detecta rupturas de compatibilidad en el contrato OpenAPI, no vulnerabilidades de seguridad ni fallos de autorización.
- **Actualización de línea base:** si se aprueban cambios en `/api/**`, actualiza [`QA/openapi/openapi.json`](../openapi/openapi.json) manualmente siguiendo [`QA/openapi/README.md`](../openapi/README.md).
