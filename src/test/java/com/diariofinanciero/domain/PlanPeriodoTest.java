package com.diariofinanciero.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PlanPeriodoTest {

    @Test
    @DisplayName("Debe crear y actualizar monto disponible del periodo validando restricciones")
    void crearYActualizar() {
        YearMonth mes = YearMonth.of(2026, 12);
        PlanPeriodo plan = new PlanPeriodo(mes, TipoPeriodo.PRIMERA_QUINCENA, new BigDecimal("10500"));

        assertNull(plan.getId());
        assertEquals("2026-12", plan.getAnioMes());
        assertEquals(mes, plan.getMes());
        assertEquals(TipoPeriodo.PRIMERA_QUINCENA, plan.getTipoPeriodo());
        assertEquals(new BigDecimal("10500.00"), plan.getMontoDisponible());

        plan.actualizarMonto(BigDecimal.ZERO);
        assertEquals(new BigDecimal("0.00"), plan.getMontoDisponible());

        assertThrows(IllegalArgumentException.class, () -> new PlanPeriodo(null, TipoPeriodo.MES, BigDecimal.TEN));
        assertThrows(IllegalArgumentException.class, () -> new PlanPeriodo(mes, null, BigDecimal.TEN));
        assertThrows(IllegalArgumentException.class, () -> new PlanPeriodo(mes, TipoPeriodo.MES, new BigDecimal("-1.00")));
        assertThrows(IllegalArgumentException.class, () -> plan.actualizarMonto(null));
    }
}
