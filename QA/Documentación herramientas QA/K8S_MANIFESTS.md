# ☸️ K8s Manifests (Manifiestos Kubernetes + Auditoría QA sin Docker) — `diario-financiero`

> Esta guía documenta los manifiestos de Kubernetes endurecidos (`hardened`) en [`k8s/`](../../k8s/) y cómo validarlos estáticamente con **Python (`venv`)**, **yamllint** y **Checkov** sin necesidad de instalar Docker ni levantar un clúster local.

---

## 1. ¿Es necesario Docker?

No. La auditoría de manifiestos Kubernetes trabaja sobre los archivos declarativos YAML antes de desplegar:

- **No requiere Docker Desktop, Podman ni clúster** para validar sintaxis, formato ni reglas de seguridad CIS / Kubernetes.
- **Entorno aislado en Python (`venv`):** las herramientas `yamllint` y `checkov` se instalan dentro de `.venv/` (ignorado en [`.gitignore`](../../.gitignore)) sin tocar dependencias Java/Node ni contaminar el sistema operativo.
- Docker solo haría falta en una fase posterior si quisieras construir y ejecutar la imagen del contenedor localmente (y recuerda que en [`k8s/deployment.yaml`](../../k8s/deployment.yaml) se mantiene la imagen de referencia hasta publicar con `sha256` en un registry).

---

## 2. Manifiestos creados en [`k8s/`](../../k8s/)

| Archivo | Propósito | Endurecimiento / detalle clave |
| --- | --- | --- |
| [`k8s/namespace.yaml`](../../k8s/namespace.yaml) | Aísla la aplicación del namespace `default` | Namespace `diario-financiero` con etiquetas de **Pod Security Standards (`restricted`)**. |
| [`k8s/configmap.yaml`](../../k8s/configmap.yaml) | Variables de entorno no sensibles en clúster | `SERVER_ADDRESS="0.0.0.0"`, `POSTGRES_HOST="postgres-service"`, `SPRING_CONFIG_IMPORT="optional:configtree:/var/run/secrets/db/"` y `SPRINGDOC_*="false"`. |
| [`k8s/deployment.yaml`](../../k8s/deployment.yaml) | Despliegue endurecido de la app Spring Boot | `runAsNonRoot: true`, UID/GID/`fsGroup` `10001`, `seccompProfile: RuntimeDefault`, `readOnlyRootFilesystem: true`, `allowPrivilegeEscalation: false`, `capabilities.drop: [ALL]`, `automountServiceAccountToken: false`, requests/limits de CPU y memoria, probes en `/login`, `emptyDir` para `tmp` y `backups`, y secreto `diario-financiero-db-secret` montado en `/var/run/secrets/db` (`defaultMode: 0400`). |
| [`k8s/service.yaml`](../../k8s/service.yaml) | Exposición interna dentro del clúster | Tipo `ClusterIP` mapeando puerto `80` hacia `8080`. |
| [`k8s/networkpolicy.yaml`](../../k8s/networkpolicy.yaml) | Microsegmentación de red de entrada y salida | **Ingress:** TCP `8080`. **Egress:** TCP `5432` (PostgreSQL) y DNS `53` (UDP/TCP). |

### Cambio mínimo compatible en `application.yml`

En [`src/main/resources/application.yml`](../../src/main/resources/application.yml), `server.address` pasó de un valor fijo a `${SERVER_ADDRESS:127.0.0.1}`:

- **En desarrollo local (sin definir `SERVER_ADDRESS`):** sigue escuchando solo en `127.0.0.1:8080`.
- **En Kubernetes:** el `ConfigMap` inyecta `SERVER_ADDRESS="0.0.0.0"` para aceptar tráfico del `Service` y de los probes de kubelet.

### Manejo de secretos y excepciones en Checkov

- **`CKV_K8S_35` (secretos como archivos, no como variables de entorno):** en lugar de inyectar la contraseña de PostgreSQL con `env.valueFrom.secretKeyRef`, el `Deployment` monta `diario-financiero-db-secret` como archivo de solo lectura en `/var/run/secrets/db` (`defaultMode: 0400`) y Spring Boot lo lee automáticamente gracias a `SPRING_CONFIG_IMPORT="optional:configtree:/var/run/secrets/db/"`.
- **`CKV_K8S_43` (digest `@sha256` en imagen):** suprimido explícitamente en `Deployment.metadata.annotations` (`checkov.io/skip1`) con justificación porque la imagen es de referencia local hasta publicarse en un registry con digest inmutable.

---

## 3. Herramientas QA en [`QA/k8s/`](../k8s/)

- [`QA/k8s/requirements.txt`](../k8s/requirements.txt): fija las versiones `yamllint==1.38.0` y `checkov==3.4.15`.
- [`QA/k8s/.yamllint.yml`](../k8s/.yamllint.yml): reglas de formato/sintaxis YAML para los manifiestos de Kubernetes (`new-lines: type: platform` para aceptar LF en macOS/Linux y CRLF en Windows).
- [`QA/k8s/generar-reporte-k8s.py`](../k8s/generar-reporte-k8s.py): script Python multiplataforma (macOS/Linux/Windows) que ejecuta `yamllint` + `checkov` y genera ambos entregables de auditoría.
- Reporte visual HTML autocontenido (con KPIs, buscador y filtros): [`QA/k8s/reports/k8s-audit.html`](../k8s/reports/k8s-audit.html).
- Reporte JUnit XML exportable para CI/entregables: [`QA/k8s/reports/checkov-junit.xml`](../k8s/reports/checkov-junit.xml).
- Workflow automatizado en GitHub Actions (PR + ejecución manual): [`.github/workflows/k8s-audit.yml`](../../.github/workflows/k8s-audit.yml), que sube el artefacto `k8s-audit-report` por **30 días**.

---

## 4. Comandos para configurar y ejecutar la auditoría

> El comando `checkov` usa `--skip-download` para ejecutarse completamente offline sin consultar el API de Prisma Cloud.

### macOS / Linux (`zsh` / `bash`)

```zsh
# 1. Crear entorno virtual Python (solo la primera vez)
python3 -m venv .venv
.venv/bin/pip install -r QA/k8s/requirements.txt

# 2. Auditoría completa en un solo comando (yamllint + Checkov + HTML visual + JUnit XML)
.venv/bin/python QA/k8s/generar-reporte-k8s.py
open QA/k8s/reports/k8s-audit.html

# Alternativa manual paso a paso:
.venv/bin/python -m yamllint -c QA/k8s/.yamllint.yml k8s/
.venv/bin/python -m checkov.main -d k8s --framework kubernetes --skip-download --compact --output cli --output junitxml --output-file-path console,QA/k8s/reports/checkov-junit.xml
```

### Windows PowerShell

> En Windows, `checkov` suele instalarse como script/launcher (`checkov.cmd`) en lugar de `checkov.exe`, por eso se invoca mediante `.\.venv\Scripts\python.exe -m ...`, que funciona igual sin errores de ruta.

```powershell
# 1. Crear entorno virtual Python (solo la primera vez; requiere Python 3.10+)
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r QA\k8s\requirements.txt

# 2. Auditoría completa en un solo comando (yamllint + Checkov + HTML visual + JUnit XML)
.\.venv\Scripts\python.exe QA\k8s\generar-reporte-k8s.py
Start-Process QA\k8s\reports\k8s-audit.html

# Alternativa manual paso a paso:
.\.venv\Scripts\python.exe -m yamllint -c QA\k8s\.yamllint.yml k8s\
.\.venv\Scripts\python.exe -m checkov.main -d k8s --framework kubernetes --skip-download --compact --output cli --output junitxml --output-file-path console,QA\k8s\reports\checkov-junit.xml
```

---

## 5. Interpretación de resultados esperados

- **`yamllint`:** salida vacía con código de salida `0` indica que los 5 YAML cumplen sintaxis, indentación y formato.
- **`checkov`:** reporta:
  - **Sin fallos (`Failed checks: 0`)** — sin hallazgos bloqueantes en los recursos Kubernetes. Destacan unos ~30 controles que evalúan directamente la aplicación (usuario no-root/UID alto, sistema de archivos raíz de solo lectura, eliminación de capacidades y escalación de privilegios, límites de CPU/memoria, probes, perfil `seccomp`, secretos montados como archivo vía `configtree`, namespace distinto de `default` y existencia de `NetworkPolicy`). El resto de controles que Checkov suma como aprobados corresponden a componentes del clúster (API server, etcd, kubelet, audit-log) que pasan automáticamente porque el `Deployment` no los usa.
  - `Skipped checks: 1` — `CKV_K8S_43` (digest de imagen diferido al publicar en registry).
  - *Nota sobre alcance:* las etiquetas Pod Security Standards (`restricted`) en `k8s/namespace.yaml` y los puertos específicos (`Ingress` `8080`, `Egress` `5432`/`53`) en `k8s/networkpolicy.yaml` están configurados en los manifiestos y revisados manualmente; Checkov únicamente comprueba que exista una `NetworkPolicy` asociada (`CKV2_K8S_6`).
- **Si despliegas en un clúster real más adelante:** crea primero el secreto de base de datos sin guardarlo en Git:

```zsh
kubectl -n diario-financiero create secret generic diario-financiero-db-secret \
  --from-literal=SPRING_DATASOURCE_PASSWORD='TU_PASSWORD_SEGURO'
```
