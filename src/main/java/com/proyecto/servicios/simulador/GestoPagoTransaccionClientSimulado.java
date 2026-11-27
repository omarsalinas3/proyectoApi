package com.proyecto.servicios.simulador;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.servicios.client.GestoPagoTransaccionClient;
import com.proyecto.servicios.exception.ExternalServiceException;
import com.proyecto.servicios.security.gestopago.GestoPagoCifrador;
import lombok.extern.slf4j.Slf4j;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simulador de {@code sendTx.do}, {@code confirmTx.do} y {@code verifyReference.do}.
 *
 * <p>Descifra el parámetro {@code signed} con la misma llave AES que usa el backend (como lo haría GestoPago) y
 * responde el XML del proveedor según escenarios fijos, los mismos que documenta el sandbox de GestoPago:</p>
 * <ul>
 *   <li>Recargas: teléfono {@value #TELEFONO_PENDIENTE} → código 82 (sin respuesta a tiempo, queda PENDIENTE);
 *       teléfono {@value #TELEFONO_RECHAZO} → código 02 (rechazada); cualquier otro → 01 (exitosa).</li>
 *   <li>Pagos de servicio: referencia que termina en {@value #SUFIJO_PENDIENTE} → 82; que termina en
 *       {@value #SUFIJO_RECHAZO} → 02; cualquier otra → 01.</li>
 *   <li>Validación de referencia: si termina en {@value #SUFIJO_REFERENCIA_INVALIDA} → 02 (no existe); si no,
 *       01 con un saldo pendiente que depende de la referencia (siempre el mismo para la misma referencia).</li>
 *   <li>confirmTx de una transacción que quedó en 82 → 01 (el proveedor la aplicó tarde); de cualquier otra → 70.</li>
 * </ul>
 */
@Slf4j
public class GestoPagoTransaccionClientSimulado implements GestoPagoTransaccionClient {

    public static final String TELEFONO_PENDIENTE = "9999999991";
    public static final String TELEFONO_RECHAZO = "6569153326";
    public static final String SUFIJO_PENDIENTE = "9";
    public static final String SUFIJO_RECHAZO = "7";
    public static final String SUFIJO_REFERENCIA_INVALIDA = "0";

    static final String CODIGO_EXITO = "01";
    static final String CODIGO_RECHAZO = "02";
    static final String CODIGO_NO_APLICADA = "70";
    static final String CODIGO_TIEMPO_ESPERA = "82";

    private static final String NODO_UPC = "upc";
    private static final String NODO_REFERENCIA = "referencia";
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final BigDecimal SALDO_MINIMO = new BigDecimal("50.00");

    private final GestoPagoCifrador cifrador;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final long latenciaMs;
    private final SecureRandom aleatorio = new SecureRandom();
    /** UPC de las transacciones que el simulador dejó sin respuesta (82) y que confirmTx aplicará. */
    private final Set<String> pendientes = ConcurrentHashMap.newKeySet();

    public GestoPagoTransaccionClientSimulado(GestoPagoCifrador cifrador, ObjectMapper objectMapper, Clock clock, long latenciaMs) {
        this.cifrador = cifrador;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.latenciaMs = Math.max(0, latenciaMs);
    }

    @Override
    public String sendTx(String autorizacion, Map<String, ?> formulario) {
        JsonNode payload = leerPayload(formulario);
        esperar();
        String telefono = texto(payload, "telefono");
        String referencia = texto(payload, NODO_REFERENCIA);
        boolean esServicio = !referencia.isEmpty();

        if (TELEFONO_PENDIENTE.equals(telefono) || (esServicio && referencia.endsWith(SUFIJO_PENDIENTE))) {
            pendientes.add(texto(payload, NODO_UPC));
            log.info("Simulador GestoPago: sendTx {} sin respuesta a tiempo (82)", texto(payload, NODO_UPC));
            return respuesta(CODIGO_TIEMPO_ESPERA, "Tiempo de espera agotado; confirme la transaccion (simulacion)", "");
        }
        if (TELEFONO_RECHAZO.equals(telefono) || (esServicio && referencia.endsWith(SUFIJO_RECHAZO))) {
            log.info("Simulador GestoPago: sendTx {} rechazada (02)", texto(payload, NODO_UPC));
            return respuesta(CODIGO_RECHAZO, "Saldo insuficiente del distribuidor (simulacion)", "");
        }
        return exito(payload);
    }

    @Override
    public String confirmTx(String autorizacion, Map<String, ?> formulario) {
        JsonNode payload = leerPayload(formulario);
        esperar();
        if (pendientes.remove(texto(payload, NODO_UPC))) {
            log.info("Simulador GestoPago: confirmTx {} aplicada (01)", texto(payload, NODO_UPC));
            return exito(payload);
        }
        return respuesta(CODIGO_NO_APLICADA, "Transaccion no aplicada (simulacion)", "");
    }

    @Override
    public String verifyReference(String autorizacion, Map<String, ?> formulario) {
        JsonNode payload = leerPayload(formulario);
        esperar();
        String referencia = texto(payload, NODO_REFERENCIA);
        if (referencia.isEmpty() || referencia.endsWith(SUFIJO_REFERENCIA_INVALIDA)) {
            return respuesta(CODIGO_RECHAZO, "Referencia no encontrada (simulacion)", "");
        }
        return respuesta(CODIGO_EXITO, "Referencia valida (simulacion)", "<SALDO>" + saldoPara(referencia).toPlainString() + "</SALDO>");
    }

    /** Saldo pendiente determinista entre $50.00 y $1,549.99 para que la misma referencia siempre dé lo mismo. */
    static BigDecimal saldoPara(String referencia) {
        long centavos = Math.floorMod(referencia.hashCode(), 150_000);
        return SALDO_MINIMO.add(BigDecimal.valueOf(centavos, 2)).setScale(2, RoundingMode.UNNECESSARY);
    }

    private String exito(JsonNode payload) {
        String autorizacion = String.valueOf(100_000 + aleatorio.nextInt(900_000));
        String idTx = String.valueOf(1_000_000 + aleatorio.nextInt(9_000_000));
        String monto = texto(payload, "montoPago");
        String extra = "<ID_TX>" + idTx + "</ID_TX>"
                + "<NUM_AUTORIZACION>" + autorizacion + "</NUM_AUTORIZACION>"
                + (monto.isEmpty() ? "" : "<MONTO>" + monto + "</MONTO>")
                + "<COMISION>0.00</COMISION>"
                + "<FECHA>" + LocalDateTime.now(clock).format(FORMATO_FECHA) + "</FECHA>";
        log.info("Simulador GestoPago: transaccion {} aplicada con autorizacion {}", texto(payload, NODO_UPC), autorizacion);
        return respuesta(CODIGO_EXITO, "Transaccion exitosa (simulacion)", extra);
    }

    private static String respuesta(String codigo, String texto, String extra) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><RESPONSE><MENSAJE><CODIGO>" + codigo + "</CODIGO><TEXTO>"
                + texto + "</TEXTO></MENSAJE>" + extra + "</RESPONSE>";
    }

    private JsonNode leerPayload(Map<String, ?> formulario) {
        Object signed = formulario == null ? null : formulario.get(PARAM_SIGNED);
        if (signed == null) {
            throw new ExternalServiceException("El simulador de GestoPago no recibió el parámetro signed", 502);
        }
        try {
            return objectMapper.readTree(cifrador.descifrar(signed.toString()));
        } catch (JsonProcessingException e) {
            throw new ExternalServiceException("El simulador de GestoPago no pudo leer el payload", e, 502);
        }
    }

    private static String texto(JsonNode payload, String campo) {
        JsonNode nodo = payload.get(campo);
        return nodo == null || nodo.isNull() ? "" : nodo.asText().trim();
    }

    /** Latencia configurable para que la interfaz muestre su estado de carga como con el proveedor real. */
    private void esperar() {
        if (latenciaMs == 0) {
            return;
        }
        try {
            Thread.sleep(latenciaMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
