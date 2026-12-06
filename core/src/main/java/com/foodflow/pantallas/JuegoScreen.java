package com.foodflow.pantallas;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.foodflow.FoodFlowGame;
import com.foodflow.logica.Catalogo;
import com.foodflow.logica.Grafo;
import com.foodflow.logica.ListaDoble;
import com.foodflow.logica.Mundo;
import com.foodflow.modelo.Cliente;
import com.foodflow.modelo.Mision;
import com.foodflow.modelo.TipoPlato;
import com.foodflow.modelo.Ingrediente;
import com.foodflow.ui.Dibujos;
import com.foodflow.ui.Pincel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pantalla principal del juego. Hay DOS vistas que nunca se superponen:
 *  - vista cocina: se dibuja sola, a pantalla completa, cuando el chef esta en "cocina";
 *  - vista restaurante: se dibuja sola, a pantalla completa, en cualquier otro nodo.
 *
 * Asi se elimina el parpadeo que producia pintar la cocina encima del restaurante
 * y del HUD. Ademas no se dibuja ningun frame despues de cambiar de pantalla.
 */
public class JuegoScreen extends PantallaBase {
    private static final int MAX_BOTONES = 12;

    // ------------------------------------------------------------- cocina (vista propia)
    private static final float BW = 124f, BH = 44f;
    private static final float AY = 10f, AH = 44f, AW = 210f;
    private static final float[] ACCION_X = {24f, 254f, 484f, 714f};

    private static final float PAG_Y = 190f, PAG_IZQ_X = 844f, PAG_DER_X = 878f, PAG_R = 14f;
    private static final float PANEL_X = 24f, PANEL_Y = 200f, PANEL_W = 912f, PANEL_H = 330f;

    // ------------------------------------------------------------- restaurante (vista completa)
    private static final float SUELO_H = 548f;
    private static final float PARED_Y = 470f;   // donde la pared de fondo se encuentra con el suelo
    private static final float HUD_Y = 548f;

    // Mostrador largo contra la pared: las dos filas de espera caben delante.
    private static final float MOSTRADOR_X = 24f, MOSTRADOR_Y = 486f;
    private static final float MOSTRADOR_W = 396f, MOSTRADOR_H = 48f;

    // Filas separadas: comunes y VIP, cada una con 5 puestos.
    private static final float COLA_COMUN_Y = 420f, COLA_VIP_Y = 340f;
    private static final float[] COLA_X = {56f, 124f, 192f, 260f, 328f};
    private static final float COLA_S_COMUN = 10f, COLA_S_VIP = 9f;

    private static final float CHEF_S = 11f;
    private static final float CLIENTE_MESA_S = 10f;

    private static final float BURBUJA_X = 430f, BURBUJA_Y = 420f;
    private static final float BURBUJA_W = 300f, BURBUJA_H = 82f;

    // Botones del local (antes ocupaban la franja inferior junto a los ingredientes).
    private static final float TOMAR_X = 24f, TOMAR_Y = 44f, TOMAR_W = 240f, TOMAR_H = 50f;
    private static final float CANCELAR_X = 276f, CANCELAR_Y = 44f, CANCELAR_W = 180f, CANCELAR_H = 50f;
    private static final float RECETAS_X = 468f, RECETAS_Y = 44f, RECETAS_W = 180f, RECETAS_H = 50f;

    // Boton para salir de la pausa
    private static final float PAUSA_X = 380f, PAUSA_Y = 178f, PAUSA_W = 200f, PAUSA_H = 46f;

    // ------------------------------------------------------------- estado de animacion
    private boolean pausado = false;
    private float brinco = 0f;
    private float animServir = 0f;
    private float animBurbuja = 0f;
    private int clienteVisible = -1;
    private int tamPlatoAnterior = 0;
    private String mensajeVisto = "";
    private float tiempoMensaje = 0f;

    // Avisos flotantes ("+$12", "-1 vida"): solo leen el estado del Mundo, no lo modifican.
    private static final class Aviso {
        final float x, y;
        final String texto;
        final int color;
        final float sube;      // cuantos px se eleva mientras se desvanece
        float edad = 0f;
        Aviso(float x, float y, String texto, int color, float sube) {
            this.x = x; this.y = y; this.texto = texto; this.color = color; this.sube = sube;
        }
    }
    private final List<Aviso> avisos = new ArrayList<>();
    private int monedasVistas = -1;
    private int vidasVistas = -1;

    // Ventana visible de la despensa (lista doble) y paginacion con flechas.
    private final List<Ingrediente> visibles = new ArrayList<>(MAX_BOTONES);
    private ListaDoble.Nodo<Ingrediente> inicioPagina;
    private int paginaIngredientes = 0;

    public JuegoScreen(FoodFlowGame juego) { super(juego); }

    private static float bx(int i) { return 24f + (i % 6) * 152f; }
    private static float by(int i) { return i < 6 ? 122f : 66f; }

    // ---------------------------------------------------------------------- ciclo

    @Override
    public void render(float dt) {
        Mundo m = juego.mundo;

        if (pausado) {
            if (Gdx.input.isKeyJustPressed(Input.Keys.P)
                    || (hayClick() && dentro(toque, PAUSA_X, PAUSA_Y, PAUSA_W, PAUSA_H))) {
                pausado = false;
            }
        } else if (Gdx.input.isKeyJustPressed(Input.Keys.P)) {
            pausado = true;
        } else {
            // Si la entrada abre otra pantalla, terminamos el frame AQUI: nada de dibujar.
            if (leerEntrada(m)) return;
            dt = Math.min(dt, 0.05f);             // un solo paso para mundo y animaciones
            m.actualizar(dt);                     // tope de 50 ms
            if (cambioDePantalla(m)) return;      // transicion: tampoco dibujar
        }

        dibujar(m, Math.min(dt, 0.05f));
    }

    /** Transiciones de fin de jornada. Devuelve true cuando ya se cambio de pantalla. */
    private boolean cambioDePantalla(Mundo m) {
        if (m.getEstado() == Mundo.Estado.MEJORAS || m.getEstado() == Mundo.Estado.DIA_TERMINADO) {
            juego.setScreen(new MejorasScreen(juego));
            return true;
        }
        if (m.getEstado() == Mundo.Estado.FIN_JUEGO) {
            juego.registrarPartidaFinalizada();
            juego.setScreen(new FinScreen(juego));
            return true;
        }
        return false;
    }

    // --------------------------------------------------------------------- entrada

    /** Devuelve true solo si se abrio otra pantalla (recetario). */
    private boolean leerEntrada(Mundo m) {
        // R funciona siempre, incluso mientras el chef camina: el recetario pausa el tiempo.
        if (Gdx.input.isKeyJustPressed(Input.Keys.R)) {
            abrirRecetario();
            return true;
        }
        if (m.estaViajando()) return false;

        boolean enCocina = "cocina".equals(m.getNodoActual());
        boolean hayPedido = m.getEnAtencion() != null;
        boolean sinMensaje = m.getMensaje().isEmpty();

        if (enCocina) {
            if (Gdx.input.isKeyJustPressed(Input.Keys.LEFT)) anteriorPagina();
            if (Gdx.input.isKeyJustPressed(Input.Keys.RIGHT)) siguientePagina();
            if (hayPedido && !m.isPlatoListo()) {
                for (int i = 0; i < visibles.size(); i++) {
                    if (Gdx.input.isKeyJustPressed(teclaDe(i))) m.agregarIngrediente(visibles.get(i));
                }
            }
            if (Gdx.input.isKeyJustPressed(Input.Keys.BACKSPACE)) m.deshacer();
            if (Gdx.input.isKeyJustPressed(Input.Keys.ENTER)) marcarListoYSalir(m);
        } else if (Gdx.input.isKeyJustPressed(Input.Keys.SPACE)) {
            if (m.isPlatoListo()) entregar(m);
            else if (puedeTomarPedido(m)) tomarPedido(m);
        }

        if (!hayClick()) return false;

        if (enCocina) {
            if (dentro(toque, ACCION_X[1], AY, AW, AH)) { abrirRecetario(); return true; }
            if (dentro(toque, ACCION_X[0], AY, AW, AH)) { m.deshacer(); return false; }
            if (dentro(toque, ACCION_X[2], AY, AW, AH)) { marcarListoYSalir(m); return false; }
            if (dentro(toque, ACCION_X[3], AY, AW, AH)) { m.iniciarViaje("estacion"); return false; }
            if (sinMensaje && paginaIngredientes > 0
                    && dentro(toque, PAG_IZQ_X - PAG_R, PAG_Y - PAG_R, PAG_R * 2, PAG_R * 2)) {
                anteriorPagina();
                return false;
            }
            if (sinMensaje && paginaIngredientes + 1 < paginas(m)
                    && dentro(toque, PAG_DER_X - PAG_R, PAG_Y - PAG_R, PAG_R * 2, PAG_R * 2)) {
                siguientePagina();
                return false;
            }
            if (hayPedido && !m.isPlatoListo()) {
                for (int i = 0; i < visibles.size(); i++) {
                    if (dentro(toque, bx(i), by(i), BW, BH)) {
                        m.agregarIngrediente(visibles.get(i));
                        return false;
                    }
                }
            }
            return false;
        }

        // Vista del restaurante: botones primero, despues nodos del grafo.
        if (dentro(toque, RECETAS_X, RECETAS_Y, RECETAS_W, RECETAS_H)) {
            abrirRecetario();
            return true;
        }
        if (dentro(toque, TOMAR_X, TOMAR_Y, TOMAR_W, TOMAR_H)) {
            if (m.isPlatoListo()) entregar(m);
            else if (puedeTomarPedido(m)) tomarPedido(m);
            return false;
        }
        if (m.isPlatoListo() && m.enDestinoEntrega()
                && dentro(toque, CANCELAR_X, CANCELAR_Y, CANCELAR_W, CANCELAR_H)) {
            cancelarPedido(m);
            return false;
        }
        String idNodo = nodoEnClick();
        if (idNodo != null) {
            if (idNodo.equals(m.getNodoActual())) {
                // Ya estamos aqui: en el mostrador se toma o se entrega el pedido.
                if ("mostrador".equals(idNodo)) {
                    if (m.isPlatoListo()) entregar(m);
                    else if (puedeTomarPedido(m)) tomarPedido(m);
                }
            } else {
                m.iniciarViaje(idNodo);
            }
        }
        return false;
    }

    /** Unified: cliente sentado en la mesa actual o primero de la cola solo en el mostrador, y sin pedido en curso. */
    private boolean puedeTomarPedido(Mundo m) {
        if (m.getEstado() != Mundo.Estado.JUGANDO || m.estaViajando()
                || m.getEnAtencion() != null || m.isPlatoListo()) return false;
        String nodo = m.getNodoActual();
        if (m.getClienteMesa(nodo) != null) return true;
        return "mostrador".equals(nodo) && !m.getCola().isEmpty();
    }

    /** Boton unico: toma pedido de mesa si el chef esta en esa mesa, si no de la cola. */
    private void tomarPedido(Mundo m) {
        if (m.tomarPedido()) {
            animBurbuja = 0f;
            if (juego.campana != null) juego.campana.play(0.7f);
        }
    }

    /** Marca el plato como listo y vuelve al salon para llevarlo al cliente. */
    private void marcarListoYSalir(Mundo m) {
        if (!m.isPlatoListo() && !m.marcarPlatoListo()) return;
        String destino = m.getDestinoEntrega();
        if (destino != null) m.iniciarViaje(destino);
    }

    /** Entrega el plato, solo si ya esta listo y el chef llego al cliente. */
    private void entregar(Mundo m) {
        if (!m.isPlatoListo() || !m.enDestinoEntrega()) return;
        Mundo.Entrega resultado = m.entregar();
        animServir = resultado == Mundo.Entrega.INCORRECTA ? -1f : 1f;
    }

    /** Cancela el plato listo, penaliza la paciencia del cliente y vuelve a la cocina. */
    private void cancelarPedido(Mundo m) {
        if (!m.isPlatoListo() || !m.enDestinoEntrega()) return;
        if (!m.cancelarPedido()) return;
        animServir = -1f;
        m.iniciarViaje("cocina");
    }

    // ------------------------------------------------------------------ despensa

    private void actualizarVisibles(Mundo m) {
        ListaDoble<Ingrediente> despensa = m.getDespensa();
        if (despensa.estaVacia()) {
            inicioPagina = null;
            paginaIngredientes = 0;
            visibles.clear();
            return;
        }
        if (inicioPagina == null) inicioPagina = despensa.getPrimero();
        visibles.clear();
        ListaDoble.Nodo<Ingrediente> nodo = inicioPagina;
        for (int i = 0; i < MAX_BOTONES && nodo != null; i++) {
            visibles.add(nodo.getDato());
            nodo = nodo.getSiguiente();
        }
    }

    private int paginas(Mundo m) {
        return Math.max(1, (m.getDespensa().getTamano() + MAX_BOTONES - 1) / MAX_BOTONES);
    }

    /** Retrocede una pagina caminando por los enlaces anteriores de la lista doble. */
    private void anteriorPagina() {
        if (paginaIngredientes <= 0) return;
        ListaDoble.Nodo<Ingrediente> nodo = inicioPagina;
        for (int i = 0; i < MAX_BOTONES && nodo != null; i++) nodo = nodo.getAnterior();
        inicioPagina = nodo != null ? nodo : juego.mundo.getDespensa().getPrimero();
        paginaIngredientes--;
        actualizarVisibles(juego.mundo);
    }

    /** Avanza una pagina caminando por los enlaces siguientes de la lista doble. */
    private void siguientePagina() {
        if (paginaIngredientes + 1 >= paginas(juego.mundo)) return;
        ListaDoble.Nodo<Ingrediente> nodo = inicioPagina;
        for (int i = 0; i < MAX_BOTONES && nodo != null; i++) nodo = nodo.getSiguiente();
        if (nodo == null) return;
        inicioPagina = nodo;
        paginaIngredientes++;
        actualizarVisibles(juego.mundo);
    }

    private void abrirRecetario() {
        juego.setScreen(new RecetasScreen(juego, RecetasScreen.Origen.JUEGO));
    }

    /** Teclas 1-9 y 0 para los primeros diez ingredientes; Q y E para los dos ultimos. */
    private static int teclaDe(int i) {
        if (i < 9) return Input.Keys.NUM_1 + i;
        if (i == 9) return Input.Keys.NUM_0;
        return i == 10 ? Input.Keys.Q : Input.Keys.E;
    }

    private static String etiquetaTecla(int i) {
        if (i < 9) return String.valueOf(i + 1);
        if (i == 9) return "0";
        return i == 10 ? "Q" : "E";
    }

    // ---------------------------------------------------------------------- dibujo

    /** Unico punto de dibujo: cocina O restaurante, nunca las dos a la vez. */
    private void dibujar(Mundo m, float dt) {
        empezarFrame();
        Pincel p = juego.pincel;
        float t = p.getTiempo();
        actualizarAnimaciones(m, dt);

        // Al pulsar LISTO o SALIR empieza un viaje desde la cocina: en cuanto el
        // chef se mueve, la vista cambia al salon para verlo caminar con el plato.
        boolean enCocina = "cocina".equals(m.getNodoActual()) && !m.estaViajando();
        if (enCocina) dibujarCocina(p, m, t);
        else dibujarRestaurante(p, m, t);

        dibujarAvisos(p);
        dibujarMensaje(p, m, enCocina);

        if (!enCocina && m.getVidas() <= 2) {
            float a = 0.07f + 0.05f * (float) Math.sin(t * 5f);
            p.degradadoAlpha(0, 0, FoodFlowGame.ANCHO, 50, 0xFF3B3B, a, 0f);
            p.degradadoAlpha(0, 550, FoodFlowGame.ANCHO, 50, 0xFF3B3B, 0f, a);
        }
        if (pausado) dibujarPausa(p, t);

        // Sin fundido de entrada: terminarFrame() pintaria un rectangulo sobre el
        // primer frame y es justo lo que provocaba el parpadeo al entrar.
        p.terminar();
    }

    private void actualizarAnimaciones(Mundo m, float dt) {
        String msg = m.getMensaje();
        if (!msg.equals(mensajeVisto)) {
            mensajeVisto = msg;
            tiempoMensaje = 0f;
        } else {
            tiempoMensaje += dt;
        }
        int size = m.getPlato().size();
        if (size > tamPlatoAnterior) brinco = 1f;
        tamPlatoAnterior = size;
        brinco = Math.max(0f, brinco - dt * 5f);

        Cliente actual = m.getEnAtencion();
        int numero = actual == null ? -1 : actual.getNumero();
        if (numero != clienteVisible) {
            clienteVisible = numero;
            animBurbuja = 0f;
        } else {
            animBurbuja = Math.min(1f, animBurbuja + dt * 4.5f);
        }
        detectarAvisos(m);
        for (int i = avisos.size() - 1; i >= 0; i--) {
            avisos.get(i).edad += dt;
            if (avisos.get(i).edad > 1.5f) avisos.remove(i);
        }
        if (animServir > 0f) animServir = Math.max(0f, animServir - dt * 2.2f);
        else if (animServir < 0f) animServir = Math.min(0f, animServir + dt * 2.2f);
    }

    /** Crea un aviso cuando suben las monedas o baja una vida. */
    private void detectarAvisos(Mundo m) {
        int monedas = m.getMonedas(), vidas = m.getVidas();
        if (monedasVistas >= 0 && monedas > monedasVistas && !m.estaViajando()) {
            float[] pos = posChef(m);
            avisos.add(new Aviso(pos[0] + 50f, pos[1] + CHEF_S * 3.8f, "+$" + (monedas - monedasVistas), 0xFFD166, 30f));
        }
        if (vidasVistas >= 0 && vidas < vidasVistas) {
            avisos.add(new Aviso(330f, 536f, "-" + (vidasVistas - vidas) + " vida", 0xFF7B7B, 14f));
        }
        monedasVistas = monedas;
        vidasVistas = vidas;
    }

    /** Dibuja los avisos: suben y se desvanecen. */
    private void dibujarAvisos(Pincel p) {
        for (Aviso a : avisos) {
            float f = Math.min(1f, a.edad / 1.5f);
            float sube = a.sube * (1f - (1f - f) * (1f - f));
            float alfa = f < 0.65f ? 1f : 1f - (f - 0.65f) / 0.35f;
            float pop = 0.85f + 0.25f * Math.min(1f, a.edad * 7f);
            p.setAlfa(Math.max(0f, alfa));
            p.tituloCentradoContorno(a.texto, a.x, a.y + sube, a.color, 0.95f * pop, 0x2A1708);
            p.setAlfa(1f);
        }
    }

    // ============================================================ VISTA RESTAURANTE

    /** El local ocupa toda la pantalla: suelo, mesas, mostrador, filas, HUD y botones. */
    private void dibujarRestaurante(Pincel p, Mundo m, float t) {
        actualizarVisibles(m);
        dibujarSuelo(p, t);
        dibujarMostrador(p, t);
        dibujarCocinaPuerta(p, m, t);
        dibujarMesas(p, m, t);
        dibujarCola(p, m, t);
        dibujarClientesMesa(p, m, t);
        dibujarClienteAtendido(p, m, t);
        dibujarMesasFrente(p, m, t);
        dibujarChef(p, m, t);
        dibujarLuces(p, t);

        Cliente actual = m.getEnAtencion();
        if (actual != null) {
            float[] b = posBurbuja(m, t);
            dibujarPedido(p, actual, b[0], b[1], m.isPlatoListo());
        }
        dibujarBotonesLocal(p, m);
        dibujarHud(p, m, t);
        dibujarMesasLibres(p, m);
    }

    /** Pared con friso y ventanas, y suelo de baldosas con la luz que entra desde el fondo. */
    private void dibujarSuelo(Pincel p, float t) {
        final float W = FoodFlowGame.ANCHO;
        // Suelo de baldosas: mas oscuro abajo, con la luz calida de la pared de fondo
        p.imagenRepetida(juego.sueloBaldosas, 0, 0, W, PARED_Y, 0.75f, 0xE7D2AA);
        if (juego.sueloBaldosas == null) p.degradado(0, 0, W, PARED_Y, 0xD9B98A, 0xF2DDB4);
        p.degradadoAlpha(0, 0, W, PARED_Y, 0x3A1E0C, 0.34f, 0f);
        p.degradadoAlpha(0, PARED_Y - 150f, W, 150f, 0xFFF0C8, 0f, 0.16f);

        // Pared de fondo
        float ph = SUELO_H - PARED_Y;
        if (juego.paredFriso != null) {
            p.imagenRepetida(juego.paredFriso, 0, PARED_Y, W, ph, ph / 128f, 0xE7D9B4);
        } else {
            p.degradado(0, PARED_Y, W, ph, 0x3E8280, 0xF4E4C4);
        }
        // Ventanas que dan al cielo (assets/Nubes.jpg), con marco, travesano y alfeizar
        float[] vx = {495f, 625f, 755f, 885f};
        for (int i = 0; i < vx.length; i++) {
            float wx = vx[i] - 52f, wy = PARED_Y + 20f, ww = 104f, wh = 52f;
            p.sombraSuave(wx - 4f, wy - 4f, ww + 8f, wh + 8f, 0.40f);
            p.redondeado(wx - 5f, wy - 5f, ww + 10f, wh + 10f, 5f, 0x5C3A1E);
            p.imagenCubriendo(juego.nubes, wx, wy, ww, wh, 0.2f + 0.2f * i, 0.55f, 0xBCDDE6);
            p.degradadoAlpha(wx, wy, ww, wh, 0xFFE9B0, 0f, 0.30f);
            p.rect(wx + ww / 2f - 1.5f, wy, 3f, wh, 0x5C3A1E);
            p.rect(wx, wy + wh / 2f - 1.5f, ww, 3f, 0x5C3A1E);
            p.rect(wx, wy + wh - 5f, ww, 5f, 0x000000, 0.10f);
            p.redondeado(wx - 9f, wy - 9f, ww + 18f, 6f, 3f, 0xE8CFA0);       // alfeizar
            p.rect(wx - 6f, wy - 6.5f, ww + 12f, 1.2f, 0xFFFFFF, 0.45f);
        }
        // Apliques de pared sobre el mostrador
        for (float lx : new float[]{86f, 222f, 358f}) {
            p.halo(lx, 528f, 62f, 0xFFD98A, 0.34f + 0.04f * (float) Math.sin(t * 1.7f + lx));
            p.redondeado(lx - 9f, 527f, 18f, 11f, 4f, 0xC8963C);
            p.redondeado(lx - 6f, 529f, 12f, 8f, 3f, 0xFFF1C2);
        }
        // Contacto pared-suelo: sombra suave y remate
        p.degradadoAlpha(0, PARED_Y - 24f, W, 24f, 0x24100A, 0f, 0.34f);
        p.rect(0, PARED_Y - 1f, W, 1.5f, 0x3A2008, 0.55f);

        // Franja de interfaz: oscurece el borde inferior para que botones y ayuda se lean bien
        p.degradadoAlpha(0, 0, W, 130f, 0x1A0C04, 0.46f, 0f);

        dibujarPlanta(p, 34f, 140f, t);
        dibujarPlanta(p, 926f, 140f, t);
    }

    private void dibujarPlanta(Pincel p, float x, float y, float t) {
        p.manchaSuave(x, y - 2f, 34f, 9f, 0x1A0C04, 0.45f);
        // maceta con borde
        p.redondeado(x - 13f, y, 26f, 15f, 5f, 0x7A4424);
        p.redondeadoDegradado(x - 12f, y + 1f, 24f, 13f, 4.5f, 0x9A5A32, 0xC9814A, 1f);
        p.redondeado(x - 15f, y + 12f, 30f, 5f, 2.5f, 0xB06D3C);
        for (int i = -2; i <= 2; i++) {
            float s = 15f - Math.abs(i) * 2.2f;
            float sway = (float) Math.sin(t * 1.4f + i) * 1.5f;
            int c = i % 2 == 0 ? 0x44A24B : 0x2F7F3A;
            p.elipse(x + i * 7.5f + sway, y + 19f + s, 6.5f, s, Pincel.mezclarRgb(c, 0x000000, 0.18f));
            p.elipse(x + i * 7.5f + sway, y + 20f + s, 5.2f, s - 1.4f, c);
            p.elipse(x + i * 7.5f + sway - 1.2f, y + 22f + s, 1.4f, s * 0.55f, 0xFFFFFF, 0.14f);
        }
    }

    /** Mostrador largo contra la pared: las dos filas de espera quedan delante. */
    private void dibujarMostrador(Pincel p, float t) {
        float x = MOSTRADOR_X, y = MOSTRADOR_Y, w = MOSTRADOR_W, h = MOSTRADOR_H;
        float base = PARED_Y;                 // el mostrador apoya en el suelo
        float tapaY = y + h - 14f;            // la tapa (superficie) ocupa los 14 px de arriba
        p.sombraSuave(x, base - 2f, w, tapaY - base + 12f, 0.55f);
        // Frente de madera con paneles
        p.redondeado(x, base - 2f, w, tapaY - base + 4f, 4f, 0x3C2210);
        p.imagenCubriendo(juego.madera, x + 2f, base, w - 4f, tapaY - base, 0.5f, 0.5f, 0x8A5B35);
        p.rect(x + 2f, base, w - 4f, tapaY - base, 0x2A1508, 0.40f);
        float pw = (w - 20f) / 4f;
        for (int i = 0; i < 4; i++) {
            float px = x + 10f + i * pw + 4f;
            p.redondeado(px, base + 6f, pw - 8f, tapaY - base - 14f, 4f, 0x24130A, 0.55f);
            p.redondeadoDegradado(px + 1.5f, base + 7.5f, pw - 11f, tapaY - base - 17f, 3f, 0x5A3820, 0x7A4D2C, 0.9f);
        }
        p.degradadoAlpha(x + 2f, base, w - 4f, 14f, 0x000000, 0.35f, 0f);         // contacto con el suelo
        // Tapa de marmol con canto y brillo
        p.redondeado(x - 5f, tapaY - 3f, w + 10f, 18f, 5f, 0x8F6A44);
        p.imagenRepetida(juego.encimeraMarmol, x - 3f, tapaY - 1f, w + 6f, 14f, 0.5f, 0xEFE6D2);
        if (juego.encimeraMarmol == null) p.redondeado(x - 3f, tapaY - 1f, w + 6f, 14f, 4f, 0xEFE6D2);
        p.degradadoAlpha(x - 3f, tapaY + 6f, w + 6f, 7f, 0xFFFFFF, 0f, 0.55f);
        p.rect(x - 3f, tapaY - 1f, w + 6f, 2f, 0x000000, 0.18f);

        // Placa del mostrador (izquierda), caja registradora y campana (derecha)
        p.redondeado(x + 18f, base + 14f, 112f, 22f, 6f, 0x6B4A14);
        p.redondeadoDegradado(x + 19.5f, base + 15.5f, 109f, 19f, 5f, 0xB98A2E, 0xF1CC6A, 1f);
        p.textoCentrado("MOSTRADOR", x + 74.5f, base + 25.5f, 0x3A2708, 0.50f);
        Dibujos.campana(p, x + w - 26f, tapaY + 6f, 18f, 0xD9A441,
                0.95f + 0.05f * (float) Math.sin(t * 2f));
        // caja registradora
        float rx = x + w - 96f, ry = tapaY + 2f;
        p.redondeado(rx, ry, 30f, 12f, 3f, 0x2C3140);
        p.redondeado(rx + 2f, ry + 8f, 26f, 8f, 2f, 0x5E6F8A);
        p.rect(rx + 4f, ry + 10f, 22f, 3f, 0x8EE39B, 0.85f);
    }

    /** Puerta de la cocina: doble hoja con ojos de buey, al hacer clic se entra a su pantalla. */
    private void dibujarCocinaPuerta(Pincel p, Mundo m, float t) {
        Grafo.Nodo n = m.getGrafo().getNodo("cocina");
        if (n == null) return;
        float x = n.x, y = n.y;
        boolean hover = p.ratonDentro(x - 38f, y - 46f, 76f, 86f);
        p.manchaSuave(x, y - 44f, 56f, 11f, 0x1A0C04, 0.5f);
        // felpudo
        p.redondeado(x - 30f, y - 52f, 60f, 12f, 4f, 0x2F2A26);
        p.redondeado(x - 27f, y - 50f, 54f, 8f, 3f, 0x4C4540);
        // luz de la cocina que se cuela por el contorno
        p.halo(x, y - 6f, 66f, 0xFFD58A, 0.20f + (hover ? 0.12f : 0f) + 0.03f * (float) Math.sin(t * 2f));
        // marco
        p.sombraSuave(x - 36f, y - 44f, 72f, 70f, 0.40f);
        p.redondeado(x - 36f, y - 44f, 72f, 70f, 8f, 0x3A2210);
        p.redondeadoDegradado(x - 33f, y - 42f, 66f, 66f, 6f, 0x2A180C, 0x5A3A1E, 1f);
        // dos hojas de madera con chapa de acero y ojo de buey
        for (int lado = 0; lado < 2; lado++) {
            float hx = x - 30f + lado * 30f;
            p.redondeado(hx, y - 40f, 30f, 62f, 4f, 0x6E4426);
            p.redondeadoDegradado(hx + 1.5f, y - 38.5f, 27f, 59f, 3f, 0x7A4A2A, 0xA8703E, 1f);
            p.rect(hx + 1.5f, y - 38.5f, 27f, 9f, 0xB9C0CC);
            p.rect(hx + 1.5f, y - 30f, 27f, 1.2f, 0x6A7282);
            p.circulo(hx + 15f, y + 2f, 10.5f, 0x2E1A0C);
            p.circulo(hx + 15f, y + 2f, 8.6f, 0xFFD58A, 0.55f + 0.08f * (float) Math.sin(t * 2f + lado));
            p.circulo(hx + 12f, y + 5f, 3f, 0xFFFFFF, 0.35f);
        }
        p.rect(x - 0.8f, y - 40f, 1.6f, 62f, 0x2A180C, 0.6f);
        p.circulo(x - 5f, y - 12f, 2.4f, 0xE8E4D8);
        p.circulo(x + 5f, y - 12f, 2.4f, 0xE8E4D8);
        // letrero sobre el marco
        p.sombraSuave(x - 35f, y + 26f, 70f, 16f, 0.35f);
        p.redondeado(x - 35f, y + 26f, 70f, 16f, 6f, 0x24130A);
        p.redondeadoDegradado(x - 33.5f, y + 27.5f, 67f, 13f, 5f, 0x241812, 0x4A3322, 1f);
        p.textoCentrado("COCINA", x, y + 34f, 0xFFD166, 0.48f);
    }

    /** Mesas activas (parte trasera: sombra, sillas y luz), en las posiciones del grafo. */
    private void dibujarMesas(Pincel p, Mundo m, float t) {
        Grafo g = m.getGrafo();
        String actual = m.getNodoActual();
        for (Grafo.Nodo n : g.getNodos()) {
            if (n.tipo != Grafo.Tipo.MESA || !m.mesaActiva(n.id)) continue;
            boolean esActual = n.id.equals(actual);
            float s = esActual ? 1.06f : 1f;
            p.manchaSuave(n.x, n.y - 2f, 76f * s, 38f * s, 0xFFE3A6, 0.20f);                 // luz del techo
            p.manchaSuave(n.x, n.y - 13f * s, 50f * s, 12f * s, 0x1A0C04, 0.46f);             // sombra
            if (esActual) {
                p.manchaSuave(n.x, n.y - 2f, 66f * s, 30f * s, 0xF2B33D, 0.30f + 0.10f * (float) Math.sin(t * 5f));
            }
            // sillas a los lados y respaldo trasero
            for (int lado = -1; lado <= 1; lado += 2) {
                float cx = n.x + lado * 41f * s;
                p.manchaSuave(cx, n.y - 12f * s, 14f * s, 5f * s, 0x1A0C04, 0.40f);
                p.redondeado(cx - 9f * s, n.y - 9f * s, 18f * s, 14f * s, 5f, 0x6F4423);
                p.redondeadoDegradado(cx - 8f * s, n.y - 8f * s, 16f * s, 12f * s, 4.5f, 0x8F5B31, 0xB87942, 1f);
                p.redondeado(cx + lado * 7f * s - 2.5f * s, n.y - 2f * s, 5f * s, 24f * s, 2.5f, 0x4E2F17);
            }
            p.redondeado(n.x - 21f * s, n.y + 12f * s, 42f * s, 26f * s, 9f, 0x4E2F17);
            p.redondeadoDegradado(n.x - 19f * s, n.y + 13f * s, 38f * s, 22f * s, 8f, 0x6A4223, 0x8A5A32, 1f);
        }
    }

    /** Mesas activas (parte delantera): mantel, plato y aviso. Se dibuja encima de los clientes sentados. */
    private void dibujarMesasFrente(Pincel p, Mundo m, float t) {
        Grafo g = m.getGrafo();
        String actual = m.getNodoActual();
        for (Grafo.Nodo n : g.getNodos()) {
            if (n.tipo != Grafo.Tipo.MESA || !m.mesaActiva(n.id)) continue;
            boolean esActual = n.id.equals(actual);
            float s = esActual ? 1.06f : 1f;
            // pata central y base
            p.redondeado(n.x - 5f * s, n.y - 17f * s, 10f * s, 12f * s, 3f, 0x4E2F17);
            // mantel: faldon, tapa y brillo
            p.elipse(n.x, n.y - 5f * s, 32f * s, 13.5f * s, 0x8C2630);
            p.elipse(n.x, n.y, 32f * s, 13.5f * s, 0xF3EBDD);
            p.elipse(n.x, n.y + 0.5f * s, 29f * s, 11.5f * s, 0xD4414B);
            // cuadros del mantel (franjas claras que respetan la elipse)
            for (int k = -3; k <= 3; k++) {
                float fx = k * 7.2f * s;
                float yy = 11f * (float) Math.sqrt(Math.max(0f, 1f - (fx * fx) / (28f * s * 28f * s))) * s;
                if (yy > 1.5f) p.rect(n.x + fx - 1.6f * s, n.y + 0.5f * s - yy, 3.2f * s, yy * 2f, 0xFFFFFF, 0.14f);
            }
            p.elipse(n.x, n.y + 3f * s, 22f * s, 7f * s, 0xFFFFFF, 0.10f);
            // plato, vaso y salero
            p.manchaSuave(n.x, n.y + 1f * s, 17f * s, 6.5f * s, 0x3A0E12, 0.35f);
            p.elipse(n.x, n.y + 2f * s, 13f * s, 5f * s, 0xF8F5EC);
            p.elipse(n.x, n.y + 2.6f * s, 9f * s, 3.3f * s, 0xE2DED2);
            // Si el cliente ya recibio su pedido, el plato servido queda sobre la mesa mientras come.
            Cliente comiendo = m.getClienteComiendo(n.id);
            if (comiendo != null) dibujarPlatoEnMesa(p, comiendo, n.x, n.y, s);
            p.circulo(n.x + 20f * s, n.y + 4f * s, 3.2f * s, 0xBFE3F2, 0.85f);
            p.circulo(n.x - 20f * s, n.y + 3f * s, 2.4f * s, 0xE8E4D8);

            // Etiqueta de la mesa (placa) y barra de paciencia del cliente que espera
            Cliente c = m.getClienteMesa(n.id);
            boolean aviso = c != null;
            if (c == null && n.id.equals(m.getMesaEnAtencion())) c = m.getEnAtencion();
            if (c != null) {
                Dibujos.barra(p, n.x - 17f, n.y - 25f * s, 34f, 4f, c.fraccionPaciencia());
            }
            float ly = n.y - 34f * s;
            float lw = p.anchoTexto(n.nombre, 0.46f) + 14f;
            p.redondeado(n.x - lw / 2f, ly - 7f, lw, 14f, 6f, 0x241812, 0.82f);
            p.textoCentrado(n.nombre, n.x, ly, esActual ? 0xFFD166 : 0xE0CFA8, 0.46f);
            if (aviso) {
                // globito "PEDIDO" a la derecha de la cabeza del cliente
                float mx = n.x + 24f, my = n.y + 8f + 3.6f * CLIENTE_MESA_S;
                p.sombraSuave(mx, my, 46f, 14f, 0.30f);
                p.redondeado(mx, my, 46f, 14f, 6f, 0x24130A);
                p.redondeadoDegradado(mx + 1f, my + 1f, 44f, 12f, 5f, 0xC98A12, 0xFFD36B, 1f);
                p.rectRotado(mx + 6f, my + 1f, 6f, 6f, 45f, 0xC98A12, 1f);
                p.textoCentrado("PEDIDO", mx + 23f, my + 7f, 0x3A2708, 0.40f);
            }
        }
    }

    /** Plato que el cliente recibio, en pequeño sobre el plato de la mesa (x, y = centro del mantel). */
    private void dibujarPlatoEnMesa(Pincel p, Cliente c, float x, float y, float s) {
        TipoPlato tipo = c.getTipoPlato();
        if (tipo == TipoPlato.PIZZA) {          // vista de arriba: plana, centrada en el plato
            Dibujos.plato(p, tipo, x, y - 3f * s, 34f * s, 13f * s, c.getReceta());
        } else if (tipo == TipoPlato.HOTDOG) {  // de lado, un poco mas bajo
            Dibujos.plato(p, tipo, x, y - 2f * s, 32f * s, 14f * s, c.getReceta());
        } else {                                // hamburguesa apilada
            Dibujos.plato(p, tipo, x, y, 27f * s, 18f * s, c.getReceta());
        }
    }

    /** Dos filas independientes delante del mostrador: comunes abajo y VIP arriba. */
    private void dibujarCola(Pincel p, Mundo m, float t) {
        List<Cliente> cola = m.getCola();
        List<Cliente> vips = m.getColaVIP();
        List<Cliente> comunes = m.getColaComun();
        Cliente siguiente = cola.isEmpty() ? null : cola.get(0);

        // Alfombras de cada carril: azul pizarra para los comunes y roja con soga y postes para los VIP.
        dibujarAlfombra(p, 34f, COLA_COMUN_Y - 46f, 316f, 76f, 0x3E5E6E, 0xE8D9B0);
        dibujarAlfombra(p, 34f, COLA_VIP_Y - 40f, 316f, 70f, 0x8E2434, 0xF2C14E);
        dibujarSogaVIP(p, COLA_VIP_Y + 30f, t);

        // Letreros a la derecha de cada fila para no invadir el mostrador.
        letreroCarril(p, 356f, COLA_COMUN_Y, "COMUNES", 0x7FA6B8, 0xE4EEF2, 0.42f);
        letreroCarril(p, 356f, COLA_VIP_Y, "VIP", 0xD9A441, 0xFFE08A, 0.50f);

        dibujarFilaEspera(p, comunes, COLA_COMUN_Y, COLA_S_COMUN, siguiente, t, false);
        dibujarFilaEspera(p, vips, COLA_VIP_Y, COLA_S_VIP, siguiente, t, true);

        if (comunes.isEmpty() && vips.isEmpty()) {
            float tw = p.anchoTexto("Sin clientes en espera", 0.56f) + 24f;
            p.redondeado(192f - tw / 2f, COLA_COMUN_Y - 17f, tw, 18f, 8f, 0x120B06, 0.55f);
            p.textoCentrado("Sin clientes en espera", 192f, COLA_COMUN_Y - 8f, 0xF0D9AE, 0.56f);
        }
    }

    private void dibujarAlfombra(Pincel p, float x, float y, float w, float h, int color, int cenefa) {
        p.sombraSuave(x, y, w, h, 0.35f);
        p.redondeado(x, y, w, h, 8f, Pincel.mezclarRgb(color, 0x000000, 0.45f));
        p.redondeadoDegradado(x + 2f, y + 2f, w - 4f, h - 4f, 7f,
                Pincel.mezclarRgb(color, 0x000000, 0.14f), Pincel.mezclarRgb(color, 0xFFFFFF, 0.10f), 1f);
        // cenefa interior y rombos
        p.redondeado(x + 7f, y + 7f, w - 14f, h - 14f, 5f, cenefa, 0.28f);
        p.redondeado(x + 8.5f, y + 8.5f, w - 17f, h - 17f, 4f, color, 1f);
        p.redondeadoDegradado(x + 8.5f, y + 8.5f, w - 17f, h - 17f, 4f,
                Pincel.mezclarRgb(color, 0x000000, 0.16f), Pincel.mezclarRgb(color, 0xFFFFFF, 0.06f), 1f);
        for (float rx = x + 22f; rx < x + w - 14f; rx += 24f) {
            p.rectRotado(rx, y + 4.5f, 4.5f, 4.5f, 45f, cenefa, 0.55f);
            p.rectRotado(rx, y + h - 4.5f, 4.5f, 4.5f, 45f, cenefa, 0.55f);
        }
    }

    /** Postes dorados y una soga roja entre ellos, en el borde trasero del carril VIP. */
    private void dibujarSogaVIP(Pincel p, float yTop, float t) {
        float x0 = 40f, x1 = 344f;
        int n = 26;
        for (int i = 0; i <= n; i++) {
            float f = i / (float) n;
            float sag = 7f * (float) Math.sin(Math.PI * f);
            p.circulo(x0 + (x1 - x0) * f, yTop - 1f - sag, 1.7f, 0x6E1420);
        }
        for (float px : new float[]{x0, x1}) {
            p.manchaSuave(px, yTop - 62f, 9f, 3f, 0x1A0C04, 0.5f);
            p.rect(px - 1.5f, yTop - 60f, 3f, 60f, 0xB88A2A);
            p.rect(px - 0.5f, yTop - 60f, 1f, 60f, 0xFFE9A0, 0.6f);
            p.elipse(px, yTop - 62f, 5.5f, 2.6f, 0xB88A2A);
            p.circulo(px, yTop + 1f, 3.4f, 0xE9C15A);
            p.circulo(px - 0.8f, yTop + 1.8f, 1.2f, 0xFFFFFF, 0.6f);
        }
    }

    private void letreroCarril(Pincel p, float x, float yCentro, String texto, int acento, int colorTexto, float escala) {
        float w = 64f, h = 22f;
        p.sombraSuave(x, yCentro - h / 2f, w, h, 0.35f);
        p.redondeado(x, yCentro - h / 2f, w, h, 7f, 0x1A120C);
        p.redondeadoDegradado(x + 1f, yCentro - h / 2f + 1f, w - 2f, h - 2f, 6f, 0x241812, 0x3E2C20, 1f);
        p.redondeado(x + 5f, yCentro - 5f, 3f, 10f, 1.5f, acento);
        p.textoCentrado(texto, x + w / 2f + 3f, yCentro, colorTexto, escala);
    }

    private void dibujarFilaEspera(Pincel p, List<Cliente> clientes, float y, float s,
                                   Cliente siguiente, float t, boolean vip) {
        int n = Math.min(clientes.size(), COLA_X.length);
        for (int i = 0; i < n; i++) {
            Cliente c = clientes.get(i);
            float x = COLA_X[i];
            float pac = c.fraccionPaciencia();
            float bob = (float) Math.sin(t * 3f + i * 0.9f) * 1.0f;
            boolean esSiguiente = siguiente != null && siguiente.getNumero() == c.getNumero();
            p.manchaSuave(x, y - 3.1f * s - 3f, 22f, 6f, 0x0A0402, 0.38f);
            if (esSiguiente) p.halo(x, y, 26f, 0xFFC24A, 0.30f + 0.08f * (float) Math.sin(t * 5f));
            if (pac < 0.25f) p.halo(x, y, 28f, 0xFF6B6B, 0.36f);

            Dibujos.cliente(p, x, y + bob, s, c.getAspecto(), pac);
            if (vip) Dibujos.coronaVIP(p, x, y + bob + 2.6f * s, s, c.getNivel());

            Dibujos.barra(p, x - 16f, y - 3.1f * s - 8f, 32f, 4f, pac);
        }
    }

    /** Clientes sentados en las mesas activas, con paciencia, corona y aviso de pedido. */
    private void dibujarClientesMesa(Pincel p, Mundo m, float t) {
        for (Map.Entry<String, Cliente> e : m.getClientesMesa().entrySet()) {
            Grafo.Nodo n = m.getGrafo().getNodo(e.getKey());
            if (n == null || !m.mesaActiva(n.id)) continue;
            float bob = (float) Math.sin(t * 2.6f + n.x * 0.01f) * 1.2f;
            // Si ya recibio su pedido, sigue sentado comiendo (contento, sin alerta de paciencia).
            dibujarClienteEnMesa(p, e.getValue(), n.x, n.y + 8f + bob, t, false, m.mesaEnDespedida(e.getKey()));
        }
    }

    /** Cliente en atencion: en su mesa si viene de una, si no en el mostrador. */
    private void dibujarClienteAtendido(Pincel p, Mundo m, float t) {
        Cliente c = m.getEnAtencion();
        if (c == null) return;
        float bob = (float) Math.sin(t * 2.6f) * 1.2f;
        float[] pos = posClienteAtendido(m, t);
        dibujarClienteEnMesa(p, c, pos[0], pos[1] + bob, t, m.getMesaEnAtencion() == null, false);
    }

    /** Cuerpo del cliente. La barra de paciencia y el aviso de las mesas los pinta dibujarMesasFrente (encima del mantel). */
    private void dibujarClienteEnMesa(Pincel p, Cliente c, float x, float yPies, float t,
                                      boolean enMostrador, boolean comiendo) {
        // Comiendo: la paciencia ya no importa, asi que se muestra de buen animo y sin halo rojo.
        float pac = comiendo ? 1f : c.fraccionPaciencia();
        p.halo(x, yPies + 30f, 34f, pac < 0.25f ? 0xFF6B6B : 0xFFC24A, 0.26f);
        if (enMostrador) p.manchaSuave(x, yPies - 1f, 26f, 6.5f, 0x0A0402, 0.40f);
        Dibujos.clienteCompleto(p, x, yPies, CLIENTE_MESA_S, c.getAspecto(), pac);
        if (c.esVIP()) {
            Dibujos.coronaVIP(p, x, yPies + 6.7f * CLIENTE_MESA_S, CLIENTE_MESA_S, c.getNivel());
        }
        if (enMostrador) Dibujos.barra(p, x - 17f, yPies - 11f, 34f, 4f, pac);
    }

    /** Posicion (x, yPies) del cliente en atencion. */
    private float[] posClienteAtendido(Mundo m, float t) {
        String mesa = m.getMesaEnAtencion();
        if (mesa != null) {
            Grafo.Nodo n = m.getGrafo().getNodo(mesa);
            if (n != null) return new float[]{n.x, n.y + 8f};
        }
        // Cliente de mostrador: a la derecha del chef, delante del mostrador.
        return new float[]{MOSTRADOR_X + MOSTRADOR_W - 60f, MOSTRADOR_Y - 22f};
    }

    /** El globo de la comanda aparece al lado del cliente atendido. */
    private float[] posBurbuja(Mundo m, float t) {
        if (m.getMesaEnAtencion() == null) return new float[]{BURBUJA_X, BURBUJA_Y};
        float[] pos = posClienteAtendido(m, t);
        float x = Math.max(24f, Math.min(FoodFlowGame.ANCHO - BURBUJA_W - 24f,
                pos[0] - BURBUJA_W / 2f));
        float y = Math.max(210f, Math.min(496f - BURBUJA_H, pos[1] + 56f));
        return new float[]{x, y};
    }

    private float[] posChef(Mundo m) {
        Grafo g = m.getGrafo();
        if (m.estaViajando()) {
            Grafo.Nodo o = g.getNodo(m.getNodoOrigenViaje());
            Grafo.Nodo d = g.getNodo(m.getNodoDestinoViaje());
            if (o != null && d != null) {
                float p = m.getProgresoViaje();
                float s = p * p * (3f - 2f * p);   // suavizado del caminado
                return new float[]{o.x + (d.x - o.x) * s, o.y + (d.y - o.y) * s + 8f};
            }
        }
        Grafo.Nodo n = g.getNodo(m.getNodoActual());
        if (n == null) return new float[]{480f, 340f};
        if (n.tipo == Grafo.Tipo.MESA) {
            // El chef se coloca al lado de la mesa para no tapar al cliente.
            return new float[]{n.x - 40f, n.y + 8f};
        }
        float yOff = n.tipo == Grafo.Tipo.MOSTRADOR || n.tipo == Grafo.Tipo.COCINA ? -8f : 8f;
        return new float[]{n.x, n.y + yOff};
    }

    /** Chef del jugador: camina entre nodos del restaurante. */
    private void dibujarChef(Pincel p, Mundo m, float t) {
        float[] pos = posChef(m);
        boolean caminando = m.estaViajando();
        float bob = (float) Math.sin(t * (caminando ? 11f : 2.4f)) * (caminando ? 2.0f : 0.8f);
        float x = pos[0], y = pos[1] + bob;
        Dibujos.cocinero(p, x, y, CHEF_S, m.getEnAtencion() != null && !caminando, animServir);
        // Etiqueta dorada con puntita, sobre el gorro
        float etiquetaY = y + CHEF_S * 5.9f + 9f;
        p.rectRotado(x, etiquetaY - 7.5f, 7f, 7f, 45f, 0xC98A12, 1f);
        p.sombraSuave(x - 18f, etiquetaY - 8f, 36f, 16f, 0.35f);
        p.redondeado(x - 18f, etiquetaY - 8f, 36f, 16f, 7f, 0x24130A);
        p.redondeadoDegradado(x - 17f, etiquetaY - 7f, 34f, 14f, 6f, 0xC98A12, 0xFFD36B, 1f);
        p.textoCentrado("TU", x, etiquetaY, 0x3A2708, 0.52f);
        if (caminando) {
            String seg = (int) Math.ceil(m.getTiempoViajeRestante()) + "s";
            p.textoCentradoContorno(seg, x, y - 12f, 0xFFD166, 0.55f, 0x1A120C);
        }
    }


    /** Boton unificado (tomar o entregar) y boton del recetario. */
    private void dibujarBotonesLocal(Pincel p, Mundo m) {
        boolean listo = m.isPlatoListo();
        boolean puedeEntregar = listo && m.enDestinoEntrega();
        boolean puedeTomar = puedeTomarPedido(m);
        String texto = listo ? "ENTREGAR" : "TOMAR PEDIDO";
        boolean activo = listo ? puedeEntregar : puedeTomar;
        int color = listo ? 0x6BCB77 : 0xF2B33D;
        p.boton(texto, TOMAR_X, TOMAR_Y, TOMAR_W, TOMAR_H, color, activo, activo);
        // Cancelar solo se activa cuando el plato esta listo y el chef esta frente al cliente,
        // igual que el boton de entregar.
        p.boton("CANCELAR", CANCELAR_X, CANCELAR_Y, CANCELAR_W, CANCELAR_H,
                0xD9534F, puedeEntregar, puedeEntregar);

        String pista;
        if (listo) {
            pista = puedeEntregar ? "Cliente enfrente: pulsa para entregar"
                    : "Lleva el plato a " + m.nombreNodo(m.getDestinoEntrega());
        } else if (m.getEnAtencion() != null) {
            pista = "Pedido en curso";
        } else if (puedeTomar) {
            pista = m.getClienteMesa(m.getNodoActual()) != null
                    ? "Cliente en esta mesa" : "Siguiente de la cola";
        } else if (!m.getCola().isEmpty() && !"mostrador".equals(m.getNodoActual())) {
            pista = "Ve al mostrador para atender la cola";
        } else {
            pista = "Sin clientes";
        }
        etiquetaAyuda(p, pista, TOMAR_X + TOMAR_W / 2f, TOMAR_Y - 14f, 0.50f);

        p.boton("RECETAS", RECETAS_X, RECETAS_Y, RECETAS_W, RECETAS_H, 0xB69CF2, true, false);
        etiquetaAyuda(p, "R", RECETAS_X + RECETAS_W / 2f, RECETAS_Y - 14f, 0.50f);

        String ayuda = listo
                ? "ESPACIO entregar   \u2022   clic para caminar   \u2022   P pausa"
                : "ESPACIO tomar pedido   \u2022   clic para caminar   \u2022   P pausa";
        etiquetaAyuda(p, ayuda, 774f, 28f, 0.52f);
    }

    /** Texto de ayuda sobre una pastilla oscura translucida, legible sobre cualquier fondo. */
    private void etiquetaAyuda(Pincel p, String texto, float cx, float cy, float escala) {
        float w = p.anchoTexto(texto, escala) + 20f;
        p.redondeado(cx - w / 2f, cy - 8f, w, 16f, 8f, 0x120B06, 0.62f);
        p.textoCentrado(texto, cx, cy, 0xF0D9AE, escala);
    }

    /** Globo con la receta del cliente al que se esta atendiendo. */
    private void dibujarPedido(Pincel p, Cliente c, float x, float y, boolean listo) {
        float pop = Math.min(1f, animBurbuja * 4.5f);
        float w = BURBUJA_W, h = BURBUJA_H;
        float yy = y + (1f - pop) * 10f;
        float pac = c.fraccionPaciencia();
        int borde = c.esVIP() ? c.getNivel().colorGlobo : (pac < 0.25f ? 0xFF6B6B : 0xFFC24A);

        p.panel(x, yy, w, h, 16, 0xFFF7E6, borde, 0.98f);
        p.texto("PEDIDO #" + c.getNumero(), x + 16, yy + h - 14, 0x8A6A42, 0.52f);
        if (c.esVIP()) {
            String vipTexto = c.getNivel().etiqueta;
            float vw = p.anchoTexto(vipTexto, 0.5f) + 14;
            p.redondeado(x + 14, yy + h - 40, vw, 15, 6, c.getNivel().colorGlobo, 1f);
            p.textoCentrado(vipTexto, x + 14 + vw / 2f, yy + h - 32, 0x1A120C, 0.48f);
        }
        String tipo = c.getTipoPlato().getEtiqueta().toUpperCase();
        float tw = p.anchoTexto(tipo, 0.48f) + 16;
        p.redondeado(x + w - 16 - tw, yy + h - 26, tw, 14, 6, 0xF2B33D, 1f);
        p.textoCentrado(tipo, x + w - 16 - tw / 2f, yy + h - 19, 0x3A2708, 0.46f);
        p.titulo(c.getNombreReceta(), x + 16, yy + h - 47, 0x3A2708, 0.80f);
        Dibujos.plato(p, c.getTipoPlato(), x + w / 2f, yy + 24, 58, 32, c.getReceta());
        Dibujos.corazon(p, x + 20, yy + 11, 5f, pac < 0.25f ? 0xFF6B6B : 0xE5484D, 1f);
        Dibujos.barra(p, x + 32, yy + 8, 140, 6, pac);
        if (listo) {
            p.redondeado(x + w - 70, yy + 6, 58, 16, 6, 0x6BCB77, 1f);
            p.textoCentrado("LISTO", x + w - 41, yy + 17, 0x10220F, 0.46f);
        } else {
            String paga = "PAGA $" + c.pagoBase();
            p.texto(paga, x + w - 16 - p.anchoTexto(paga, 0.5f), yy + 13, 0x8A6A42, 0.5f);
        }
    }

    /** Luz de las ventanas sobre el suelo y oscurecimiento de las esquinas. */
    private void dibujarLuces(Pincel p, float t) {
        float[] vx = {495f, 625f, 755f, 885f};
        for (float cx : vx) {
            float a = 0.11f + 0.02f * (float) Math.sin(t * 0.8f + cx);
            p.haz(cx - 44f, cx + 44f, PARED_Y + 14f, cx - 170f, cx - 30f, 120f, 0xFFE9B0, a, 0f);
        }
        p.vineta(FoodFlowGame.ANCHO, FoodFlowGame.ALTO, 0.55f);
    }

    private void pildoraHud(Pincel p, float x, float y, float w, float h) {
        p.redondeado(x, y - 1f, w, h + 2f, (h + 2f) / 2f, 0x05060A, 0.55f);
        p.redondeadoDegradado(x + 1f, y, w - 2f, h, h / 2f, 0x161A2B, 0x242A42, 0.92f);
    }

    private void dibujarHud(Pincel p, Mundo m, float t) {
        final float W = FoodFlowGame.ANCHO;
        p.degradadoAlpha(0, HUD_Y - 20f, W, 20f, 0x000000, 0f, 0.40f);       // sombra sobre la escena
        p.degradado(0, HUD_Y, W, 52, 0x0F121C, 0x282D47);
        p.rect(0, HUD_Y + 50f, W, 2f, 0xFFFFFF, 0.05f);
        p.rect(0, HUD_Y, W, 2.5f, 0xF2B33D, 0.9f);

        // Dia
        p.sombraSuave(16, 559, 92, 30, 0.35f);
        p.redondeado(16, 558, 92, 31, 10, 0x7A4E08);
        p.redondeadoDegradado(16, 560, 92, 29, 10, 0xD99A1B, 0xFFD36B, 1f);
        p.tituloCentrado("DIA " + m.getDia(), 62, 575, 0x3A2708, 0.85f);

        // Monedas
        pildoraHud(p, 120, 560, 130, 28);
        Dibujos.moneda(p, 138, 574, 12);
        p.titulo("$" + m.getMonedas(), 157, 582, 0xFFD166, 1.0f);

        // Vidas
        pildoraHud(p, 258, 560, 144, 28);
        if (m.getVidas() <= 2) {
            p.halo(330, 574, 80, 0xFF6B6B, 0.30f + 0.20f * (float) Math.sin(t * 5f));
        }
        for (int i = 0; i < Mundo.VIDAS_INICIALES; i++) {
            int color = i < m.getVidas() ? 0xFF6B6B : 0x3A3E50;
            Dibujos.corazon(p, 277 + i * 25, 574, 10.5f, color, 1f);
        }

        // Tiempo del dia
        pildoraHud(p, 412, 560, 316, 28);
        Dibujos.reloj(p, 430, 574, 11, 0xBFD7FF, 0x191C2B);
        float fracTiempo = Math.max(0f, Math.min(1f, m.getTiempoDia() / Mundo.DURACION_DIA));
        Dibujos.barra(p, 450, 568, 200, 12, m.getTiempoDia() > 0 ? fracTiempo : 0f);
        if (m.getTiempoDia() > 0) {
            p.tituloCentrado((int) Math.ceil(m.getTiempoDia()) + " s", 692, 574, 0xFFF3D6, 0.80f);
        } else {
            p.textoCentrado("Ultimos clientes", 692, 574, 0x8EE39B, 0.62f);
        }

        // Cola y pausa
        pildoraHud(p, 786, 560, 98, 28);
        p.textoCentrado("COLA " + m.getCola().size() + "/" + Mundo.CAPACIDAD_COLA, 835, 574,
                0xFFD166, 0.56f);
        p.tecla("P", 920, 574);
    }

    /** Contador de mesas libres y las que pasan a libre (cliente terminando de comer),
     *  similar al contador "Cola: n/10". Usa operaciones de conjunto (diferencia) sobre
     *  los estados de las mesas: ocupadas, atendiendo y comiendo. */
    private void dibujarMesasLibres(Pincel p, Mundo m) {
        Set<String> libres = m.getMesasLibres();
        int totalMesas = m.getNumMesas();
        int liberando = m.getMesasLiberando().size();

        float cx = LIBRES_X + LIBRES_W / 2f;
        pildoraHud(p, LIBRES_X, LIBRES_Y, LIBRES_W, LIBRES_H);
        p.textoCentrado("LIBRES " + libres.size() + "/" + totalMesas, cx, LIBRES_Y + 13f, 0xFFD166, 0.56f);
        if (liberando > 0) {
            p.textoCentrado("Liberando " + liberando, cx, LIBRES_Y + LIBRES_H + 10f, 0xBFD7FF, 0.44f);
        }
    }

    // Contador de mesas libres y las que pasan a libre (similar al "Cola: n/10" del HUD).
    // Alineado con la fila de botones del local (TOMAR / CANCELAR / RECETAS, en Y=44).
    private static final float LIBRES_X = 790f, LIBRES_Y = 44f, LIBRES_W = 150f, LIBRES_H = 26f;

    /** Panel lateral con las misiones del dia y su progreso. */
    /**
     * Dibuja las misiones del dia con su progreso.
     * Si conPanel es true pinta su propio panel (vista de juego); si es false
     * pinta solo las filas dentro de un panel ya existente (menú de pausa), para
     * no recargar la vista durante la jugabilidad.
     */
    private void dibujarMisiones(Pincel p, Mundo m, float x, float y, float w, float h, boolean conPanel) {
        List<Mision> activas = m.getMisiones().getActivas();
        if (activas.isEmpty()) return;
        float fy;
        if (conPanel) {
            p.sombraSuave(x + 2f, y - 2f, w, h, 0.35f);
            p.redondeado(x, y, w, h, 8f, 0x120B06, 0.78f);
            p.redondeadoDegradado(x + 1f, y + 1f, w - 2f, h - 2f, 7f, 0x1A1624, 0x242A42, 0.96f);
            p.texto("MISIONES DEL DIA", x + 10, y + 16, 0xFFD166, 0.56f);
            p.rect(x + 10, y + 22, w - 20, 1, 0x3E4560, 0.35f);
            fy = y + 32f;
        } else {
            p.texto("MISIONES DEL DIA", x + 10, y + 12, 0xFFD166, 0.56f);
            p.rect(x + 10, y + 18, w - 20, 1, 0x3E4560, 0.35f);
            fy = y + 28f;
        }
        float row = Math.min(26f, (h - 34f) / Math.max(1, activas.size()));
        for (int i = 0; i < activas.size() && fy + 12f < y + h - 6f; i++) {
            Mision mision = activas.get(i);
            boolean hecha = mision.isCompletada();
            int dot = hecha ? 0x8EE39B : (mision.esObligatoria() ? 0xFF6B6B : 0xB69CF2);
            p.circulo(x + 10, fy + 5f, 3.5f, dot, 1f);
            p.texto(mision.getNombre(), x + 18, fy + 13f, hecha ? 0xB9BED0 : 0xE8E2D2, 0.44f);
            float bw = w - 62f;
            p.redondeado(x + 18, fy + 20f, bw, 5f, 2.5f, 0x3A3E50, 0.9f);
            float lleno = bw * mision.getFraccion();
            p.redondeado(x + 18, fy + 20f, Math.max(0f, lleno), 5f, 2.5f,
                    hecha ? 0x8EE39B : 0xFFD166, 1f);
            p.textoCentrado((int) (mision.getFraccion() * 100f) + "%",
                    x + 18 + bw / 2f, fy + 27f, 0x9AA0B4, 0.38f);
            if (hecha) {
                p.texto("+$" + mision.getBonoMonedas(), x + w - 30f, fy + 13f, 0x8EE39B, 0.46f);
            }
            fy += row;
        }
    }

    // ================================================================= VISTA COCINA

    /** Cocina propia, a pantalla completa: solo el plato (con su receta) y los ingredientes. */
    private void dibujarCocina(Pincel p, Mundo m, float t) {
        final float W = FoodFlowGame.ANCHO, H = FoodFlowGame.ALTO;
        // Mantener actualizada la ventana de ingredientes incluso si se vuelve del recetario
        // sin pasar por el restaurante (ahi es donde se repobla 'visibles').
        actualizarVisibles(m);
        // Pared de azulejos, oscurecida para que el panel destaque
        p.imagenRepetida(juego.azulejoCocina, 0, 0, W, H, 0.85f, 0xDCDCD4);
        if (juego.azulejoCocina == null) p.degradado(0, 0, W, H, 0x4A3527, 0x6A4D38);
        p.rect(0, 0, W, H, 0x1C1410, 0.50f);
        p.halo(480, 566, 420, 0xFFD58A, 0.26f);        // luz calida desde arriba
        // Encimera de acero detras de los ingredientes
        p.imagenRepetida(juego.aceroCepillado, 0, 0, W, 174f, 1f, 0xA9B0BA);
        if (juego.aceroCepillado == null) p.rect(0, 0, W, 174f, 0x6A7080);
        p.rect(0, 0, W, 174f, 0x14161F, 0.56f);
        p.degradadoAlpha(0, 0, W, 174f, 0x000000, 0.35f, 0f);
        p.degradadoAlpha(0, 174f, W, 30f, 0x000000, 0.50f, 0f);                   // sombra sobre los azulejos
        p.rect(0, 171f, W, 4f, 0xD5DAE3, 0.50f);                                  // canto metalico
        p.rect(0, 171f, W, 1.2f, 0xFFFFFF, 0.45f);
        p.vineta(W, H, 0.50f);

        // Cabecera
        p.degradadoAlpha(0, 544f, W, 22f, 0x000000, 0f, 0.35f);
        p.degradado(0, 566f, W, 34f, 0x0F121C, 0x282D47);
        p.rect(0, 566f, W, 2.5f, 0xF2B33D, 0.9f);
        p.tituloCentrado("COCINA", 160f, 584f, 0xFFD166, 1.05f);
        String estado = "DIA " + m.getDia() + "   \u2022   "
                + (m.getTiempoDia() > 0 ? (int) Math.ceil(m.getTiempoDia()) + " s" : "Ultimos clientes");
        p.textoCentrado(estado, 740f, 584f, 0xFFF3D6, 0.70f);

        dibujarPanelPlato(p, m, t);

        // Despensa (siempre visible al llegar a la cocina).
        p.redondeado(20f, 176f, 920f, 30f, 9f, 0x0B0D13, 0.70f);
        p.rect(32f, 205f, 896f, 1f, 0xF2B33D, 0.30f);
        p.texto("INGREDIENTES DISPONIBLES", 30f, PAG_Y + 4f, 0xE6D2A8, 0.56f);
        String cuenta = m.getDespensa().getTamano() + "/" + Catalogo.TODOS.size();
        p.texto(cuenta, 928f - p.anchoTexto(cuenta, 0.56f), PAG_Y + 4f, 0xE6D2A8, 0.56f);
        int pags = paginas(m);
        if (pags > 1) {
            String pagina = "PAG " + (paginaIngredientes + 1) + "/" + pags;
            p.texto(pagina, 806f - p.anchoTexto(pagina, 0.52f), PAG_Y + 4f, 0xB4BACD, 0.52f);
            dibujarFlechaPagina(p, PAG_IZQ_X, false, paginaIngredientes > 0);
            dibujarFlechaPagina(p, PAG_DER_X, true, paginaIngredientes + 1 < pags);
        }

        List<Ingrediente> plato = m.getPlato();
        boolean hayPedido = m.getEnAtencion() != null;
        boolean puedeAgregar = hayPedido && !m.isPlatoListo()
                && plato.size() < Mundo.MAX_PLATO && m.getMensaje().isEmpty();
        p.redondeado(14f, 58f, 932f, 112f, 18f, 0x0E0C12, 0.50f);
        for (int i = 0; i < visibles.size(); i++) {
            Dibujos.botonIngrediente(p, visibles.get(i).getNombre(), bx(i), by(i), BW, BH,
                    visibles.get(i), puedeAgregar, etiquetaTecla(i));
        }
        if (!hayPedido) {
            p.textoCentradoSombra("Toma un pedido en el mostrador o en una mesa para poder cocinar",
                    480f, 116f, 0xF0D9AE, 0.62f);
        }

        boolean completo = m.puedeMarcarPlatoListo();
        boolean yaListo = m.isPlatoListo();
        botonAccion(p, ACCION_X[0], AY, AW, AH, "DESHACER", "BORRAR", 0xF2994A,
                !plato.isEmpty() && !yaListo, 1, false);
        botonAccion(p, ACCION_X[1], AY, AW, AH, "RECETAS", "R", 0xB69CF2, true, 2, false);
        botonAccion(p, ACCION_X[2], AY, AW, AH, yaListo ? "LLEVAR" : "LISTO", "ENTER",
                0x6BCB77, completo || yaListo, yaListo ? 4 : 3, completo);
        botonAccion(p, ACCION_X[3], AY, AW, AH, "SALIR", "CLIC", 0xC98A55, true, 4, false);
    }

    /** Plato en construccion: dibujo, receta pedida y estado de "Listo". */
    private void dibujarPanelPlato(Pincel p, Mundo m, float t) {
        float x = PANEL_X, y = PANEL_Y, w = PANEL_W, h = PANEL_H;
        boolean completo = m.puedeMarcarPlatoListo();
        boolean listo = m.isPlatoListo();
        int borde = listo ? 0x6BCB77 : completo ? 0xF2B33D : 0x596080;
        p.panel(x, y, w, h, 16, 0x1C1820, borde, 0.97f);
        p.tituloCentrado("TU PLATO", x + w / 2f, y + h - 20f, 0xFFD166, 0.78f);

        Cliente c = m.getEnAtencion();
        if (c == null) {
            p.tituloCentrado("Sin pedido activo", x + w / 2f, y + h / 2f + 14f, 0xC9CEDE, 1.0f);
            p.textoCentrado("Toma un pedido en el mostrador o en una mesa", x + w / 2f,
                    y + h / 2f - 14f, 0xA9AFC4, 0.64f);
            return;
        }

        List<Ingrediente> plato = m.getPlato();
        List<Ingrediente> receta = c.getReceta();
        int total = receta.size();

        // Pedido y receta integrados en el mismo panel, sin comanda aparte.
        p.texto("PEDIDO #" + c.getNumero(), x + 22f, y + h - 48f, 0xB9BED0, 0.56f);
        if (c.esVIP()) {
            String etiqueta = c.getNivel().etiqueta;
            float vw = p.anchoTexto(etiqueta, 0.48f) + 14f;
            p.redondeado(x + 128f, y + h - 60f, vw, 15f, 6f, c.getNivel().colorGlobo, 1f);
            p.textoCentrado(etiqueta, x + 128f + vw / 2f, y + h - 52f, 0x1A120C, 0.46f);
        }
        p.titulo(c.getNombreReceta(), x + 22f, y + h - 70f, 0xFFF3D6, 0.95f);
        int chip = completo ? 0x6BCB77 : 0xF2B33D;
        p.redondeado(x + w - 78f, y + h - 52f, 56f, 20f, 8f, Pincel.mezclarRgb(chip, 0x000000, 0.4f));
        p.redondeadoDegradado(x + w - 78f, y + h - 51f, 56f, 19f, 8f, chip, Pincel.mezclarRgb(chip, 0xFFFFFF, 0.3f), 1f);
        p.textoCentrado(plato.size() + "/" + total, x + w - 50f, y + h - 42f, 0x3A2708, 0.56f);

        // Plato a la izquierda; la receta se marca a la derecha.
        float px = x + 190f, py = y + 118f;
        if (plato.isEmpty()) {
            p.manchaSuave(px, py - 4f, 112f, 24f, 0x000000, 0.55f);
            p.elipse(px, py, 94f, 17f, 0xE8E4D8, 1f);
            p.elipse(px, py + 2f, 72f, 11f, 0xF6F3EA, 1f);
            p.textoCentrado("Agrega ingredientes con 1-9, 0, Q, E", px, y + 76f, 0xB9BED0, 0.58f);
            p.textoCentrado("Sigue el orden de la receta", px, y + 58f, 0x9AA0B4, 0.52f);
        } else {
            p.manchaSuave(px, py - 4f, 124f, 26f, 0x000000, 0.55f);
            Dibujos.plato(p, c.getTipoPlato(), px, py, 240f, 112f, plato);
            Ingrediente ultimo = plato.get(plato.size() - 1);
            p.textoCentrado("Ultimo: " + ultimo.getNombre(), px, y + 82f, 0xB9BED0, 0.56f);
        }

        p.texto("RECETA", x + 430f, y + h - 48f, 0xB9BED0, 0.52f);
        float fila = y + h - 78f;
        for (int i = 0; i < receta.size() && i < 8; i++) {
            Ingrediente ing = receta.get(i);
            boolean hecho = i < plato.size() && plato.get(i) == ing;
            boolean mal = i < plato.size() && plato.get(i) != ing;
            int fondo = hecho ? 0xD8EAD2 : mal ? 0xF0C0C0 : 0x2A2632;
            p.redondeado(x + 430f, fila - 13f, 440f, 18f, 6f, fondo, hecho || mal ? 0.95f : 0.80f);
            p.redondeado(x + 436f, fila - 9f, 4f, 9f, 2f, ing.getColor(), 1f);
            p.texto((i + 1) + "  " + ing.getNombre(), x + 448f, fila,
                    hecho || mal ? 0x3A2708 : 0xE0CDA4, 0.52f);
            if (hecho) Dibujos.check(p, x + 852f, fila - 5f, 11f, 0x3F8A3F, 1f);
            else if (mal) p.textoCentrado("X", x + 858f, fila, 0xB03030, 0.56f);
            fila -= 21f;
        }
        if (receta.size() > 8) {
            p.texto("... y " + (receta.size() - 8) + " mas", x + 448f, fila, 0x9AA0B4, 0.48f);
        }

        // Paciencia y pago en la franja inferior derecha.
        Dibujos.corazon(p, x + 438f, y + 44f, 5f,
                c.fraccionPaciencia() < 0.25f ? 0xFF6B6B : 0xE5484D, 1f);
        Dibujos.barra(p, x + 450f, y + 41f, 300f, 6f, c.fraccionPaciencia());
        p.texto("PAGA $" + c.pagoBase(), x + 770f, y + 34f, 0xD9B070, 0.54f);

        if (listo) {
            float pulso = 0.5f + 0.5f * (float) Math.sin(t * 4.5f);
            p.halo(px, py + 40f, 170f, 0x6BCB77, 0.26f + 0.16f * pulso);
            p.textoCentradoSombra("LISTO PARA ENTREGAR", px, y + 40f, 0x8EE39B, 0.68f);
        } else if (completo) {
            p.textoCentradoSombra("Pulsa LISTO para llevarlo al cliente", px, y + 40f, 0x8EE39B, 0.58f);
        }
    }

    /** Flecha de la paginacion de ingredientes. */
    private void dibujarFlechaPagina(Pincel p, float cx, boolean derecha, boolean activa) {
        boolean hover = activa && p.ratonDentro(cx - PAG_R, PAG_Y - PAG_R, PAG_R * 2, PAG_R * 2);
        int color = activa ? (hover ? 0xFFE29A : 0xF2B33D) : 0x4A4F63;
        p.sombraSuave(cx - PAG_R, PAG_Y - PAG_R - 1f, PAG_R * 2, PAG_R * 2, 0.35f);
        p.circulo(cx, PAG_Y, PAG_R, 0x0B0D13, 0.95f);
        p.circulo(cx, PAG_Y, PAG_R - 1.5f, Pincel.mezclarRgb(color, 0x000000, 0.18f), 1f);
        p.circulo(cx, PAG_Y + 1.5f, PAG_R - 3.2f, color, 1f);
        if (derecha) Dibujos.flechaDerecha(p, cx, PAG_Y, 21, 0x2A1B08, activa ? 1f : 0.5f);
        else Dibujos.flechaIzquierda(p, cx, PAG_Y, 21, 0x2A1B08, activa ? 1f : 0.5f);
    }

    private void botonAccion(Pincel p, float x, float y, float w, float h, String texto,
                             String tecla, int color, boolean activo, int icono, boolean resaltado) {
        float dy = p.botonCuerpo(x, y, w, h, color, activo, resaltado);
        int base = activo ? color : Pincel.mezclarRgb(color, 0x4E5266, 0.70f);
        int tinta = Pincel.tinta(base);
        int tintaIcono = activo ? tinta : Pincel.mezclarRgb(tinta, base, 0.45f);

        p.circulo(x + 32, y + dy + h / 2f, 16, 0x000000, activo ? 0.16f : 0.10f);
        if (icono == 0) Dibujos.campana(p, x + 32, y + dy + h / 2f, 28, tintaIcono, 1f);
        else if (icono == 1) Dibujos.flechaIzquierda(p, x + 32, y + dy + h / 2f, 24, tintaIcono, 1f);
        else if (icono == 2) Dibujos.libro(p, x + 32, y + dy + h / 2f, 26, tintaIcono, 1f);
        else if (icono == 3) Dibujos.check(p, x + 32, y + dy + h / 2f, 24, tintaIcono, 1f);
        else Dibujos.flechaDerecha(p, x + 32, y + dy + h / 2f, 24, tintaIcono, 1f);

        // El texto va entre el icono y la tecla (centrado en ese hueco) para que nunca se pisen.
        p.textoCentrado(texto, x + 100f, y + dy + h / 2f + 1, tintaIcono, 0.92f);
        p.tecla(tecla, x + w - 34, y + dy + h / 2f);
    }

    // ---------------------------------------------------------------- comunes

    /** Devuelve el id del nodo bajo el cursor, o null si no hay ninguno. */
    private String nodoEnClick() {
        Grafo g = juego.mundo.getGrafo();
        Grafo.Nodo cocina = g.getNodo("cocina");
        if (cocina != null && dentro(toque, cocina.x - 38f, cocina.y - 46f, 76f, 86f)) {
            return "cocina";
        }
        if (dentro(toque, MOSTRADOR_X, MOSTRADOR_Y - 8, MOSTRADOR_W, MOSTRADOR_H + 12)) {
            return "mostrador";
        }
        for (Grafo.Nodo n : g.getNodos()) {
            if (n.tipo == Grafo.Tipo.ESTACION || n.tipo == Grafo.Tipo.MOSTRADOR) continue;
            if (n.tipo == Grafo.Tipo.MESA && !juego.mundo.mesaActiva(n.id)) continue;
            float radio = n.tipo == Grafo.Tipo.COCINA ? 36f : 30f;
            float dx = toque.x - n.x, dy = toque.y - n.y;
            if (dx * dx + dy * dy <= radio * radio) return n.id;
        }
        return null;
    }

    private void dibujarMensaje(Pincel p, Mundo m, boolean enCocina) {
        String msg = m.getMensaje();
        if (msg.isEmpty()) return;
        boolean malo = msg.contains("incorrecto") || msg.contains("canso") || msg.contains("lleno")
                || msg.contains("agoto") || msg.contains("perdio");
        boolean bueno = !malo && (msg.contains("correcto") || msg.contains("Dia") || msg.startsWith("Pedido"));
        int borde = bueno ? 0x6BD66B : malo ? 0xFF6B6B : 0xF2B33D;
        float esc = 0.72f + 0.13f * Math.min(1f, tiempoMensaje * 8f);
        float anchoPanel = Math.min(780f, p.anchoTexto(msg, esc) + 48f);
        float mx = 480 - anchoPanel / 2f;
        float my = enCocina ? 534f : 500f;
        p.panel(mx, my, anchoPanel, 31, 15, 0x16131E, borde, 0.97f);
        p.circulo(mx + 18, my + 15.5f, 8, borde, 0.95f);
        if (bueno) Dibujos.check(p, mx + 18, my + 15.5f, 9, 0x10220F, 1f);
        else if (malo) p.textoCentrado("!", mx + 18, my + 16, 0x1A0E0E, 0.62f);
        else Dibujos.destello(p, mx + 18, my + 15.5f, 11, 0x2A1B08, 0.90f);
        p.textoCentrado(msg, mx + anchoPanel / 2f + 8, my + 16, 0xFFF3D6, esc);
    }

    private void dibujarPausa(Pincel p, float t) {
        p.rect(0, 0, FoodFlowGame.ANCHO, FoodFlowGame.ALTO, 0x080A10, 0.78f);
        p.halo(480, 320, 220, 0xFFC24A, 0.12f);
        p.panel(240, 130, 580, 340, 22, 0x24283A, 0x596080, 0.99f);
        p.tituloCentradoContorno("PAUSA", 480, 420, 0xFFD166, 2.0f, 0x1A1208);
        if (juego.logoChef != null) {
            p.halo(480f, 492f, 74f, 0xFFC24A, 0.30f);
            p.imagenAjustando(juego.logoChef, 480f - 44f, 450f, 88f, 88f, 0xB0402F);
        }
        p.textoCentrado("La paciencia de tus clientes esta en espera", 480, 388, 0xB9BED0, 0.78f);

        float[] filas = {364f, 340f, 316f, 292f, 268f, 244f};
        String[] teclas = {"ESPACIO", "1-0, Q, E", "BORRAR", "IZQ / DER", "R", "P"};
        String[] textos = {"Tomar pedido", "Agregar ingrediente", "Deshacer ingrediente",
                "Cambiar pagina de ingredientes", "Ver recetas", "Pausa / continuar"};
        for (int i = 0; i < filas.length; i++) {
            p.tecla(teclas[i], 340, filas[i]);
            p.texto(textos[i], 384, filas[i] + 4, 0xFFF3D6, 0.76f);
        }

        // Misiones del dia (solo en pausa, para no recargar la vista durante la jugabilidad).
        // Panel ahora mas ancho: las misiones van a la parte superior derecha, fuera del rango
        // de los textos de teclas (x=384 en adelante) y del texto "La paciencia..." (y=388).
        dibujarMisiones(p, juego.mundo, 620f, 150f, 200f, 200f, false);

        p.boton("CONTINUAR", PAUSA_X, PAUSA_Y, PAUSA_W, PAUSA_H, 0xFFC24A, true, true);
        p.textoCentrado("Pulsa P para seguir", 480, 156, 0x9AA0B4, 0.65f);
    }
}
