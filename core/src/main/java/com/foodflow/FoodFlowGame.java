package com.foodflow;

import com.badlogic.gdx.Game;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.utils.viewport.FitViewport;

import java.util.List;
import com.foodflow.logica.ArbolAVL;
import com.foodflow.logica.Mundo;
import com.foodflow.logica.RegistroPartida;
import com.foodflow.pantallas.MenuScreen;
import com.foodflow.ui.Pincel;

/** Punto de entrada del juego: guarda lo que comparten todas las pantallas. */
public class FoodFlowGame extends Game {
    public static final float ANCHO = 960f;
    public static final float ALTO = 600f;
    public static final String NOMBRE_RESTAURANTE = "The Flavor Rush";

    public Pincel pincel;
    public FitViewport vista;
    public Mundo mundo;
    public Texture nubes;        // fondo de la zona de clientes (assets/nubes.jpg)
    public Texture madera;       // fondo del mostrador (assets/madera.jpg)
    public Texture fondoMenu;    // ilustracion del menu principal
    public Texture fondoTienda;  // ilustracion de la despensa
    public Texture fondoFin;     // ilustracion del final de la partida

    // Texturas repetibles del local (assets/*.png generadas para el apartado visual; todas opcionales)
    public Texture sueloBaldosas;    // suelo del salon (suelo_baldosas.png)
    public Texture paredFriso;       // pared con friso y zocalo (pared_friso.png)
    public Texture azulejoCocina;    // azulejos de la cocina (azulejo_cocina.png)
    public Texture aceroCepillado;   // encimera de acero de la cocina (acero_cepillado.png)
    public Texture encimeraMarmol;   // tapa del mostrador (encimera_marmol.png)

    public Sound campana;        // sonido al atender (assets/campana.wav; opcional)

    public ArbolAVL arbolPartidas; // árbol AVL con el historial de partidas finalizadas

    /** true si la última partida registrada estableció un nuevo récord de puntaje. */
    private boolean ultimoRegistroFueRecord = false;

    /** Indica si la partida que acaba de terminar estableció un nuevo récord de puntaje. */
    public boolean fueUltimoRegistroNuevoRecord() { return ultimoRegistroFueRecord; }

    public Texture logoChef;        // logo reducido (assets/logo_chef.png) para menu y letreros; opcional
    public Texture logoRestaurante; // logo del restaurante para el letrero (assets/restaurante_logo.*; opcional)

    @Override
    public void create() {
        pincel = new Pincel();
        nubes = cargarFondo("nubes");
        madera = cargarFondo("madera");
        fondoMenu = cargarFondo("fondo_menu");
        fondoTienda = cargarFondo("fondo_tienda");
        fondoFin = cargarFondo("fondo_fin");
        sueloBaldosas = cargarFondo("suelo_baldosas");
        paredFriso = cargarFondo("pared_friso");
        azulejoCocina = cargarFondo("azulejo_cocina");
        aceroCepillado = cargarFondo("acero_cepillado");
        encimeraMarmol = cargarFondo("encimera_marmol");
        if (Gdx.files.internal("campana.wav").exists()) campana = Gdx.audio.newSound(Gdx.files.internal("campana.wav"));
        logoChef = cargarFondo("logo_chef");
        logoRestaurante = cargarFondo("restaurante_logo");
        if (logoRestaurante == null && Gdx.files.internal("Restaurante_logo.png").exists()) {
            logoRestaurante = cargarTextura("Restaurante_logo.png");
        }
        vista = new FitViewport(ANCHO, ALTO);   // el juego se dibuja en 960x600 y se escala a la ventana
        mundo = new Mundo();
        arbolPartidas = new ArbolAVL();
        setScreen(new MenuScreen(this));
    }

    public void nuevaPartida() {
        mundo = new Mundo();
        ultimoRegistroFueRecord = false;
    }

    /** Registra la partida que acaba de terminar en el árbol AVL de mejores juegos. */
    public void registrarPartidaFinalizada() {
        RegistroPartida r = new RegistroPartida(
                mundo.getDia(),
                mundo.getEntregados(),
                mundo.getMesasAtendidas(),
                mundo.getPerdidos(),
                mundo.getMonedas()
        );
        // Nuevo récord solo si supera estrictamente los puntajes previos
        // (o es la primera partida registrada).
        boolean esRecord;
        if (arbolPartidas.estaVacio()) {
            esRecord = true;
        } else {
            List<RegistroPartida> top = arbolPartidas.top(1);
            int mejorPrevio = top.isEmpty() ? -1 : top.get(0).puntaje;
            esRecord = r.puntaje > mejorPrevio;
        }
        ultimoRegistroFueRecord = esRecord;
        arbolPartidas.insertar(r);
    }

    /** Carga assets/nombre.jpg, .png o .webp. Si falta, el juego sigue con un color liso en su lugar. */
    private Texture cargarFondo(String nombre) {
        String[] extensiones = {".jpg", ".jpeg", ".png", ".webp"};
        // Se prueba tal cual y con la primera letra en mayuscula (Nubes.jpg, Madera.jpg): en Linux y macOS
        // los nombres distinguen mayusculas y antes esas imagenes no se encontraban.
        String capitalizado = Character.toUpperCase(nombre.charAt(0)) + nombre.substring(1);
        for (String base : new String[]{nombre, capitalizado}) {
            for (String ext : extensiones) {
                if (Gdx.files.internal(base + ext).exists()) return cargarTextura(base + ext);
            }
        }
        System.err.println("FoodFlow: no se encontro assets/" + nombre + " (se usara un color liso)");
        return null;
    }

    private Texture cargarTextura(String archivo) {
        try {
            Texture t = new Texture(Gdx.files.internal(archivo));
            t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            return t;
        } catch (RuntimeException e) {
            System.err.println("FoodFlow: no se pudo cargar assets/" + archivo + " (" + e.getMessage() + ")");
            return null;
        }
    }

    @Override
    public void dispose() {
        super.dispose();
        pincel.dispose();
        if (nubes != null) nubes.dispose();
        if (madera != null) madera.dispose();
        if (fondoMenu != null) fondoMenu.dispose();
        if (fondoTienda != null) fondoTienda.dispose();
        if (fondoFin != null) fondoFin.dispose();
        if (logoChef != null) logoChef.dispose();
        if (sueloBaldosas != null) sueloBaldosas.dispose();
        if (paredFriso != null) paredFriso.dispose();
        if (azulejoCocina != null) azulejoCocina.dispose();
        if (aceroCepillado != null) aceroCepillado.dispose();
        if (encimeraMarmol != null) encimeraMarmol.dispose();
        if (campana != null) campana.dispose();
        if (logoRestaurante != null) logoRestaurante.dispose();
    }
}
