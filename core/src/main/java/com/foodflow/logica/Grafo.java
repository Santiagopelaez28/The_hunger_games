package com.foodflow.logica;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Grafo ponderado del restaurante.
 *
 * Los nodos son las areas del local (estacion principal, mesas, cocina y mostrador)
 * y cada arco tiene un peso en segundos: el tiempo que tarda el chef en caminar de
 * un nodo a otro.
 *
 * El camino mas corto entre dos nodos se calcula con Dijkstra reutilizando
 * {@link ColaPrioridad} como cola de prioridad (min-heap). Como el monticulo no
 * soporta disminuir clave, se usa el enfoque "perezoso": se insertan varias entradas
 * por nodo y se ignoran las obsoletas al extraerlas.
 */
public final class Grafo {
    public enum Tipo { ESTACION, MESA, COCINA, MOSTRADOR }

    public static final class Nodo {
        public final String id;
        public final String nombre;
        public final Tipo tipo;
        public float x, y;   // posicion en pantalla para dibujar

        public Nodo(String id, String nombre, Tipo tipo) {
            this.id = id;
            this.nombre = nombre;
            this.tipo = tipo;
        }
    }

    public static final class Arco {
        public final String origen;
        public final String destino;
        public final float peso; // segundos

        public Arco(String origen, String destino, float peso) {
            this.origen = origen;
            this.destino = destino;
            this.peso = peso;
        }
    }

    private final Map<String, Nodo> nodos = new LinkedHashMap<>();
    private final Map<String, List<Arco>> salientes = new HashMap<>();

    public void agregarNodo(Nodo nodo) {
        nodos.put(nodo.id, nodo);
        salientes.putIfAbsent(nodo.id, new ArrayList<>());
    }

    /** Agrega un arco dirigido origen -> destino con el peso dado (segundos). */
    public void agregarArco(String origen, String destino, float peso) {
        salientes.computeIfAbsent(origen, k -> new ArrayList<>()).add(new Arco(origen, destino, peso));
        salientes.putIfAbsent(destino, new ArrayList<>());
    }

    /** Agrega un arco bidireccional con el mismo peso en ambos sentidos. */
    public void agregarArcoDoble(String a, String b, float peso) {
        agregarArco(a, b, peso);
        agregarArco(b, a, peso);
    }

    public Nodo getNodo(String id) { return nodos.get(id); }
    public Collection<Nodo> getNodos() { return Collections.unmodifiableCollection(nodos.values()); }
    public List<Arco> getArcosSalientes(String nodo) {
        List<Arco> lista = salientes.get(nodo);
        return lista == null ? List.of() : Collections.unmodifiableList(lista);
    }
    public int getCantidadNodos() { return nodos.size(); }

    // ---------------------------------------------------------------- Dijkstra

    private static final class Entrada implements Comparable<Entrada> {
        final String nodo;
        final float distancia;

        Entrada(String nodo, float distancia) {
            this.nodo = nodo;
            this.distancia = distancia;
        }

        @Override
        public int compareTo(Entrada otro) {
            int c = Float.compare(this.distancia, otro.distancia);
            if (c != 0) return c;
            return this.nodo.compareTo(otro.nodo);
        }
    }

    private static final float EPS = 1e-4f;

    /**
     * Camino mas corto (lista de ids de nodo) de origen a destino, o vacio si no hay camino.
     * Reutiliza ColaPrioridad como cola de prioridad de Dijkstra.
     */
    public List<String> caminoMasCorto(String origen, String destino) {
        if (!nodos.containsKey(origen) || !nodos.containsKey(destino)) return List.of();
        if (origen.equals(destino)) return List.of(origen);

        Map<String, Float> dist = new HashMap<>();
        Map<String, String> prev = new HashMap<>();
        for (String id : nodos.keySet()) dist.put(id, Float.POSITIVE_INFINITY);
        dist.put(origen, 0f);

        ColaPrioridad<Entrada> pq = new ColaPrioridad<>();
        pq.offer(new Entrada(origen, 0f));

        while (!pq.isEmpty()) {
            Entrada e = pq.poll();
            // Entrada obsoleta: ya se encontro un camino mas corto a este nodo.
            if (e.distancia > dist.get(e.nodo) + EPS) continue;
            if (e.nodo.equals(destino)) break;

            for (Arco arco : salientes.getOrDefault(e.nodo, List.of())) {
                float nd = e.distancia + arco.peso;
                if (nd < dist.get(arco.destino) - EPS) {
                    dist.put(arco.destino, nd);
                    prev.put(arco.destino, e.nodo);
                    pq.offer(new Entrada(arco.destino, nd));
                }
            }
        }

        if (!prev.containsKey(destino)) return List.of();
        List<String> camino = new ArrayList<>();
        for (String at = destino; at != null; at = prev.get(at)) camino.add(at);
        Collections.reverse(camino);
        return camino;
    }

    /** Peso total (segundos) del camino mas corto de origen a destino. */
    public float distancia(String origen, String destino) {
        List<String> camino = caminoMasCorto(origen, destino);
        if (camino == null || camino.size() < 2) return 0f;
        float total = 0f;
        for (int i = 0; i < camino.size() - 1; i++) {
            for (Arco arco : salientes.getOrDefault(camino.get(i), List.of())) {
                if (arco.destino.equals(camino.get(i + 1))) {
                    total += arco.peso;
                    break;
                }
            }
        }
        return total;
    }

    /** Siguiente nodo despues de origen en el camino mas corto hacia destino (nulo si son iguales). */
    public String siguienteHacia(String origen, String destino) {
        List<String> camino = caminoMasCorto(origen, destino);
        return camino.size() >= 2 ? camino.get(1) : null;
    }
}
