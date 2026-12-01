-- Leyenda de cada producto del catálogo base: se imprime en el ticket y se incluye en el correo del pago.
-- Solo llena las que están vacías; si GestoPago entrega su propia leyenda, esa se conserva.

UPDATE productos_catalogo SET legend = 'Recarga de tiempo aire Telcel. El saldo se abona al número indicado en unos minutos y su vigencia depende del plan de la compañía. Verifica el número antes de pagar: una recarga aplicada no se puede cancelar.'
WHERE id_producto IN (580, 581, 582, 583, 584) AND (legend IS NULL OR legend = '');

UPDATE productos_catalogo SET legend = 'Recarga de tiempo aire Unefon. El saldo se abona al número indicado en unos minutos y su vigencia depende del plan de la compañía. Verifica el número antes de pagar: una recarga aplicada no se puede cancelar.'
WHERE id_producto IN (308, 309, 310) AND (legend IS NULL OR legend = '');

UPDATE productos_catalogo SET legend = 'Recarga de tiempo aire Movistar. El saldo se abona al número indicado en unos minutos y su vigencia depende del plan de la compañía. Verifica el número antes de pagar: una recarga aplicada no se puede cancelar.'
WHERE id_producto IN (9101, 9102, 9103) AND (legend IS NULL OR legend = '');

UPDATE productos_catalogo SET legend = 'Recarga de tiempo aire AT&T. El saldo se abona al número indicado en unos minutos y su vigencia depende del plan de la compañía. Verifica el número antes de pagar: una recarga aplicada no se puede cancelar.'
WHERE id_producto IN (9111, 9112) AND (legend IS NULL OR legend = '');

UPDATE productos_catalogo SET legend = 'Recarga de tiempo aire Virgin Mobile. El saldo se abona al número indicado en unos minutos y su vigencia depende del plan de la compañía. Verifica el número antes de pagar: una recarga aplicada no se puede cancelar.'
WHERE id_producto = 9121 AND (legend IS NULL OR legend = '');

UPDATE productos_catalogo SET legend = 'Consulta el saldo de tu recibo de luz con el número de servicio de 30 dígitos antes de pagar.'
WHERE id_producto = 9202 AND (legend IS NULL OR legend = '');

UPDATE productos_catalogo SET legend = 'Consulta el saldo de tu recibo Telmex con tu número telefónico a 10 dígitos antes de pagar.'
WHERE id_producto = 9212 AND (legend IS NULL OR legend = '');

UPDATE productos_catalogo SET legend = 'Consulta el adeudo de tu boleta de agua con el número de cuenta antes de pagar.'
WHERE id_producto = 9232 AND (legend IS NULL OR legend = '');

UPDATE productos_catalogo SET legend = 'Tarjeta de regalo Spotify por $200.00. El código para canjearla se entrega en el comprobante de un pago exitoso; guárdalo y no lo compartas. Una vez emitido no tiene cambios ni devoluciones.'
WHERE id_producto = 9301 AND (legend IS NULL OR legend = '');

UPDATE productos_catalogo SET legend = 'Producto disponible solo en puntos de venta físicos; no se puede pagar desde la banca en línea.'
WHERE id_producto = 9901 AND (legend IS NULL OR legend = '');
