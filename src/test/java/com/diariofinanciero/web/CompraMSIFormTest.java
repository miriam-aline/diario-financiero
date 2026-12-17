package com.diariofinanciero.web;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompraMSIFormTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    @DisplayName("Debe tener valores iniciales esperados y validar restricciones")
    void validacionYValoresPorDefecto() {
        CompraMSIForm form = new CompraMSIForm();
        assertEquals(6, form.getNumeroMensualidades());
        assertEquals(0, form.getMensualidadesPagadas());

        form.setDescripcion("Laptop");
        form.setMontoMensualidad(new BigDecimal("2000.00"));
        form.setCuentaId(1L);
        form.setCategoriaId(2L);
        form.setFechaUltimoPago(LocalDate.of(2026, 5, 1));
        assertTrue(validator.validate(form).isEmpty());
        assertEquals(new BigDecimal("12000.00"), form.calcularMontoTotal());

        form.setDescripcion("");
        form.setNumeroMensualidades(1);
        form.setMensualidadesPagadas(-1);
        assertFalse(validator.validate(form).isEmpty());
    }

    @Test
    @DisplayName("Debe calcular el monto total como mensualidad por número de mensualidades")
    void calcularMontoTotal() {
        CompraMSIForm form = new CompraMSIForm();
        assertNull(form.calcularMontoTotal());

        form.setMontoMensualidad(new BigDecimal("333.33"));
        form.setNumeroMensualidades(3);
        assertEquals(new BigDecimal("999.99"), form.calcularMontoTotal());

        form.setNumeroMensualidades(null);
        assertNull(form.calcularMontoTotal());
    }
}
