package com.proyecto.servicios.correo;

import com.proyecto.servicios.exception.ValidacionNegocioException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.naming.Context;
import javax.naming.NameNotFoundException;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Comprueba en el DNS que el dominio de un correo exista y pueda recibir mensajes (registros MX, o A/AAAA cuando no
 * tiene MX, como indica el RFC 5321). Así se rechazan correos con el dominio mal escrito (ej. {@code gmial.com}) antes
 * de enviar el código de confirmación.
 *
 * <p>Si el DNS no responde (sin red, tiempo agotado) el correo se acepta: la confirmación por código sigue
 * protegiendo la cuenta y no se bloquea el registro por una falla temporal.</p>
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Slf4j
@Component
public class ValidadorDominioCorreo {

    /** Resultado de consultar un dominio. */
    public enum Resultado { RECIBE_CORREO, NO_EXISTE, NO_RECIBE_CORREO, DESCONOCIDO }

    /** Consulta de registros DNS de un tipo (MX, A, AAAA). Se puede sustituir en pruebas. */
    @FunctionalInterface
    public interface ConsultaDns {
        /**
         * @return los registros encontrados (vacío si el dominio existe pero no tiene de ese tipo).
         * @throws NameNotFoundException si el dominio no existe.
         * @throws NamingException       si el DNS no respondió.
         */
        List<String> registros(String dominio, String tipo) throws NamingException;
    }

    private static final int MAXIMO_EN_CACHE = 2_000;

    private final ConsultaDns consultaDns;
    private final boolean activo;
    private final Map<String, Resultado> cache = new ConcurrentHashMap<>();

    @Autowired
    public ValidadorDominioCorreo(@Value("${correo.validar-dominio:true}") boolean activo) {
        this(ValidadorDominioCorreo::consultarJndi, activo);
    }

    public ValidadorDominioCorreo(ConsultaDns consultaDns, boolean activo) {
        this.consultaDns = consultaDns;
        this.activo = activo;
    }

    /**
     * Lanza {@link ValidacionNegocioException} si el dominio del correo no existe o no recibe correos.
     *
     * @param correo correo ya validado en su formato (usuario@dominio.ext).
     */
    public void validar(String correo) {
        if (!activo || correo == null || correo.indexOf('@') < 0) {
            return;
        }
        String dominio = correo.substring(correo.lastIndexOf('@') + 1).trim().toLowerCase(Locale.ROOT);
        Resultado resultado = consultar(dominio);
        if (resultado == Resultado.NO_EXISTE) {
            throw new ValidacionNegocioException("El dominio del correo «" + dominio
                    + "» no existe; revisa que esté bien escrito (ej. gmail.com, hotmail.com, outlook.com)");
        }
        if (resultado == Resultado.NO_RECIBE_CORREO) {
            throw new ValidacionNegocioException("El dominio «" + dominio + "» no recibe correos; usa otro correo electrónico");
        }
    }

    /** Resultado de la consulta del dominio (con caché para no repetir la consulta en cada registro). */
    public Resultado consultar(String dominio) {
        Resultado enCache = cache.get(dominio);
        if (enCache != null) {
            return enCache;
        }
        Resultado resultado = resolver(dominio);
        if (resultado != Resultado.DESCONOCIDO) {
            if (cache.size() >= MAXIMO_EN_CACHE) {
                cache.clear();
            }
            cache.put(dominio, resultado);
        }
        return resultado;
    }

    private Resultado resolver(String dominio) {
        try {
            List<String> mx = consultaDns.registros(dominio, "MX");
            if (!mx.isEmpty()) {
                // "0 ." es el MX nulo (RFC 7505): el dominio declara que no acepta correo
                boolean soloNulo = mx.stream().allMatch(r -> r.trim().endsWith(" .") || ".".equals(r.trim()));
                return soloNulo ? Resultado.NO_RECIBE_CORREO : Resultado.RECIBE_CORREO;
            }
            if (!consultaDns.registros(dominio, "A").isEmpty() || !consultaDns.registros(dominio, "AAAA").isEmpty()) {
                return Resultado.RECIBE_CORREO;
            }
            return Resultado.NO_RECIBE_CORREO;
        } catch (NameNotFoundException e) {
            log.info("Registro con un correo de dominio inexistente: {}", dominio);
            return Resultado.NO_EXISTE;
        } catch (NamingException | RuntimeException e) {
            log.warn("No se pudo consultar el DNS del dominio {} ({}); se acepta el correo", dominio, e.getMessage());
            return Resultado.DESCONOCIDO;
        }
    }

    /** Consulta DNS con el proveedor JNDI del JDK, con tiempo de espera corto para no frenar el registro. */
    static List<String> consultarJndi(String dominio, String tipo) throws NamingException {
        Hashtable<String, String> entorno = new Hashtable<>();
        entorno.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.dns.DnsContextFactory");
        entorno.put("com.sun.jndi.dns.timeout.initial", "1500");
        entorno.put("com.sun.jndi.dns.timeout.retries", "2");
        DirContext contexto = new InitialDirContext(entorno);
        try {
            Attributes atributos = contexto.getAttributes(dominio + ".", new String[]{tipo});
            Attribute atributo = atributos.get(tipo);
            List<String> registros = new ArrayList<>();
            if (atributo != null) {
                NamingEnumeration<?> valores = atributo.getAll();
                while (valores.hasMore()) {
                    registros.add(String.valueOf(valores.next()));
                }
            }
            return registros;
        } finally {
            contexto.close();
        }
    }
}
