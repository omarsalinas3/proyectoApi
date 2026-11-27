package com.proyecto.servicios.exception;

import lombok.Getter;

/**
 * La referencia no tiene el formato esperado o GestoPago respondió que no es válida.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Getter
public class ReferenciaInvalidaException extends RuntimeException {

    /** Código de GestoPago, o {@code null} si se rechazó por formato sin consultar al proveedor. */
    private final String codigoProveedor;

    public ReferenciaInvalidaException(String mensaje, String codigoProveedor) {
        super(mensaje);
        this.codigoProveedor = codigoProveedor;
    }
}
