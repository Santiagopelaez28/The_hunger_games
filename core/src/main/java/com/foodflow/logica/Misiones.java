package com.foodflow.logica;

import com.foodflow.modelo.Cliente;
import com.foodflow.modelo.Ingrediente;
import com.foodflow.modelo.MejoraTemporal;
import com.foodflow.modelo.Mision;
import com.foodflow.modelo.TipoPlato;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Gestiona las misiones del dia.
 *
 * Usa {@link Set} (conjuntos) para guardar el catalogo de misiones candidatas y
 * sortear cada jornada las que el jugador debe cumplir. Hay misiones
 * obligatorias (el jugador debe cumplirlas) y opcionales (dan bonos extra).
 *
 * Al completar una mision se entrega un bono de monedas proporcional a la
 * dificultad y, con cierta probabilidad, una mejora temporal que solo se refleja
 * en el siguiente dia (una mesa extra, menos clientes, pago aumentado, etc.).
 */
public class Misiones {
    private final Random rnd;

    /** Catalogo de misiones candidatas obligatorias (conjunto: no se repiten). */
    private final Set<Mision> poolObligatorias = new LinkedHashSet<>();
    /** Catalogo de misiones candidatas opcionales (conjunto: no se repiten). */
    private final Set<Mision> poolOpcionales = new LinkedHashSet<>();

    /** Misiones sorteadas para el dia actual. */
    private final List<Mision> activas = new ArrayList<>();
    /** Mejoras temporales ganadas al completar misiones (solo duran un dia). */
    private final Set<MejoraTemporal> mejorasTemporales = new LinkedHashSet<>();

    /** Misiones completadas este dia y aun no reclamadas por Mundo. */
    private final List<Mision> reciénCompletadas = new ArrayList<>();

    // Contadores del dia en curso (se reinician al generar una nueva jornada).
    private int entregasDia = 0;
    private int mesasAtendidasDia = 0;
    private int monedasGanadasDia = 0;

    public Misiones(long semilla) {
        this.rnd = new Random(semilla);
        registrarMisionesBase();
    }

    // ---------------------------------------------------------------- registro de misiones candidatas

    private void registrarMisionesBase() {
        // ---------------------------------------------------------------- obligatorias
        poolObligatorias.add(new Mision(
                "entregas_3", "Tres pedidos",
                "Entrega 3 pedidos correctamente.",
                Mision.Tipo.ENTREGAS, Mision.Dificultad.FACIL, 3, 40, true, null, null, null, 0f));
        poolObligatorias.add(new Mision(
                "entregas_6", "Seis pedidos",
                "Entrega 6 pedidos correctamente.",
                Mision.Tipo.ENTREGAS, Mision.Dificultad.MEDIO, 6, 90, true, null, null, null, 0f));
        poolObligatorias.add(new Mision(
                "monedas_120", "Gana 120 monedas",
                "Acumula 120 monedas en entregas este dia.",
                Mision.Tipo.MONEDAS, Mision.Dificultad.MEDIO, 120, 70, true, null, null, null, 0f));
        poolObligatorias.add(new Mision(
                "tipo_hamburguesa", "Hamburguesas",
                "Entrega 4 hamburguesas.",
                Mision.Tipo.TIPO_PLATO, Mision.Dificultad.FACIL, 4, 50, true,
                TipoPlato.HAMBURGUESA, null, null, 0f));
        poolObligatorias.add(new Mision(
                "tipo_pizza", "Pizzas",
                "Entrega 3 pizzas.",
                Mision.Tipo.TIPO_PLATO, Mision.Dificultad.FACIL, 3, 50, true,
                TipoPlato.PIZZA, null, null, 0f));
        poolObligatorias.add(new Mision(
                "tipo_hotdog", "Hotdogs",
                "Entrega 4 hotdogs.",
                Mision.Tipo.TIPO_PLATO, Mision.Dificultad.FACIL, 4, 50, true,
                TipoPlato.HOTDOG, null, null, 0f));

        // ---------------------------------------------------------------- opcionales
        poolOpcionales.add(new Mision(
                "mesas_3", "Tres mesas",
                "Atiende 3 clientes sentados en mesa.",
                Mision.Tipo.MESAS, Mision.Dificultad.FACIL, 3, 60, false, null, null, null, 0f));
        poolOpcionales.add(new Mision(
                "mesas_5", "Cinco mesas",
                "Atiende 5 clientes sentados en mesa.",
                Mision.Tipo.MESAS, Mision.Dificultad.MEDIO, 5, 110, false, null, null, null, 0f));
        poolOpcionales.add(new Mision(
                "ingrediente_carne", "Con carne",
                "Entrega 4 pedidos que lleven carne.",
                Mision.Tipo.INGREDIENTE, Mision.Dificultad.MEDIO, 4, 70, false, null,
                Catalogo.CARNE, MejoraTemporal.MESA_EXTRA, 0.35f));
        poolOpcionales.add(new Mision(
                "ingrediente_queso", "Con queso",
                "Entrega 4 pedidos que lleven queso.",
                Mision.Tipo.INGREDIENTE, Mision.Dificultad.FACIL, 4, 60, false, null,
                Catalogo.QUESO, MejoraTemporal.PACIENCIA_EXTRA, 0.30f));
        poolOpcionales.add(new Mision(
                "monedas_200", "Gana 200 monedas",
                "Acumula 200 monedas en entregas este dia.",
                Mision.Tipo.MONEDAS, Mision.Dificultad.DIFICIL, 200, 120, false, null,
                null, MejoraTemporal.PAGO_AUMENTADO, 0.25f));
        poolOpcionales.add(new Mision(
                "entregas_10", "Diez pedidos",
                "Entrega 10 pedidos correctamente.",
                Mision.Tipo.ENTREGAS, Mision.Dificultad.DIFICIL, 10, 150, false, null,
                null, MejoraTemporal.DIA_MAS_LARGO, 0.20f));
        poolOpcionales.add(new Mision(
                "ingrediente_pimienta", "Con pimiento",
                "Entrega 3 pedidos que lleven pimiento.",
                Mision.Tipo.INGREDIENTE, Mision.Dificultad.MEDIO, 3, 65, false, null,
                Catalogo.PIMIENTO, MejoraTemporal.PROPINAS_DOBLES, 0.30f));
    }

    // ---------------------------------------------------------------- sorteo del dia

    /**
     * Genera las misiones del dia. Saca del conjunto de candidatas usando
     * {@link Collections#shuffle} para sortear el orden, y elige un numero fijo
     * de obligatorias y opcionales. Reinicia los contadores del dia.
     */
    public void generarMisionesDelDia(int dia) {
        activas.clear();
        mejorasTemporales.clear();
        reciénCompletadas.clear();
        yaNotificada.clear();
        entregasDia = 0;
        mesasAtendidasDia = 0;
        monedasGanadasDia = 0;

        // Cada jornada empieza desde cero: reiniciar todas las candidatas.
        for (Mision m : poolObligatorias) m.reiniciar();
        for (Mision m : poolOpcionales) m.reiniciar();

        int cantidadDia = Math.max(1, dia / 3);   // mas misiones a medida que avanzan los dias

        List<Mision> obligatorias = new ArrayList<>(poolObligatorias);
        Collections.shuffle(obligatorias, rnd);
        int nOblig = Math.min(2, obligatorias.size());
        for (int i = 0; i < nOblig; i++) activas.add(obligatorias.get(i));

        List<Mision> opcionales = new ArrayList<>(poolOpcionales);
        Collections.shuffle(opcionales, rnd);
        int nOpt = Math.min(1 + cantidadDia, opcionales.size());
        for (int i = 0; i < nOpt; i++) activas.add(opcionales.get(i));
    }

    // ---------------------------------------------------------------- registro de progreso

    /**
     * Anota una entrega correcta. Avanza el progreso de las misiones activas
     * segun su tipo y devuelve las misiones que se acaban de completar.
     */
    public List<Mision> registrarEntrega(Cliente c, int pago) {
        entregasDia++;
        monedasGanadasDia += pago;
        TipoPlato tipoPlato = c.getTipoPlato();

        for (Mision m : activas) {
            if (m.isCompletada()) continue;
            switch (m.getTipo()) {
                case ENTREGAS -> m.avanzar(1);
                case MONEDAS -> m.avanzar(pago);
                case TIPO_PLATO -> {
                    if (m.esDeTipoPlato(tipoPlato)) m.avanzar(1);
                }
                case INGREDIENTE -> {
                    for (Ingrediente ing : c.getReceta()) {
                        if (m.usaIngrediente(ing)) {
                            m.avanzar(1);
                            break;
                        }
                    }
                }
                case MESAS -> { /* se cuenta por separado */ }
            }
        }
        return detectarRecienCompletadas();
    }

    /** Anota una mesa atendida y devuelve las misiones que se acaban de completar. */
    public List<Mision> registrarMesaAtendida() {
        mesasAtendidasDia++;
        for (Mision m : activas) {
            if (!m.isCompletada() && m.getTipo() == Mision.Tipo.MESAS) {
                m.avanzar(1);
            }
        }
        return detectarRecienCompletadas();
    }

    private List<Mision> detectarRecienCompletadas() {
        reciénCompletadas.clear();
        for (Mision m : activas) {
            if (m.isCompletada() && !yaNotificada.contains(m)) {
                yaNotificada.add(m);
                reciénCompletadas.add(m);
                if (m.getMejoraTemporal() != null && rnd.nextFloat() < m.getProbabilidadMejora()) {
                    mejorasTemporales.add(m.getMejoraTemporal());
                }
            }
        }
        return Collections.unmodifiableList(new ArrayList<>(reciénCompletadas));
    }

    /** Misiones completadas este dia que Mundo aun no ha procesado (bonos). */
    public List<Mision> getYLimpiarRecienCompletadas() {
        List<Mision> copia = new ArrayList<>(reciénCompletadas);
        reciénCompletadas.clear();
        return copia;
    }

    // ---------------------------------------------------------------- consultas

    /** Misiones activas hoy (obligatorias + opcionales). */
    public List<Mision> getActivas() {
        return Collections.unmodifiableList(activas);
    }

    /** Misiones obligatorias activas hoy. */
    public List<Mision> getObligatorias() {
        List<Mision> lista = new ArrayList<>();
        for (Mision m : activas) if (m.esObligatoria()) lista.add(m);
        return Collections.unmodifiableList(lista);
    }

    /** Misiones opcionales activas hoy. */
    public List<Mision> getOpcionales() {
        List<Mision> lista = new ArrayList<>();
        for (Mision m : activas) if (!m.esObligatoria()) lista.add(m);
        return Collections.unmodifiableList(lista);
    }

    /** Mejoras temporales ganadas por misiones completadas (solo duran un dia). */
    public Set<MejoraTemporal> getMejorasTemporales() {
        return Collections.unmodifiableSet(mejorasTemporales);
    }

    /** Elimina las mejoras temporales: solo deben aplicarse al siguiente dia. */
    public void limpiarMejorasTemporales() {
        mejorasTemporales.clear();
    }

    /** Bono total de monedas de las misiones completadas este dia. */
    public int calcularBonoTotal() {
        int bono = 0;
        for (Mision m : activas) {
            if (m.isCompletada()) bono += m.getBonoMonedas();
        }
        return bono;
    }

    /** true si todas las misiones obligatorias estan completadas. */
    public boolean todasObligatoriasCompletadas() {
        for (Mision m : activas) {
            if (m.esObligatoria() && !m.isCompletada()) return false;
        }
        return true;
    }

    /** Cantidad de entregas correctas registradas hoy. */
    public int getEntregasDia() { return entregasDia; }
    /** Cantidad de mesas atendidas registradas hoy. */
    public int getMesasAtendidasDia() { return mesasAtendidasDia; }
    /** Monedas ganadas en entregas hoy (antes de bonos de mision). */
    public int getMonedasGanadasDia() { return monedasGanadasDia; }

    // Misiones notificadas como completadas este dia (para no volver a dar el bono).
    private final Set<Mision> yaNotificada = new LinkedHashSet<>();
}
