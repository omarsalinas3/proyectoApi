-- Catálogo base de productos: la API lo sirve desde la base de datos cuando GestoPago no entrega el suyo
-- (límite de consultas diarias, código 05 "Origen Valido" o sin respuesta). Mismos productos que el catálogo
-- del simulador. Solo inserta los que faltan: si GestoPago entrega su catálogo, este se actualiza encima.

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 580, 133, 2, 1, 'Telcel $10', 'Telcel', 10.00, 'n', FALSE, FALSE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 580);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 581, 133, 2, 1, 'Telcel $20', 'Telcel', 20.00, 'n', FALSE, FALSE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 581);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 582, 133, 2, 1, 'Telcel $50', 'Telcel', 50.00, 'n', FALSE, FALSE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 582);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 583, 133, 2, 1, 'Telcel $100', 'Telcel', 100.00, 'n', FALSE, FALSE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 583);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 584, 133, 2, 1, 'Telcel $200', 'Telcel', 200.00, 'n', FALSE, FALSE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 584);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 308, 116, 4, 1, 'Unefon $30', 'Unefon', 30.00, 'n', FALSE, FALSE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 308);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 309, 116, 4, 1, 'Unefon $50', 'Unefon', 50.00, 'n', FALSE, FALSE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 309);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 310, 116, 4, 1, 'Unefon $100', 'Unefon', 100.00, 'n', FALSE, FALSE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 310);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 9101, 9101, 1, 1, 'Movistar $20', 'Movistar', 20.00, 'n', FALSE, FALSE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 9101);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 9102, 9101, 1, 1, 'Movistar $50', 'Movistar', 50.00, 'n', FALSE, FALSE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 9102);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 9103, 9101, 1, 1, 'Movistar $100', 'Movistar', 100.00, 'n', FALSE, FALSE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 9103);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 9111, 9111, 3, 1, 'AT&T $50', 'AT&T', 50.00, 'n', FALSE, FALSE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 9111);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 9112, 9111, 3, 1, 'AT&T $100', 'AT&T', 100.00, 'n', FALSE, FALSE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 9112);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 9121, 9121, 12, 1, 'Virgin Mobile $50', 'Virgin Mobile', 50.00, 'n', FALSE, FALSE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 9121);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 9201, 9201, 5, 2, 'Pago de recibo de luz', 'CFE', 0.00, 'c', FALSE, TRUE, 'Escribe los 30 dígitos del número de servicio que aparece en tu recibo de luz.'
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 9201);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 9202, 9201, 5, 4, 'Consulta de saldo CFE', 'CFE', 0.00, 'c', FALSE, TRUE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 9202);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 9211, 9211, 5, 2, 'Pago de recibo Telmex', 'Telmex', 0.00, 'c', FALSE, TRUE, 'Escribe tu número telefónico a 10 dígitos como aparece en el recibo.'
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 9211);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 9212, 9211, 5, 4, 'Consulta de saldo Telmex', 'Telmex', 0.00, 'c', FALSE, TRUE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 9212);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 9221, 9221, 5, 2, 'Pago de televisión e internet', 'Izzi', 0.00, 'a', FALSE, FALSE, 'Usa el número de cuenta de tu estado de cuenta.'
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 9221);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 9231, 9231, 15, 2, 'Pago de derechos de agua', 'SACMEX', 0.00, 'c', FALSE, TRUE, 'Escribe el número de cuenta de tu boleta de agua.'
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 9231);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 9232, 9231, 15, 4, 'Consulta de adeudo SACMEX', 'SACMEX', 0.00, 'c', FALSE, TRUE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 9232);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 9241, 9241, 7, 2, 'Pago de tenencia', 'Tesorería CDMX', 0.00, 'a', FALSE, FALSE, 'Usa la línea de captura de tu formato de pago.'
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 9241);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 9301, 9301, 11, 1, 'Tarjeta de regalo $200', 'Spotify', 200.00, 'n', FALSE, FALSE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 9301);

INSERT INTO productos_catalogo (id_producto, id_servicio, id_cat_tipo_servicio, tipo_front, producto, servicio, precio, tipo_referencia, has_digito_verificador, show_ayuda, legend)
SELECT 9901, 9901, 9, 3, 'Venta por catálogo', 'Catálogo', 0.00, 'a', FALSE, FALSE, NULL
WHERE NOT EXISTS (SELECT 1 FROM productos_catalogo WHERE id_producto = 9901);
