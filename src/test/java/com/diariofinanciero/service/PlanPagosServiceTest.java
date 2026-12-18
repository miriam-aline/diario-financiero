package com.diariofinanciero.service;

import com.diariofinanciero.domain.Categoria;
import com.diariofinanciero.domain.CompraMSI;
import com.diariofinanciero.domain.Cuenta;
import com.diariofinanciero.domain.Movimiento;
import com.diariofinanciero.domain.PagoProgramado;
import com.diariofinanciero.domain.Periodicidad;
import com.diariofinanciero.domain.Periodo;
import com.diariofinanciero.domain.PlanPeriodo;
import com.diariofinanciero.domain.Recurrente;
import com.diariofinanciero.domain.TipoCuenta;
import com.diariofinanciero.domain.TipoMovimiento;
import com.diariofinanciero.domain.TipoPeriodo;
import com.diariofinanciero.repository.CategoriaRepository;
import com.diariofinanciero.repository.CompraMSIRepository;
import com.diariofinanciero.repository.MovimientoRepository;
import com.diariofinanciero.repository.PagoProgramadoRepository;
import com.diariofinanciero.repository.PlanPeriodoRepository;
import com.diariofinanciero.repository.RecurrenteRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlanPagosServiceTest {

    @Mock
    private PlanPeriodoRepository planPeriodoRepository;
    @Mock
    private PagoProgramadoRepository pagoProgramadoRepository;
    @Mock
    private RecurrenteRepository recurrenteRepository;
    @Mock
    private CompraMSIRepository compraMSIRepository;
    @Mock
    private MovimientoRepository movimientoRepository;
    @Mock
    private MovimientoService movimientoService;
    @Mock
    private CuentaService cuentaService;
    @Mock
    private CategoriaService categoriaService;
    @Mock
    private CategoriaRepository categoriaRepository;

    @InjectMocks
    private PlanPagosService planPagosService;

    private Cuenta debito;
    private Cuenta tarjeta;
    private Categoria servicios;
    private Categoria sinCategoria;

    @BeforeEach
    void setUp() {
        debito = new Cuenta("Débito", TipoCuenta.DEBITO);
        ReflectionTestUtils.setField(debito, "id", 1L);
        tarjeta = new Cuenta("TC Oro", TipoCuenta.CREDITO, 15, 5);
        ReflectionTestUtils.setField(tarjeta, "id", 2L);
        servicios = new Categoria("Servicios");
        ReflectionTestUtils.setField(servicios, "id", 3L);
        sinCategoria = new Categoria("Sin categoría");
        ReflectionTestUtils.setField(sinCategoria, "id", 4L);
    }

    @Test
    @DisplayName("Debe guardar, actualizar y limpiar monto disponible del periodo")
    void guardarMontoDisponible() {
        YearMonth mes = YearMonth.of(2026, 12);
        when(planPeriodoRepository.findByAnioMesAndTipoPeriodo("2026-12", TipoPeriodo.PRIMERA_QUINCENA))
                .thenReturn(Optional.empty());

        planPagosService.guardarMontoDisponiblePeriodo(mes, TipoPeriodo.PRIMERA_QUINCENA, new BigDecimal("10000"));
        verify(planPeriodoRepository).save(any(PlanPeriodo.class));

        PlanPeriodo existente = new PlanPeriodo(mes, TipoPeriodo.PRIMERA_QUINCENA, new BigDecimal("8000"));
        when(planPeriodoRepository.findByAnioMesAndTipoPeriodo("2026-12", TipoPeriodo.PRIMERA_QUINCENA))
                .thenReturn(Optional.of(existente));

        planPagosService.guardarMontoDisponiblePeriodo(mes, TipoPeriodo.PRIMERA_QUINCENA, new BigDecimal("12000"));
        assertEquals(new BigDecimal("12000.00"), existente.getMontoDisponible());

        planPagosService.guardarMontoDisponiblePeriodo(mes, TipoPeriodo.PRIMERA_QUINCENA, null);
        verify(planPeriodoRepository).delete(existente);

        assertThrows(IllegalArgumentException.class,
                () -> planPagosService.guardarMontoDisponiblePeriodo(null, TipoPeriodo.MES, BigDecimal.TEN));
    }

    @Test
    @DisplayName("Debe registrar, actualizar, marcar como pagado, desmarcar y eliminar pagos programados")
    void operacionesPagoProgramado() {
        when(cuentaService.obtenerPorId(1L)).thenReturn(debito);
        when(categoriaService.obtenerPorId(3L)).thenReturn(servicios);
        when(pagoProgramadoRepository.save(any(PagoProgramado.class))).thenAnswer(inv -> inv.getArgument(0));

        PagoProgramado creado = planPagosService.registrarPagoProgramado(
                "Luz CFE", new BigDecimal("650.00"), LocalDate.of(2026, 12, 12), 1L, 3L
        );
        ReflectionTestUtils.setField(creado, "id", 10L);
        assertEquals("Luz CFE", creado.getDescripcion());

        when(pagoProgramadoRepository.findByIdConRelaciones(10L)).thenReturn(Optional.of(creado));
        when(movimientoRepository.findHashesExistentes(Set.of("PAGO-10"))).thenReturn(Set.of());
        when(movimientoRepository.save(any(Movimiento.class))).thenAnswer(inv -> {
            Movimiento m = inv.getArgument(0);
            ReflectionTestUtils.setField(m, "id", 77L);
            return m;
        });

        PagoProgramado pagado = planPagosService.marcarPagoComoPagado(10L, true, LocalDate.of(2026, 12, 11));
        assertTrue(pagado.isPagado());
        assertEquals(77L, pagado.getMovimientoId());

        Movimiento movGenerado = Movimiento.manual(LocalDate.of(2026, 12, 12), new BigDecimal("650.00"),
                TipoMovimiento.GASTO, servicios, debito, "Luz CFE");
        when(movimientoRepository.findById(77L)).thenReturn(Optional.of(movGenerado));

        PagoProgramado reabierto = planPagosService.desmarcarPago(10L);
        assertFalse(reabierto.isPagado());
        verify(movimientoRepository).delete(movGenerado);

        planPagosService.actualizarPagoProgramado(10L, "Luz Dic", new BigDecimal("700.00"),
                LocalDate.of(2026, 12, 14), 1L, null);
        assertEquals("Luz Dic", creado.getDescripcion());

        planPagosService.marcarPagoComoPagado(10L, false, LocalDate.of(2026, 12, 14));
        assertTrue(creado.isPagado());

        planPagosService.desmarcarPago(10L);
        when(categoriaRepository.findByNombreIgnoreCase(ImportacionCsvService.NOMBRE_SIN_CATEGORIA))
                .thenReturn(Optional.of(sinCategoria));
        planPagosService.marcarPagoComoPagado(10L, true, LocalDate.of(2026, 12, 14));
        assertTrue(creado.isPagado());

        planPagosService.eliminarPagoProgramado(10L);
        verify(pagoProgramadoRepository).delete(creado);

        when(pagoProgramadoRepository.findByIdConRelaciones(99L)).thenReturn(Optional.empty());
        assertThrows(RecursoNoEncontradoException.class, () -> planPagosService.eliminarPagoProgramado(99L));
        assertThrows(IllegalArgumentException.class, () -> planPagosService.eliminarPagoProgramado(null));
    }

    @Test
    @DisplayName("Debe calcular resumen unificando pagos próximos, recurrentes y cuotas MSI sin duplicar montos")
    void obtenerResumenQuincenalYMensual() {
        YearMonth dic = YearMonth.of(2026, 12);
        Periodo q1 = Periodo.de(dic, TipoPeriodo.PRIMERA_QUINCENA);
        LocalDate hoy = LocalDate.of(2026, 12, 11);

        Movimiento ingresoNomina = Movimiento.manual(LocalDate.of(2026, 12, 1), new BigDecimal("9000.00"),
                TipoMovimiento.INGRESO, servicios, debito, "Nómina");
        Movimiento superDebito = Movimiento.manual(LocalDate.of(2026, 12, 4), new BigDecimal("1500.00"),
                TipoMovimiento.GASTO, servicios, debito, "Súper");
        // Compra con TC Oro (corte 15, pago 5): comprada en nov (20/11 -> corte 15/12 -> se paga el 05/01/2027, NO en dic Q1)
        Movimiento compraTarjetaEnero = Movimiento.manual(LocalDate.of(2026, 12, 10), new BigDecimal("3000.00"),
                TipoMovimiento.GASTO, servicios, tarjeta, "Regalo Navidad");
        // Compra con TC Oro del ciclo previo (20/10 -> corte 15/11 -> se paga el 05/12/2026, ya vencida/cubierta al 11/12)
        // Y otra tarjeta con pago 13/12 dentro de Q1 pendiente:
        Cuenta tarjetaQuincena = new Cuenta("TC Nu", TipoCuenta.CREDITO, 5, 13);
        ReflectionTestUtils.setField(tarjetaQuincena, "id", 9L);
        Movimiento compraTarjetaPendienteQ1 = Movimiento.manual(LocalDate.of(2026, 12, 3), new BigDecimal("400.00"),
                TipoMovimiento.GASTO, servicios, tarjetaQuincena, "Farmacia");

        when(movimientoService.listar(any())).thenReturn(List.of(
                ingresoNomina, superDebito, compraTarjetaEnero, compraTarjetaPendienteQ1
        ));

        PlanPeriodo planQ1 = new PlanPeriodo(dic, TipoPeriodo.PRIMERA_QUINCENA, new BigDecimal("10000.00"));
        when(planPeriodoRepository.findByAnioMesAndTipoPeriodo("2026-12", TipoPeriodo.PRIMERA_QUINCENA))
                .thenReturn(Optional.of(planQ1));

        PagoProgramado pagoPendiente = new PagoProgramado("Luz", new BigDecimal("600.00"), LocalDate.of(2026, 12, 10), debito, servicios);
        ReflectionTestUtils.setField(pagoPendiente, "id", 1L);

        PagoProgramado pagoSinMov = new PagoProgramado("Agua", new BigDecimal("200.00"), LocalDate.of(2026, 12, 5), debito, null);
        ReflectionTestUtils.setField(pagoSinMov, "id", 2L);
        pagoSinMov.marcarPagado(LocalDate.of(2026, 12, 5), null);

        when(pagoProgramadoRepository.findEnPeriodoConRelaciones(q1.desde(), q1.hasta()))
                .thenReturn(List.of(pagoPendiente, pagoSinMov));

        Recurrente internet = new Recurrente("Internet", new BigDecimal("500.00"), TipoMovimiento.GASTO,
                servicios, debito, Periodicidad.MENSUAL, LocalDate.of(2026, 12, 12));
        ReflectionTestUtils.setField(internet, "id", 3L);
        when(recurrenteRepository.findAllConRelaciones()).thenReturn(List.of(internet));

        CompraMSI pantalla = new CompraMSI("Pantalla LG", new BigDecimal("6000.00"), 6, 0,
                tarjeta, null, LocalDate.of(2026, 12, 14));
        ReflectionTestUtils.setField(pantalla, "id", 4L);
        when(compraMSIRepository.findAllConRelaciones()).thenReturn(List.of(pantalla));

        PagoProgramado atrasado = new PagoProgramado("Gas Nov", new BigDecimal("400.00"), LocalDate.of(2026, 11, 28), debito, null);
        when(pagoProgramadoRepository.findPendientesAntesDe(q1.desde())).thenReturn(List.of(atrasado));

        ResumenPlanPeriodo resumen = planPagosService.obtenerResumen(q1, hoy);

        assertEquals(new BigDecimal("10000.00"), resumen.totalDisponiblePeriodo());
        // Gastado = 1500 (débito) + 200 (pago marcado sin movimiento) = 1700 (la compra TC de $3000 se fue al 05/01/2027)
        assertEquals(new BigDecimal("1700.00"), resumen.yaGastadoYPagado());
        // Por pagar = 600 (Luz) + 500 (Internet) + 1000 (MSI 1/6) + 400 (TC Nu con pago 13/12) = 2500
        assertEquals(new BigDecimal("2500.00"), resumen.porPagarPendiente());
        assertEquals(4, resumen.cantidadPendientesPeriodo());
        assertEquals(new BigDecimal("4200.00"), resumen.totalComprometido());
        assertEquals(new BigDecimal("5800.00"), resumen.disponibleLibre());
        assertEquals(42, resumen.porcentajeComprometido());
        assertEquals(new BigDecimal("400.00"), resumen.totalAtrasadoAnterior());
    }

    @Test
    @DisplayName("En vista mensual sin total directo debe sumar totales fijados de las quincenas del mes")
    void vistaMensualSumaQuincenas() {
        YearMonth dic = YearMonth.of(2026, 12);
        Periodo mes = Periodo.de(dic, TipoPeriodo.MES);

        when(movimientoService.listar(any())).thenReturn(List.of());
        when(planPeriodoRepository.findByAnioMesAndTipoPeriodo("2026-12", TipoPeriodo.MES))
                .thenReturn(Optional.empty());
        when(planPeriodoRepository.findByAnioMes("2026-12")).thenReturn(List.of(
                new PlanPeriodo(dic, TipoPeriodo.PRIMERA_QUINCENA, new BigDecimal("8000.00")),
                new PlanPeriodo(dic, TipoPeriodo.SEGUNDA_QUINCENA, new BigDecimal("8500.00"))
        ));
        when(pagoProgramadoRepository.findEnPeriodoConRelaciones(any(), any())).thenReturn(List.of());
        when(recurrenteRepository.findAllConRelaciones()).thenReturn(List.of());
        when(compraMSIRepository.findAllConRelaciones()).thenReturn(List.of());
        when(pagoProgramadoRepository.findPendientesAntesDe(any())).thenReturn(List.of());

        ResumenPlanPeriodo resumen = planPagosService.obtenerResumen(mes, LocalDate.of(2026, 12, 10));
        assertEquals(new BigDecimal("16500.00"), resumen.totalDisponiblePeriodo());
        assertEquals(new BigDecimal("16500.00"), resumen.disponibleLibre());
    }
}
