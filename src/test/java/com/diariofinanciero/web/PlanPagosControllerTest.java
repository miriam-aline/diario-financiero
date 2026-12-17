package com.diariofinanciero.web;

import com.diariofinanciero.domain.Cuenta;
import com.diariofinanciero.domain.MensualidadMSI;
import com.diariofinanciero.domain.Periodo;
import com.diariofinanciero.domain.TipoCuenta;
import com.diariofinanciero.domain.TipoPeriodo;
import com.diariofinanciero.service.CategoriaService;
import com.diariofinanciero.service.CompraMSIService;
import com.diariofinanciero.service.CuentaService;
import com.diariofinanciero.service.PlanPagosService;
import com.diariofinanciero.service.RecursoNoEncontradoException;
import com.diariofinanciero.service.ResumenPlanPeriodo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@ExtendWith(MockitoExtension.class)
class PlanPagosControllerTest {

    @Mock
    private PlanPagosService planPagosService;
    @Mock
    private CompraMSIService compraMSIService;
    @Mock
    private CuentaService cuentaService;
    @Mock
    private CategoriaService categoriaService;

    @InjectMocks
    private PlanPagosController controller;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    @DisplayName("GET /plan debe cargar resumen del periodo seleccionado")
    void verPlan() throws Exception {
        Cuenta debito = new Cuenta("Débito", TipoCuenta.DEBITO);
        ReflectionTestUtils.setField(debito, "id", 1L);
        Periodo q1 = Periodo.de(YearMonth.of(2026, 12), TipoPeriodo.PRIMERA_QUINCENA);
        ResumenPlanPeriodo resumen = new ResumenPlanPeriodo(
                q1, new BigDecimal("10000.00"), new BigDecimal("10000.00"),
                "Total fijado", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("10000.00"), 0, 0, List.of(), List.of(), BigDecimal.ZERO
        );

        when(cuentaService.listarTodas()).thenReturn(List.of(debito));
        when(categoriaService.listarTodas()).thenReturn(List.of());
        when(planPagosService.obtenerResumen(eq(q1), any())).thenReturn(resumen);

        mockMvc.perform(get("/plan")
                        .param("mes", "2026-12")
                        .param("tipoPeriodo", "PRIMERA_QUINCENA"))
                .andExpect(status().isOk())
                .andExpect(view().name("plan/index"))
                .andExpect(model().attribute("paginaActiva", "plan"))
                .andExpect(model().attribute("resumen", resumen));
    }

    @Test
    @DisplayName("Endpoints POST de /plan deben guardar total, crear, editar, pagar, desmarcar, eliminar y pagar cuota MSI")
    void accionesPlan() throws Exception {
        mockMvc.perform(post("/plan/monto-disponible")
                        .param("mes", "2026-12")
                        .param("tipoPeriodo", "PRIMERA_QUINCENA")
                        .param("montoDisponible", "12500.00"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/plan?mes=2026-12&tipoPeriodo=PRIMERA_QUINCENA"))
                .andExpect(flash().attributeExists("mensajeExito"));

        verify(planPagosService).guardarMontoDisponiblePeriodo(
                YearMonth.of(2026, 12), TipoPeriodo.PRIMERA_QUINCENA, new BigDecimal("12500.00")
        );

        mockMvc.perform(post("/plan/pagos")
                        .param("mes", "2026-12")
                        .param("tipoPeriodo", "PRIMERA_QUINCENA")
                        .param("descripcion", "Luz CFE")
                        .param("monto", "680.00")
                        .param("fechaVencimiento", "2026-12-14")
                        .param("cuentaId", "1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/plan?mes=2026-12&tipoPeriodo=PRIMERA_QUINCENA"));

        verify(planPagosService).registrarPagoProgramado(
                "Luz CFE", new BigDecimal("680.00"), LocalDate.of(2026, 12, 14), 1L, null
        );

        mockMvc.perform(post("/plan/pagos/5/editar")
                        .param("mes", "2026-12")
                        .param("tipoPeriodo", "PRIMERA_QUINCENA")
                        .param("descripcion", "Luz CFE Dic")
                        .param("monto", "700.00")
                        .param("fechaVencimiento", "2026-12-15")
                        .param("cuentaId", "1")
                        .param("categoriaId", "3"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/plan?mes=2026-12&tipoPeriodo=PRIMERA_QUINCENA"));

        verify(planPagosService).actualizarPagoProgramado(
                5L, "Luz CFE Dic", new BigDecimal("700.00"), LocalDate.of(2026, 12, 15), 1L, 3L
        );

        mockMvc.perform(post("/plan/pagos/5/pagar")
                        .param("mes", "2026-12")
                        .param("tipoPeriodo", "PRIMERA_QUINCENA"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("mensajeExito"));
        verify(planPagosService).marcarPagoComoPagado(eq(5L), eq(true), any());

        mockMvc.perform(post("/plan/pagos/5/desmarcar")
                        .param("mes", "2026-12")
                        .param("tipoPeriodo", "PRIMERA_QUINCENA"))
                .andExpect(status().is3xxRedirection());
        verify(planPagosService).desmarcarPago(5L);

        mockMvc.perform(post("/plan/pagos/5/eliminar")
                        .param("mes", "2026-12")
                        .param("tipoPeriodo", "PRIMERA_QUINCENA"))
                .andExpect(status().is3xxRedirection());
        verify(planPagosService).eliminarPagoProgramado(5L);

        when(compraMSIService.registrarSiguienteMensualidad(8L, true))
                .thenReturn(new MensualidadMSI(1, LocalDate.of(2026, 12, 11), new BigDecimal("500.00"), true));
        mockMvc.perform(post("/plan/msi/8/pagar-cuota")
                        .param("mes", "2026-12")
                        .param("tipoPeriodo", "PRIMERA_QUINCENA"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("mensajeExito"));

        doThrow(new RecursoNoEncontradoException("No existe")).when(planPagosService).eliminarPagoProgramado(99L);
        mockMvc.perform(post("/plan/pagos/99/eliminar"))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }
}
