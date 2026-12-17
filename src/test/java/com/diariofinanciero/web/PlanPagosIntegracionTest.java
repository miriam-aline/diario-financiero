package com.diariofinanciero.web;

import com.diariofinanciero.domain.Cuenta;
import com.diariofinanciero.domain.Periodo;
import com.diariofinanciero.domain.TipoCuenta;
import com.diariofinanciero.domain.TipoPeriodo;
import com.diariofinanciero.service.CategoriaService;
import com.diariofinanciero.service.CuentaService;
import com.diariofinanciero.service.PlanPagosService;
import com.diariofinanciero.service.ResumenPlanPeriodo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:plan_pagos_integracion_test;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
class PlanPagosIntegracionTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private PlanPagosService planPagosService;

    @Autowired
    private CuentaService cuentaService;

    @Autowired
    private CategoriaService categoriaService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    @Test
    @WithMockUser(username = "usuario@ejemplo.com", roles = "USER")
    @DisplayName("Flujo completo de Mi Plan: fijar total quincenal, registrar próximo pago, ver disponible libre y marcarlo pagado")
    void flujoCompletoPlanQuincenal() throws Exception {
        Long cuentaId = cuentaService.listarTodas().getFirst().getId();

        // 1. Fijar total de la 1ª quincena de diciembre 2026 en $10,000.00
        mockMvc.perform(post("/plan/monto-disponible")
                        .with(csrf())
                        .param("mes", "2026-12")
                        .param("tipoPeriodo", "PRIMERA_QUINCENA")
                        .param("montoDisponible", "10000.00"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/plan?mes=2026-12&tipoPeriodo=PRIMERA_QUINCENA"));

        // 2. Registrar próximo pago de Luz por $850.00 el 12/12/2026
        mockMvc.perform(post("/plan/pagos")
                        .with(csrf())
                        .param("mes", "2026-12")
                        .param("tipoPeriodo", "PRIMERA_QUINCENA")
                        .param("descripcion", "Recibo de luz CFE")
                        .param("monto", "850.00")
                        .param("fechaVencimiento", "2026-12-12")
                        .param("cuentaId", String.valueOf(cuentaId)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/plan?mes=2026-12&tipoPeriodo=PRIMERA_QUINCENA"));

        // 3. Renderizar /plan y verificar montos y HTML
        mockMvc.perform(get("/plan")
                        .param("mes", "2026-12")
                        .param("tipoPeriodo", "PRIMERA_QUINCENA"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Mi Plan y Próximos Pagos")))
                .andExpect(content().string(containsString("Recibo de luz CFE")))
                .andExpect(content().string(containsString("9,150.00")));

        Periodo q1 = Periodo.de(YearMonth.of(2026, 12), TipoPeriodo.PRIMERA_QUINCENA);
        ResumenPlanPeriodo antesDePagar = planPagosService.obtenerResumen(q1, LocalDate.of(2026, 12, 11));
        assertEquals(new BigDecimal("10000.00"), antesDePagar.totalDisponiblePeriodo());
        assertEquals(new BigDecimal("850.00"), antesDePagar.porPagarPendiente());
        assertEquals(new BigDecimal("9150.00"), antesDePagar.disponibleLibre());

        Long pagoId = antesDePagar.compromisosPeriodo().getFirst().referenciaId();

        // 4. Marcar como pagado (genera movimiento y mantiene disponible libre en $9,150.00 sin duplicar)
        mockMvc.perform(post("/plan/pagos/" + pagoId + "/pagar")
                        .with(csrf())
                        .param("mes", "2026-12")
                        .param("tipoPeriodo", "PRIMERA_QUINCENA")
                        .param("crearMovimiento", "true"))
                .andExpect(status().is3xxRedirection());

        ResumenPlanPeriodo despuesDePagar = planPagosService.obtenerResumen(q1, LocalDate.of(2026, 12, 12));
        assertEquals(new BigDecimal("0.00"), despuesDePagar.porPagarPendiente());
        assertEquals(new BigDecimal("850.00"), despuesDePagar.yaGastadoYPagado());
        assertEquals(new BigDecimal("9150.00"), despuesDePagar.disponibleLibre());

        // 5. Registrar un movimiento pagado con tarjeta de crédito (corte 15, pago 5) el 11/12/2026:
        //    no debe descontar disponible de dic Q1 y debe enviarse automático al 05/01/2027 (ene Q1)
        Cuenta tarjeta = cuentaService.listarPorTipo(TipoCuenta.CREDITO).stream()
                .filter(Cuenta::esTarjetaConFechas)
                .findFirst()
                .orElseGet(() -> cuentaService.crearTarjetaCredito("Tarjeta Test", 15, 5));
        Long categoriaId = categoriaService.listarTodas().getFirst().getId();

        mockMvc.perform(post("/movimientos")
                        .with(csrf())
                        .param("fecha", "2026-12-11")
                        .param("monto", "1200.00")
                        .param("tipo", "GASTO")
                        .param("categoriaId", String.valueOf(categoriaId))
                        .param("cuentaId", String.valueOf(tarjeta.getId()))
                        .param("descripcion", "Compra con tarjeta"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/movimientos"));

        ResumenPlanPeriodo dicSinImpactoTarjeta = planPagosService.obtenerResumen(q1, LocalDate.of(2026, 12, 12));
        assertEquals(new BigDecimal("9150.00"), dicSinImpactoTarjeta.disponibleLibre());

        LocalDate fechaPagoEsperada = tarjeta.calcularFechaPagoTarjeta(LocalDate.of(2026, 12, 11));
        Periodo periodoPagoTarjeta = Periodo.quincenaActual(fechaPagoEsperada);
        ResumenPlanPeriodo planMesPagoTarjeta = planPagosService.obtenerResumen(periodoPagoTarjeta, LocalDate.of(2026, 12, 12));
        assertEquals(new BigDecimal("1200.00"), planMesPagoTarjeta.porPagarPendiente());

        // 6. Renderizar Inicio (/) con el nuevo bloque de quincena
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Tu quincena actual y próximos pagos")));
    }
}
