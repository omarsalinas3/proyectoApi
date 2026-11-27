package com.proyecto.servicios.simulador;

import com.proyecto.servicios.client.GestoPagoAuthClient;
import com.proyecto.servicios.model.gestopago.GestoPagoAuthResponse;

import java.util.UUID;

/**
 * Token simulado: el simulador no valida el Bearer, pero el flujo real (TokenHandler, tabla de tokens, vigencia
 * de 24 h) se ejecuta igual que con GestoPago.
 */
public class GestoPagoAuthClientSimulado implements GestoPagoAuthClient {

    static final long VIGENCIA_SEGUNDOS = 86_400;

    @Override
    public GestoPagoAuthResponse authenticate(Integer idDistribuidor, String codigoDispositivo, String password) {
        GestoPagoAuthResponse respuesta = new GestoPagoAuthResponse();
        respuesta.setToken("simulado-" + UUID.randomUUID());
        respuesta.setStatus(200);
        respuesta.setMessage("Token emitido por el simulador de GestoPago");
        respuesta.setTokenType("Bearer");
        respuesta.setExpiresIn(VIGENCIA_SEGUNDOS);
        return respuesta;
    }
}
