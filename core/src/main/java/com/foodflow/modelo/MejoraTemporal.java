package com.foodflow.modelo;

/**
 * Mejora temporal: efecto que dura solo el siguiente dia de juego y luego
 * desaparece. Son distintas de las mejoras permanentes del catalogo
 * ({@link Mejora} / arbol binario), que se compran una vez y duran siempre.
 *
 * Cada una tiene un nombre, una descripcion legible y el multiplicador o
 * valor que Mundo aplica mientras la mejora este activa.
 */
public enum MejoraTemporal {
    /** Una mesa adicional para atender unicamente mañana. */
    MESA_EXTRA("Mesa extra", "Una mesa mas para atender mañana.", 1),
    /** Llegan menos clientes durante el dia (menos peticiones, mas calma). */
    MENOS_CLIENTES("Menos clientes", "Llegan menos clientes durante el dia.", 0.7f),
    /** Cada pedido paga un 30% mas ese dia. */
    PAGO_AUMENTADO("Pago aumentado", "Cada pedido paga un 30% mas.", 1.3f),
    /** Los clientes tienen un 25% mas de paciencia ese dia. */
    PACIENCIA_EXTRA("Paciencia extra", "Los clientes tienen mas paciencia.", 1.25f),
    /** La jornada dura un 20% mas ese dia. */
    DIA_MAS_LARGO("Dia mas largo", "La jornada dura un 20% mas.", 1.2f),
    /** Las propinas se duplican ese dia (afecta el pago de las entregas). */
    PROPINAS_DOBLES("Propinas dobles", "Las propinas se duplican mañana.", 2f);

    public final String nombre;
    public final String descripcion;
    /** Valor numerico del efecto (interpretado por Mundo según cada caso). */
    public final float valor;

    MejoraTemporal(String nombre, String descripcion, float valor) {
        this.nombre = nombre;
        this.descripcion = descripcion;
        this.valor = valor;
    }
}
