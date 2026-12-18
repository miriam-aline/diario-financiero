package com.diariofinanciero.domain;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;

@Entity
@Table(name = "cuenta")
@SuppressFBWarnings(
        value = "CT_CONSTRUCTOR_THROW",
        justification = "Domain constructors validate required values and are not subclassable finalizer-sensitive types"
)
public class Cuenta {

    private static final int MAX_NOMBRE = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = MAX_NOMBRE)
    private String nombre;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TipoCuenta tipo;

    @Column(name = "dia_corte")
    private Integer diaCorte;

    @Column(name = "dia_pago")
    private Integer diaPago;

    protected Cuenta() {
    }

    public Cuenta(String nombre, TipoCuenta tipo) {
        this(nombre, tipo, null, null);
    }

    public Cuenta(String nombre, TipoCuenta tipo, Integer diaCorte, Integer diaPago) {
        this.nombre = validarNombre(nombre);
        if (tipo == null) {
            throw new IllegalArgumentException("El tipo de cuenta es obligatorio");
        }
        this.tipo = tipo;
        if (tipo != TipoCuenta.CREDITO && (diaCorte != null || diaPago != null)) {
            throw new IllegalArgumentException("Solo las cuentas de crédito pueden tener día de corte o de pago");
        }
        this.diaCorte = validarDiaMes(diaCorte, "El día de corte");
        this.diaPago = validarDiaMes(diaPago, "El día de pago");
    }

    public void actualizarTarjetaCredito(String nuevoNombre, Integer nuevoDiaCorte, Integer nuevoDiaPago) {
        if (this.tipo != TipoCuenta.CREDITO) {
            throw new IllegalArgumentException("Solo las cuentas de crédito pueden tener día de corte y pago");
        }
        if (nuevoDiaCorte == null || nuevoDiaPago == null) {
            throw new IllegalArgumentException("El día de corte y el día de pago son obligatorios para una tarjeta de crédito");
        }
        this.nombre = validarNombre(nuevoNombre);
        this.diaCorte = validarDiaMes(nuevoDiaCorte, "El día de corte");
        this.diaPago = validarDiaMes(nuevoDiaPago, "El día de pago");
    }

    private String validarNombre(String valor) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalArgumentException("El nombre de la cuenta es obligatorio");
        }
        String limpio = valor.trim();
        if (limpio.length() > MAX_NOMBRE) {
            throw new IllegalArgumentException("El nombre de la cuenta no puede superar " + MAX_NOMBRE + " caracteres");
        }
        return limpio;
    }

    private Integer validarDiaMes(Integer dia, String campo) {
        if (dia == null) {
            return null;
        }
        if (dia < 1 || dia > 31) {
            throw new IllegalArgumentException(campo + " debe estar entre 1 y 31");
        }
        return dia;
    }

    public Long getId() {
        return id;
    }

    public String getNombre() {
        return nombre;
    }

    public TipoCuenta getTipo() {
        return tipo;
    }

    public Integer getDiaCorte() {
        return diaCorte;
    }

    public Integer getDiaPago() {
        return diaPago;
    }

    public boolean esTarjetaConFechas() {
        return tipo == TipoCuenta.CREDITO && diaCorte != null && diaPago != null;
    }

    /**
     * Si es una tarjeta de crédito con día de corte y día de pago configurados,
     * calcula la fecha real en que deberá pagarse una compra realizada en {@code fechaCompra}.
     */
    public LocalDate calcularFechaPagoTarjeta(LocalDate fechaCompra) {
        LocalDate base = fechaCompra == null ? LocalDate.now() : fechaCompra;
        if (!esTarjetaConFechas()) {
            return base;
        }
        return CicloFacturacion.cicloActual(diaCorte, diaPago, base).fechaPago();
    }
}
