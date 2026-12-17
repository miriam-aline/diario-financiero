package com.diariofinanciero.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PagoProgramadoTest {

    private final Cuenta cuenta = new Cuenta("Débito", TipoCuenta.DEBITO);
    private final Categoria categoria = new Categoria("Servicios");

    @Test
    @DisplayName("Debe crear, actualizar, evaluar vencimiento, marcar y desmarcar pago programado")
    void cicloDeVidaPagoProgramado() {
        LocalDate vencimiento = LocalDate.of(2026, 12, 12);
        PagoProgramado pago = new PagoProgramado("  Luz CFE  ", new BigDecimal("650"), vencimiento, cuenta, categoria);

        assertNull(pago.getId());
        assertEquals("Luz CFE", pago.getDescripcion());
        assertEquals(new BigDecimal("650.00"), pago.getMonto());
        assertEquals(vencimiento, pago.getFechaVencimiento());
        assertEquals(cuenta, pago.getCuenta());
        assertEquals(categoria, pago.getCategoria());
        assertFalse(pago.isPagado());
        assertNull(pago.getFechaPago());
        assertNull(pago.getMovimientoId());

        assertFalse(pago.estaVencido(LocalDate.of(2026, 12, 12)));
        assertTrue(pago.estaVencido(LocalDate.of(2026, 12, 13)));

        pago.marcarPagado(LocalDate.of(2026, 12, 12), 45L);
        assertTrue(pago.isPagado());
        assertEquals(LocalDate.of(2026, 12, 12), pago.getFechaPago());
        assertEquals(45L, pago.getMovimientoId());
        assertFalse(pago.estaVencido(LocalDate.of(2026, 12, 20)));

        pago.desmarcarPagado();
        assertFalse(pago.isPagado());
        assertNull(pago.getFechaPago());
        assertNull(pago.getMovimientoId());

        Cuenta otraCuenta = new Cuenta("Efectivo", TipoCuenta.EFECTIVO);
        pago.actualizar("Agua", new BigDecimal("300.50"), LocalDate.of(2026, 12, 15), otraCuenta, null);
        assertEquals("Agua", pago.getDescripcion());
        assertEquals(new BigDecimal("300.50"), pago.getMonto());
        assertEquals(otraCuenta, pago.getCuenta());
        assertNull(pago.getCategoria());
    }

    @Test
    @DisplayName("Debe validar campos obligatorios y límites")
    void validaciones() {
        LocalDate fecha = LocalDate.of(2026, 12, 10);
        assertThrows(IllegalArgumentException.class, () -> new PagoProgramado(null, BigDecimal.TEN, fecha, cuenta, null));
        assertThrows(IllegalArgumentException.class, () -> new PagoProgramado("  ", BigDecimal.TEN, fecha, cuenta, null));
        assertThrows(IllegalArgumentException.class, () -> new PagoProgramado("x".repeat(256), BigDecimal.TEN, fecha, cuenta, null));
        assertThrows(IllegalArgumentException.class, () -> new PagoProgramado("Luz", BigDecimal.ZERO, fecha, cuenta, null));
        assertThrows(IllegalArgumentException.class, () -> new PagoProgramado("Luz", BigDecimal.TEN, null, cuenta, null));
        assertThrows(IllegalArgumentException.class, () -> new PagoProgramado("Luz", BigDecimal.TEN, fecha, null, null));

        PagoProgramado pago = new PagoProgramado("Luz", BigDecimal.TEN, fecha, cuenta, null);
        assertThrows(IllegalArgumentException.class, () -> pago.marcarPagado(null, 1L));
    }
}
