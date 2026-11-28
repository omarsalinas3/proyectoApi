package com.proyecto.servicios.correo;

import java.util.List;
import java.util.Objects;

/**
 * Correo a enviar: destinatario, asunto, cuerpo HTML, versión en texto y adjuntos opcionales.
 *
 * @param para       correo del destinatario.
 * @param nombrePara nombre del destinatario (puede ser {@code null}).
 * @param asunto     asunto del correo.
 * @param html       cuerpo en HTML.
 * @param texto      cuerpo en texto plano (clientes sin HTML y modo de registro local).
 * @param adjuntos   archivos adjuntos (vacío si no hay).
 */
public record MensajeCorreo(String para, String nombrePara, String asunto, String html, String texto, List<Adjunto> adjuntos) {

    public MensajeCorreo {
        Objects.requireNonNull(para, "para");
        Objects.requireNonNull(asunto, "asunto");
        adjuntos = adjuntos == null ? List.of() : List.copyOf(adjuntos);
    }

    /** Archivo adjunto (por ejemplo, el ticket del pago en PDF). */
    public record Adjunto(String nombre, byte[] contenido) {

        public Adjunto {
            Objects.requireNonNull(nombre, "nombre");
            contenido = contenido == null ? new byte[0] : contenido.clone();
        }

        @Override
        public byte[] contenido() {
            return contenido.clone();
        }

        @Override
        public boolean equals(Object otro) {
            return otro instanceof Adjunto a && nombre.equals(a.nombre) && java.util.Arrays.equals(contenido, a.contenido);
        }

        @Override
        public int hashCode() {
            return 31 * nombre.hashCode() + java.util.Arrays.hashCode(contenido);
        }

        @Override
        public String toString() {
            return "Adjunto[" + nombre + ", " + contenido.length + " bytes]";
        }
    }
}
