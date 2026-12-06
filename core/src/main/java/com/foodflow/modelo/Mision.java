package com.foodflow.modelo;

import java.util.List;

/**
 * Mision del dia: un objetivo medible que el jugador debe cumplir durante una
 * jornada. Tiene una dificultad, un objetivo, un bono de monedas y una marca
 * que indica si es obligatoria o opcional. Al completarla se entrega el bono y,
 * con cierta probabilidad, una mejora temporal para el siguiente dia.
 *
 * El progreso se lleva desde {@link com.foodflow.logica.Misiones}, que llama a
 * {@link #avanzar(int)} cada vez que el jugador avanza en el objetivo.
 */
public final class Mision {
    public enum Tipo { ENTREGAS, MESAS, TIPO_PLATO, INGREDIENTE, MONEDAS }
    public enum Dificultad { FACIL, MEDIO, DIFICIL }

    private final String id;
    private final String nombre;
    private final String descripcion;
    private final Tipo tipo;
    private final Dificultad dificultad;
    private final int objetivo;
    private final int bonoMonedas;
    private final boolean obligatoria;
    /** Tipo de plato requerido (solo si tipo == TIPO_PLATO). */
    private final TipoPlato parametroTipoPlato;
    /** Ingrediente requerido (solo si tipo == INGREDIENTE). */
    private final Ingrediente parametroIngrediente;
    /** Mejora temporal que se otorga al completar con cierta probabilidad, o null. */
    private final MejoraTemporal mejoraTemporal;
    /** Probabilidad (0..1) de otorgar la mejora temporal al completar. */
    private final float probabilidadMejora;

    private int progreso;
    private boolean completada;

    public Mision(String id, String nombre, String descripcion, Tipo tipo,
                  Dificultad dificultad, int objetivo, int bonoMonedas,
                  boolean obligatoria, TipoPlato parametroTipoPlato,
                  Ingrediente parametroIngrediente, MejoraTemporal mejoraTemporal,
                  float probabilidadMejora) {
        if (id == null || id.isEmpty()) throw new IllegalArgumentException("La mision necesita un id");
        if (nombre == null || nombre.isEmpty()) throw new IllegalArgumentException("La mision necesita un nombre");
        if (objetivo <= 0) throw new IllegalArgumentException("El objetivo debe ser positivo");
        if (bonoMonedas < 0) throw new IllegalArgumentException("El bono no puede ser negativo");
        if (probabilidadMejora < 0f || probabilidadMejora > 1f) {
            throw new IllegalArgumentException("La probabilidad debe estar entre 0 y 1");
        }

        this.id = id;
        this.nombre = nombre;
        this.descripcion = descripcion;
        this.tipo = tipo;
        this.dificultad = dificultad;
        this.objetivo = objetivo;
        this.bonoMonedas = bonoMonedas;
        this.obligatoria = obligatoria;
        this.parametroTipoPlato = parametroTipoPlato;
        this.parametroIngrediente = parametroIngrediente;
        this.mejoraTemporal = mejoraTemporal;
        this.probabilidadMejora = probabilidadMejora;
    }

    public String getId() { return id; }
    public String getNombre() { return nombre; }
    public String getDescripcion() { return descripcion; }
    public Tipo getTipo() { return tipo; }
    public Dificultad getDificultad() { return dificultad; }
    public int getObjetivo() { return objetivo; }
    public int getBonoMonedas() { return bonoMonedas; }
    public boolean esObligatoria() { return obligatoria; }
    public TipoPlato getParametroTipoPlato() { return parametroTipoPlato; }
    public Ingrediente getParametroIngrediente() { return parametroIngrediente; }
    public MejoraTemporal getMejoraTemporal() { return mejoraTemporal; }
    public float getProbabilidadMejora() { return probabilidadMejora; }

    public int getProgreso() { return progreso; }
    public boolean isCompletada() { return completada; }

    /** Reinicia progreso y estado: se llama al generar una nueva jornada. */
    public void reiniciar() {
        progreso = 0;
        completada = false;
    }
    public float getFraccion() {
        return Math.min(1f, (float) progreso / objetivo);
    }

    /** Avanza el progreso y marca la mision como completada si se alcanza el objetivo. */
    public void avanzar(int cantidad) {
        if (completada || cantidad <= 0) return;
        progreso += cantidad;
        if (progreso >= objetivo) completada = true;
    }

    /** Indica si esta mision mide entregas que incluyan un ingrediente determinado. */
    public boolean usaIngrediente(Ingrediente ingrediente) {
        return tipo == Tipo.INGREDIENTE
                && parametroIngrediente != null
                && parametroIngrediente.equals(ingrediente);
    }

    /** Indica si esta mision mide entregas de un tipo de plato determinado. */
    public boolean esDeTipoPlato(TipoPlato tipoPlato) {
        return tipo == Tipo.TIPO_PLATO
                && parametroTipoPlato != null
                && parametroTipoPlato == tipoPlato;
    }

    @Override
    public String toString() {
        return progreso + "/" + objetivo + " - " + nombre;
    }
}
