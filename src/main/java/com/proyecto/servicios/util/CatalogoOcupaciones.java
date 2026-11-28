package com.proyecto.servicios.util;

import java.util.List;

/**
 * Catálogo de ocupaciones del formulario de registro. La última opción («Otra») permite capturar una ocupación que no
 * esté en la lista; el backend la valida con {@link PatronesValidacion#OCUPACION}.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
public final class CatalogoOcupaciones {

    public static final String OTRA = "Otra";

    public static final List<String> OCUPACIONES = List.of(
            "Empleado del sector privado",
            "Empleado del sector público",
            "Comerciante",
            "Empresario",
            "Profesionista independiente",
            "Ingeniero",
            "Ingeniero de Software",
            "Médico",
            "Enfermero",
            "Abogado",
            "Contador",
            "Arquitecto",
            "Docente",
            "Estudiante",
            "Administrador",
            "Diseñador",
            "Técnico",
            "Chofer o transportista",
            "Obrero",
            "Agricultor o ganadero",
            "Militar o policía",
            "Ama de casa",
            "Jubilado o pensionado",
            "Desempleado",
            OTRA);

    private CatalogoOcupaciones() {
    }
}
