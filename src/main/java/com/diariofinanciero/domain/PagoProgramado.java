package com.diariofinanciero.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "pago_programado")
public class PagoProgramado {

    private static final int MAX_DESCRIPCION = 255;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = MAX_DESCRIPCION)
    private String descripcion;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal monto;

    @Column(name = "fecha_vencimiento", nullable = false)
    private LocalDate fechaVencimiento;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cuenta_id", nullable = false)
    private Cuenta cuenta;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "categoria_id")
    private Categoria categoria;

    @Column(nullable = false)
    private boolean pagado = false;

    @Column(name = "fecha_pago")
    private LocalDate fechaPago;

    @Column(name = "movimiento_id")
    private Long movimientoId;

    protected PagoProgramado() {
    }

    public PagoProgramado(
            String descripcion,
            BigDecimal monto,
            LocalDate fechaVencimiento,
            Cuenta cuenta,
            Categoria categoria
    ) {
        asignarYValidar(descripcion, monto, fechaVencimiento, cuenta, categoria);
    }

    public void actualizar(
            String descripcion,
            BigDecimal monto,
            LocalDate fechaVencimiento,
            Cuenta cuenta,
            Categoria categoria
    ) {
        asignarYValidar(descripcion, monto, fechaVencimiento, cuenta, categoria);
    }

    private void asignarYValidar(
            String descripcion,
            BigDecimal monto,
            LocalDate fechaVencimiento,
            Cuenta cuenta,
            Categoria categoria
    ) {
        if (descripcion == null || descripcion.isBlank()) {
            throw new IllegalArgumentException("La descripción del pago es obligatoria");
        }
        String limpia = descripcion.trim();
        if (limpia.length() > MAX_DESCRIPCION) {
            throw new IllegalArgumentException("La descripción no puede superar " + MAX_DESCRIPCION + " caracteres");
        }
        if (fechaVencimiento == null) {
            throw new IllegalArgumentException("La fecha de pago es obligatoria");
        }
        if (cuenta == null) {
            throw new IllegalArgumentException("La cuenta es obligatoria");
        }

        this.descripcion = limpia;
        this.monto = Dinero.validarPositivo(monto);
        this.fechaVencimiento = fechaVencimiento;
        this.cuenta = cuenta;
        this.categoria = categoria;
    }

    public void marcarPagado(LocalDate fechaPago, Long movimientoId) {
        if (fechaPago == null) {
            throw new IllegalArgumentException("La fecha de pago realizado es obligatoria");
        }
        this.pagado = true;
        this.fechaPago = fechaPago;
        this.movimientoId = movimientoId;
    }

    public void desmarcarPagado() {
        this.pagado = false;
        this.fechaPago = null;
        this.movimientoId = null;
    }

    public boolean estaVencido(LocalDate fechaReferencia) {
        LocalDate hoy = fechaReferencia == null ? LocalDate.now() : fechaReferencia;
        return !pagado && fechaVencimiento.isBefore(hoy);
    }

    public Long getId() {
        return id;
    }

    public String getDescripcion() {
        return descripcion;
    }

    public BigDecimal getMonto() {
        return monto;
    }

    public LocalDate getFechaVencimiento() {
        return fechaVencimiento;
    }

    public Cuenta getCuenta() {
        return cuenta;
    }

    public Categoria getCategoria() {
        return categoria;
    }

    public boolean isPagado() {
        return pagado;
    }

    public LocalDate getFechaPago() {
        return fechaPago;
    }

    public Long getMovimientoId() {
        return movimientoId;
    }
}
