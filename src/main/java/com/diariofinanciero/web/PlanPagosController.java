package com.diariofinanciero.web;

import com.diariofinanciero.domain.Cuenta;
import com.diariofinanciero.domain.MensualidadMSI;
import com.diariofinanciero.domain.Periodo;
import com.diariofinanciero.domain.TipoPeriodo;
import com.diariofinanciero.service.CategoriaService;
import com.diariofinanciero.service.CompraMSIService;
import com.diariofinanciero.service.CuentaService;
import com.diariofinanciero.service.PlanPagosService;
import com.diariofinanciero.service.RecursoNoEncontradoException;
import com.diariofinanciero.service.ResumenPlanPeriodo;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;

@Controller
@RequestMapping("/plan")
public class PlanPagosController {

    private static final List<TipoPeriodo> ORDEN_PERIODOS = List.of(
            TipoPeriodo.PRIMERA_QUINCENA,
            TipoPeriodo.SEGUNDA_QUINCENA,
            TipoPeriodo.MES
    );

    private final PlanPagosService planPagosService;
    private final CompraMSIService compraMSIService;
    private final CuentaService cuentaService;
    private final CategoriaService categoriaService;

    public PlanPagosController(
            PlanPagosService planPagosService,
            CompraMSIService compraMSIService,
            CuentaService cuentaService,
            CategoriaService categoriaService
    ) {
        this.planPagosService = planPagosService;
        this.compraMSIService = compraMSIService;
        this.cuentaService = cuentaService;
        this.categoriaService = categoriaService;
    }

    @GetMapping
    public String verPlan(
            @RequestParam(required = false) String mes,
            @RequestParam(required = false) TipoPeriodo tipoPeriodo,
            Model model
    ) {
        LocalDate hoy = LocalDate.now();
        Periodo periodoActivo = resolverPeriodo(mes, tipoPeriodo, hoy);
        List<Cuenta> cuentas = cuentaService.listarTodas();

        PagoProgramadoForm pagoForm = new PagoProgramadoForm();
        if (!cuentas.isEmpty()) {
            pagoForm.setCuentaId(cuentas.getFirst().getId());
        }
        if (hoy.isBefore(periodoActivo.desde()) || hoy.isAfter(periodoActivo.hasta())) {
            pagoForm.setFechaVencimiento(periodoActivo.desde());
        } else {
            pagoForm.setFechaVencimiento(hoy);
        }

        cargarModelo(model, periodoActivo, pagoForm, cuentas, hoy);
        return "plan/index";
    }

    @PostMapping("/monto-disponible")
    public String guardarMontoDisponible(
            @RequestParam(required = false) String mes,
            @RequestParam(required = false) TipoPeriodo tipoPeriodo,
            @RequestParam(required = false) String montoDisponible,
            RedirectAttributes redirectAttributes
    ) {
        Periodo periodo = resolverPeriodo(mes, tipoPeriodo, LocalDate.now());
        try {
            BigDecimal monto = parsearMontoOpcional(montoDisponible);
            planPagosService.guardarMontoDisponiblePeriodo(periodo.mes(), periodo.tipo(), monto);
            redirectAttributes.addFlashAttribute(
                    "mensajeExito",
                    monto == null
                            ? "Se restableció el total del periodo a tus ingresos registrados."
                            : "Total disponible del periodo guardado correctamente."
            );
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("mensajeError", ex.getMessage());
        }
        return urlRedireccion(periodo.mes(), periodo.tipo());
    }

    @PostMapping("/pagos")
    public String crearPagoProgramado(
            @Valid @ModelAttribute("pagoForm") PagoProgramadoForm form,
            BindingResult bindingResult,
            @RequestParam(required = false) String mes,
            @RequestParam(required = false) TipoPeriodo tipoPeriodo,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        LocalDate hoy = LocalDate.now();
        Periodo periodoActual = resolverPeriodo(mes, tipoPeriodo, hoy);

        if (bindingResult.hasErrors()) {
            cargarModelo(model, periodoActual, form, cuentaService.listarTodas(), hoy);
            return "plan/index";
        }

        try {
            planPagosService.registrarPagoProgramado(
                    form.getDescripcion(),
                    form.getMonto(),
                    form.getFechaVencimiento(),
                    form.getCuentaId(),
                    form.getCategoriaId()
            );
            redirectAttributes.addFlashAttribute("mensajeExito", "Próximo pago registrado en tu plan.");

            YearMonth mesDestino = YearMonth.from(form.getFechaVencimiento());
            TipoPeriodo tipoDestino = periodoActual.tipo() == TipoPeriodo.MES
                    ? TipoPeriodo.MES
                    : (form.getFechaVencimiento().getDayOfMonth() <= 15
                            ? TipoPeriodo.PRIMERA_QUINCENA
                            : TipoPeriodo.SEGUNDA_QUINCENA);
            return urlRedireccion(mesDestino, tipoDestino);
        } catch (IllegalArgumentException ex) {
            bindingResult.reject("dominio", ex.getMessage());
            cargarModelo(model, periodoActual, form, cuentaService.listarTodas(), hoy);
            return "plan/index";
        }
    }

    @PostMapping("/pagos/{id}/editar")
    public String editarPagoProgramado(
            @PathVariable Long id,
            @Valid @ModelAttribute("pagoEditForm") PagoProgramadoForm form,
            BindingResult bindingResult,
            @RequestParam(required = false) String mes,
            @RequestParam(required = false) TipoPeriodo tipoPeriodo,
            RedirectAttributes redirectAttributes
    ) {
        Periodo periodo = resolverPeriodo(mes, tipoPeriodo, LocalDate.now());
        if (bindingResult.hasErrors()) {
            String detalle = bindingResult.getAllErrors().getFirst().getDefaultMessage();
            redirectAttributes.addFlashAttribute("mensajeError", detalle);
            return urlRedireccion(periodo.mes(), periodo.tipo());
        }

        try {
            planPagosService.actualizarPagoProgramado(
                    id,
                    form.getDescripcion(),
                    form.getMonto(),
                    form.getFechaVencimiento(),
                    form.getCuentaId(),
                    form.getCategoriaId()
            );
            redirectAttributes.addFlashAttribute("mensajeExito", "Próximo pago actualizado.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("mensajeError", ex.getMessage());
        }
        return urlRedireccion(periodo.mes(), periodo.tipo());
    }

    @PostMapping("/pagos/{id}/pagar")
    public String marcarPagado(
            @PathVariable Long id,
            @RequestParam(defaultValue = "true") boolean crearMovimiento,
            @RequestParam(required = false) String mes,
            @RequestParam(required = false) TipoPeriodo tipoPeriodo,
            RedirectAttributes redirectAttributes
    ) {
        Periodo periodo = resolverPeriodo(mes, tipoPeriodo, LocalDate.now());
        planPagosService.marcarPagoComoPagado(id, crearMovimiento, LocalDate.now());
        String extra = crearMovimiento ? " y registrado como gasto en Movimientos." : ".";
        redirectAttributes.addFlashAttribute("mensajeExito", "Pago marcado como cubierto" + extra);
        return urlRedireccion(periodo.mes(), periodo.tipo());
    }

    @PostMapping("/pagos/{id}/desmarcar")
    public String desmarcarPagado(
            @PathVariable Long id,
            @RequestParam(required = false) String mes,
            @RequestParam(required = false) TipoPeriodo tipoPeriodo,
            RedirectAttributes redirectAttributes
    ) {
        Periodo periodo = resolverPeriodo(mes, tipoPeriodo, LocalDate.now());
        planPagosService.desmarcarPago(id);
        redirectAttributes.addFlashAttribute("mensajeExito", "El pago volvió a quedar como pendiente.");
        return urlRedireccion(periodo.mes(), periodo.tipo());
    }

    @PostMapping("/pagos/{id}/eliminar")
    public String eliminarPago(
            @PathVariable Long id,
            @RequestParam(required = false) String mes,
            @RequestParam(required = false) TipoPeriodo tipoPeriodo,
            RedirectAttributes redirectAttributes
    ) {
        Periodo periodo = resolverPeriodo(mes, tipoPeriodo, LocalDate.now());
        planPagosService.eliminarPagoProgramado(id);
        redirectAttributes.addFlashAttribute("mensajeExito", "Próximo pago eliminado.");
        return urlRedireccion(periodo.mes(), periodo.tipo());
    }

    @PostMapping("/msi/{id}/pagar-cuota")
    public String pagarCuotaMsiDesdePlan(
            @PathVariable Long id,
            @RequestParam(defaultValue = "true") boolean crearMovimiento,
            @RequestParam(required = false) String mes,
            @RequestParam(required = false) TipoPeriodo tipoPeriodo,
            RedirectAttributes redirectAttributes
    ) {
        Periodo periodo = resolverPeriodo(mes, tipoPeriodo, LocalDate.now());
        try {
            MensualidadMSI cuota = compraMSIService.registrarSiguienteMensualidad(id, crearMovimiento);
            String extra = crearMovimiento ? " y se registró el movimiento." : ".";
            redirectAttributes.addFlashAttribute(
                    "mensajeExito",
                    "Mensualidad #" + cuota.numero() + " ($" + cuota.monto() + " MXN) marcada como pagada" + extra
            );
        } catch (IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("mensajeError", ex.getMessage());
        }
        return urlRedireccion(periodo.mes(), periodo.tipo());
    }

    @ExceptionHandler(RecursoNoEncontradoException.class)
    public String manejarNoEncontrado(
            RecursoNoEncontradoException ex,
            Model model,
            HttpServletResponse response
    ) {
        response.setStatus(HttpStatus.NOT_FOUND.value());
        model.addAttribute("paginaActiva", "plan");
        model.addAttribute("mensajeError", ex.getMessage());
        return "error/404";
    }

    private void cargarModelo(
            Model model,
            Periodo periodoActivo,
            PagoProgramadoForm pagoForm,
            List<Cuenta> cuentas,
            LocalDate hoy
    ) {
        ResumenPlanPeriodo resumen = planPagosService.obtenerResumen(periodoActivo, hoy);
        model.addAttribute("paginaActiva", "plan");
        model.addAttribute("resumen", resumen);
        model.addAttribute("periodoActivo", periodoActivo);
        model.addAttribute("periodoAnterior", periodoActivo.anterior());
        model.addAttribute("periodoSiguiente", periodoActivo.siguiente());
        model.addAttribute("mesSeleccionado", periodoActivo.mes());
        model.addAttribute("tiposPeriodo", ORDEN_PERIODOS);
        model.addAttribute("pagoForm", pagoForm);
        model.addAttribute("cuentas", cuentas);
        model.addAttribute("categorias", categoriaService.listarTodas());
    }

    private Periodo resolverPeriodo(String mes, TipoPeriodo tipoPeriodo, LocalDate hoy) {
        if ((mes == null || mes.isBlank()) && tipoPeriodo == null) {
            return Periodo.quincenaActual(hoy);
        }
        YearMonth ym = parsearMes(mes, hoy);
        TipoPeriodo tipo = tipoPeriodo != null
                ? tipoPeriodo
                : (ym.equals(YearMonth.from(hoy)) && hoy.getDayOfMonth() > 15
                        ? TipoPeriodo.SEGUNDA_QUINCENA
                        : TipoPeriodo.PRIMERA_QUINCENA);
        return Periodo.de(ym, tipo);
    }

    private YearMonth parsearMes(String mes, LocalDate hoy) {
        if (mes == null || mes.isBlank()) {
            return YearMonth.from(hoy);
        }
        try {
            return YearMonth.parse(mes.trim());
        } catch (DateTimeParseException ex) {
            return YearMonth.from(hoy);
        }
    }

    private BigDecimal parsearMontoOpcional(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(valor.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Ingresa un monto válido (ejemplo: 12000.00)");
        }
    }

    private String urlRedireccion(YearMonth mes, TipoPeriodo tipoPeriodo) {
        return "redirect:/plan?mes=" + mes + "&tipoPeriodo=" + tipoPeriodo.name();
    }
}
