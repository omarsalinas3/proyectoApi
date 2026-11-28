# Documentación Integral del Proyecto: Banco Fiera — API de Servicios Financieros, Onboarding, Correo OAuth y Pagos

**Proyecto**: Banco Fiera — API de Servicios Financieros, Onboarding de Clientes y Procesamiento de Pagos  
**Versión**: 3.0.0  
**Tecnologías**: Java 21, Spring Boot 3.3.6, PostgreSQL / H2, Flyway (V1–V7), Gmail REST API (OAuth 2.0), OpenPDF, TLS 1.3/1.2, Docker, Swagger / OpenAPI 3, JUnit 5 & Mockito  
**Autor / Equipo**: Equipo de Desarrollo  

---

## 1. Resumen General del Sistema

El sistema implementa el ecosistema completo de banca digital **Banco Fiera**:
1. **Onboarding y Administración de Clientes (`/api/v1/clientes` y `/api/v1/catalogos/*`)**: Registro público con validación estricta (`RequestEstricto`), autocompletado de domicilio por código postal (catálogo GeoNames, CC BY 4.0), tabulador de ingresos, asignación automática de cuenta bancaria de 16 dígitos (`4152...`) con saldo inicial `$0.00`, confirmación obligatoria de correo electrónico mediante código de 6 dígitos, búsqueda paginada con filtros combinables, actualización y baja lógica.
2. **Autenticación, Bloqueo por Intentos y 2FA Dual (`/api/v1/auth/*`)**:
   - Inicio de sesión con contraseña (BCrypt + cifrado AES-256-GCM en BD) o Face ID biométrico.
   - Bloqueo automático de 15 minutos tras 5 intentos fallidos consecutivos de contraseña.
   - Roles `CLIENTE` y `EJECUTIVO` (Administrador).
   - **Segundo Factor (2FA) Dual**: códigos de 6 dígitos enviados por correo electrónico y soporte para aplicaciones autenticadoras TOTP (Google Authenticator / Microsoft Authenticator).
3. **Cuentas Bancarias y Depósitos de Ejecutivo (`/api/v1/cuentas/*`)**: Consulta de cuentas, desglose de saldos (`saldoActual`, `saldoRetenido`, `saldoDisponible`) y abono de saldo exclusivo para el rol `EJECUTIVO`.
4. **Catálogo, Verificación de Referencias y Transacciones GestoPago (`/api/v1/productos`, `/api/v1/referencias/verificar`, `/api/v1/transacciones/*`)**:
   - Flujo completo por patrón **Handler** (`ClienteActivo` → `Saldo` → `DosFactores` → `ArmadoPayload` → `CifradoPeticion` → `Token` → `ReservaSaldo` → `EnvioTransaccion` → `ResultadoTransaccion`).
   - Generación de comprobantes oficiales en **PDF** (OpenPDF) y envío automático al correo del cliente tanto en pagos exitosos como en operaciones rechazadas.
5. **Correo Transaccional con Gmail API OAuth 2.0 (`com.proyecto.servicios.correo`)**:
   - Envío sobre HTTPS (`gmail.googleapis.com`) con credenciales OAuth 2.0 (`GMAIL_CLIENT_ID`, `GMAIL_CLIENT_SECRET`, `GMAIL_REFRESH_TOKEN`) y plantillas HTML institucionales de **Banco Fiera**.

---

## 2. Arquitectura de Endpoints

```mermaid
flowchart TD
    subgraph Clientes y Catálogos
        C1["POST /api/v1/clientes"] --> C1D("Alta + Cuenta 16 dígitos + Código al Correo")
        C2["POST /api/v1/clientes/buscar"] --> C2D("Búsqueda combinable paginada")
        C3["PUT /api/v1/clientes"] --> C3D("Actualización de datos permitidos")
        C4["DELETE /api/v1/clientes"] --> C4D("Baja lógica + Cancelación de cuenta")
        CAT1["GET /api/v1/catalogos/registro"] --> CAT1D("Ocupaciones y Rangos de Ingreso")
        CAT2["POST /api/v1/catalogos/codigos-postales"] --> CAT2D("Estado, Municipio y Colonias")
    end

    subgraph Autenticación y 2FA
        A1["POST /api/v1/auth/login"] --> A1D("JWT o Desafío de Confirmación de Correo")
        A2["POST /api/v1/auth/correo/verificar"] --> A2D("Valida código de 6 dígitos y emite JWT")
        A3["POST /api/v1/auth/2fa/activar y /confirmar"] --> A3D("Configuración TOTP Google Authenticator")
    end

    subgraph Cuentas y Transacciones
        CU1["POST /api/v1/cuentas/buscar y /saldo"] --> CU1D("Consulta de cuentas y saldos")
        CU2["POST /api/v1/cuentas/deposito"] --> CU2D("Abono de saldo - Solo EJECUTIVO")
        T1["POST /api/v1/referencias/verificar"] --> T1D("Valida referencia -> Folio 15 min")
        T2["POST /api/v1/transacciones/codigo"] --> T2D("Envía código 2FA al correo para el pago")
        T3["POST /api/v1/transacciones"] --> T3D("sendTx AES-256 + Ticket PDF al correo")
        T4["POST /api/v1/transacciones/confirmar"] --> T4D("confirmTx tras 62 s por UPC")
        T5["POST /api/v1/transacciones/historial, /detalle, /ticket"] --> T5D("Historial y descarga PDF")
    end
```

---

## 3. Modelo de Respuesta Uniforme (`RespuestaApi<T>`)

Todos los controladores devuelven el sobre estandarizado `RespuestaApi<T>` y `GlobalExceptionHandler` procesa cualquier error de validación o negocio sin exponer trazas ni detalles internos:

```json
{
  "codigo": 0,
  "codigoRespuesta": "OPERACION_EXITOSA",
  "mensaje": "Operación realizada exitosamente",
  "datos": { ... },
  "timestamp": "2026-11-28T15:30:00"
}
```

Ante errores de validación (`400 Bad Request`), se incluye el mapa `errores` por campo (`{ "curp": "...", "domicilio.codigoPostal": "..." }`), el cual la aplicación web sincroniza con su validación en vivo.

---

## 4. Configuración de Correo Transaccional y Variables de Entorno

En producción (**Render**) y en desarrollo local (`config/secretos-locales.properties`, ignorado por Git), el servicio de correo opera con la API de Gmail sobre HTTPS:

| Variable de Entorno | Propiedad en `application.properties` | Descripción |
|---|---|---|
| `CORREO_PROVEEDOR` | `correo.proveedor` | `gmail` (API OAuth 2.0), `brevo` o `registro` (solo log) |
| `CORREO_REMITENTE` | `correo.remitente` | Cuenta de Gmail autorizada (`salinasomar996@gmail.com`) |
| `CORREO_REMITENTE_NOMBRE` | `correo.remitente-nombre` | `Banco Fiera` |
| `GMAIL_CLIENT_ID` | `correo.gmail.client-id` | ID de cliente OAuth 2.0 del proyecto `pagos-servicios-correo` |
| `GMAIL_CLIENT_SECRET` | `correo.gmail.client-secret` | Secreto del cliente OAuth 2.0 |
| `GMAIL_REFRESH_TOKEN` | `correo.gmail.refresh-token` | Refresh token con permiso `https://www.googleapis.com/auth/gmail.send` |
| `EJECUTIVO_USUARIO` | `seguridad.ejecutivo.usuario` | Usuario administrador (por defecto `ejecutivo`) |
| `EJECUTIVO_PASSWORD` | `seguridad.ejecutivo.password` | Contraseña para acceder al Módulo Ejecutivo / Admin |
| `CRYPTO_SECRET_KEY` / `CRYPTO_LLAVE_V2` | `seguridad.crypto.*` | Llaves de cifrado AES-256-GCM de datos sensibles en BD |
| `GESTOPAGO_PASSWORD`, `GESTOPAGO_SECRET_KEY`, `GESTOPAGO_IV` | `gestopago.*` | Credenciales y llaves de cifrado AES-256-CBC de GestoPago |
