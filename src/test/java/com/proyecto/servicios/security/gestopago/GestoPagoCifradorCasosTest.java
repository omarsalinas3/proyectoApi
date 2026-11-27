package com.proyecto.servicios.security.gestopago;

import com.proyecto.servicios.exception.CifradoGestoPagoException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Pruebas Unitarias - GestoPagoCifrador (descifrado y configuración)")
class GestoPagoCifradorCasosTest {

    private static final String SECRET_KEY = "HPo7OLqB4Fkk4E2yGOtwqw8H5fHR9kNx67OR4g4UdlA=";
    private static final String IV = "p5ldmBPdd/9pjC0bDC/nSg==";
    private final GestoPagoCifrador cifrador = new GestoPagoCifrador(SECRET_KEY, IV);

    @Test
    @DisplayName("Descifrar devuelve exactamente lo cifrado (lo usa el simulador para leer el payload)")
    void idaYVuelta() {
        String json = "{\"telefono\":\"5555555551\",\"referencia\":\"ñandú 123\"}";
        assertEquals(json, cifrador.descifrar(cifrador.cifrar(json)));
    }

    @Test
    @DisplayName("Un texto que no es Base64 o que no fue cifrado con la llave falla con CifradoGestoPagoException")
    void descifradoInvalido() {
        assertThrows(CifradoGestoPagoException.class, () -> cifrador.descifrar("no es base64!!"));
        assertThrows(CifradoGestoPagoException.class, () -> cifrador.descifrar("AAAAAAAAAAAAAAAAAAAAAA=="));
        assertThrows(CifradoGestoPagoException.class, () -> cifrador.descifrar(null));
    }

    @Test
    @DisplayName("La llave y el IV son obligatorios")
    void llaveEIvObligatorios() {
        assertThrows(IllegalStateException.class, () -> new GestoPagoCifrador(null, IV));
        assertThrows(IllegalStateException.class, () -> new GestoPagoCifrador(SECRET_KEY, "  "));
    }
}
