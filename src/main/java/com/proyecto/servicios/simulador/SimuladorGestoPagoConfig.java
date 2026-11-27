package com.proyecto.servicios.simulador;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.servicios.client.GestoPagoAuthClient;
import com.proyecto.servicios.client.GestoPagoTransaccionClient;
import com.proyecto.servicios.client.ProductosClient;
import com.proyecto.servicios.security.gestopago.GestoPagoCifrador;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.time.Clock;

/**
 * Modo simulado del procesador de pagos ({@code gestopago.modo=simulado}, variable {@code GESTOPAGO_MODO}).
 *
 * <p>Sustituye únicamente los tres clientes HTTP de GestoPago (catálogo, token y transacciones) por simuladores
 * que responden con el mismo XML que el proveedor. Todo lo demás corre igual que en producción: cifrado AES del
 * payload, handlers del flujo de pago, retención y cargo del saldo, folios de verificación, registro en la tabla
 * {@code transacciones}, historial y confirmación de pendientes.</p>
 *
 * <p>Para volver a GestoPago real basta con quitar la variable o poner {@code GESTOPAGO_MODO=real}: los clientes
 * Feign siguen registrados (con {@code primary = false}) y vuelven a usarse sin cambiar código.</p>
 */
@Slf4j
@Configuration
@ConditionalOnProperty(name = "gestopago.modo", havingValue = "simulado")
public class SimuladorGestoPagoConfig {

    public SimuladorGestoPagoConfig() {
        log.warn("GestoPago en MODO SIMULADO: catálogo, token y transacciones los responde el simulador interno; "
                + "no se envía nada al proveedor real (GESTOPAGO_MODO=real para usarlo)");
    }

    @Bean
    @Primary
    public ProductosClient productosClientSimulado() {
        return new ProductosClientSimulado();
    }

    @Bean
    @Primary
    public GestoPagoAuthClient gestoPagoAuthClientSimulado() {
        return new GestoPagoAuthClientSimulado();
    }

    @Bean
    @Primary
    public GestoPagoTransaccionClient gestoPagoTransaccionClientSimulado(
            GestoPagoCifrador cifrador,
            ObjectMapper objectMapper,
            Clock clock,
            @Value("${gestopago.simulado.latencia-ms:800}") long latenciaMs) {
        return new GestoPagoTransaccionClientSimulado(cifrador, objectMapper, clock, latenciaMs);
    }
}
