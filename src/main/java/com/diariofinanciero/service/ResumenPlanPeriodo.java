package com.diariofinanciero.service;

import com.diariofinanciero.domain.PagoProgramado;
import com.diariofinanciero.domain.Periodo;

import java.math.BigDecimal;
import java.util.List;

public record ResumenPlanPeriodo(
        Periodo periodo,
        BigDecimal montoBaseFijado,
        BigDecimal totalDisponiblePeriodo,
        String origenTotal,
        BigDecimal ingresosRegistrados,
        BigDecimal yaGastadoYPagado,
        BigDecimal porPagarPendiente,
        BigDecimal totalComprometido,
        BigDecimal disponibleLibre,
        int porcentajeComprometido,
        int cantidadPendientesPeriodo,
        List<CompromisoPeriodo> compromisosPeriodo,
        List<PagoProgramado> pagosAtrasadosAnteriores,
        BigDecimal totalAtrasadoAnterior
) {
}
