# 🛡️ Guía de Control de Acceso (RBAC) y Pruebas en Postman — `diario-financiero`

> Este documento define los roles reales de la aplicación, los **perfiles de prueba para el ambiente `qa`**, la **matriz oficial Ruta × Rol** implementada en [`SecurityConfig.java`](../../src/main/java/com/diariofinanciero/security/SecurityConfig.java) y el flujo para validarlos en **Postman**.

---

## 1. Roles del sistema y lógica de negocio

| Rol | Propósito en Diario Financiero | Cómo se asigna |
|---|---|---|
| **`ADMIN`** | Propietario / administrador de la instancia. Acceso total: operación financiera, respaldos completos de la base H2 (`/respaldo/**`) y documentación técnica (`/v3/api-docs/**`, `/swagger-ui.html`). | Sembrado en perfil `qa` (`admin@diario.qa`). |
| **`USER`** | Usuario estándar. Puede consultar y registrar/editar/borrar su información financiera diaria (movimientos, diario, presupuestos, tarjetas, recurrentes/MSI, importación CSV), **sin** acceso a respaldos ni documentación técnica. | Cuentas creadas desde `/register` y en perfil `qa` (`usuario@diario.qa`). |
| **`AUDITOR`** | Perfil de solo lectura / revisor contable. Puede consultar vistas, gráficas (`GET /api/graficas`) y exportar movimientos (`GET /exportar/movimientos.csv`), pero recibe **`403 Forbidden`** en formularios de captura, mutaciones (`POST`), respaldos y OpenAPI/Swagger. | Sembrado en perfil `qa` (`auditor@diario.qa`). |

---

## 2. Usuarios de prueba del perfil `qa`

Al arrancar la aplicación con el perfil Spring `qa` ([`QaSeedConfig.java`](../../src/main/java/com/diariofinanciero/config/QaSeedConfig.java)), se crean o actualizan estas 3 cuentas usando las contraseñas que definas por variables de entorno (de **12 a 72 caracteres**, sin contraseñas fijas en el repositorio):

| Rol | Correo | Variable de entorno para contraseña |
|---|---|---|
| `ADMIN` | `admin@diario.qa` | `QA_ADMIN_PASSWORD` |
| `USER` | `usuario@diario.qa` | `QA_USER_PASSWORD` |
| `AUDITOR` | `auditor@diario.qa` | `QA_AUDITOR_PASSWORD` |

### Cómo arrancar el ambiente `qa` (con OpenAPI y Swagger UI activos para pruebas)

#### En macOS / Linux (`zsh` / `bash`)

```zsh
SPRING_PROFILES_ACTIVE=qa \
QA_ADMIN_PASSWORD="QaAdmin_ChangeMe123!" \
QA_USER_PASSWORD="QaUser_ChangeMe123!" \
QA_AUDITOR_PASSWORD="QaAudit_ChangeMe123!" \
SPRINGDOC_API_DOCS_ENABLED=true \
SPRINGDOC_SWAGGER_UI_ENABLED=true \
./mvnw spring-boot:run
```

#### En Windows PowerShell

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:SPRING_PROFILES_ACTIVE = "qa"
$env:QA_ADMIN_PASSWORD = "QaAdmin_ChangeMe123!"
$env:QA_USER_PASSWORD = "QaUser_ChangeMe123!"
$env:QA_AUDITOR_PASSWORD = "QaAudit_ChangeMe123!"
$env:SPRINGDOC_API_DOCS_ENABLED = "true"
$env:SPRINGDOC_SWAGGER_UI_ENABLED = "true"

.\mvnw.cmd spring-boot:run
```

*(En producción o sin el perfil `qa`, `QaSeedConfig` no se ejecuta y no existen cuentas sembradas.)*

---

## 3. Matriz oficial Ruta × Rol

| Recurso / Ruta | Método(s) | Anónimo (sin sesión) | `AUDITOR` | `USER` | `ADMIN` |
|---|---|---|---|---|---|
| `/login`, `/register`, `/error`, `/css/**` | `GET`, `POST` | ✅ `200` / `302` | ✅ `200` / `302` | ✅ `200` / `302` | ✅ `200` / `302` |
| `/logout` | `POST` (con `_csrf`) | ✅ `302` | ✅ `302` | ✅ `302` | ✅ `302` |
| `/`, `/movimientos`, `/diario`, `/presupuestos`, `/tarjetas`, `/recurrentes`, `/graficas`, `/importacion`, `/importacion/revision` | `GET` | ❌ `302 -> /login` | ✅ `200` | ✅ `200` | ✅ `200` |
| `/api/graficas` | `GET` | ❌ `302 -> /login` | ✅ `200` (JSON) | ✅ `200` (JSON) | ✅ `200` (JSON) |
| `/importacion/ejemplo.csv`, `/exportar/movimientos.csv` | `GET` | ❌ `302 -> /login` | ✅ `200` | ✅ `200` | ✅ `200` |
| `/movimientos/nuevo`, `/movimientos/*/editar` | `GET` | ❌ `302 -> /login` | ❌ `403` | ✅ `200` | ✅ `200` |
| `/movimientos/**`, `/diario/**`, `/presupuestos/**`, `/tarjetas/**`, `/recurrentes/**`, `/importacion/**` | `POST` (con `_csrf`) | ❌ `302 -> /login` | ❌ `403` | ✅ `302` / `200` | ✅ `302` / `200` |
| `/respaldo`, `/respaldo/crear`, `/respaldo/descargar/**` | `GET`, `POST` | ❌ `302 -> /login` | ❌ `403` | ❌ `403` | ✅ `200` / `302` |
| `/v3/api-docs/**`, `/swagger-ui.html`, `/swagger-ui/**` | `GET` | ❌ `302 -> /login` | ❌ `403` | ❌ `403` | ✅ `200` / `302` |

*(Cualquier `POST` sin un token `_csrf` válido devuelve **`403 Forbidden`**.)*

---

## 4. Cómo probar la matriz RBAC en Postman

### 4.1 Configuración inicial en Postman

1. Usa siempre el mismo host base: `http://127.0.0.1:8080`.
2. Para comprobar redirecciones sin sesión (`302 -> /login`), desactiva temporalmente **Automatically follow redirects** en la pestaña *Settings* de la petición.
3. Postman administra automáticamente la cookie de sesión `JSESSIONID` en su **Cookie Jar** para `127.0.0.1`. Para cambiar de rol entre pruebas, borra las cookies de `127.0.0.1` en *Cookies* o ejecuta `POST /logout` con `_csrf`.

### 4.2 Autenticación en Postman (sesión + CSRF)

1. **`GET http://127.0.0.1:8080/login`**
   - En la pestaña **Scripts → Post-response** puedes guardar automáticamente el token CSRF en una variable de entorno/colección:
     ```javascript
     const match = pm.response.text().match(/name="_csrf"\s+value="([^"]+)"/);
     if (match) {
         pm.environment.set("csrf_token", match[1]);
     }
     ```
2. **`POST http://127.0.0.1:8080/login`**
   - Body → `x-www-form-urlencoded`:
     - `email`: `admin@diario.qa` (o `usuario@diario.qa` / `auditor@diario.qa`)
     - `password`: la contraseña definida en `QA_*_PASSWORD`
     - `_csrf`: `{{csrf_token}}`
   - Respuesta esperada: `302` hacia `/` (con *Follow redirects* activado, `200 OK` en `/`).

### 4.3 Casos de verificación recomendados en Postman

| Caso | Sesión activa | Petición | Resultado esperado |
|---|---|---|---|
| 1. Acceso anónimo bloqueado | Sin cookies | `GET /api/graficas` (sin redirects) | `302` (`Location: http://127.0.0.1:8080/login`) |
| 2. `AUDITOR` puede leer API | `auditor@diario.qa` | `GET /api/graficas` | `200 OK` (JSON) |
| 3. `AUDITOR` no puede escribir | `auditor@diario.qa` | `GET /movimientos/nuevo` o `POST /movimientos` (con `_csrf`) | `403 Forbidden` |
| 4. `AUDITOR` sin respaldos/OpenAPI | `auditor@diario.qa` | `GET /respaldo` y `GET /v3/api-docs` | `403 Forbidden` |
| 5. `USER` opera finanzas | `usuario@diario.qa` | `GET /movimientos/nuevo` y `GET /api/graficas` | `200 OK` |
| 6. `USER` sin respaldos/OpenAPI | `usuario@diario.qa` | `GET /respaldo`, `GET /v3/api-docs` y `GET /swagger-ui.html` | `403 Forbidden` |
| 7. `ADMIN` acceso completo | `admin@diario.qa` | `GET /respaldo`, `GET /v3/api-docs` y `GET /swagger-ui.html` | `200 OK` (`302` en `/swagger-ui.html`) |
| 8. Protección CSRF activa | Cualquier sesión | `POST /logout` sin `_csrf` | `403 Forbidden` |

Esta matriz está cubierta automáticamente en [`RbacSecurityTest.java`](../../src/test/java/com/diariofinanciero/security/RbacSecurityTest.java) y [`OpenApiContractTest.java`](../../src/test/java/com/diariofinanciero/web/OpenApiContractTest.java).

---

## Colección importable y automatización con Newman / GitHub Actions

El repositorio incluye los artefactos listos para ejecutar la matriz de 28 comprobaciones tanto en **Postman** como por CLI con **Newman**:

- **Colección Postman (28 peticiones en 4 carpetas):** [`QA/postman/diario-financiero-rbac.postman_collection.json`](../postman/diario-financiero-rbac.postman_collection.json)
  - `01 - Anónimo`
  - `02 - Rol AUDITOR`
  - `03 - Rol USER`
  - `04 - Rol ADMIN y verificación CSRF`
- **Plantilla de environment (sin secretos embebidos):** [`QA/postman/diario-financiero-qa.postman_environment.json`](../postman/diario-financiero-qa.postman_environment.json)
- **Workflow CI automatizado:** [`.github/workflows/rbac-newman.yml`](../../.github/workflows/rbac-newman.yml)

### Uso en Postman Desktop / Web

1. Importa `QA/postman/diario-financiero-rbac.postman_collection.json` y `QA/postman/diario-financiero-qa.postman_environment.json`.
2. Selecciona el environment **Diario Financiero - QA** y completa únicamente en tu sesión local los valores *Current value* de `qa_admin_password`, `qa_user_password` y `qa_auditor_password` (deben coincidir con las variables con las que arrancaste el perfil `qa`).
3. Ejecuta la colección completa con **Collection Runner** (en orden secuencial; los scripts extraen `_csrf` automáticamente y cierran sesión entre roles).

### Ejecución local automatizada con Newman (sin instalar Postman)

Con la aplicación arrancada en el perfil `qa` (y SpringDoc habilitado si quieres validar también `/v3/api-docs` y `/swagger-ui.html`), ejecuta en macOS/Linux (`zsh`/`bash`):

```bash
npx --yes newman@6.2.3 run QA/postman/diario-financiero-rbac.postman_collection.json \
  --env-var "base_url=http://127.0.0.1:8080" \
  --env-var "qa_admin_password=$QA_ADMIN_PASSWORD" \
  --env-var "qa_user_password=$QA_USER_PASSWORD" \
  --env-var "qa_auditor_password=$QA_AUDITOR_PASSWORD" \
  --reporters cli,junit \
  --reporter-junit-export QA/postman/reports/newman-rbac-junit.xml
```

En Windows PowerShell:

```powershell
npx --yes newman@6.2.3 run QA\postman\diario-financiero-rbac.postman_collection.json `
  --env-var "base_url=http://127.0.0.1:8080" `
  --env-var "qa_admin_password=$env:QA_ADMIN_PASSWORD" `
  --env-var "qa_user_password=$env:QA_USER_PASSWORD" `
  --env-var "qa_auditor_password=$env:QA_AUDITOR_PASSWORD" `
  --reporters cli,junit `
  --reporter-junit-export QA\postman\reports\newman-rbac-junit.xml
```

> [!IMPORTANT]
> Utiliza `--reporters cli,junit` y evita `--reporters json` con esta colección, ya que el reporte JSON estándar de Newman serializa los cuerpos de `POST /login` con las contraseñas usadas durante la prueba. En CI (`.github/workflows/rbac-newman.yml`), las contraseñas se generan de forma efímera por corrida y se publica únicamente `QA/postman/reports/newman-rbac-junit.xml`.
