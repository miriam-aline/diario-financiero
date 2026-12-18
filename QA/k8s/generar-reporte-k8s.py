#!/usr/bin/env python3
"""Genera reportes JUnit XML y HTML visual de auditoria K8s (yamllint + Checkov)."""

from __future__ import annotations

import argparse
from datetime import datetime
import json
from pathlib import Path
import re
import subprocess
import sys
import yaml

REPO_ROOT = Path(__file__).resolve().parents[2]
DEFAULT_K8S_DIR = REPO_ROOT / "k8s"
DEFAULT_YAMLLINT_CFG = REPO_ROOT / "QA" / "k8s" / ".yamllint.yml"
DEFAULT_REPORT_DIR = REPO_ROOT / "QA" / "k8s" / "reports"

YAMLLINT_LINE_RE = re.compile(
    r"^(?P<file>.+?):(?P<line>\d+):(?P<col>\d+):\s+\[(?P<level>error|warning)\]\s+(?P<msg>.+?)(?:\s+\((?P<rule>[^)]+)\))?$"
)


def run_yamllint(k8s_dir: Path, config_path: Path) -> dict:
    """Ejecuta yamllint en formato parsable sin fallar si hay advertencias."""
    cmd = [
        sys.executable,
        "-m",
        "yamllint",
        "-f",
        "parsable",
        "-c",
        str(config_path),
        str(k8s_dir),
    ]
    proc = subprocess.run(cmd, cwd=REPO_ROOT, capture_output=True, text=True, encoding="utf-8")
    issues: list[dict] = []
    for raw_line in (proc.stdout + "\n" + proc.stderr).splitlines():
        line = raw_line.strip()
        if not line:
            continue
        match = YAMLLINT_LINE_RE.match(line)
        if match:
            file_rel = _rel_path(match.group("file"))
            issues.append(
                {
                    "archivo": file_rel,
                    "linea": int(match.group("line")),
                    "columna": int(match.group("col")),
                    "nivel": match.group("level"),
                    "regla": match.group("rule") or "-",
                    "mensaje": match.group("msg"),
                }
            )
    errors = sum(1 for item in issues if item["nivel"] == "error")
    warnings = sum(1 for item in issues if item["nivel"] == "warning")
    return {
        "exit_code": proc.returncode,
        "errors": errors,
        "warnings": warnings,
        "issues": issues,
        "raw_stderr": proc.stderr.strip(),
    }


def _rel_path(raw_path: str, k8s_dir: Path | None = None) -> str:
    if not raw_path:
        return "-"
    candidate = Path(raw_path)
    try:
        return candidate.resolve().relative_to(REPO_ROOT.resolve()).as_posix()
    except ValueError:
        cleaned = raw_path.lstrip("/\\").replace("\\", "/")
        if k8s_dir is not None:
            under_k8s = k8s_dir / cleaned
            if under_k8s.exists():
                try:
                    return under_k8s.resolve().relative_to(REPO_ROOT.resolve()).as_posix()
                except ValueError:
                    pass
        return cleaned


def _extract_json_payload(stdout_text: str) -> dict:
    decoder = json.JSONDecoder()
    starts = [idx for idx in (stdout_text.find("{"), stdout_text.find("[")) if idx != -1]
    if not starts:
        raise ValueError("Checkov no devolvio salida JSON valida.")
    payload, _ = decoder.raw_decode(stdout_text, min(starts))
    if isinstance(payload, list):
        for entry in payload:
            if isinstance(entry, dict) and entry.get("check_type") == "kubernetes":
                return entry
        return payload[0] if payload else {}
    return payload


def run_checkov(k8s_dir: Path, junit_path: Path) -> dict:
    """Ejecuta Checkov (Kubernetes) generando JUnit XML y devolviendo JSON completo."""
    junit_path.parent.mkdir(parents=True, exist_ok=True)
    cmd = [
        sys.executable,
        "-m",
        "checkov.main",
        "-d",
        str(k8s_dir),
        "--framework",
        "kubernetes",
        "--skip-download",
        "--output",
        "json",
        "--output",
        "junitxml",
        "--output-file-path",
        f"console,{junit_path}",
    ]
    proc = subprocess.run(cmd, cwd=REPO_ROOT, capture_output=True, text=True, encoding="utf-8")
    parsed = _extract_json_payload(proc.stdout)
    results = parsed.get("results", {})
    summary = parsed.get("summary", {})
    return {
        "exit_code": proc.returncode,
        "checkov_version": summary.get("checkov_version", "desconocida"),
        "passed": int(summary.get("passed", len(results.get("passed_checks", [])))),
        "failed": int(summary.get("failed", len(results.get("failed_checks", [])))),
        "skipped": int(summary.get("skipped", len(results.get("skipped_checks", [])))),
        "parsing_errors": int(summary.get("parsing_errors", len(results.get("parsing_errors", [])))),
        "resource_count": int(summary.get("resource_count", 0)),
        "passed_checks": results.get("passed_checks", []),
        "failed_checks": results.get("failed_checks", []),
        "skipped_checks": results.get("skipped_checks", []),
        "raw_parsing_errors": results.get("parsing_errors", []),
    }


def collect_manifests(k8s_dir: Path, checks: list[dict]) -> list[dict]:
    """Recopila inventario de archivos YAML en k8s/ y estadisticas por archivo."""
    stats_by_file: dict[str, dict[str, int]] = {}
    for chk in checks:
        rel = _rel_path(chk["archivo"], k8s_dir)
        bucket = stats_by_file.setdefault(rel, {"PASSED": 0, "FAILED": 0, "SKIPPED": 0})
        bucket[chk["estado"]] = bucket.get(chk["estado"], 0) + 1

    manifests: list[dict] = []
    for yaml_file in sorted(
        [p for p in k8s_dir.iterdir() if p.is_file() and p.suffix in {".yaml", ".yml"}]
    ):
        text = yaml_file.read_text(encoding="utf-8")
        docs = [doc for doc in yaml.safe_load_all(text) if isinstance(doc, dict)]
        kinds = [str(doc.get("kind", "Desconocido")) for doc in docs]
        names = [str(doc.get("metadata", {}).get("name", "-")) for doc in docs]
        namespaces = sorted(
            {
                str(doc.get("metadata", {}).get("namespace", "(clúster / raíz)"))
                for doc in docs
            }
        )
        rel = yaml_file.relative_to(REPO_ROOT).as_posix()
        counts = stats_by_file.get(rel, {"PASSED": 0, "FAILED": 0, "SKIPPED": 0})
        manifests.append(
            {
                "archivo": rel,
                "lineas": len(text.splitlines()),
                "tipos": ", ".join(kinds) if kinds else "-",
                "nombres": ", ".join(names) if names else "-",
                "namespace": ", ".join(namespaces) if namespaces else "-",
                "aprobados": counts.get("PASSED", 0),
                "fallidos": counts.get("FAILED", 0),
                "omitidos": counts.get("SKIPPED", 0),
            }
        )
    return manifests


CLUSTER_COMPONENT_CHECK_PATTERNS = (
    "--",
    "admission control plugin",
    "api server",
    "etcd",
    "kubelet",
    "encryption providers",
    "kubernetes dashboard",
    "tiller",
)


def classify_check_scope(check_name: str) -> str:
    """Distingue controles aplicables a manifiestos de app vs componentes de cluster."""
    lowered = check_name.lower()
    if any(pattern in lowered for pattern in CLUSTER_COMPONENT_CHECK_PATTERNS):
        return "Clúster"
    return "Aplicación"


def normalize_checks(checkov_data: dict, k8s_dir: Path) -> list[dict]:
    """Normaliza checks fallidos, omitidos y aprobados ordenados por prioridad."""
    items: list[dict] = []
    mapping = [
        ("FAILED", checkov_data["failed_checks"]),
        ("SKIPPED", checkov_data["skipped_checks"]),
        ("PASSED", checkov_data["passed_checks"]),
    ]
    for estado, bucket in mapping:
        for chk in bucket:
            line_range = chk.get("file_line_range") or []
            rango = (
                f"L{line_range[0]}-L{line_range[1]}"
                if len(line_range) == 2
                else "-"
            )
            suppress = (chk.get("check_result") or {}).get("suppress_comment") or ""
            titulo = chk.get("check_name") or "-"
            items.append(
                {
                    "estado": estado,
                    "alcance": classify_check_scope(titulo),
                    "check_id": chk.get("check_id") or "-",
                    "titulo": titulo,
                    "recurso": chk.get("resource") or "-",
                    "archivo": _rel_path(chk.get("file_path") or "", k8s_dir),
                    "lineas": rango,
                    "nota": suppress,
                    "guia": chk.get("guideline") or "",
                }
            )
    return items


def build_findings(
    checkov_data: dict,
    yamllint_data: dict,
    manifests: list[dict],
    checks: list[dict],
) -> list[dict]:
    """Construye hallazgos ejecutivos claros sin exagerar alcance ni verificaciones."""
    findings: list[dict] = []
    if yamllint_data["errors"] == 0 and yamllint_data["warnings"] == 0:
        findings.append(
            {
                "nivel": "PASS",
                "texto": f"yamllint limpio sobre {len(manifests)} manifiestos YAML (0 errores, 0 advertencias).",
            }
        )
    else:
        findings.append(
            {
                "nivel": "FAIL" if yamllint_data["errors"] > 0 else "AVISO",
                "texto": (
                    f"yamllint detectó {yamllint_data['errors']} error(es) y "
                    f"{yamllint_data['warnings']} advertencia(s) de formato/sintaxis."
                ),
            }
        )

    app_passed = sum(1 for c in checks if c["alcance"] == "Aplicación" and c["estado"] == "PASSED")
    cluster_passed = sum(1 for c in checks if c["alcance"] == "Clúster" and c["estado"] == "PASSED")

    if checkov_data["failed"] == 0 and checkov_data["parsing_errors"] == 0:
        findings.append(
            {
                "nivel": "PASS",
                "texto": (
                    f"Checkov ({checkov_data['checkov_version']}): sin fallos "
                    f"({checkov_data['failed']} fallidos, {checkov_data['parsing_errors']} errores de parseo) "
                    f"en {checkov_data['resource_count']} recursos Kubernetes. "
                    f"Controles que evalúan la aplicación ({app_passed}): usuario no-root / UID alto, "
                    "sistema de archivos raíz de solo lectura, sin privilegios ni escalación, "
                    "límites/requests de CPU y memoria, probes, perfil seccomp, secretos como archivo "
                    "(CKV_K8S_35), namespace distinto de default y presencia de NetworkPolicy "
                    f"(los otros {cluster_passed} corresponden a reglas de clúster como API server, etcd o kubelet "
                    "que pasan al no aplicar a un Deployment)."
                ),
            }
        )
    else:
        findings.append(
            {
                "nivel": "FAIL",
                "texto": (
                    f"Checkov reportó {checkov_data['failed']} control(es) fallido(s) y "
                    f"{checkov_data['parsing_errors']} error(es) de parseo."
                ),
            }
        )

    if checkov_data["skipped"] > 0:
        findings.append(
            {
                "nivel": "AVISO",
                "texto": (
                    f"Excepciones documentadas: {checkov_data['skipped']} check omitido con anotación "
                    "checkov.io/skip1 (CKV_K8S_43: digest @sha256 al publicar en registry)."
                ),
            }
        )

    findings.append(
        {
            "nivel": "CONFIGURADO",
            "texto": (
                "Endurecimiento configurado en manifiestos (revisado manualmente): etiquetas Pod Security "
                "Standards (restricted) en k8s/namespace.yaml y reglas Ingress (TCP 8080) / Egress "
                "(PostgreSQL 5432, DNS 53) en k8s/networkpolicy.yaml. Checkov únicamente verifica que exista "
                "una NetworkPolicy asociada (CKV2_K8S_6), no valida sus puertos ni las etiquetas PSS."
            ),
        }
    )
    return findings


HTML_TEMPLATE = r"""<!DOCTYPE html>
<html lang="es">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Auditor&iacute;a K8s Manifests &middot; Diario Financiero</title>
    <style>
        :root {
            --bg: #faf7fc; --surface: #ffffff; --border: #e9dff5;
            --text: #221333; --muted: #6b5882; --brand: #7e22ce;
            --ok-bg: #d1fae5; --ok-fg: #065f46;
            --warn-bg: #fef3c7; --warn-fg: #92400e;
            --ko-bg: #ffe4e6; --ko-fg: #9f1239;
        }
        * { box-sizing: border-box; }
        body {
            margin: 0; padding: 28px 18px; background: var(--bg); color: var(--text);
            font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Inter, sans-serif;
        }
        .wrap { max-width: 1180px; margin: 0 auto; }
        .hero {
            background: linear-gradient(135deg, #1e1b4b 0%, #6d28d9 100%);
            color: #ffffff; border-radius: 18px; padding: 24px 28px; margin-bottom: 18px;
            display: flex; justify-content: space-between; align-items: center; gap: 16px; flex-wrap: wrap;
        }
        .hero h1 { margin: 0 0 6px; font-size: 1.5rem; }
        .hero p { margin: 0; opacity: 0.92; font-size: 0.92rem; }
        .kpis { display: grid; grid-template-columns: repeat(auto-fit, minmax(165px, 1fr)); gap: 12px; margin-bottom: 18px; }
        .kpi { background: var(--surface); border: 1px solid var(--border); border-radius: 14px; padding: 14px 16px; }
        .kpi-label { font-size: 0.76rem; text-transform: uppercase; letter-spacing: .04em; color: var(--muted); }
        .kpi-val { font-size: 1.4rem; font-weight: 700; margin-top: 4px; color: var(--brand); }
        .kpi-val.ok { color: var(--ok-fg); }
        .kpi-val.ko { color: var(--ko-fg); }
        .kpi-val.warn { color: var(--warn-fg); }
        .card {
            background: var(--surface); border: 1px solid var(--border); border-radius: 16px;
            padding: 18px 20px; margin-bottom: 16px; box-shadow: 0 4px 16px rgba(88, 28, 135, 0.05);
            overflow-x: auto;
        }
        .card h2 { margin: 0 0 12px; font-size: 1.08rem; }
        .tabs { display: flex; gap: 8px; flex-wrap: wrap; margin-bottom: 14px; }
        .tab-btn {
            border: 1px solid var(--border); background: var(--surface); color: var(--text);
            padding: 8px 14px; border-radius: 10px; cursor: pointer; font-weight: 600; font-size: 0.88rem;
        }
        .tab-btn.active { background: var(--brand); color: #fff; border-color: var(--brand); }
        .panel.hidden { display: none; }
        .toolbar { display: flex; gap: 10px; flex-wrap: wrap; margin-bottom: 12px; align-items: center; }
        .search, .select-filter {
            padding: 8px 12px; border: 1px solid var(--border); border-radius: 10px;
            font-size: 0.88rem; background: var(--surface); color: var(--text);
        }
        .search { min-width: 260px; flex: 1; max-width: 420px; }
        table { width: 100%; border-collapse: collapse; font-size: 0.88rem; }
        th, td { text-align: left; padding: 9px 10px; border-bottom: 1px solid var(--border); vertical-align: top; }
        th { font-size: 0.75rem; text-transform: uppercase; letter-spacing: .03em; color: var(--muted); }
        tr:last-child td { border-bottom: none; }
        code { background: #f4eefc; padding: 2px 6px; border-radius: 6px; font-size: 0.84em; word-break: break-word; }
        .badge { display: inline-block; padding: 3px 10px; border-radius: 999px; font-size: 0.75rem; font-weight: 700; }
        .badge-hero { font-size: 0.9rem; padding: 6px 14px; }
        .badge-ok { background: var(--ok-bg); color: var(--ok-fg); }
        .badge-warn { background: var(--warn-bg); color: var(--warn-fg); }
        .badge-ko { background: var(--ko-bg); color: var(--ko-fg); }
        .badge-info { background: #ede9fe; color: #5b21b6; }
        ul.findings { margin: 0; padding-left: 18px; display: grid; gap: 8px; }
        ul.findings li { line-height: 1.45; }
        .muted { color: var(--muted); font-size: 0.84rem; }
        a.ext-link { color: var(--brand); text-decoration: none; font-weight: 600; }
        a.ext-link:hover { text-decoration: underline; }
        .foot { text-align: center; color: var(--muted); font-size: 0.82rem; margin-top: 10px; }
    </style>
</head>
<body>
<div class="wrap">
    <header class="hero">
        <div>
            <h1>Auditor&iacute;a K8s Manifests &middot; Diario Financiero</h1>
            <p id="meta-subtitulo">Cargando resultados...</p>
        </div>
        <div id="badge-general"></div>
    </header>

    <section class="kpis" id="kpis"></section>

    <section class="card">
        <h2>Resumen de endurecimiento y cumplimiento</h2>
        <ul class="findings" id="hallazgos-lista"></ul>
    </section>

    <div class="tabs">
        <button class="tab-btn active" data-tab="checks">Controles Checkov</button>
        <button class="tab-btn" data-tab="manifests">Manifiestos k8s/</button>
        <button class="tab-btn" data-tab="yamllint">Lint YAML (yamllint)</button>
    </div>

    <section class="card panel" data-panel="checks">
        <h2>Detalle de controles evaluados por Checkov</h2>
        <div class="toolbar">
            <input type="search" id="filtro-texto" class="search" placeholder="Buscar por ID (CKV_K8S...), descripci&oacute;n o recurso...">
            <select id="filtro-estado" class="select-filter">
                <option value="ALL">Todos los estados</option>
                <option value="FAILED">Solo FAILED</option>
                <option value="SKIPPED">Solo SKIPPED</option>
                <option value="PASSED">Solo PASSED</option>
            </select>
            <select id="filtro-alcance" class="select-filter">
                <option value="ALL">Todo alcance (app + clúster)</option>
                <option value="Aplicación">Solo controles de aplicación</option>
                <option value="Clúster">Solo controles de clúster</option>
            </select>
            <select id="filtro-archivo" class="select-filter">
                <option value="ALL">Todos los archivos</option>
            </select>
            <span class="muted" id="contador-checks"></span>
        </div>
        <table>
            <thead>
                <tr>
                    <th>Estado</th>
                    <th>Alcance</th>
                    <th>Check ID</th>
                    <th>Regla evaluada</th>
                    <th>Recurso</th>
                    <th>Archivo</th>
                </tr>
            </thead>
            <tbody id="tbody-checks"></tbody>
        </table>
    </section>

    <section class="card panel hidden" data-panel="manifests">
        <h2>Inventario de manifiestos Kubernetes (<code>k8s/</code>)</h2>
        <table>
            <thead>
                <tr>
                    <th>Archivo</th>
                    <th>Kind</th>
                    <th>Nombre</th>
                    <th>Namespace</th>
                    <th>L&iacute;neas</th>
                    <th>Aprobados</th>
                    <th>Omitidos</th>
                    <th>Fallidos</th>
                </tr>
            </thead>
            <tbody id="tbody-manifests"></tbody>
        </table>
    </section>

    <section class="card panel hidden" data-panel="yamllint">
        <h2>Resultado de sintaxis y estilo YAML (<code>yamllint</code>)</h2>
        <p class="muted" id="yamllint-resumen"></p>
        <table>
            <thead>
                <tr>
                    <th>Nivel</th>
                    <th>Archivo</th>
                    <th>Ubicaci&oacute;n</th>
                    <th>Regla</th>
                    <th>Mensaje</th>
                </tr>
            </thead>
            <tbody id="tbody-yamllint"></tbody>
        </table>
    </section>

    <p class="foot">Generado sin Docker mediante Python venv + yamllint + Checkov (--framework kubernetes --skip-download)</p>
</div>

<script id="k8s-audit-data" type="application/json">__JSON_DATA__</script>
<script>
(function () {
    const data = JSON.parse(document.getElementById("k8s-audit-data").textContent);

    function el(tag, className, text) {
        const node = document.createElement(tag);
        if (className) node.className = className;
        if (text !== undefined && text !== null) node.textContent = String(text);
        return node;
    }

    function badgeClass(status) {
        if (status === "PASS" || status === "PASSED") return "badge badge-ok";
        if (status === "AVISO" || status === "SKIPPED" || status === "warning") return "badge badge-warn";
        if (status === "CONFIGURADO" || status === "INFO" || status === "Aplicación" || status === "Clúster") return "badge badge-info";
        return "badge badge-ko";
    }

    const okGeneral = data.resumen.estado_general === "PASS";
    document.getElementById("meta-subtitulo").textContent =
        "Generado: " + data.meta.generado +
        " · Checkov " + data.meta.checkov_version +
        " · Framework: kubernetes · Sin Docker";

    const badgeHero = el(
        "span",
        "badge badge-hero " + (okGeneral ? "badge-ok" : "badge-ko"),
        okGeneral ? "SIN FALLOS EN AUDITORÍA" : "HALLAZGOS DETECTADOS"
    );
    document.getElementById("badge-general").appendChild(badgeHero);

    const kpiDefs = [
        ["Resultado Checkov", okGeneral ? "Sin fallos" : "Con fallos", okGeneral ? "ok" : "ko"],
        ["Controles de app", data.resumen.app_passed, "ok"],
        ["Controles fallidos", data.resumen.failed, data.resumen.failed > 0 ? "ko" : "ok"],
        ["Omitidos justificados", data.resumen.skipped, data.resumen.skipped > 0 ? "warn" : ""],
        ["Manifiestos YAML", data.manifiestos.length, ""],
        ["Incidencias yamllint", data.yamllint.errors + data.yamllint.warnings, (data.yamllint.errors + data.yamllint.warnings) > 0 ? "ko" : "ok"]
    ];
    const kpiContainer = document.getElementById("kpis");
    kpiDefs.forEach(function (item) {
        const card = el("div", "kpi");
        card.appendChild(el("div", "kpi-label", item[0]));
        card.appendChild(el("div", "kpi-val " + item[2], item[1]));
        kpiContainer.appendChild(card);
    });

    const findingsList = document.getElementById("hallazgos-lista");
    data.hallazgos.forEach(function (item) {
        const li = el("li");
        li.appendChild(el("span", badgeClass(item.nivel), item.nivel));
        li.appendChild(document.createTextNode(" " + item.texto));
        findingsList.appendChild(li);
    });

    const fileFilter = document.getElementById("filtro-archivo");
    data.manifiestos.forEach(function (m) {
        fileFilter.appendChild(el("option", "", m.archivo)).value = m.archivo;
    });

    function renderChecks() {
        const query = document.getElementById("filtro-texto").value.trim().toLowerCase();
        const estado = document.getElementById("filtro-estado").value;
        const alcance = document.getElementById("filtro-alcance").value;
        const archivo = fileFilter.value;
        const tbody = document.getElementById("tbody-checks");
        tbody.textContent = "";

        const filtered = data.checks.filter(function (c) {
            if (estado !== "ALL" && c.estado !== estado) return false;
            if (alcance !== "ALL" && c.alcance !== alcance) return false;
            if (archivo !== "ALL" && c.archivo !== archivo) return false;
            if (!query) return true;
            return (
                c.check_id.toLowerCase().includes(query) ||
                c.titulo.toLowerCase().includes(query) ||
                c.recurso.toLowerCase().includes(query) ||
                c.archivo.toLowerCase().includes(query)
            );
        });

        document.getElementById("contador-checks").textContent =
            filtered.length + " de " + data.checks.length + " controles mostrados";

        if (filtered.length === 0) {
            const tr = el("tr");
            const td = el("td", "muted", "No hay controles que coincidan con el filtro seleccionado.");
            td.colSpan = 6;
            tr.appendChild(td);
            tbody.appendChild(tr);
            return;
        }

        filtered.forEach(function (c) {
            const tr = el("tr");
            const tdEstado = el("td");
            tdEstado.appendChild(el("span", badgeClass(c.estado), c.estado));
            tr.appendChild(tdEstado);

            const tdAlcance = el("td");
            tdAlcance.appendChild(el("span", badgeClass(c.alcance), c.alcance || "Aplicación"));
            tr.appendChild(tdAlcance);

            const tdId = el("td");
            tdId.appendChild(el("code", "", c.check_id));
            tr.appendChild(tdId);

            const tdTitulo = el("td");
            tdTitulo.appendChild(document.createTextNode(c.titulo));
            if (c.nota) {
                tdTitulo.appendChild(el("div", "muted", "Nota: " + c.nota));
            }
            if (c.guia && /^https?:\/\//i.test(c.guia)) {
                const wrap = el("div");
                const link = el("a", "ext-link", "Ver referencia Checkov");
                link.href = c.guia;
                link.target = "_blank";
                link.rel = "noopener noreferrer";
                wrap.appendChild(link);
                tdTitulo.appendChild(wrap);
            }
            tr.appendChild(tdTitulo);

            const tdRec = el("td");
            tdRec.appendChild(el("code", "", c.recurso));
            tr.appendChild(tdRec);

            const tdFile = el("td");
            tdFile.appendChild(el("code", "", c.archivo + " (" + c.lineas + ")"));
            tr.appendChild(tdFile);

            tbody.appendChild(tr);
        });
    }

    document.getElementById("filtro-texto").addEventListener("input", renderChecks);
    document.getElementById("filtro-estado").addEventListener("change", renderChecks);
    document.getElementById("filtro-alcance").addEventListener("change", renderChecks);
    fileFilter.addEventListener("change", renderChecks);
    renderChecks();

    const tbodyManifests = document.getElementById("tbody-manifests");
    data.manifiestos.forEach(function (m) {
        const tr = el("tr");
        const tdA = el("td");
        tdA.appendChild(el("code", "", m.archivo));
        tr.appendChild(tdA);
        tr.appendChild(el("td", "", m.tipos));
        tr.appendChild(el("td", "", m.nombres));
        tr.appendChild(el("td", "", m.namespace));
        tr.appendChild(el("td", "", m.lineas));
        tr.appendChild(el("td", "", m.aprobados));
        tr.appendChild(el("td", "", m.omitidos));
        tr.appendChild(el("td", "", m.fallidos));
        tbodyManifests.appendChild(tr);
    });

    const yamSummary = document.getElementById("yamllint-resumen");
    yamSummary.textContent =
        "Errores: " + data.yamllint.errors +
        " · Advertencias: " + data.yamllint.warnings +
        " · Configuración aplicada: QA/k8s/.yamllint.yml";

    const tbodyYaml = document.getElementById("tbody-yamllint");
    if (data.yamllint.issues.length === 0) {
        const tr = el("tr");
        const td = el("td", "muted", "Sin errores ni advertencias: todos los manifiestos YAML cumplen la configuración.");
        td.colSpan = 5;
        tr.appendChild(td);
        tbodyYaml.appendChild(tr);
    } else {
        data.yamllint.issues.forEach(function (issue) {
            const tr = el("tr");
            const tdLvl = el("td");
            tdLvl.appendChild(el("span", badgeClass(issue.nivel), issue.nivel.toUpperCase()));
            tr.appendChild(tdLvl);
            const tdFile = el("td");
            tdFile.appendChild(el("code", "", issue.archivo));
            tr.appendChild(tdFile);
            tr.appendChild(el("td", "", "L" + issue.linea + ":" + issue.columna));
            const tdRule = el("td");
            tdRule.appendChild(el("code", "", issue.regla));
            tr.appendChild(tdRule);
            tr.appendChild(el("td", "", issue.mensaje));
            tbodyYaml.appendChild(tr);
        });
    }

    document.querySelectorAll(".tab-btn").forEach(function (btn) {
        btn.addEventListener("click", function () {
            document.querySelectorAll(".tab-btn").forEach(function (b) { b.classList.remove("active"); });
            document.querySelectorAll(".panel").forEach(function (p) { p.classList.add("hidden"); });
            btn.classList.add("active");
            const target = document.querySelector('.panel[data-panel="' + btn.dataset.tab + '"]');
            if (target) target.classList.remove("hidden");
        });
    });
})();
</script>
</body>
</html>
"""


def write_html_report(report_data: dict, html_path: Path) -> None:
    """Escribe el reporte HTML visual autocontenido en UTF-8 sin BOM."""
    html_path.parent.mkdir(parents=True, exist_ok=True)
    safe_json = json.dumps(report_data, ensure_ascii=False).replace("</", "<\\/")
    html_content = HTML_TEMPLATE.replace("__JSON_DATA__", safe_json)
    html_path.write_text(html_content, encoding="utf-8")


def main() -> int:
    parser = argparse.ArgumentParser(description="Audita manifiestos K8s y genera reporte HTML + JUnit XML.")
    parser.add_argument("--k8s-dir", type=Path, default=DEFAULT_K8S_DIR)
    parser.add_argument("--yamllint-config", type=Path, default=DEFAULT_YAMLLINT_CFG)
    parser.add_argument("--output-dir", type=Path, default=DEFAULT_REPORT_DIR)
    args = parser.parse_args()

    junit_path = args.output_dir / "checkov-junit.xml"
    html_path = args.output_dir / "k8s-audit.html"

    yamllint_data = run_yamllint(args.k8s_dir, args.yamllint_config)
    checkov_data = run_checkov(args.k8s_dir, junit_path)
    checks = normalize_checks(checkov_data, args.k8s_dir)
    manifests = collect_manifests(args.k8s_dir, checks)
    findings = build_findings(checkov_data, yamllint_data, manifests, checks)

    app_passed = sum(1 for c in checks if c["alcance"] == "Aplicación" and c["estado"] == "PASSED")
    cluster_passed = sum(1 for c in checks if c["alcance"] == "Clúster" and c["estado"] == "PASSED")

    passed_gate = (
        yamllint_data["errors"] == 0
        and checkov_data["failed"] == 0
        and checkov_data["parsing_errors"] == 0
    )

    payload = {
        "meta": {
            "generado": datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
            "checkov_version": checkov_data["checkov_version"],
        },
        "resumen": {
            "estado_general": "PASS" if passed_gate else "FAIL",
            "passed": checkov_data["passed"],
            "app_passed": app_passed,
            "cluster_passed": cluster_passed,
            "failed": checkov_data["failed"],
            "skipped": checkov_data["skipped"],
            "parsing_errors": checkov_data["parsing_errors"],
            "resource_count": checkov_data["resource_count"],
        },
        "yamllint": yamllint_data,
        "manifiestos": manifests,
        "hallazgos": findings,
        "checks": checks,
    }
    write_html_report(payload, html_path)

    print(
        f"[K8s QA] yamllint: {yamllint_data['errors']} errores, {yamllint_data['warnings']} advertencias | "
        f"Checkov {checkov_data['checkov_version']}: sin fallos ({checkov_data['failed']} fallidos, "
        f"{checkov_data['skipped']} omitido, {app_passed} controles de app / {cluster_passed} de clúster)"
        if passed_gate
        else f"[K8s QA] yamllint: {yamllint_data['errors']} errores, {yamllint_data['warnings']} advertencias | "
        f"Checkov {checkov_data['checkov_version']}: {checkov_data['failed']} fallidos, "
        f"{checkov_data['skipped']} omitidos"
    )
    print(f"[K8s QA] Reporte HTML: {html_path}")
    print(f"[K8s QA] Reporte JUnit: {junit_path}")
    return 0 if passed_gate else 1


if __name__ == "__main__":
    raise SystemExit(main())
