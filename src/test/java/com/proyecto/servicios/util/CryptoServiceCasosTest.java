package com.proyecto.servicios.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;

import java.math.BigDecimal;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Valores límite de {@link CryptoService}: nulos y vacíos se devuelven tal cual, la llave v2 se valida al arrancar y
 * las contraseñas fuera de rango nunca se aceptan.
 */
@DisplayName("Pruebas Unitarias - CryptoService (valores límite)")
class CryptoServiceCasosTest {

    private static final String LLAVE_V2 = Base64.getEncoder().encodeToString(new byte[32]);
    private final CryptoService crypto = new CryptoService("ClaveHeredadaDePrueba", LLAVE_V2);

    @Test
    @DisplayName("La llave v2 es obligatoria, en Base64 y de 32 bytes")
    void llaveV2Invalida() {
        assertThrows(IllegalStateException.class, () -> new CryptoService("x", null));
        assertThrows(IllegalStateException.class, () -> new CryptoService("x", "%%% no base64 %%%"));
        String corta = Base64.getEncoder().encodeToString(new byte[16]);
        assertThrows(IllegalStateException.class, () -> new CryptoService("x", corta));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @DisplayName("Cifrar y descifrar nulo o vacío devuelve lo mismo, sin cifrar")
    void nulosYVacios(String valor) {
        assertEquals(valor, crypto.encrypt(valor));
        assertEquals(valor, crypto.decrypt(valor));
        assertFalse(crypto.requiereMigracion(valor));
        assertNull(crypto.decryptBiometrics(valor));
    }

    @Test
    @DisplayName("Solo lo que no trae el prefijo v2 requiere migración")
    void requiereMigracion() {
        assertTrue(crypto.requiereMigracion("textoHeredadoEnBase64=="));
        assertFalse(crypto.requiereMigracion(crypto.encrypt("ana")));
    }

    @Test
    @DisplayName("Un texto cifrado alterado no se descifra (GCM detecta la manipulación)")
    void cifradoAlterado() {
        String cifrado = crypto.encrypt("dato sensible");
        String alterado = cifrado.substring(0, cifrado.length() - 4) + (cifrado.endsWith("AAAA") ? "BBBB" : "AAAA");

        assertThrows(IllegalStateException.class, () -> crypto.decrypt(alterado));
    }

    @Test
    @DisplayName("Contraseñas nulas, sin hash o de más de 72 bytes nunca coinciden")
    void verificarContrasenaLimites() {
        String hash = crypto.hashPassword("Clave123!");
        String larga = "x".repeat(73);

        assertFalse(crypto.verifyPassword(null, hash));
        assertFalse(crypto.verifyPassword("Clave123!", null));
        assertFalse(crypto.verifyPassword(larga, hash));
        assertNull(crypto.hashPassword(null));
        assertFalse(crypto.requiereMigracionHash(null));
        assertFalse(crypto.requiereMigracionHash(hash));
    }

    @Test
    @DisplayName("Hash de búsqueda: determinista y nulo para nulo")
    void hashBusqueda() {
        assertNull(crypto.hashBusqueda(null));
        assertEquals(crypto.hashBusqueda("ana"), crypto.hashBusqueda("ana"));
        assertNotEquals(crypto.hashBusqueda("ana"), crypto.hashBusqueda("Ana"));
    }

    @Test
    @DisplayName("Biometría: nulo se queda nulo y el valor conserva su precisión")
    void biometria() {
        assertNull(crypto.encryptBiometrics(null));
        BigDecimal valor = new BigDecimal("0.98765432101234");
        assertEquals(valor, crypto.decryptBiometrics(crypto.encryptBiometrics(valor)));
    }
}
