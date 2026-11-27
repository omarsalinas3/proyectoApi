# Modo simulado de GestoPago

GestoPago (sandbox) dejó de responder a la integración (código `05 "Origen Valido"` y fallas de conexión), así que
la revisión se hace con un **simulador del procesador de pagos** que vive dentro del backend. La integración real
sigue completa y lista: se vuelve a ella cambiando una variable de entorno, sin tocar código.

## Cómo se activa

| Variable | Valor | Efecto |
|---|---|---|
| `GESTOPAGO_MODO` | `simulado` (**por defecto**) | Catálogo, token, verificación de referencias, `sendTx` y `confirmTx` los responde el simulador |
| `GESTOPAGO_MODO` | `real` | Se usan los clientes Feign hacia `gestopago.portalventas.net` (TLS, token diario, límites) |
| `GESTOPAGO_SIMULADO_LATENCIA_MS` | `800` (por defecto) | Retardo de cada respuesta simulada, para que se vean los estados de carga |

Al arrancar en modo simulado el log muestra `GestoPago en MODO SIMULADO`, no se hace el handshake TLS con el proveedor
y `GET /api/v1/productos` responde `"modoProveedor": "SIMULADO"`. La web y la app móvil leen ese campo y muestran un
aviso permanente de **Modo simulación** para que nadie confunda una prueba con un cobro real.

## Qué se simula y qué no

Solo se sustituyen los **tres clientes HTTP** del proveedor (`ProductosClient`, `GestoPagoAuthClient`,
`GestoPagoTransaccionClient`), en el paquete `simulador`. Todo lo demás es el código de producción:

- Cifrado AES-256-CBC del payload (el simulador lo **descifra** con la misma llave, como haría GestoPago).
- Handlers del flujo de pago: cliente activo → saldo → 2FA → armado → cifrado → token → retención → envío → resultado.
- Retención, cargo y liberación del saldo; registro de petición/respuesta en la tabla `transacciones`.
- Folio de verificación de referencias (vigencia 15 min), historial, detalle y confirmación de pendientes (62 s).
- Respuestas en el mismo XML de GestoPago, interpretadas por el mismo `GestoPagoXmlParser`.

## Escenarios de prueba

Los teléfonos de recarga son los del sandbox documentado de GestoPago.

| Operación | Dato | Resultado |
|---|---|---|
| Recarga | cualquier teléfono de 10 dígitos | **EXITOSA** con folio de autorización |
| Recarga | `6569153326` | **RECHAZADA** (código 02); el saldo no se cobra |
| Recarga | `9999999991` | **PENDIENTE** (código 82); el monto queda retenido. A los 62 s, *Confirmar* la aplica (EXITOSA) |
| Validar referencia | termina en `0` | Referencia **inválida** (código 61 en la API) |
| Validar referencia | cualquier otra | Válida, con un saldo a pagar entre $50 y $1,549.99 (siempre el mismo para la misma referencia) |
| Pago de servicio | referencia validada que termina en `7` | **RECHAZADA** |
| Pago de servicio | referencia validada que termina en `9` | **PENDIENTE**, se confirma igual que la recarga |
| Pago de servicio | cualquier otra referencia validada | **EXITOSA** |

Ejemplos: recibo de luz CFE `123456789012345678901234567891` (válida y exitosa), `...890` (inválida),
`...897` (rechazada), `...899` (pendiente).

Una transacción pendiente se recuerda en memoria: si el backend se reinicia antes de confirmarla, *Confirmar*
responde "no aplicada" (código 70) y libera el saldo, igual que GestoPago cuando no la registró.

## Catálogo simulado

`src/main/resources/simulador/catalogo-gestopago.xml`, con la misma estructura que `getProductList.do`: recargas de
Telcel (servicio 133, producto 582 del sandbox), Unefon (116/308), Movistar, AT&T y Virgin; pagos de CFE, Telmex,
Izzi, agua (SACMEX) y tenencia, con sus productos de **consulta de referencia** (que las apps ocultan), una tarjeta de
regalo con teléfono fijo y un producto **no operable** (también oculto). Los servicios que no son del sandbox usan
ids `9xxx` para no mostrar el logotipo de otro servicio real; si la imagen no carga, las apps muestran las iniciales.

## Volver a GestoPago real

1. En Render → Environment: `GESTOPAGO_MODO=real` (o borrar la variable y cambiar el valor por defecto).
2. Verificar que existan `GESTOPAGO_PASSWORD`, `GESTOPAGO_SECRET_KEY`, `GESTOPAGO_IV` y `PRODUCTOS_SERVICE_API_KEY`.
3. Redesplegar. El aviso de simulación desaparece solo de las apps.

El token simulado guardado en la tabla de tokens no estorba: al primer 403 de GestoPago el backend pide uno real.
