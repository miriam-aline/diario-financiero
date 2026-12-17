package com.diariofinanciero.service;

public enum OrigenCompromiso {
    PAGO_PROGRAMADO("Pago próximo"),
    TARJETA_CREDITO("Cargo tarjeta"),
    RECURRENTE("Recurrente fijo"),
    MSI("Cuota MSI");

    private final String etiqueta;

    OrigenCompromiso(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    public String getEtiqueta() {
        return etiqueta;
    }
}
