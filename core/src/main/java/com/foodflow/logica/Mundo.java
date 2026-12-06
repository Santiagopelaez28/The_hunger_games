package com.foodflow.logica;

import com.foodflow.modelo.Aspecto;
import com.foodflow.modelo.Cliente;
import com.foodflow.modelo.Ingrediente;
import com.foodflow.modelo.Mejora;
import com.foodflow.modelo.MejoraTemporal;
import com.foodflow.modelo.Mision;
import com.foodflow.modelo.NivelCliente;
import com.foodflow.modelo.Receta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.Stack;

/**
 * Reglas del juego, sin nada de LibGDX (se puede probar sin abrir ventana).
 *
 *  - ColaPrioridad<Cliente> cola de llegada (min-heap por prioridad: VIP Gold=1, VIP Silver=2, Comun=3).
 *    Si se llena o la paciencia se agota, el cliente se va.
 *  - Stack<Ingrediente>    plato en construcción (LIFO). deshacer() quita el último ingrediente.
 *  - ListaDoble<Ingrediente> despensa; sus nodos permiten recorrerla hacia adelante y hacia atrás.
 *  - Recetario             diccionario de recetas; los clientes piden una receta completa.
 *  - ArbolMejoras          catalogo de mejoras ordenado por costo.
 */
public class Mundo {
    public enum Estado { JUGANDO, MEJORAS, DIA_TERMINADO, FIN_JUEGO }
    public enum Entrega { SIN_CLIENTE, CORRECTA, INCORRECTA }

    public static final int CAPACIDAD_COLA = 10;
    public static final int MAX_PLATO = 8;
    public static final int VIDAS_INICIALES = 5;
    public static final float DURACION_DIA = 70f;
    /** Segundos que una mesa sigue ocupada tras entregar el pedido correctamente. */
    public static final float TIEMPO_MESA_DESPEDIDA = 5f;
    /** Fraccion de la paciencia maxima que pierde el cliente al cancelar un plato listo. */
    public static final float PENALIZACION_CANCELAR = 0.10f;

    private final Random rnd;
    private final ListaDoble<Ingrediente> disponibles = Catalogo.iniciales();
    private final ColaPrioridad<Cliente> cola = new ColaPrioridad<>();
    private final Stack<Ingrediente> plato = new Stack<>();
    private Cliente enAtencion;
    /** true cuando el plato ya coincide con la receta y espera ser llevado al cliente. */
    private boolean platoListo = false;

    /** Clientes sentados en las mesas activas (id de nodo -> cliente). */
    private final java.util.Map<String, Cliente> clientesMesa = new java.util.LinkedHashMap<>();
    /** Mesa del cliente actualmente en atencion (null si viene de la cola/mostrador). */
    private String mesaEnAtencion = null;
    /** Mesas cuyo cliente ya fue atendido y sigue sentado terminando de comer (id -> segundos restantes). */
    private final java.util.Map<String, Float> mesasDespedida = new java.util.LinkedHashMap<>();
    /** Ultimo nodo visitado por el chef, para saber si esta frente a una mesa. */
    private String ultimoNodo = "estacion";

    private Estado estado = Estado.JUGANDO;
    private int dia = 1;
    private int monedas = 0;
    private int vidas = VIDAS_INICIALES;
    private int entregados = 0;
    private int perdidos = 0;
    private int mesasAtendidas = 0;
    private int siguienteNumero = 1;
    private float tiempoDia = DURACION_DIA;
    private float relojLlegada = 1f;   // el primer cliente llega al segundo
    private String ultimaReceta;       // para no repetir el mismo pedido dos veces seguidas
    private String mensaje = "";
    private float tiempoMensaje = 0f;

    // ---------------------------------------------------------------- clientes VIP
    private static final int VIP_MINIMO_DIA = 2;        // al menos 2 VIPs por dia
    private static final float PROBABILIDAD_VIP = 0.15f; // los VIPs son menos frecuentes que los comunes
    private static final float TIEMPO_MINIMO_VIP = 10f; // segundos que deben pasar antes de que aparezca el primer VIP del dia
    private int vipsEsteDia = 0;                        // cuantos VIPs se han generado hoy
    private boolean ultimoFueVIP = false;               // evita que dos VIPs lleguen uno tras otro

    // ---------------------------------------------------------------- grafo del restaurante y desplazamientos
    private final Grafo grafo = new Grafo();
    private String nodoActual = "estacion";
    private String nodoOrigenViaje = null;
    private String nodoDestinoViaje = null;
    private float tiempoViajeTotal = 0f;
    private float tiempoViajeRestante = 0f;
    private List<String> caminoViaje = List.of();

    // ---------------------------------------------------------------- sistema de mejoras
    private final ArbolMejoras arbolMejoras = new ArbolMejoras();
    private final List<Mejora> ofertasMejoras = new ArrayList<>();
    private final Set<String> mejorasCompradas = new HashSet<>();
    private final Set<String> mejorasActivas = new HashSet<>();

    // ---------------------------------------------------------------- misiones del dia
    private final Misiones misiones;
    /** Mesas extras temporales ganadas por misiones (solo el siguiente dia). */
    private int mesasExtrasTemporales = 0;
    /** Multiplicador temporal de llegadas (solo el siguiente dia). */
    private float multLlegadasTemporal = 1f;
    /** Multiplicador temporal de paciencia (solo el siguiente dia). */
    private float multPacienciaTemporal = 1f;
    /** Multiplicador temporal de pago (solo el siguiente dia). */
    private float multPagoTemporal = 1f;
    /** Multiplicador temporal de duracion de dia (solo el siguiente dia). */
    private float duracionDiaTemporal = 1f;

    public Mundo() { this(System.nanoTime()); }
    public Mundo(long semilla) {
        this.rnd = new Random(semilla);
        this.misiones = new Misiones(semilla);
        construirGrafo();
        // Apertura mas tranquila: solo un cliente en cola y uno en mesa.
        recibirCliente();
        sentarClienteEnMesaLibre();
        misiones.generarMisionesDelDia(dia);
    }

    /** Construye el grafo del restaurante: estacion principal, ocho mesas, cocina y mostrador. */
    private void construirGrafo() {
        // Nodo principal (estacion de juego), en el pasillo central
        grafo.agregarNodo(new Grafo.Nodo("estacion", "Estacion", Grafo.Tipo.ESTACION));
        grafo.getNodo("estacion").x = 470f;
        grafo.getNodo("estacion").y = 285f;

        // Cocina y mostrador: zonas de servicio rápido desde la estacion principal.
        grafo.agregarNodo(new Grafo.Nodo("cocina", "Cocina", Grafo.Tipo.COCINA));
        grafo.getNodo("cocina").x = 120f;
        grafo.getNodo("cocina").y = 260f;
        grafo.agregarNodo(new Grafo.Nodo("mostrador", "Mostrador", Grafo.Tipo.MOSTRADOR));
        grafo.getNodo("mostrador").x = 222f;
        grafo.getNodo("mostrador").y = 470f;

        // Seis mesas desde el dia inicial, en la zona alta del salon (grid 3 columnas x 2 filas).
        // Las mesas 7 y 8 se activan con la mejora sala_ampliada (fila extra mas arriba).
        // Se subieron respecto a la version inicial para que no queden tapadas por los botones
        // inferiores ni por el HUD al activarse mesas nuevas.
        float[][] posicionesMesas = {
                {520f, 380f}, {700f, 380f}, {880f, 380f},
                {520f, 260f}, {700f, 260f}, {880f, 260f},
                {520f, 140f}, {700f, 140f}
        };
        for (int i = 0; i < posicionesMesas.length; i++) {
            String id = "mesa" + (i + 1);
            Grafo.Nodo n = new Grafo.Nodo(id, "Mesa " + (i + 1), Grafo.Tipo.MESA);
            n.x = posicionesMesas[i][0];
            n.y = posicionesMesas[i][1];
            grafo.agregarNodo(n);
        }

        // Zonas de servicio: desplazamiento rapido desde la estacion principal.
        grafo.agregarArcoDoble("estacion", "cocina", 1f);
        grafo.agregarArcoDoble("estacion", "mostrador", 1f);
        grafo.agregarArcoDoble("cocina", "mostrador", 1f);

        // La estacion da a las dos mesas mas cercanas visualmente (mesa1 y mesa4).
        grafo.agregarArcoDoble("estacion", "mesa1", peso("estacion", "mesa1"));
        grafo.agregarArcoDoble("estacion", "mesa4", peso("estacion", "mesa4"));

        // Pasillo de mesas siguiendo la disposicion visual del salon.
        // Mesas adyacentes horizontalmente y verticalmente, con peso segun su distancia visual.
        String[][] filas = {
            {"mesa1", "mesa2", "mesa3"},
            {"mesa4", "mesa5", "mesa6"},
            {"mesa7", "mesa8"}
        };
        for (String[] fila : filas) {
            for (int i = 0; i < fila.length - 1; i++) {
                grafo.agregarArcoDoble(fila[i], fila[i + 1], peso(fila[i], fila[i + 1]));
            }
        }
        // Conexiones verticales entre filas de mesas.
        grafo.agregarArcoDoble("mesa1", "mesa4", peso("mesa1", "mesa4"));
        grafo.agregarArcoDoble("mesa2", "mesa5", peso("mesa2", "mesa5"));
        grafo.agregarArcoDoble("mesa3", "mesa6", peso("mesa3", "mesa6"));
        grafo.agregarArcoDoble("mesa4", "mesa7", peso("mesa4", "mesa7"));
        grafo.agregarArcoDoble("mesa5", "mesa8", peso("mesa5", "mesa8"));

        // Mesas 7 y 8 se activan con la mejora sala_ampliada.
    }

    /** Peso de un arco en segundos, aproximado a la distancia visual entre nodos (~180 px = 1 s).
     *  Minimo 1 segundo entre nodos vecinos para que los desplazamientos se sientan discretos. */
    private float peso(String a, String b) {
        Grafo.Nodo na = grafo.getNodo(a);
        Grafo.Nodo nb = grafo.getNodo(b);
        float dx = na.x - nb.x;
        float dy = na.y - nb.y;
        float segs = (float) Math.sqrt(dx * dx + dy * dy) * 0.006f;
        return Math.max(1f, Math.round(segs));
    }

    // ---------------------------------------------------------------- avance del tiempo

    private float tiempoTranscurridoDia = 0f;

    /** Avanza el juego dt segundos. Llamar una vez por frame. */
    public void actualizar(float dt) {
        if (dt <= 0f) return;
        if (estado != Estado.JUGANDO) {
            nodoOrigenViaje = null;
            nodoDestinoViaje = null;
            tiempoViajeTotal = 0f;
            tiempoViajeRestante = 0f;
            caminoViaje = List.of();
            return;
        }
        if (tiempoMensaje > 0f) tiempoMensaje = Math.max(0f, tiempoMensaje - dt);

        // Desplazamiento entre nodos del restaurante (el tiempo del dia transcurre normalmente)
        if (nodoDestinoViaje != null) {
            tiempoViajeRestante = Math.max(0f, tiempoViajeRestante - dt);
            if (tiempoViajeRestante <= 0f) {
                String llegado = nodoDestinoViaje;
                nodoOrigenViaje = null;
                nodoDestinoViaje = null;
                tiempoViajeTotal = 0f;
                tiempoViajeRestante = 0f;
                caminoViaje = List.of();
                nodoActual = llegado;
                ultimoNodo = llegado;
                avisar("Llegaste a " + nombreNodo(llegado));
            }
        }

        // Llegadas (solo mientras dure el día). Parte van a la cola y parte a mesas.
        if (tiempoDia > 0) {
            tiempoDia = Math.max(0f, tiempoDia - dt);
            tiempoTranscurridoDia += dt;
            relojLlegada -= dt;
            while (relojLlegada <= 0f && estado == Estado.JUGANDO && tiempoDia > 0f) {
                relojLlegada += intervaloLlegada();
                if (rnd.nextFloat() < 0.45f) sentarClienteEnMesaLibre();
                else recibirCliente();
            }
        }

        // Mesa cuya entrega ya se hizo: el cliente (que sigue en clientesMesa) termina de comer
        // y la mesa queda ocupada durante TIEMPO_MESA_DESPEDIDA segundos antes de liberarse
        // (sin perder vida). Solo aplica a mesas: los de la cola se van al entregar.
        boolean construyendoPlato = enAtencion != null && !platoListo;
        float dtOtros = construyendoPlato ? 0.5f : 1f;
        java.util.Iterator<java.util.Map.Entry<String, Float>> itd = mesasDespedida.entrySet().iterator();
        while (itd.hasNext()) {
            java.util.Map.Entry<String, Float> ed = itd.next();
            ed.setValue(Math.max(0f, ed.getValue() - dt));
            if (ed.getValue() <= 0f) {
                itd.remove();
                clientesMesa.remove(ed.getKey());   // el cliente se va, mesa liberada
                if (estado == Estado.FIN_JUEGO) return;
            }
        }

        // Paciencia de quienes esperan en la cola (se recorre toda, por si las pacientes difieren)
        // Mientras el chef arma el plato, la paciencia de los demas transcurre mas lenta.
        for (Cliente c : cola.aLista()) {
            c.esperar(dt * dtOtros);
            if (c.agotado() && cola.remover(c)) {
                perderCliente("Un cliente se canso de esperar");
                if (estado == Estado.FIN_JUEGO) return;
            }
        }

        // Paciencia de los clientes sentados en mesas
        // Se salta las mesas en despedida (ya se les entrego el pedido).
        for (java.util.Iterator<java.util.Map.Entry<String, Cliente>> it = clientesMesa.entrySet().iterator();
             it.hasNext();) {
            java.util.Map.Entry<String, Cliente> e = it.next();
            String idMesa = e.getKey();
            if (mesasDespedida.containsKey(idMesa)) continue;
            Cliente c = e.getValue();
            c.esperar(dt * dtOtros);
            if (c.agotado()) {
                it.remove();
                perderCliente("Un cliente de mesa se canso de esperar");
                if (estado == Estado.FIN_JUEGO) return;
            }
        }

        // Paciencia del cliente que se está atendiendo
        // - Mientras el chef viaja (mesa<->cocina, cocina<->mesa): se congela.
        // - Mientras el chef esta en la cocina: se ralentiza a la mitad.
        // - En cualquier otro lugar (mesa o mostrador esperando): transcurre normalmente.
        if (enAtencion != null) {
            boolean viajando = estaViajando();
            boolean enCocina = !viajando && "cocina".equals(nodoActual);
            if (!viajando) {
                float factor = enCocina ? 0.5f : 1f;
                enAtencion.esperar(dt * factor);
            }
            if (enAtencion.agotado()) {
                enAtencion = null;
                mesaEnAtencion = null;
                platoListo = false;
                plato.clear();
                perderCliente("Se agoto la paciencia del cliente en atencion");
                if (estado == Estado.FIN_JUEGO) return;
            }
        }

        // Al terminar el tiempo, se espera a que no queden clientes y se pasa a mejoras.
        if (estado == Estado.JUGANDO && tiempoDia <= 0f
                && cola.isEmpty() && clientesMesa.isEmpty() && enAtencion == null) {
            estado = Estado.MEJORAS;
            generarOfertasMejoras();
        }
    }

    private void recibirCliente() {
        if (cola.size() >= getCapacidadCola()) {
            perderCliente("Local lleno: un cliente se fue");
            return;
        }

        Receta receta = elegirReceta();

        // Los VIPs no aparecen hasta que pasen TIEMPO_MINIMO_VIP segundos del inicio del dia,
        // y nunca dos seguidos (uno detras del otro).
        boolean disponibleVIP = tiempoTranscurridoDia >= TIEMPO_MINIMO_VIP && !ultimoFueVIP;
        NivelCliente nivel = disponibleVIP ? decidirNivelVIP() : NivelCliente.COMUN;
        Aspecto aspecto = (nivel != NivelCliente.COMUN)
                ? Aspecto.vip(rnd, nivel)
                : Aspecto.aleatorio(rnd);

        float pacienciaBase = paciencia();
        float pacienciaCliente = pacienciaBase * multiplicadorPaciencia();
        if (nivel.esVIP()) pacienciaCliente *= 1.25f;

        Cliente c = new Cliente(siguienteNumero++, receta, pacienciaCliente, aspecto, nivel);
        cola.offer(c);
        ultimoFueVIP = (nivel != NivelCliente.COMUN);
        if (nivel != NivelCliente.COMUN) vipsEsteDia++;
    }

    /** Decide si el próximo cliente es VIP y de qué nivel.
     *  Los VIPs son menos frecuentes que los comunes, pero se garantiza al menos
     *  VIP_MINIMO_DIA por día subiendo la probabilidad mientras no se alcance el mínimo. */
    private NivelCliente decidirNivelVIP() {
        boolean forzarMinimo = vipsEsteDia < VIP_MINIMO_DIA;
        boolean esVIP = forzarMinimo
                ? rnd.nextFloat() < 0.60f
                : rnd.nextFloat() < PROBABILIDAD_VIP;
        if (!esVIP) return NivelCliente.COMUN;
        // Entre los VIPs, la probabilidad de ser Gold varía con el día para que
        // no sea siempre el mismo nivel: oscila entre ~20% y ~60% de Gold.
        float probGold = 0.40f + 0.20f * (float) Math.sin(dia * 0.7f);
        return rnd.nextFloat() < probGold ? NivelCliente.GOLD : NivelCliente.SILVER;
    }

    // ---------------------------------------------------------------- acciones del jugador

    /** Saca al primero de la cola (el que llegó antes) y lo pone en el mostrador. */
    public boolean atenderSiguiente() {
        if (estado != Estado.JUGANDO) return false;
        if (enAtencion != null) { avisar("Termina primero el pedido actual"); return false; }
        Cliente c = cola.poll();
        if (c == null) { avisar("No hay clientes esperando"); return false; }
        enAtencion = c;
        mesaEnAtencion = null;
        platoListo = false;
        plato.clear();
        return true;
    }

    /**
     * Toma el pedido del cliente que haya enfrente del chef: primero un cliente de
     * mesa (si el chef esta en esa mesa), y si no, el primero de la cola.
     * Los pedidos de la cola solo se pueden tomar en el mostrador.
     */
    public boolean tomarPedido() {
        if (estado != Estado.JUGANDO) return false;
        if (enAtencion != null) { avisar("Termina primero el pedido actual"); return false; }
        String nodo = estaViajando() ? nodoDestinoViaje : nodoActual;
        if (mesasDespedida.containsKey(nodo)) {
            avisar("El cliente de esta mesa esta comiendo");
            return false;
        }
        Cliente mesa = clientesMesa.get(nodo);
        if (mesa != null) {
            clientesMesa.remove(nodo);
            enAtencion = mesa;
            mesaEnAtencion = nodo;
            platoListo = false;
            plato.clear();
            avisar("Pedido de " + nombreNodo(nodo) + " tomado");
            return true;
        }
        // Los pedidos de clientes en fila solo se atienden en el mostrador.
        if (!"mostrador".equals(nodo)) {
            avisar("Ve al mostrador para tomar un pedido de la cola");
            return false;
        }
        return atenderSiguiente();
    }

    /** Cliente sentado esperando que le tomen el pedido, o null si la mesa esta libre
     *  o su cliente ya fue atendido y esta comiendo (ver {@link #mesaEnDespedida}). */
    public Cliente getClienteMesa(String idMesa) {
        return mesasDespedida.containsKey(idMesa) ? null : clientesMesa.get(idMesa);
    }

    /** true si el cliente de esa mesa ya recibio su pedido y sigue sentado comiendo. */
    public boolean mesaEnDespedida(String idMesa) { return mesasDespedida.containsKey(idMesa); }

    /** Cliente que ya recibio su pedido y sigue sentado comiendo en esa mesa, o null. */
    public Cliente getClienteComiendo(String idMesa) {
        return mesasDespedida.containsKey(idMesa) ? clientesMesa.get(idMesa) : null;
    }

    /** Copia de clientes sentados en mesas por id de mesa. */
    public java.util.Map<String, Cliente> getClientesMesa() {
        return new java.util.LinkedHashMap<>(clientesMesa);
    }

    /** Mesa del cliente en atencion, o null si viene de la cola. */
    public String getMesaEnAtencion() { return mesaEnAtencion; }

    /** true si el plato ya fue marcado como listo y espera ser entregado. */
    public boolean isPlatoListo() { return platoListo; }

    /** true si hay al menos un ingrediente en el plato y todavia no se marco como listo.
     *  No exige que la receta este completa: el jugador puede marcar listo un plato
     *  equivocado, entregarlo y perder una vida. */
    public boolean puedeMarcarPlatoListo() {
        if (estado != Estado.JUGANDO || enAtencion == null || platoListo) return false;
        return !plato.isEmpty();
    }

    /** Marca el plato como listo: desde aqui se lleva al cliente correspondiente. */
    public boolean marcarPlatoListo() {
        if (!puedeMarcarPlatoListo()) return false;
        platoListo = true;
        avisar("Plato listo: llevalo a " + nombreNodo(getDestinoEntrega()));
        return true;
    }

    /** Nodo al que hay que llevar el plato: la mesa del cliente o el mostrador. */
    public String getDestinoEntrega() {
        if (enAtencion == null) return null;
        return mesaEnAtencion != null ? mesaEnAtencion : "mostrador";
    }

    /** true si el chef esta frente al cliente correcto y no se esta desplazando. */
    public boolean enDestinoEntrega() {
        String destino = getDestinoEntrega();
        return destino != null && !estaViajando() && destino.equals(nodoActual);
    }

    /** Sentar un cliente en una mesa libre elegida al azar; devuelve el id de la mesa o null. */
    private String sentarClienteEnMesaLibre() {
        List<String> libres = new ArrayList<>();
        for (int i = 1; i <= getNumMesas(); i++) {
            String id = "mesa" + i;
            if (!clientesMesa.containsKey(id)) libres.add(id);
        }
        if (libres.isEmpty()) return null;
        String libre = libres.get(rnd.nextInt(libres.size()));
        Receta receta = elegirReceta();
        boolean disponibleVIP = tiempoTranscurridoDia >= TIEMPO_MINIMO_VIP && !ultimoFueVIP;
        NivelCliente nivel = disponibleVIP ? decidirNivelVIP() : NivelCliente.COMUN;
        Aspecto aspecto = (nivel != NivelCliente.COMUN) ? Aspecto.vip(rnd, nivel) : Aspecto.aleatorio(rnd);
        float pacienciaCliente = paciencia() * multiplicadorPaciencia();
        if (nivel.esVIP()) pacienciaCliente *= 1.25f;
        Cliente c = new Cliente(siguienteNumero++, receta, pacienciaCliente, aspecto, nivel);
        clientesMesa.put(libre, c);
        ultimoFueVIP = (nivel != NivelCliente.COMUN);
        if (nivel != NivelCliente.COMUN) vipsEsteDia++;
        return libre;
    }

    /** Apila un ingrediente en el plato. */
    public boolean agregarIngrediente(Ingrediente ingrediente) {
        if (estado != Estado.JUGANDO || enAtencion == null || platoListo) return false;
        if (!disponibles.contiene(ingrediente)) return false;
        if (plato.size() >= MAX_PLATO) { avisar("El plato esta lleno"); return false; }
        plato.push(ingrediente);
        return true;
    }

    /** Quita el último ingrediente apilado. */
    public boolean deshacer() {
        if (estado != Estado.JUGANDO || plato.isEmpty() || platoListo) return false;
        plato.pop();
        return true;
    }

    /** Entrega el plato al cliente en atención y lo compara con su receta. */
    public Entrega entregar() {
        if (estado != Estado.JUGANDO || enAtencion == null) return Entrega.SIN_CLIENTE;
        if (!platoListo) {
            avisar("Marca LISTO en la cocina antes de entregar");
            return Entrega.SIN_CLIENTE;
        }
        if (!enDestinoEntrega()) {
            avisar("Lleva el plato a " + nombreNodo(getDestinoEntrega()));
            return Entrega.SIN_CLIENTE;
        }
        Cliente c = enAtencion;
        String mesaEntrega = mesaEnAtencion;
        boolean correcto = plato.size() == c.getReceta().size() && platoCoincide();
        enAtencion = null;
        mesaEnAtencion = null;
        platoListo = false;
        if (correcto) {
            int propina = Math.round(c.fraccionPaciencia() * 4f);
            int pagoBase = c.pagoBase() + propina;
            int pago = Math.round(pagoBase * multiplicadorPago());
            monedas += pago;
            entregados++;
            if (mesaEntrega != null) mesasAtendidas++;
            // Misiones del dia: registrar entrega (y mesa si aplica) y bonos.
            if (mesaEntrega != null) misiones.registrarMesaAtendida();
            java.util.List<Mision> nuevas = misiones.registrarEntrega(c, pago);
            for (Mision m : nuevas) {
                monedas += m.getBonoMonedas();
                avisar("Mision cumplida: " + m.getNombre() + " (+$" + m.getBonoMonedas() + ")");
            }
            avisar("Pedido correcto: +$" + pago + " (propina incluida)");
            // Si era de mesa, el cliente se queda sentado comiendo: vuelve a clientesMesa
            // (salio al tomar el pedido) y la mesa sigue ocupada durante
            // TIEMPO_MESA_DESPEDIDA segundos antes de liberarse. Los clientes de la
            // cola/mostrador se van al instante.
            if (mesaEntrega != null) {
                clientesMesa.put(mesaEntrega, c);
                mesasDespedida.put(mesaEntrega, TIEMPO_MESA_DESPEDIDA);
            }
            plato.clear();
            return Entrega.CORRECTA;
        }
        // Pedido incorrecto: si es VIP y hay monedas suficientes, se hace un reembolso
        // menor al valor de la receta y el cliente no se va enfadado.
        if (c.esVIP()) {
            int reembolso = c.pagoBase() / 2;   // la mitad del valor de la receta (menor al pago total)
            if (monedas >= reembolso && reembolso > 0) {
                monedas -= reembolso;
                plato.clear();
                avisar("Pedido incorrecto (VIP): reembolso de -$" + reembolso);
                return Entrega.INCORRECTA;
            }
        }
        plato.clear();
        perderCliente("Pedido incorrecto: el cliente se fue");
        return Entrega.INCORRECTA;
    }

    /**
     * Cancela el plato listo que estaba por entregarse: descuenta una fraccion extra de
     * paciencia al cliente y deja el plato vacio para volver a la cocina a rehacerlo.
     * Solo se permite cuando el chef esta frente al cliente (igual que entregar).
     */
    public boolean cancelarPedido() {
        if (estado != Estado.JUGANDO || enAtencion == null || !platoListo || !enDestinoEntrega()) {
            return false;
        }
        Cliente c = enAtencion;
        c.penalizar(PENALIZACION_CANCELAR);
        platoListo = false;
        plato.clear();
        if (c.agotado()) {
            enAtencion = null;
            mesaEnAtencion = null;
            perderCliente("El cliente se canso al cancelar el pedido");
        } else {
            avisar("Pedido cancelado: vuelve a la cocina a rehacerlo");
        }
        return true;
    }

    /** Compra un ingrediente nuevo (solo entre días). Se agrega al final de la lista doble. */
    public boolean comprar(Ingrediente ingrediente) {
        if (estado != Estado.DIA_TERMINADO || ingrediente == null) return false;
        int costo = getCostoIngrediente(ingrediente);
        if (disponibles.contiene(ingrediente) || monedas < costo) return false;
        monedas -= costo;
        disponibles.agregar(ingrediente);
        return true;
    }

    public boolean siguienteDia() {
        if (estado != Estado.DIA_TERMINADO) return false;
        dia++;
        // Aplicar mejoras temporales ganadas al completar misiones ayer (solo duran este dia).
        aplicarMejorasTemporales();
        misiones.limpiarMejorasTemporales();
        // Nueva jornada: sortear nuevas misiones del conjunto de candidatas.
        misiones.generarMisionesDelDia(dia);
        tiempoDia = getDuracionDiaTotal();
        tiempoTranscurridoDia = 0f;
        relojLlegada = 1f;
        vipsEsteDia = 0;   // nuevo día: se reinicia el mínimo de VIPs
        ultimoFueVIP = false; // nuevo día: se puede volver a generar VIPs
        clientesMesa.clear();
        mesasDespedida.clear();
        mesaEnAtencion = null;
        enAtencion = null;
        plato.clear();
        platoListo = false;
        estado = Estado.JUGANDO;
        avisar("Dia " + dia);
        return true;
    }

    // ---------------------------------------------------------------- consultas

    /** true si lo apilado hasta ahora es el comienzo correcto de la receta. */
    public boolean platoCoincide() {
        if (enAtencion == null) return plato.isEmpty();
        List<Ingrediente> receta = enAtencion.getReceta();
        if (plato.size() > receta.size()) return false;
        for (int i = 0; i < plato.size(); i++) {
            if (plato.get(i) != receta.get(i)) return false;
        }
        return true;
    }

    public List<Ingrediente> ingredientesPorComprar() {
        List<Ingrediente> lista = new ArrayList<>();
        for (Ingrediente i : Catalogo.TODOS) {
            if (!disponibles.contiene(i)) lista.add(i);
        }
        return lista;
    }

    public List<Ingrediente> getDisponibles() { return disponibles.aLista(); }
    /** Lista enlazada de la despensa; la pantalla la recorre por nodos para paginar. */
    public ListaDoble<Ingrediente> getDespensa() { return disponibles; }
    public List<Cliente> getCola() { return cola.aLista(); }   // copia, ordenada por prioridad del monticulo

    /** Clientes VIP en espera, ordenados por prioridad (para dibujar en fila separada). */
    public List<Cliente> getColaVIP() {
        List<Cliente> lista = new ArrayList<>();
        for (Cliente c : cola.aLista()) if (c.esVIP()) lista.add(c);
        return lista;
    }

    /** Clientes comunes en espera, ordenados por prioridad (para dibujar en fila separada). */
    public List<Cliente> getColaComun() {
        List<Cliente> lista = new ArrayList<>();
        for (Cliente c : cola.aLista()) if (!c.esVIP()) lista.add(c);
        return lista;
    }
    public List<Ingrediente> getPlato() { return Collections.unmodifiableList(plato); } // en orden de la receta
    public Cliente getEnAtencion() { return enAtencion; }
    public Estado getEstado() { return estado; }
    public int getDia() { return dia; }
    public int getMonedas() { return monedas; }
    public int getVidas() { return vidas; }
    public int getEntregados() { return entregados; }
    public int getMesasAtendidas() { return mesasAtendidas; }
    public int getPerdidos() { return perdidos; }
    public float getTiempoDia() { return tiempoDia; }
    public String getMensaje() { return tiempoMensaje > 0 ? mensaje : ""; }

    // ---------------------------------------------------------------- sistema de mejoras y arbol binario

    /** Compra una de las mejoras ofrecidas. Solo se permite una por dia. */
    public boolean comprarMejora(String id) {
        if (estado != Estado.MEJORAS || id == null) return false;

        for (Mejora mejora : ofertasMejoras) {
            if (!mejora.getId().equals(id)) continue;
            if (mejorasCompradas.contains(id) || monedas < mejora.getCosto()) return false;

            // El seguro recupera una vida inmediatamente; las otras mejoras son permanentes.
            if ("seguro_comercial".equals(id)) {
                if (vidas >= VIDAS_INICIALES) return false;
                vidas++;
            } else {
                mejorasActivas.add(id);
            }

            monedas -= mejora.getCosto();
            mejorasCompradas.add(id);
            ofertasMejoras.clear();
            estado = Estado.DIA_TERMINADO;
            avisar("Mejora adquirida: " + mejora.getNombre());
            return true;
        }

        return false;
    }

    /** Omite las mejoras y habilita la tienda. */
    public void omitirMejoras() {
        if (estado != Estado.MEJORAS) return;

        ofertasMejoras.clear();
        estado = Estado.DIA_TERMINADO;
        avisar("Mejoras omitidas. Puedes visitar la tienda.");
    }

    private void generarOfertasMejoras() {
        ofertasMejoras.clear();

        List<Mejora> costosas = arbolMejoras.obtenerEnRango(300, Integer.MAX_VALUE);
        List<Mejora> equilibradas = arbolMejoras.obtenerEnRango(1, 299);

        filtrarCompradas(costosas);
        filtrarCompradas(equilibradas);

        agregarOfertaAleatoria(costosas);
        agregarOfertaAleatoria(equilibradas);
        agregarOfertaAleatoria(equilibradas);

        // Si se agota una categoria, se completan las ofertas con las restantes.
        List<Mejora> restantes = arbolMejoras.obtenerEnOrden();
        filtrarCompradas(restantes);

        while (ofertasMejoras.size() < 3 && !restantes.isEmpty()) {
            agregarOfertaAleatoria(restantes);
        }

        Collections.shuffle(ofertasMejoras, rnd);
    }

    private void filtrarCompradas(List<Mejora> lista) {
        java.util.Iterator<Mejora> it = lista.iterator();
        while (it.hasNext()) {
            Mejora mejora = it.next();
            if (mejorasCompradas.contains(mejora.getId())
                    || contieneOferta(mejora.getId())) {
                it.remove();
            } else if ("seguro_comercial".equals(mejora.getId())
                    && vidas >= VIDAS_INICIALES) {
                it.remove();
            }
        }
    }

    private boolean contieneOferta(String id) {
        for (Mejora oferta : ofertasMejoras) {
            if (oferta.getId().equals(id)) return true;
        }
        return false;
    }

    private void agregarOfertaAleatoria(List<Mejora> candidatas) {
        if (candidatas.isEmpty()) return;
        int indice = rnd.nextInt(candidatas.size());
        Mejora elegida = candidatas.remove(indice);
        ofertasMejoras.add(elegida);
    }

    public List<Mejora> getOfertasMejoras() {
        return Collections.unmodifiableList(ofertasMejoras);
    }

    public boolean tieneMejora(String id) {
        return mejorasActivas.contains(id) || mejorasCompradas.contains(id);
    }

    public int getCantidadMejorasCompradas() {
        return mejorasCompradas.size();
    }

    /** Misiones del dia en curso (para pantallas y HUD). */
    public Misiones getMisiones() { return misiones; }

    private float multiplicadorPago() {
        float multiplicador = 1f;
        if (mejorasActivas.contains("caja_registradora")) multiplicador *= 1.20f;
        if (mejorasActivas.contains("publicidad_agresiva")) multiplicador *= 1.25f;
        if (mejorasActivas.contains("proveedor_economico")) multiplicador *= 0.90f;
        if (mejorasActivas.contains("menu_gourmet")) multiplicador *= 1.35f;
        return multiplicador * multPagoTemporal;
    }

    private float multiplicadorPaciencia() {
        float multiplicador = 1f;
        if (mejorasActivas.contains("atencion_vip")) multiplicador *= 1.25f;
        if (mejorasActivas.contains("cafe_clientes")) multiplicador *= 1.30f;
        if (mejorasActivas.contains("horario_nocturno")) multiplicador *= 0.85f;
        if (mejorasActivas.contains("menu_gourmet")) multiplicador *= 0.80f;
        return multiplicador;
    }

    private float multiplicadorLlegadas() {
        float multiplicador = 1f;
        if (mejorasActivas.contains("publicidad_agresiva")) multiplicador *= 0.80f;
        if (mejorasActivas.contains("cafe_clientes")) multiplicador *= 0.85f;
        return multiplicador;
    }

    public int getCapacidadCola() {
        return CAPACIDAD_COLA;
    }

    /** Grafo del restaurante: estacion, mesas, cocina y mostrador. */
    public Grafo getGrafo() { return grafo; }

    /** Nodo en el que se encuentra el chef ahora mismo. */
    public String getNodoActual() { return nodoActual; }

    /** true mientras el chef se desplaza entre dos nodos. */
    public boolean estaViajando() { return nodoDestinoViaje != null; }

    /** Nodo desde el que partio el desplazamiento actual. */
    public String getNodoOrigenViaje() { return nodoOrigenViaje; }

    /** Nodo al que se dirige el desplazamiento actual. */
    public String getNodoDestinoViaje() { return nodoDestinoViaje; }

    /** Duracion total en segundos del desplazamiento actual. */
    public float getTiempoViajeTotal() { return tiempoViajeTotal; }

    /** Segundos que faltan para terminar el desplazamiento actual. */
    public float getTiempoViajeRestante() { return tiempoViajeRestante; }

    /** Progreso 0..1 del desplazamiento actual. */
    public float getProgresoViaje() {
        if (tiempoViajeTotal <= 0f) return 1f;
        return 1f - Math.max(0f, Math.min(1f, tiempoViajeRestante / tiempoViajeTotal));
    }

    /** Camino actual (lista de ids de nodo) mientras se viaja. */
    public List<String> getCaminoViaje() { return caminoViaje; }

    /** Nombre legible de un nodo. */
    public String nombreNodo(String id) {
        Grafo.Nodo n = grafo.getNodo(id);
        return n == null ? id : n.nombre;
    }

    /** true si la mesa dada esta activa (dentro de las mesas disponibles hoy). */
    public boolean mesaActiva(String id) {
        if (!id.startsWith("mesa")) return true;
        try {
            int num = Integer.parseInt(id.substring(4));
            return num <= getNumMesas();
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** Cantidad de mesas disponibles hoy (6 iniciales + 2 con la mejora sala_ampliada). */
    public int getNumMesas() {
        // Hay 8 nodos de mesa definidos en el grafo (mesa1..mesa8).
        return Math.min(8, 6 + (mejorasActivas.contains("sala_ampliada") ? 2 : 0) + mesasExtrasTemporales);
    }

    // ---------------------------------------------------------------- conjuntos de estado de mesas

    /** Mesas con cliente: sentadas esperando, siendo atendidas o comiendo. */
    public Set<String> getMesasOcupadas() {
        Set<String> ocupadas = new LinkedHashSet<>(clientesMesa.keySet());
        if (mesaEnAtencion != null) ocupadas.add(mesaEnAtencion);
        return ocupadas;
    }

    /** Mesa en la que el chef está tomando el pedido ahora (una o ninguna). */
    public Set<String> getMesasAtendiendo() {
        Set<String> atendiendo = new LinkedHashSet<>();
        if (mesaEnAtencion != null) atendiendo.add(mesaEnAtencion);
        return atendiendo;
    }

    /** Mesas cuyo cliente ya recibió el pedido y sigue sentado comiendo. */
    public Set<String> getMesasComiendo() {
        return new LinkedHashSet<>(mesasDespedida.keySet());
    }

    /** Mesas activas libres (sin cliente): todas las activas menos las ocupadas (diferencia). */
    public Set<String> getMesasLibres() {
        Set<String> todas = new LinkedHashSet<>();
        for (int i = 1; i <= getNumMesas(); i++) todas.add("mesa" + i);
        Set<String> libres = new LinkedHashSet<>(todas);
        libres.removeAll(getMesasOcupadas());
        return libres;
    }

    /** Mesas ocupadas que aún esperan que se les tome el pedido:
     *  ocupadas - atendiendo - comiendo (diferencia). */
    public Set<String> getMesasEsperandoPedido() {
        Set<String> esperando = new LinkedHashSet<>(getMesasOcupadas());
        esperando.removeAll(getMesasAtendiendo());
        esperando.removeAll(getMesasComiendo());
        return esperando;
    }

    /** Mesas en proceso de liberarse: el cliente ya recibió su pedido y sigue comiendo;
     *  al acabar TIEMPO_MESA_DESPEDIDA segundos la mesa queda libre. */
    public Map<String, Float> getMesasLiberando() {
        return new LinkedHashMap<>(mesasDespedida);
    }

    /**
     * Intenta iniciar un desplazamiento hacia el nodo indicado.
     * Usa Dijkstra para saber cuanto tarda el camino mas corto.
     */
    public boolean iniciarViaje(String destinoId) {
        if (estado != Estado.JUGANDO || estaViajando()) return false;
        Grafo.Nodo destino = grafo.getNodo(destinoId);
        if (destino == null) return false;
        if (destinoId.equals(nodoActual)) return false;
        if (destino.tipo == Grafo.Tipo.MESA && !mesaActiva(destinoId)) return false;

        List<String> camino = grafo.caminoMasCorto(nodoActual, destinoId);
        if (camino == null || camino.size() < 2) return false;

        float total = grafo.distancia(nodoActual, destinoId);
        nodoOrigenViaje = nodoActual;
        nodoDestinoViaje = destinoId;
        tiempoViajeTotal = total;
        tiempoViajeRestante = total;
        caminoViaje = camino;
        avisar("Viajando a " + destino.nombre + " (" + (int) Math.ceil(total) + " s)");
        return true;
    }

    /** Aplica las mejoras temporales ganadas por misiones al dia que comienza. */
    private void aplicarMejorasTemporales() {
        mesasExtrasTemporales = 0;
        multLlegadasTemporal = 1f;
        multPacienciaTemporal = 1f;
        multPagoTemporal = 1f;
        duracionDiaTemporal = 1f;
        for (MejoraTemporal mt : misiones.getMejorasTemporales()) {
            switch (mt) {
                case MESA_EXTRA -> mesasExtrasTemporales = 1;
                case MENOS_CLIENTES -> multLlegadasTemporal = mt.valor;
                case PAGO_AUMENTADO -> multPagoTemporal = mt.valor;
                case PACIENCIA_EXTRA -> multPacienciaTemporal = mt.valor;
                case DIA_MAS_LARGO -> duracionDiaTemporal = mt.valor;
                case PROPINAS_DOBLES -> multPagoTemporal *= mt.valor;
            }
        }
    }

    public float getDuracionDiaTotal() {
        float duracion = DURACION_DIA;
        if (mejorasActivas.contains("cocina_renovada")) duracion *= 1.20f;
        if (mejorasActivas.contains("horario_nocturno")) duracion *= 1.25f;
        return duracion * duracionDiaTemporal;
    }

    /** Costo del ingrediente aplicando el descuento de Proveedor economico. */
    public int getCostoIngrediente(Ingrediente ingrediente) {
        if (ingrediente == null) return 0;
        if (mejorasActivas.contains("proveedor_economico")) {
            return Math.max(1, Math.round(ingrediente.getCosto() * 0.70f));
        }
        return ingrediente.getCosto();
    }

    // ---------------------------------------------------------------- internos

    private void perderCliente(String motivo) {
        perdidos++;
        vidas--;
        avisar(motivo);
        if (vidas <= 0) estado = Estado.FIN_JUEGO;
    }

    private void avisar(String texto) {
        mensaje = texto;
        tiempoMensaje = 3f;
    }

    /** Dificultad: cada día llegan más rápido y con menos paciencia. Intervalos mas largos = menos clientes. */
    private float intervaloLlegada() {
        float base = Math.max(10f, 20f - 1f * (dia - 1));
        return Math.max(7f, base * multiplicadorLlegadas() * multLlegadasTemporal);
    }
    private float paciencia() {
        float base = Math.max(20f, 45f - 4f * (dia - 1));
        return Math.max(10f, base * multiplicadorPaciencia() * multPacienciaTemporal);
    }

    /** Elige una receta del diccionario que se pueda preparar con la despensa actual. */
    private Receta elegirReceta() {
        List<Receta> posibles = Recetario.disponibles(disponibles.aLista());
        if (posibles.isEmpty()) return Recetario.receta(Recetario.RECETA_BASICA);
        if (posibles.size() > 1) {
            posibles.removeIf(receta -> receta.getNombre().equals(ultimaReceta));
        }
        Receta receta = posibles.get(rnd.nextInt(posibles.size()));
        ultimaReceta = receta.getNombre();
        return receta;
    }
}
