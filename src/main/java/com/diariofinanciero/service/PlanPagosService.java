package com.diariofinanciero.service;

import com.diariofinanciero.domain.Categoria;
import com.diariofinanciero.domain.CompraMSI;
import com.diariofinanciero.domain.Cuenta;
import com.diariofinanciero.domain.Dinero;
import com.diariofinanciero.domain.MensualidadMSI;
import com.diariofinanciero.domain.Movimiento;
import com.diariofinanciero.domain.OrigenMovimiento;
import com.diariofinanciero.domain.PagoProgramado;
import com.diariofinanciero.domain.Periodo;
import com.diariofinanciero.domain.PlanPeriodo;
import com.diariofinanciero.domain.Recurrente;
import com.diariofinanciero.domain.TipoMovimiento;
import com.diariofinanciero.domain.TipoPeriodo;
import com.diariofinanciero.repository.CategoriaRepository;
import com.diariofinanciero.repository.CompraMSIRepository;
import com.diariofinanciero.repository.MovimientoRepository;
import com.diariofinanciero.repository.PagoProgramadoRepository;
import com.diariofinanciero.repository.PlanPeriodoRepository;
import com.diariofinanciero.repository.RecurrenteRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
@Transactional(readOnly = true)
public class PlanPagosService {

    private static final int MAX_PROYECCIONES_RECURRENTE = 120;
    private static final BigDecimal CIEN = BigDecimal.valueOf(100);
    private static final DateTimeFormatter FORMATO_DIA_MES = DateTimeFormatter.ofPattern("dd/MM");

    private final PlanPeriodoRepository planPeriodoRepository;
    private final PagoProgramadoRepository pagoProgramadoRepository;
    private final RecurrenteRepository recurrenteRepository;
    private final CompraMSIRepository compraMSIRepository;
    private final MovimientoRepository movimientoRepository;
    private final MovimientoService movimientoService;
    private final CuentaService cuentaService;
    private final CategoriaService categoriaService;
    private final CategoriaRepository categoriaRepository;

    public PlanPagosService(
            PlanPeriodoRepository planPeriodoRepository,
            PagoProgramadoRepository pagoProgramadoRepository,
            RecurrenteRepository recurrenteRepository,
            CompraMSIRepository compraMSIRepository,
            MovimientoRepository movimientoRepository,
            MovimientoService movimientoService,
            CuentaService cuentaService,
            CategoriaService categoriaService,
            CategoriaRepository categoriaRepository
    ) {
        this.planPeriodoRepository = planPeriodoRepository;
        this.pagoProgramadoRepository = pagoProgramadoRepository;
        this.recurrenteRepository = recurrenteRepository;
        this.compraMSIRepository = compraMSIRepository;
        this.movimientoRepository = movimientoRepository;
        this.movimientoService = movimientoService;
        this.cuentaService = cuentaService;
        this.categoriaService = categoriaService;
        this.categoriaRepository = categoriaRepository;
    }

    @Transactional
    public void guardarMontoDisponiblePeriodo(YearMonth mes, TipoPeriodo tipoPeriodo, BigDecimal montoDisponible) {
        if (mes == null || tipoPeriodo == null) {
            throw new IllegalArgumentException("El mes y tipo de periodo son obligatorios");
        }
        Optional<PlanPeriodo> existente = planPeriodoRepository.findByAnioMesAndTipoPeriodo(mes.toString(), tipoPeriodo);
        if (montoDisponible == null) {
            existente.ifPresent(planPeriodoRepository::delete);
            return;
        }

        if (existente.isPresent()) {
            PlanPeriodo plan = existente.get();
            plan.actualizarMonto(montoDisponible);
            planPeriodoRepository.save(plan);
        } else {
            planPeriodoRepository.save(new PlanPeriodo(mes, tipoPeriodo, montoDisponible));
        }
    }

    @Transactional
    public PagoProgramado registrarPagoProgramado(
            String descripcion,
            BigDecimal monto,
            LocalDate fechaVencimiento,
            Long cuentaId,
            Long categoriaId
    ) {
        Cuenta cuenta = cuentaService.obtenerPorId(cuentaId);
        Categoria categoria = categoriaId == null ? null : categoriaService.obtenerPorId(categoriaId);
        PagoProgramado pago = new PagoProgramado(descripcion, monto, fechaVencimiento, cuenta, categoria);
        return pagoProgramadoRepository.save(pago);
    }

    @Transactional
    public PagoProgramado actualizarPagoProgramado(
            Long id,
            String descripcion,
            BigDecimal monto,
            LocalDate fechaVencimiento,
            Long cuentaId,
            Long categoriaId
    ) {
        PagoProgramado pago = obtenerPagoPorId(id);
        Cuenta cuenta = cuentaService.obtenerPorId(cuentaId);
        Categoria categoria = categoriaId == null ? null : categoriaService.obtenerPorId(categoriaId);
        pago.actualizar(descripcion, monto, fechaVencimiento, cuenta, categoria);
        return pagoProgramadoRepository.save(pago);
    }

    @Transactional
    public PagoProgramado marcarPagoComoPagado(Long id, boolean registrarMovimiento, LocalDate fechaReferencia) {
        PagoProgramado pago = obtenerPagoPorId(id);
        if (pago.isPagado()) {
            return pago;
        }

        LocalDate hoy = fechaReferencia == null ? LocalDate.now() : fechaReferencia;
        Long movimientoId = null;

        if (registrarMovimiento) {
            Categoria categoria = pago.getCategoria() != null
                    ? pago.getCategoria()
                    : categoriaRepository.findByNombreIgnoreCase(ImportacionCsvService.NOMBRE_SIN_CATEGORIA)
                            .orElseGet(() -> categoriaService.listarTodas().getFirst());

            String clave = "PAGO-" + pago.getId();
            if (movimientoRepository.findHashesExistentes(Set.of(clave)).isEmpty()) {
                Movimiento mov = new Movimiento(
                        pago.getFechaVencimiento(),
                        pago.getMonto(),
                        TipoMovimiento.GASTO,
                        categoria,
                        pago.getCuenta(),
                        pago.getDescripcion(),
                        OrigenMovimiento.MANUAL,
                        clave
                );
                Movimiento guardado = movimientoRepository.save(mov);
                movimientoId = guardado.getId();
            }
        }

        pago.marcarPagado(hoy, movimientoId);
        return pagoProgramadoRepository.save(pago);
    }

    @Transactional
    public PagoProgramado desmarcarPago(Long id) {
        PagoProgramado pago = obtenerPagoPorId(id);
        if (!pago.isPagado()) {
            return pago;
        }
        if (pago.getMovimientoId() != null) {
            movimientoRepository.findById(pago.getMovimientoId()).ifPresent(movimientoRepository::delete);
        }
        pago.desmarcarPagado();
        return pagoProgramadoRepository.save(pago);
    }

    @Transactional
    public void eliminarPagoProgramado(Long id) {
        PagoProgramado pago = obtenerPagoPorId(id);
        pagoProgramadoRepository.delete(pago);
    }

    public ResumenPlanPeriodo obtenerResumen(Periodo periodoSolicitado, LocalDate fechaReferencia) {
        LocalDate hoy = fechaReferencia == null ? LocalDate.now() : fechaReferencia;
        Periodo periodo = periodoSolicitado == null ? Periodo.quincenaActual(hoy) : periodoSolicitado;

        List<Movimiento> movimientosVentana = movimientoService.listar(
                new FiltroMovimiento(periodo.desde().minusMonths(2), periodo.hasta(), null, null)
        );

        BigDecimal ingresosRegistrados = Dinero.CERO;
        BigDecimal gastosEfectivos = Dinero.CERO;
        List<CompromisoPeriodo> compromisos = new ArrayList<>();

        for (Movimiento mov : movimientosVentana) {
            boolean fechaCompraEnPeriodo = !mov.getFecha().isBefore(periodo.desde())
                    && !mov.getFecha().isAfter(periodo.hasta());

            if (mov.getTipo() == TipoMovimiento.INGRESO) {
                if (fechaCompraEnPeriodo) {
                    ingresosRegistrados = Dinero.sumar(ingresosRegistrados, mov.getMonto());
                }
            } else if (mov.getTipo() == TipoMovimiento.GASTO) {
                if (mov.esCargoTarjetaDiferido()) {
                    LocalDate fechaPagoTarjeta = mov.getFechaPagoEfectiva();
                    if (!fechaPagoTarjeta.isBefore(periodo.desde()) && !fechaPagoTarjeta.isAfter(periodo.hasta())) {
                        boolean yaCubierto = fechaPagoTarjeta.isBefore(hoy);
                        if (yaCubierto) {
                            gastosEfectivos = Dinero.sumar(gastosEfectivos, mov.getMonto());
                        }
                        String descTarjeta = mov.getDescripcion() + " (compra " + mov.getFecha().format(FORMATO_DIA_MES) + ")";
                        compromisos.add(new CompromisoPeriodo(
                                OrigenCompromiso.TARJETA_CREDITO,
                                mov.getId(),
                                descTarjeta,
                                fechaPagoTarjeta,
                                mov.getMonto(),
                                mov.getCuenta().getNombre(),
                                mov.getCuenta().getId(),
                                mov.getCategoria().getNombre(),
                                mov.getCategoria().getId(),
                                yaCubierto,
                                false,
                                false
                        ));
                    }
                } else if (fechaCompraEnPeriodo) {
                    gastosEfectivos = Dinero.sumar(gastosEfectivos, mov.getMonto());
                }
            }
        }

        Optional<PlanPeriodo> planDirecto = planPeriodoRepository.findByAnioMesAndTipoPeriodo(
                periodo.mes().toString(), periodo.tipo()
        );
        BigDecimal montoBaseFijado = planDirecto.map(PlanPeriodo::getMontoDisponible).orElse(null);

        BigDecimal totalDisponiblePeriodo;
        String origenTotal;
        if (montoBaseFijado != null) {
            totalDisponiblePeriodo = montoBaseFijado;
            origenTotal = "Total fijado por ti para este periodo";
        } else if (periodo.tipo() == TipoPeriodo.MES) {
            List<PlanPeriodo> planesMes = planPeriodoRepository.findByAnioMes(periodo.mes().toString()).stream()
                    .filter(p -> p.getTipoPeriodo() != TipoPeriodo.MES)
                    .toList();
            if (!planesMes.isEmpty()) {
                BigDecimal sumaQuincenas = Dinero.CERO;
                for (PlanPeriodo p : planesMes) {
                    sumaQuincenas = Dinero.sumar(sumaQuincenas, p.getMontoDisponible());
                }
                totalDisponiblePeriodo = sumaQuincenas;
                origenTotal = "Suma de los totales fijados en tus quincenas del mes";
            } else {
                totalDisponiblePeriodo = ingresosRegistrados;
                origenTotal = "Tomado de tus ingresos registrados en este periodo";
            }
        } else {
            totalDisponiblePeriodo = ingresosRegistrados;
            origenTotal = "Tomado de tus ingresos registrados en este periodo";
        }

        List<PagoProgramado> pagosProgramados = pagoProgramadoRepository.findEnPeriodoConRelaciones(
                periodo.desde(), periodo.hasta()
        );

        BigDecimal pagosSinMovimiento = Dinero.CERO;

        for (PagoProgramado p : pagosProgramados) {
            if (p.isPagado() && p.getMovimientoId() == null) {
                pagosSinMovimiento = Dinero.sumar(pagosSinMovimiento, p.getMonto());
            }
            compromisos.add(new CompromisoPeriodo(
                    OrigenCompromiso.PAGO_PROGRAMADO,
                    p.getId(),
                    p.getDescripcion(),
                    p.getFechaVencimiento(),
                    p.getMonto(),
                    p.getCuenta().getNombre(),
                    p.getCuenta().getId(),
                    p.getCategoria() != null ? p.getCategoria().getNombre() : null,
                    p.getCategoria() != null ? p.getCategoria().getId() : null,
                    p.isPagado(),
                    p.estaVencido(hoy),
                    false
            ));
        }

        // Proyectar cobros recurrentes activos de tipo GASTO dentro del periodo
        for (Recurrente rec : recurrenteRepository.findAllConRelaciones()) {
            if (!rec.isActivo() || rec.getTipo() != TipoMovimiento.GASTO) {
                continue;
            }
            LocalDate cursor = rec.getProximoCobro();
            int pasos = 0;
            while (!cursor.isAfter(periodo.hasta()) && pasos < MAX_PROYECCIONES_RECURRENTE) {
                if (!cursor.isBefore(periodo.desde())) {
                    compromisos.add(new CompromisoPeriodo(
                            OrigenCompromiso.RECURRENTE,
                            rec.getId(),
                            rec.getDescripcion(),
                            cursor,
                            rec.getMonto(),
                            rec.getCuenta().getNombre(),
                            rec.getCuenta().getId(),
                            rec.getCategoria().getNombre(),
                            rec.getCategoria().getId(),
                            false,
                            cursor.isBefore(hoy),
                            false
                    ));
                }
                cursor = rec.getPeriodicidad().calcularSiguienteFecha(cursor, rec.getDiaReferencia());
                pasos++;
            }
        }

        // Incluir mensualidades de compras MSI que caen dentro del periodo
        for (CompraMSI msi : compraMSIRepository.findAllConRelaciones()) {
            int siguienteNumero = msi.getMensualidadesPagadas() + 1;
            for (MensualidadMSI cuota : msi.calcularPlanMensualidades()) {
                if (!cuota.fechaCargo().isBefore(periodo.desde()) && !cuota.fechaCargo().isAfter(periodo.hasta())) {
                    String descMsi = msi.getDescripcion() + " (MSI " + cuota.numero() + "/" + msi.getNumeroMensualidades() + ")";
                    boolean esSiguiente = !cuota.pagada() && cuota.numero() == siguienteNumero;
                    compromisos.add(new CompromisoPeriodo(
                            OrigenCompromiso.MSI,
                            msi.getId(),
                            descMsi,
                            cuota.fechaCargo(),
                            cuota.monto(),
                            msi.getCuenta().getNombre(),
                            msi.getCuenta().getId(),
                            msi.getCategoria() != null ? msi.getCategoria().getNombre() : null,
                            msi.getCategoria() != null ? msi.getCategoria().getId() : null,
                            cuota.pagada(),
                            !cuota.pagada() && cuota.fechaCargo().isBefore(hoy),
                            esSiguiente
                    ));
                }
            }
        }

        compromisos.sort(Comparator
                .comparing(CompromisoPeriodo::pagado)
                .thenComparing(CompromisoPeriodo::fecha)
                .thenComparing(CompromisoPeriodo::descripcion, String.CASE_INSENSITIVE_ORDER));

        BigDecimal porPagarPendiente = Dinero.CERO;
        int cantidadPendientes = 0;
        for (CompromisoPeriodo c : compromisos) {
            if (!c.pagado()) {
                porPagarPendiente = Dinero.sumar(porPagarPendiente, c.monto());
                cantidadPendientes++;
            }
        }

        BigDecimal yaGastadoYPagado = Dinero.sumar(gastosEfectivos, pagosSinMovimiento);
        BigDecimal totalComprometido = Dinero.sumar(yaGastadoYPagado, porPagarPendiente);
        BigDecimal disponibleLibre = Dinero.restar(totalDisponiblePeriodo, totalComprometido);

        int porcentajeComprometido = 0;
        if (totalDisponiblePeriodo.compareTo(BigDecimal.ZERO) > 0) {
            int crudo = totalComprometido.multiply(CIEN)
                    .divide(totalDisponiblePeriodo, 0, RoundingMode.HALF_UP)
                    .intValue();
            porcentajeComprometido = Math.max(0, Math.min(100, crudo));
        } else if (totalComprometido.compareTo(BigDecimal.ZERO) > 0) {
            porcentajeComprometido = 100;
        }

        List<PagoProgramado> atrasadosAnteriores = pagoProgramadoRepository.findPendientesAntesDe(periodo.desde());
        BigDecimal totalAtrasado = Dinero.CERO;
        for (PagoProgramado atrasado : atrasadosAnteriores) {
            totalAtrasado = Dinero.sumar(totalAtrasado, atrasado.getMonto());
        }

        return new ResumenPlanPeriodo(
                periodo,
                montoBaseFijado,
                totalDisponiblePeriodo,
                origenTotal,
                ingresosRegistrados,
                yaGastadoYPagado,
                porPagarPendiente,
                totalComprometido,
                disponibleLibre,
                porcentajeComprometido,
                cantidadPendientes,
                List.copyOf(compromisos),
                atrasadosAnteriores,
                totalAtrasado
        );
    }

    private PagoProgramado obtenerPagoPorId(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("El identificador del pago es obligatorio");
        }
        return pagoProgramadoRepository.findByIdConRelaciones(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Pago programado no encontrado con id: " + id));
    }
}
