package com.diariofinanciero.service;

import com.diariofinanciero.domain.Cuenta;
import com.diariofinanciero.domain.Movimiento;

import java.util.List;

public record ResumenTarjeta(
        Cuenta cuenta,
        ResumenCicloTarjeta cicloActual,
        ResumenCicloTarjeta cicloAnterior,
        List<ResumenCicloTarjeta> historialCiclos,
        List<Movimiento> movimientosCicloActual,
        ResumenCicloTarjeta proximoPagoAlerta
) {
    public ResumenTarjeta {
        historialCiclos = List.copyOf(historialCiclos);
        movimientosCicloActual = List.copyOf(movimientosCicloActual);
    }

    @Override
    public List<ResumenCicloTarjeta> historialCiclos() {
        return List.copyOf(historialCiclos);
    }

    @Override
    public List<Movimiento> movimientosCicloActual() {
        return List.copyOf(movimientosCicloActual);
    }
}
