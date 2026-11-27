package com.proyecto.servicios.exception;

/**
 * Se intentó pagar un servicio sin una verificación de referencia válida, vigente y que coincida con el pago.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
public class ReferenciaNoVerificadaException extends RuntimeException {

    public ReferenciaNoVerificadaException(String mensaje) {
        super(mensaje);
    }
}
