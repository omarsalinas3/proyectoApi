package com.proyecto.servicios.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Habilita {@code @Async}: el ticket del pago se envía por correo en segundo plano para no retrasar la respuesta.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Configuration
@EnableAsync
public class AsyncConfig {
}
