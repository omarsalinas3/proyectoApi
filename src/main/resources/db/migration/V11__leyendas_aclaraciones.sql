-- Leyendas del catálogo base con el formato de GestoPago: datos de atención a clientes y aclaraciones del
-- proveedor de cada servicio. Se imprimen en el ticket y en el correo («Información del producto») y en la
-- pantalla del resultado del pago («Aclaraciones»). Si GestoPago entrega su catálogo, sus leyendas se guardan encima.

UPDATE productos_catalogo SET legend = 'En caso de que tengas alguna duda o necesites alguna aclaración con respecto a tu recarga, por favor comunícate a la línea de atención a clientes de Telcel marcando *264 desde tu celular Telcel. Conserva tu comprobante de pago.'
WHERE id_producto IN (580, 581, 582, 583, 584);

UPDATE productos_catalogo SET legend = 'En caso de que tengas alguna duda o necesites alguna aclaración con respecto a tu recarga, por favor comunícate a la línea de atención a clientes de Unefon marcando *611 desde tu celular Unefon. Conserva tu comprobante de pago.'
WHERE id_producto IN (308, 309, 310);

UPDATE productos_catalogo SET legend = 'En caso de que tengas alguna duda o necesites alguna aclaración con respecto a tu recarga, por favor comunícate a la línea de atención a clientes de Movistar marcando *611 desde tu celular Movistar. Conserva tu comprobante de pago.'
WHERE id_producto IN (9101, 9102, 9103);

UPDATE productos_catalogo SET legend = 'En caso de que tengas alguna duda o necesites alguna aclaración con respecto a tu recarga, por favor comunícate a la línea de atención a clientes de AT&T marcando *611 desde tu celular AT&T. Conserva tu comprobante de pago.'
WHERE id_producto IN (9111, 9112);

UPDATE productos_catalogo SET legend = 'En caso de que tengas alguna duda o necesites alguna aclaración con respecto a tu recarga, por favor comunícate a la línea de atención a clientes de Virgin Mobile desde tu celular o en su sitio de Internet. Conserva tu comprobante de pago.'
WHERE id_producto = 9121;

UPDATE productos_catalogo SET legend = 'Escribe los 30 dígitos del número de servicio que aparece en tu recibo de luz. Para cualquier aclaración sobre tu pago comunícate a CFE al 071, las 24 horas. Tu pago se refleja en un plazo de hasta 48 horas. Conserva tu comprobante de pago.'
WHERE id_producto = 9201;

UPDATE productos_catalogo SET legend = 'Consulta el saldo de tu recibo de luz con el número de servicio de 30 dígitos. Para cualquier aclaración comunícate a CFE al 071, las 24 horas.'
WHERE id_producto = 9202;

UPDATE productos_catalogo SET legend = 'Escribe tu número telefónico a 10 dígitos como aparece en tu recibo. Para cualquier aclaración sobre tu pago comunícate a Telmex al 800 123 2222. Tu pago se refleja en un plazo de hasta 48 horas. Conserva tu comprobante de pago.'
WHERE id_producto = 9211;

UPDATE productos_catalogo SET legend = 'Consulta el saldo de tu recibo Telmex con tu número telefónico a 10 dígitos. Para cualquier aclaración comunícate a Telmex al 800 123 2222.'
WHERE id_producto = 9212;

UPDATE productos_catalogo SET legend = 'Usa el número de cuenta de tu estado de cuenta. Para cualquier aclaración sobre tu pago comunícate a la línea de atención a clientes de Izzi al 800 120 5000. Conserva tu comprobante de pago.'
WHERE id_producto = 9221;

UPDATE productos_catalogo SET legend = 'Escribe el número de cuenta de tu boleta de agua. Para cualquier aclaración sobre tu pago comunícate a Agualínea de SACMEX al 55 5654 3210. Conserva tu comprobante de pago.'
WHERE id_producto = 9231;

UPDATE productos_catalogo SET legend = 'Consulta el adeudo de tu boleta de agua con el número de cuenta. Para cualquier aclaración comunícate a Agualínea de SACMEX al 55 5654 3210.'
WHERE id_producto = 9232;

UPDATE productos_catalogo SET legend = 'Usa la línea de captura de tu formato de pago. Para cualquier aclaración sobre tu pago comunícate a Contributel de la Tesorería de la Ciudad de México al 55 5588 3388. Conserva tu comprobante de pago.'
WHERE id_producto = 9241;

UPDATE productos_catalogo SET legend = 'El código de tu tarjeta de regalo aparece en el comprobante de un pago exitoso; canjéalo en spotify.com/mx/redeem. Para soporte visita support.spotify.com. Una vez emitido no tiene cambios ni devoluciones. Conserva tu comprobante de pago.'
WHERE id_producto = 9301;
