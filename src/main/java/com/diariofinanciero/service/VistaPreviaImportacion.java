package com.diariofinanciero.service;

import java.time.Instant;
import java.util.List;

public record VistaPreviaImportacion(
        String tokenConfirmacion,
        Long cuentaId,
        String nombreCuenta,
        Instant creadaEn,
        int totalFilasLeidas,
        int totalNuevos,
        int totalDuplicados,
        int totalOmitidas,
        int totalSinCategoria,
        List<FilaImportacionPreview> filas,
        List<String> avisosOmitidas
) {
    public VistaPreviaImportacion {
        filas = List.copyOf(filas);
        avisosOmitidas = List.copyOf(avisosOmitidas);
    }

    @Override
    public List<FilaImportacionPreview> filas() {
        return List.copyOf(filas);
    }

    @Override
    public List<String> avisosOmitidas() {
        return List.copyOf(avisosOmitidas);
    }
}
