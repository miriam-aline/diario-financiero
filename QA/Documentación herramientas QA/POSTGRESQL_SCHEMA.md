# 🐘 PostgreSQL Schema — Instalación en Windows 10, Auditoría y Consistencia con Flyway (`diario-financiero`)

> Esta guía documenta la configuración principal con **PostgreSQL** en `diario-financiero` (con **H2** reservado para pruebas automatizadas y el perfil opcional `h2`), cómo instalar PostgreSQL en **Windows 10**, cómo arrancar la aplicación para que **Flyway** genere las 8 tablas (`V1`–`V6`) y cómo inspeccionar tablas, columnas, claves, restricciones, índices, permisos y consistencia con `flyway_schema_history`.

---

## 1. Arquitectura integrada en el proyecto

- **PostgreSQL es el motor principal por defecto ([`application.yml`](../../src/main/resources/application.yml)):** configura `jdbc:postgresql://${POSTGRES_HOST:127.0.0.1}:${POSTGRES_PORT:5432}/${POSTGRES_DB:diario_financiero}`, `ddl-auto: validate` y `spring.flyway.enabled: true` leyendo credenciales exclusivamente por variables de entorno (`POSTGRES_*`), sin secretos fijos ni `driver-class-name` fijo.
- **H2 queda para pruebas y perfil opcional `h2` ([`application-h2.yml`](../../src/main/resources/application-h2.yml)):** las pruebas Maven (`./mvnw test`) y los workflows ligeros de CI usan H2 en memoria (`jdbc:h2:mem:...`), y en local puedes usar archivo H2 si arrancas con `SPRING_PROFILES_ACTIVE=h2`.
- **Dependencias ([`pom.xml`](../../pom.xml)):** `org.postgresql:postgresql` y `org.flywaydb:flyway-database-postgresql` (`runtime`, incluidas también en el perfil `-Pflyway`).
- **Protección en respaldos ([`RespaldoService.java`](../../src/main/java/com/diariofinanciero/service/RespaldoService.java)):** `BACKUP TO ?` es exclusivo de H2; cuando corre en PostgreSQL el servicio rechaza de forma controlada crear respaldos `.zip` en caliente (para respaldos en PostgreSQL usa `pg_dump`).

---

## 2. Instalación de PostgreSQL en Windows 10

### Opción A: Instalador oficial (con `pgAdmin 4` + `psql`)

1. Descarga el instalador para Windows x86-64 desde **https://www.postgresql.org/download/windows/** (versión recomendada: **PostgreSQL 16 o 17**).
2. Ejecuta el asistente:
   - Componentes: deja marcados **PostgreSQL Server**, **pgAdmin 4** y **Command Line Tools** (`psql`).
   - Puerto por defecto: **`5432`**.
   - Define una contraseña para el superusuario `postgres` (no la dejes vacía).
3. Agrega la carpeta `bin` al **`PATH`** de Windows si `psql` no se reconoce en PowerShell (normalmente `C:\Program Files\PostgreSQL\17\bin` o `16\bin`):

```powershell
# Comprobar en una nueva ventana de PowerShell
psql --version
```

### Opción B: Instalación rápida por `winget`

```powershell
winget install PostgreSQL.PostgreSQL.17
```

*(Luego abre una nueva ventana de PowerShell o agrega `C:\Program Files\PostgreSQL\17\bin` al `PATH`.)*

---

## 3. Crear usuario y base de datos para QA (principio de mínimo privilegio)

Conéctate como superusuario `postgres` (te pedirá la contraseña que definiste en el instalador):

```powershell
psql -U postgres -h 127.0.0.1 -p 5432
```

Dentro del prompt `postgres=#`, ejecuta (reemplaza la contraseña de ejemplo por una propia):

```sql
CREATE USER diario_app WITH PASSWORD 'DiarioPg_ChangeMe123!';
CREATE DATABASE diario_financiero OWNER diario_app;
\c diario_financiero
GRANT USAGE, CREATE ON SCHEMA public TO diario_app;
\q
```

---

## 4. Arrancar `diario-financiero` contra PostgreSQL (`V1`–`V6`)

En **Windows PowerShell** (Terminal 1):

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"

$env:SPRING_PROFILES_ACTIVE = "qa"
$env:POSTGRES_HOST = "127.0.0.1"
$env:POSTGRES_PORT = "5432"
$env:POSTGRES_DB = "diario_financiero"
$env:POSTGRES_USER = "diario_app"
$env:POSTGRES_PASSWORD = "DiarioPg_ChangeMe123!"

$env:QA_ADMIN_PASSWORD = "QaAdmin_ChangeMe123!"
$env:QA_USER_PASSWORD = "QaUser_ChangeMe123!"
$env:QA_AUDITOR_PASSWORD = "QaAudit_ChangeMe123!"

.\mvnw.cmd spring-boot:run
```

Al arrancar:
1. **Flyway** aplicará automáticamente `V1`–`V6` en el esquema `public` de PostgreSQL.
2. **Hibernate** validará que las entidades JPA coincidan con el esquema (`ddl-auto: validate`).

---

## 5. Explorar y auditar el esquema en `psql`

Conéctate a la base creada:

```powershell
psql -U diario_app -h 127.0.0.1 -p 5432 -d diario_financiero
```

### A. Comandos rápidos (`meta-commands` de `psql`)

```sql
-- 1. Listar todas las tablas en public (deben salir las 8 tablas de negocio + flyway_schema_history)
\dt public.*

-- 2. Inspeccionar columnas, tipos, defaults, índices y constraints de una tabla (ej. movimiento y compra_msi)
\d+ movimiento
\d+ compra_msi
\d+ app_users

-- 3. Listar todos los índices del esquema
\di public.*

-- 4. Ver permisos (privilegios) sobre tablas y secuencias
\dp public.*
```

### B. Consultas SQL de auditoría (para evidencia o exportación)

```sql
-- 1) Tablas existentes en esquema public
SELECT table_name, table_type
FROM information_schema.tables
WHERE table_schema = 'public'
ORDER BY table_name;

-- 2) Columnas, nulabilidad, tipos exactos y valores por defecto
SELECT table_name, ordinal_position, column_name, data_type,
       numeric_precision, numeric_scale, character_maximum_length,
       is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = 'public'
ORDER BY table_name, ordinal_position;

-- 3) Claves primarias (PK), foráneas (FK), únicas (UNIQUE) y reglas CHECK
SELECT conrelid::regclass AS tabla,
       conname AS restriccion,
       CASE contype
           WHEN 'p' THEN 'PRIMARY KEY'
           WHEN 'f' THEN 'FOREIGN KEY'
           WHEN 'u' THEN 'UNIQUE'
           WHEN 'c' THEN 'CHECK'
       END AS tipo,
       pg_get_constraintdef(oid) AS definicion
FROM pg_constraint
WHERE connamespace = 'public'::regnamespace
ORDER BY conrelid::regclass::text, contype, conname;

-- 4) Índices creados en public
SELECT tablename, indexname, indexdef
FROM pg_indexes
WHERE schemaname = 'public'
ORDER BY tablename, indexname;

-- 5) Permisos por rol y tabla
SELECT grantee, table_name, privilege_type
FROM information_schema.role_table_grants
WHERE table_schema = 'public'
ORDER BY table_name, grantee, privilege_type;

-- 6) Historial Flyway registrado en PostgreSQL
SELECT installed_rank, version, description, script, checksum, success, installed_on
FROM flyway_schema_history
ORDER BY installed_rank;
```

---

## 6. Cómo interpretar la salida para validar consistencia con Flyway

Al revisar los resultados, verifica estos **6 puntos clave** frente a [`V1`–`V6`](../../src/main/resources/db/migration/):

| Qué revisas | Salida esperada en `diario_financiero` | Qué confirma |
|---|---|---|
| **Tablas (`\dt`)** | `app_users`, `categoria`, `compra_msi`, `cuenta`, `entrada_diario`, `flyway_schema_history`, `movimiento`, `recurrente`, `regla_categoria` (9 en total) | Todas las migraciones `V1`–`V6` crearon sus tablas sin sobrantes |
| **Tipos monetarios** | `monto`, `presupuesto_mensual`, `monto_total` como `numeric(19,2)` | Precisión decimal exacta (`DECIMAL(19, 2)`), sin errores de punto flotante |
| **Identidades** | `id` como `bigint` con `identity` (`GENERATED BY DEFAULT`) | Generación estándar compatible entre H2 y PostgreSQL |
| **Restricciones (`pg_constraint`)** | `ck_movimiento_monto_positivo`, `ck_cuenta_tipo`, `ck_msi_pagadas_rango`, `fk_movimiento_categoria`, etc. | Reglas de negocio e integridad referencial activas a nivel BD |
| **Índices (`pg_indexes`)** | `idx_movimiento_fecha`, `idx_movimiento_categoria`, `idx_movimiento_cuenta`, `uk_movimiento_hash_importacion`, etc. | Consultas frecuentes e idempotencia de importación CSV indexadas |
| **`flyway_schema_history`** | Versiones `1` a `6` con `success = t` (true) | Cero migraciones fallidas o pendientes |

También puedes validar checksums desde Maven contra PostgreSQL ejecutando:

```powershell
.\mvnw.cmd -Pflyway -o flyway:info flyway:validate `
  "-Dflyway.url=jdbc:postgresql://127.0.0.1:5432/diario_financiero" `
  "-Dflyway.user=diario_app" `
  "-Dflyway.password=DiarioPg_ChangeMe123!"
```

---

## 7. Generar entregable HTML visual (`QA/postgres/schema-audit.html`)

El repositorio incluye [`QA/postgres/generar-reporte-schema.ps1`](../postgres/generar-reporte-schema.ps1), que consulta los catálogos reales de PostgreSQL (`pg_tables`, `information_schema.columns`, `pg_constraint`, `pg_indexes`, `role_table_grants` y `flyway_schema_history`) y genera un reporte HTML interactivo (tarjetas KPI, detección automática de índices redundantes, pestañas y filtros):

```powershell
$env:POSTGRES_PASSWORD = "DiarioPg_ChangeMe123!"
.\QA\postgres\generar-reporte-schema.ps1
Start-Process QA\postgres\schema-audit.html
```

*(Si no defines `$env:POSTGRES_PASSWORD`, el script te pedirá la contraseña de `diario_app` de forma oculta y la limpiará al terminar.)*
