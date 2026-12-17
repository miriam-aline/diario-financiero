package com.diariofinanciero.web;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PagoProgramadoFormTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    @DisplayName("Debe validar restricciones del formulario de próximo pago")
    void validaciones() {
        PagoProgramadoForm form = new PagoProgramadoForm();
        assertNotNull(form.getFechaVencimiento());

        form.setDescripcion("Luz CFE");
        form.setMonto(new BigDecimal("650.00"));
        form.setFechaVencimiento(LocalDate.of(2026, 12, 14));
        form.setCuentaId(1L);
        form.setCategoriaId(2L);
        assertTrue(validator.validate(form).isEmpty());

        form.setDescripcion("");
        form.setMonto(BigDecimal.ZERO);
        form.setCuentaId(null);
        assertFalse(validator.validate(form).isEmpty());
    }
}
