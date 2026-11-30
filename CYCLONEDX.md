# 📦 Guía de SBOM con CycloneDX — diario-financiero

> Este documento explica **exclusivamente** cómo generar y usar el **SBOM** (*Software Bill of Materials*) con **CycloneDX** en este proyecto.  
> Para pruebas consulta [`TESTING.md`](./TESTING.md) y para cobertura consulta [`JACOCO.md`](./JACOCO.md).

---

## Índice

1. [¿Qué es CycloneDX SBOM?](#1-qué-es-cyclonedx-sbom)
2. [Opción 1 (Configurada): Plugin nativo de Maven (`cyclonedx-maven-plugin`)](#2-opción-1-configurada-plugin-nativo-de-maven-cyclonedx-maven-plugin)
3. [Opción 2 (Alternativa con Node.js): `@cyclonedx/cdxgen`](#3-opción-2-alternativa-con-nodejs-cyclonedxcdxgen)
4. [Comparativa rápida](#4-comparativa-rápida)
5. [Dónde se generan los archivos y cómo verlos](#5-dónde-se-generan-los-archivos-y-cómo-verlos)
6. [Cómo verificar y analizar el SBOM](#6-cómo-verificar-y-analizar-el-sbom)

---

## 1. ¿Qué es CycloneDX SBOM?

Un **SBOM** (*Software Bill of Materials*) es el inventario estructurado de todas las dependencias, librerías y componentes que utiliza la aplicación (directas y transitivas), con sus versiones y metadatos.

Se utiliza para:
- Auditorías de calidad y cumplimiento de licencias.
- Detección de vulnerabilidades (CVEs) con herramientas como **Trivy**, **Syft** o **Dependency-Track**.
- Trazabilidad de qué componentes exactos forman parte del `.jar` generado.

---

## 2. Opción 1 (Configurada): Plugin nativo de Maven (`cyclonedx-maven-plugin`)

Esta opción **no requiere Node.js ni `npm`**; funciona directamente con Maven y Java.

### 2.1 Configuración en `pom.xml`

Se agregó dentro de `<build><plugins>` en [`pom.xml`](./pom.xml):

```xml
<!-- CycloneDX SBOM plugin -->
<plugin>
    <groupId>org.cyclonedx</groupId>
    <artifactId>cyclonedx-maven-plugin</artifactId>
    <version>2.9.3</version>
    <configuration>
        <projectType>application</projectType>
        <schemaVersion>1.6</schemaVersion>
        <outputFormat>all</outputFormat>
        <includeBomSerialNumber>true</includeBomSerialNumber>
    </configuration>
    <executions>
        <execution>
            <phase>package</phase>
            <goals>
                <goal>makeAggregateBom</goal>
            </goals>
        </execution>
    </executions>
</plugin>
```

#### Parámetros usados

| Parámetro | Valor | Qué hace |
|---|---|---|
| `version` | `2.9.3` | Versión del plugin `cyclonedx-maven-plugin`. |
| `projectType` | `application` | Indica que el proyecto es una aplicación ejecutable. |
| `schemaVersion` | `1.6` | Genera el SBOM siguiendo el estándar CycloneDX 1.6. |
| `outputFormat` | `all` | Habilita generación en JSON y XML al invocar el goal directamente. |
| `includeBomSerialNumber` | `true` | Incluye un `serialNumber` único (`urn:uuid:...`) en el BOM. |
| `phase` / `goal` | `package` / `makeAggregateBom` | Ejecuta automáticamente la generación del SBOM al empaquetar el proyecto. |

### 2.2 Comandos usados con Maven

```powershell
# Compila, corre tests + JaCoCo, empaqueta el .jar y genera el SBOM estándar de Spring Boot
mvn clean package

# Lo mismo, omitiendo los tests para ir más rápido
mvn clean package -DskipTests

# Genera bom.json y bom.xml directamente en target\ (sin empaquetar el .jar)
mvn cyclonedx:makeAggregateBom
```

### 2.3 Comportamiento con Spring Boot 4.2.0

`spring-boot-starter-parent` hereda una configuración por defecto para la fase `package` que genera el SBOM en:

- `target\classes\META-INF\sbom\application.cdx.json`

Además, Spring Boot empaqueta ese archivo **dentro del `.jar` final** (`BOOT-INF/classes/META-INF/sbom/application.cdx.json`), lo cual es la **mejor práctica** en Spring Boot porque:
- El artefacto desplegable lleva su propio inventario de dependencias adentro.
- Es la ruta estándar esperada por herramientas como Trivy, Syft, Dependency-Track y Spring Boot Actuator (`/actuator/sbom`).

---

## 3. Opción 2 (Alternativa con Node.js): `@cyclonedx/cdxgen`

También es posible generar el SBOM usando la CLI oficial **`@cyclonedx/cdxgen`**, que requiere tener **Node.js** y **`npm`** instalados.

### 3.1 Instalar Node.js y `npm` en Windows

1. Descarga el instalador oficial (**versión LTS**, archivo `.msi` para Windows x64) desde https://nodejs.org/.
   - *(Opcional: si necesitas manejar múltiples versiones de Node.js en la misma máquina, puedes usar `nvm-windows` en lugar del `.msi`.)*
2. Ejecuta el instalador dejando marcada la opción **Add to PATH**.
3. Cierra y vuelve a abrir PowerShell, y verifica que ambos comandos respondan:

```powershell
node -v
npm -v
```

### 3.2 Instalar y usar `cdxgen`

```powershell
# Instalar cdxgen de forma global
npm install -g @cyclonedx/cdxgen

# Generar el SBOM del proyecto en la raíz (bom.json)
cdxgen -o bom.json
```

---

## 4. Comparativa rápida

| Aspecto | `cyclonedx-maven-plugin` (configurado) | `@cyclonedx/cdxgen` (`npm`) |
|---|---|---|
| Requisitos | Solo Maven + Java (ya incluidos) | Requiere instalar Node.js + `npm` |
| Integración con `mvn clean package` | Automática en fase `package` | Ejecución manual o script externo |
| Embebido en el `.jar` | Sí (`META-INF/sbom/application.cdx.json`) | No (genera archivo suelto, ej. `bom.json`) |

---

## 5. Dónde se generan los archivos y cómo verlos

| Comando ejecutado | Archivo(s) generado(s) |
|---|---|
| `mvn clean package` | `target\classes\META-INF\sbom\application.cdx.json` (y dentro del `.jar`) |
| `mvn cyclonedx:makeAggregateBom` | `target\bom.json` y `target\bom.xml` |
| `cdxgen -o bom.json` | `bom.json` en la raíz del proyecto |

*(En el estado actual del proyecto, el BOM generado incluye **90 componentes** bajo el esquema CycloneDX **1.6**.)*

Para abrir o inspeccionar el archivo generado desde PowerShell:

```powershell
# Abrir con el programa predeterminado en Windows
start target\classes\META-INF\sbom\application.cdx.json

# O ver su contenido en la consola
Get-Content target\classes\META-INF\sbom\application.cdx.json

# O abrir los generados por mvn cyclonedx:makeAggregateBom
start target\bom.json
start target\bom.xml
```

---

## 6. Cómo verificar y analizar el SBOM

Un archivo `.cdx.json` no genera un reporte HTML por sí solo; está pensado para ser validado y consumido por herramientas de seguridad, calidad o visualización.

### 6.1 Validar la estructura del SBOM

- **Automático en Maven (ya incluido):** `cyclonedx-maven-plugin` valida el BOM contra el esquema 1.6 cada vez que lo genera (`CycloneDX: Writing and validating BOM`). No necesitas instalar ninguna herramienta extra solo para validarlo.
- **Con `cyclonedx-cli` (herramienta externa opcional):**

> [!NOTE]
> `cyclonedx` (`cyclonedx-cli`) es un programa externo independiente; **no viene incluido** con Maven ni con Windows. Si lo ejecutas sin instalarlo, PowerShell mostrará `El término 'cyclonedx' no se reconoce...`.
>
> Para instalarlo en Windows:
> 1. Descarga `cyclonedx-win-x64.exe` desde https://github.com/CycloneDX/cyclonedx-cli/releases.
> 2. Renómbralo a `cyclonedx.exe` y colócalo en una carpeta incluida en tu `PATH` (o ejecútalo con `.\cyclonedx.exe`).
> 3. Abre una nueva terminal PowerShell.

```powershell
# Validar formato y esquema
cyclonedx validate --input-file target\classes\META-INF\sbom\application.cdx.json

# Convertir entre JSON y XML
cyclonedx convert --input-file target\classes\META-INF\sbom\application.cdx.json --output-file target\bom.xml

# Comparar cambios de dependencias entre dos versiones
cyclonedx diff bom-anterior.json target\classes\META-INF\sbom\application.cdx.json
```

### 6.2 Buscar vulnerabilidades (CVEs)

CycloneDX **solo genera la lista de ingredientes** (componentes y versiones), pero no sabe si alguno tiene fallos de seguridad. **Trivy** y **Grype** son escáneres externos (ambos cumplen la misma función, basta con elegir uno) que leen ese SBOM, cruzan cada componente contra bases de datos públicas de vulnerabilidades (**CVEs**) y reportan qué librerías son vulnerables, su severidad y en qué versión se corrigen.

> [!NOTE]
> **Trivy** y **Grype** son programas CLI externos (con instalar **uno** es suficiente). La primera vez requieren **conexión a internet** para descargar su base de datos de CVEs, además de tener ya generado el archivo `target\classes\META-INF\sbom\application.cdx.json`:
> - **Trivy en Windows:** descarga el `.zip` de Windows 64-bit desde https://github.com/aquasecurity/trivy/releases, descomprime `trivy.exe` y colócalo en una carpeta de tu `PATH` (o ejecútalo con `.\trivy.exe`).
> - **Grype en Windows:** descarga el `.zip` de Windows (`windows_amd64`) desde https://github.com/anchore/grype/releases, descomprime `grype.exe` y colócalo en una carpeta de tu `PATH` (o ejecútalo con `.\grype.exe`).
> - **Alternativa con Docker (sin instalar binarios):** `docker run --rm -v ${PWD}:/src aquasec/trivy sbom /src/target/classes/META-INF/sbom/application.cdx.json`.

- **Trivy:**

```powershell
trivy sbom target\classes\META-INF\sbom\application.cdx.json
```

- **Grype:**

```powershell
grype sbom:target\classes\META-INF\sbom\application.cdx.json
```

#### Diferencia frente a OWASP Dependency-Check

| Aspecto | **Trivy / Grype** (con CycloneDX) | **OWASP Dependency-Check** |
|---|---|---|
| **Qué analizan** | Leen el SBOM (`application.cdx.json`) usando identificadores exactos (`purl` de Maven). | Analizan directamente el `pom.xml` y los `.jar` descargados (no usan SBOM). |
| **Base de datos y velocidad** | Descargan una base compacta propia en segundos y escanean rápido. | Descarga la base completa del **NVD**; es más pesado/lento y suele requerir una **API Key gratuita de NVD**. |
| **Precisión** | Alta (cruza `groupId:artifactId:version` exactos del `purl`). | Puede generar más falsos positivos al emparejar por nombre (CPE). |
| **Integración con Maven** | Se separa: Maven genera el SBOM y Trivy/Grype lo escanean. | Se suele integrar como plugin de Maven (`dependency-check-maven`) y genera su propio HTML en `target\`. |
| **Reutilización** | El mismo `application.cdx.json` sirve para Trivy, Grype, Dependency-Track, auditorías, etc. | El reporte solo sirve para esa ejecución puntual. |

### 6.3 Visualizar de forma gráfica

- **OWASP Dependency-Track:** plataforma web (desplegable con Docker) donde subes `application.cdx.json` para ver gráficas de riesgo, licencias, componentes desactualizados y alertas continuas.
- **Visores web de SBOM (ej. CycloneDX Sunshine):** permiten cargar el `.cdx.json` para explorar gráficamente el árbol de dependencias sin instalar un servidor.

### 6.4 Inspeccionar rápido en PowerShell (sin herramientas extra)

```powershell
$bom = Get-Content target\classes\META-INF\sbom\application.cdx.json -Raw | ConvertFrom-Json
$bom.components | Select-Object group, name, version | Format-Table -AutoSize
```
