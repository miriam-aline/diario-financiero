package com.diariofinanciero.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.YearMonth;

@Entity
@Table(name = "plan_periodo")
public class PlanPeriodo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "anio_mes", nullable = false, length = 7)
    private String anioMes;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_periodo", nullable = false, length = 25)
    private TipoPeriodo tipoPeriodo;

    @Column(name = "monto_disponible", nullable = false, precision = 19, scale = 2)
    private BigDecimal montoDisponible;

    protected PlanPeriodo() {
    }

    public PlanPeriodo(YearMonth mes, TipoPeriodo tipoPeriodo, BigDecimal montoDisponible) {
        if (mes == null) {
            throw new IllegalArgumentException("El mes del periodo es obligatorio");
        }
        if (tipoPeriodo == null) {
            throw new IllegalArgumentException("El tipo de periodo es obligatorio");
        }
        this.anioMes = mes.toString();
        this.tipoPeriodo = tipoPeriodo;
        actualizarMonto(montoDisponible);
    }

    public void actualizarMonto(BigDecimal nuevoMonto) {
        BigDecimal normalizado = Dinero.normalizar(nuevoMonto);
        if (normalizado.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("El monto disponible no puede ser negativo");
        }
        this.montoDisponible = normalizado;
    }

    public Long getId() {
        return id;
    }

    public String getAnioMes() {
        return anioMes;
    }

    public YearMonth getMes() {
        return YearMonth.parse(anioMes);
    }

    public TipoPeriodo getTipoPeriodo() {
        return tipoPeriodo;
    }

    public BigDecimal getMontoDisponible() {
        return montoDisponible;
    }
}
