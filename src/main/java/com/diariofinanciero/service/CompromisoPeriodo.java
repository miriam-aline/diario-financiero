package com.diariofinanciero.service;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CompromisoPeriodo(
        OrigenCompromiso origen,
        Long referenciaId,
        String descripcion,
        LocalDate fecha,
        BigDecimal monto,
        String cuentaNombre,
        Long cuentaId,
        String categoriaNombre,
        Long categoriaId,
        boolean pagado,
        boolean vencido,
        boolean accionableMsi
) {
}
