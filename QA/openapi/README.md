# Evidencias y Contrato OpenAPI (`QA/openapi/`)

## Alcance y seguridad

- **SpringDoc OpenAPI (`3.2.1`)** está configurado en [application.yml](../../src/main/resources/application.yml) con:
  - `springdoc.paths-to-match: /api/**` (documenta exclusivamente endpoints REST internos bajo `/api/**`, actualmente `GET /api/graficas`, sin exponer vistas Thymeleaf ni formularios SSR).
  - `springdoc.swagger-ui.enabled: false` (sin UI pública).
  - `springdoc.api-docs.enabled: ${SPRINGDOC_API_DOCS_ENABLED:false}` (deshabilitado por defecto fuera de CI).
- **Spring Security y CSRF permanecen activos**: `/v3/api-docs` requiere sesión autenticada.
- Que `OASDiff` no detecte cambios incompatibles verifica únicamente **compatibilidad del contrato**, no ausencia de vulnerabilidades de seguridad.

## Archivos en esta carpeta

- `QA/openapi/openapi.json`: especificación base aprobada en `main`.
- `QA/openapi/openapi-current.json`: especificación generada para la versión candidata (artefacto de CI).
- `QA/openapi/validation-report.txt`: resultado de la validación estructural y de alcance `/api/**` (artefacto de CI).
- `QA/openapi/diff-report.md`: reporte de comparación generado por `OASDiff` (artefacto de CI).

## Cómo actualizar `QA/openapi/openapi.json` después de aprobar cambios

1. Implementa y revisa los cambios en los endpoints `/api/**` y sus pruebas (`OpenApiContractTest`).
2. Si el cambio es intencional (idealmente versionado o compatible hacia atrás según la política del equipo), genera la especificación candidata desde una sesión autenticada con `SPRINGDOC_API_DOCS_ENABLED=true` o descarga `openapi-current.json` desde los artefactos del workflow `openapi-diff`.
3. Reemplaza `QA/openapi/openapi.json` con la especificación revisada y formateada (`jq -S '.'`) e inclúyela en el Pull Request aprobado.
4. No sobrescribas `QA/openapi/openapi.json` automáticamente en CI: la actualización debe ser explícita y revisada por código.
