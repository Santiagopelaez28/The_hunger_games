package com.foodflow.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;

/**
 * Dibuja todo con un solo SpriteBatch: rectangulos, circulos, paneles redondeados,
 * degradados, brillos, sombras suaves y texto. Las formas salen de texturas generadas
 * al iniciar; el texto usa fuentes de campo de distancia (assets/fuentes/) para verse
 * nitido a cualquier tamano. Si esas fuentes faltan, usa la fuente incluida en LibGDX.
 * Los colores son enteros RGB (0xRRGGBB).
 */
public class Pincel implements Disposable {
    private static final float ESCALA_BASE = 1.2f;   // solo para la fuente de respaldo

    /** Una fuente de campo de distancia con los datos necesarios para escalarla. */
    private static final class Fuente {
        BitmapFont f;
        float atlas;     // tamano (px) con el que se genero el atlas
        float spread;    // alcance (px de atlas) del campo de distancia
        float em;        // tamano (px de juego) que representa escala 1.0
        boolean sdf;
    }

    private static final String SHADER_VERT =
            "attribute vec4 a_position;\n"
          + "attribute vec4 a_color;\n"
          + "attribute vec2 a_texCoord0;\n"
          + "uniform mat4 u_projTrans;\n"
          + "varying vec4 v_color;\n"
          + "varying vec2 v_texCoords;\n"
          + "void main() {\n"
          + "  v_color = a_color;\n"
          + "  v_color.a = v_color.a * (255.0 / 254.0);\n"
          + "  v_texCoords = a_texCoord0;\n"
          + "  gl_Position = u_projTrans * a_position;\n"
          + "}\n";

    private static final String SHADER_FRAG =
            "#ifdef GL_ES\n"
          + "precision mediump float;\n"
          + "#endif\n"
          + "uniform sampler2D u_texture;\n"
          + "uniform float u_suave;\n"
          + "uniform float u_contorno;\n"
          + "uniform vec4 u_colorContorno;\n"
          + "varying vec4 v_color;\n"
          + "varying vec2 v_texCoords;\n"
          + "void main() {\n"
          + "  float d = texture2D(u_texture, v_texCoords).a;\n"
          + "  float dentro = smoothstep(0.5 - u_suave, 0.5 + u_suave, d);\n"
          + "  if (u_contorno > 0.0) {\n"
          + "    float borde = 0.5 - u_contorno;\n"
          + "    float fuera = smoothstep(borde - u_suave, borde + u_suave, d);\n"
          + "    vec3 rgb = mix(u_colorContorno.rgb, v_color.rgb, dentro);\n"
          + "    float a = fuera * mix(u_colorContorno.a, v_color.a, dentro);\n"
          + "    gl_FragColor = vec4(rgb, a);\n"
          + "  } else {\n"
          + "    gl_FragColor = vec4(v_color.rgb, v_color.a * dentro);\n"
          + "  }\n"
          + "}\n";

    private final SpriteBatch batch = new SpriteBatch();
    private final GlyphLayout medida = new GlyphLayout();
    private final Texture blanco;
    private final Texture circulo;
    private final Texture resplandor;
    private final Texture sombraTex;
    private final Texture vinetaTex;
    private final Color tmp = new Color();
    private final Color tmp2 = new Color();
    private final float[] vert = new float[20];

    private Fuente texto;
    private Fuente titulo;
    private BitmapFont fuenteRespaldo;
    private ShaderProgram shaderTexto;

    private float alfaGlobal = 1f;
    private float ratonX = -9999f, ratonY = -9999f;
    private float tiempo = 0f;
    private float escalaPantalla = 1f;   // pixeles de pantalla por unidad de juego

    public Pincel() {
        Pixmap cuadro = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        cuadro.setColor(Color.WHITE);
        cuadro.fill();
        blanco = new Texture(cuadro);
        cuadro.dispose();

        // disco con borde suave (supersampling) para que los redondeados no salgan dentados.
        Pixmap disco = new Pixmap(64, 64, Pixmap.Format.RGBA8888);
        java.nio.ByteBuffer pixeles = disco.getPixels();
        for (int py = 0; py < 64; py++) {
            for (int px = 0; px < 64; px++) {
                int cubiertos = 0;
                for (int sy = 0; sy < 4; sy++) {
                    for (int sx = 0; sx < 4; sx++) {
                        float dx = px + (sx + 0.5f) / 4f - 32f;
                        float dy = py + (sy + 0.5f) / 4f - 32f;
                        if (dx * dx + dy * dy <= 30f * 30f) cubiertos++;
                    }
                }
                int i = (py * 64 + px) * 4;
                pixeles.put(i, (byte) 0xFF);
                pixeles.put(i + 1, (byte) 0xFF);
                pixeles.put(i + 2, (byte) 0xFF);
                pixeles.put(i + 3, (byte) (cubiertos * 255 / 16));
            }
        }
        circulo = new Texture(disco);
        disco.dispose();
        circulo.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);

        resplandor = crearResplandor();
        sombraTex = crearSombra();
        vinetaTex = crearVineta();
        cargarFuentes();
    }

    // ------------------------------------------------------------------ texturas generadas

    /** Mancha de luz radial: opaca al centro y transparente en el borde, sin escalones. */
    private static Texture crearResplandor() {
        int n = 128;
        Pixmap pm = new Pixmap(n, n, Pixmap.Format.RGBA8888);
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                float dx = (x + 0.5f - n / 2f) / (n / 2f), dy = (y + 0.5f - n / 2f) / (n / 2f);
                float r = (float) Math.sqrt(dx * dx + dy * dy);
                float a = Math.max(0f, 1f - r);
                a = a * a * (3f - 2f * a);          // suavizado
                a *= a;                             // cae mas rapido: nucleo brillante, cola suave
                pm.drawPixel(x, y, Color.rgba8888(1f, 1f, 1f, a));
            }
        }
        Texture t = new Texture(pm);
        pm.dispose();
        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        return t;
    }

    /** Cuadro redondeado desenfocado, para sombras suaves (se dibuja en 9 partes). */
    private static Texture crearSombra() {
        int n = 64;
        float ini = 22f, radio = 10f, sigma = 6f;
        Pixmap pm = new Pixmap(n, n, Pixmap.Format.RGBA8888);
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                float px = x + 0.5f, py = y + 0.5f;
                float qx = Math.max(Math.abs(px - n / 2f) - (n / 2f - ini - radio), 0f);
                float qy = Math.max(Math.abs(py - n / 2f) - (n / 2f - ini - radio), 0f);
                float d = (float) Math.sqrt(qx * qx + qy * qy) - radio;
                float a = 1f / (1f + (float) Math.exp(d / (sigma * 0.55f)));
                pm.drawPixel(x, y, Color.rgba8888(1f, 1f, 1f, a));
            }
        }
        Texture t = new Texture(pm);
        pm.dispose();
        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        return t;
    }

    /** Oscurecimiento de las esquinas, para dar profundidad a las escenas. */
    private static Texture crearVineta() {
        int w = 96, h = 60;
        Pixmap pm = new Pixmap(w, h, Pixmap.Format.RGBA8888);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float dx = (x + 0.5f) / w * 2f - 1f, dy = (y + 0.5f) / h * 2f - 1f;
                float d = (float) Math.sqrt(dx * dx * 0.85f + dy * dy * 1.15f);
                float a = Math.max(0f, (d - 0.55f) / 0.85f);
                a = (float) Math.pow(Math.min(1f, a), 1.7f) * 0.80f;
                pm.drawPixel(x, y, Color.rgba8888(0f, 0f, 0f, a));
            }
        }
        Texture t = new Texture(pm);
        pm.dispose();
        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        return t;
    }

    // ------------------------------------------------------------------ fuentes

    private void cargarFuentes() {
        try {
            texto = cargarFuenteSdf("fuentes/texto.fnt", 44f, 7f, 18f);
            titulo = cargarFuenteSdf("fuentes/titulo.fnt", 64f, 10f, 22f);
            ShaderProgram.pedantic = false;
            shaderTexto = new ShaderProgram(SHADER_VERT, SHADER_FRAG);
            if (!shaderTexto.isCompiled()) {
                throw new RuntimeException("shader de texto: " + shaderTexto.getLog());
            }
        } catch (RuntimeException e) {
            System.err.println("FoodFlow: no se pudieron cargar las fuentes de assets/fuentes (" + e.getMessage()
                    + "); se usara la fuente por defecto");
            texto = null;
            titulo = null;
            shaderTexto = null;
            fuenteRespaldo = new BitmapFont();   // Arial incluida en LibGDX
            fuenteRespaldo.getRegion().getTexture().setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
        }
    }

    private static Fuente cargarFuenteSdf(String ruta, float atlas, float spread, float em) {
        BitmapFont.BitmapFontData datos = new BitmapFont.BitmapFontData(Gdx.files.internal(ruta), false);
        Texture tex = new Texture(Gdx.files.internal(datos.getImagePath(0)), false);
        tex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        Array<TextureRegion> regiones = new Array<>();
        regiones.add(new TextureRegion(tex));
        Fuente fu = new Fuente();
        fu.f = new BitmapFont(datos, regiones, true);
        fu.f.setUseIntegerPositions(false);
        fu.atlas = atlas;
        fu.spread = spread;
        fu.em = em;
        fu.sdf = true;
        return fu;
    }

    public void iniciar(Matrix4 proyeccion) {
        tiempo += Math.min(Gdx.graphics.getDeltaTime(), 0.05f);   // mismo tope de 50 ms que PantallaBase
        batch.setProjectionMatrix(proyeccion);
        batch.begin();
    }

    public void terminar() {
        batch.setShader(null);
        batch.end();
    }

    /** Segundos desde que arranco el juego (para animaciones). */
    public float getTiempo() { return tiempo; }

    /** Posicion del mouse en coordenadas del juego (la actualiza PantallaBase cada frame). */
    public void setRaton(float x, float y) { ratonX = x; ratonY = y; }

    /** Pixeles de pantalla por unidad de juego: afina el suavizado del texto al escalar la ventana. */
    public void setEscalaPantalla(float e) { escalaPantalla = Math.max(0.2f, e); }

    public boolean ratonDentro(float x, float y, float w, float h) {
        return ratonX >= x && ratonX <= x + w && ratonY >= y && ratonY <= y + h;
    }

    private void color(int rgb, float alfa) {
        Color.rgb888ToColor(tmp, rgb);
        tmp.a = alfa * alfaGlobal;
    }

    private float bits(int rgb, float alfa) {
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;
        return Color.toFloatBits(r, g, b, Math.max(0f, Math.min(1f, alfa * alfaGlobal)));
    }

    /** Multiplica la transparencia de todo lo que se dibuje despues (1 = normal). */
    public void setAlfa(float alfa) { alfaGlobal = alfa; }

    // ------------------------------------------------------------------ formas basicas

    public void rect(float x, float y, float w, float h, int rgb) { rect(x, y, w, h, rgb, 1f); }

    public void rect(float x, float y, float w, float h, int rgb, float alfa) {
        if (w <= 0 || h <= 0) return;
        color(rgb, alfa);
        batch.setColor(tmp);
        batch.draw(blanco, x, y, w, h);
    }

    public void elipse(float cx, float cy, float rx, float ry, int rgb) {
        elipse(cx, cy, rx, ry, rgb, 1f);
    }

    public void elipse(float cx, float cy, float rx, float ry, int rgb, float alfa) {
        if (rx <= 0 || ry <= 0) return;
        color(rgb, alfa);
        batch.setColor(tmp);
        float dw = rx * 2f * 32f / 30f, dh = ry * 2f * 32f / 30f;
        batch.draw(circulo, cx - dw / 2f, cy - dh / 2f, dw, dh);
    }

    public void circulo(float cx, float cy, float radio, int rgb) {
        circulo(cx, cy, radio, rgb, 1f);
    }

    public void circulo(float cx, float cy, float radio, int rgb, float alfa) {
        if (radio <= 0) return;
        color(rgb, alfa);
        batch.setColor(tmp);
        dibujarDisco(cx, cy, radio);
    }

    private void dibujarDisco(float cx, float cy, float radio) {
        float d = radio * 64f / 60f;   // la textura es un disco de radio 30 dentro de 32
        batch.draw(circulo, cx - d / 2f, cy - d / 2f, d, d);
    }

    /** Rectangulo con las esquinas redondeadas. */
    public void redondeado(float x, float y, float w, float h, float radio, int rgb) {
        redondeado(x, y, w, h, radio, rgb, 1f);
    }

    public void redondeado(float x, float y, float w, float h, float radio, int rgb, float alfa) {
        if (w <= 0 || h <= 0) return;
        float r = Math.max(0f, Math.min(radio, Math.min(w, h) / 2f));
        color(rgb, alfa);
        batch.setColor(tmp);
        if (r < 0.6f) {
            batch.draw(blanco, x, y, w, h);
            return;
        }
        // Esquinas: se dibuja solo un cuadrante del disco, sin superponerlo con los rectangulos.
        // Asi el color no se mezcla dos veces cuando se usa transparencia.
        float d = r * 32f / 30f;
        batch.draw(circulo, x + r - d, y + h - r, d, d, 0, 0, 32, 32, false, false);
        batch.draw(circulo, x + w - r, y + h - r, d, d, 32, 0, 32, 32, false, false);
        batch.draw(circulo, x + r - d, y + r - d, d, d, 0, 32, 32, 32, false, false);
        batch.draw(circulo, x + w - r, y + r - d, d, d, 32, 32, 32, 32, false, false);

        float cw = w - 2f * r, ch = h - 2f * r;
        if (cw > 0) {
            if (ch > 0) batch.draw(blanco, x + r, y + r, cw, ch);
            batch.draw(blanco, x + r, y, cw, r);
            batch.draw(blanco, x + r, y + h - r, cw, r);
        }
        if (ch > 0) {
            batch.draw(blanco, x, y + r, r, ch);
            batch.draw(blanco, x + w - r, y + r, r, ch);
        }
    }

    /** Rectangulo redondeado con degradado vertical suave (sin bandas): 'cAbajo' en la base, 'cArriba' en el tope. */
    public void redondeadoDegradado(float x, float y, float w, float h, float radio,
                                    int cAbajo, int cArriba, float alfa) {
        if (w <= 0 || h <= 0) return;
        float r = Math.max(0f, Math.min(radio, Math.min(w, h) / 2f));
        if (r < 0.6f) {
            degradado(x, y, w, h, cAbajo, cArriba, alfa);
            return;
        }
        float d = r * 32f / 30f;
        float cB = bits(cAbajo, alfa), cT = bits(cArriba, alfa);
        float fy1 = Math.min(1f, r / h);                 // fraccion de altura que cubre una esquina inferior
        float fy2 = Math.max(0f, (h - r) / h);           // inicio de las esquinas superiores
        float fy3 = Math.min(1f, (h - r + d) / h);
        float cBsup = bits(mezclarRgb(cAbajo, cArriba, fy1), alfa);
        float cTinf = bits(mezclarRgb(cAbajo, cArriba, fy2), alfa);
        float cTsup = bits(mezclarRgb(cAbajo, cArriba, fy3), alfa);
        // esquinas (cuadrantes del disco con color en los vertices)
        quad(circulo, x + r - d, y + h - r, x + r, y + h - r + d, 0f, 0f, 0.5f, 0.5f, cTinf, cTsup, cTsup, cTinf);
        quad(circulo, x + w - r, y + h - r, x + w - r + d, y + h - r + d, 0.5f, 0f, 1f, 0.5f, cTinf, cTsup, cTsup, cTinf);
        quad(circulo, x + r - d, y + r - d, x + r, y + r, 0f, 0.5f, 0.5f, 1f, cB, cBsup, cBsup, cB);
        quad(circulo, x + w - r, y + r - d, x + w - r + d, y + r, 0.5f, 0.5f, 1f, 1f, cB, cBsup, cBsup, cB);
        float cw = w - 2f * r, ch = h - 2f * r;
        if (cw > 0) quad(blanco, x + r, y, x + r + cw, y + h, 0.5f, 0.5f, 0.5f, 0.5f, cB, cT, cT, cB);
        if (ch > 0) {
            float fa = r / h, fb = (h - r) / h;
            float ca = bits(mezclarRgb(cAbajo, cArriba, fa), alfa), cb = bits(mezclarRgb(cAbajo, cArriba, fb), alfa);
            quad(blanco, x, y + r, x + r, y + r + ch, 0.5f, 0.5f, 0.5f, 0.5f, ca, cb, cb, ca);
            quad(blanco, x + w - r, y + r, x + w, y + r + ch, 0.5f, 0.5f, 0.5f, 0.5f, ca, cb, cb, ca);
        }
    }

    /** Rectangulo girado 'grados' alrededor de su centro. */
    public void rectRotado(float cx, float cy, float w, float h, float grados, int rgb, float alfa) {
        color(rgb, alfa);
        batch.setColor(tmp);
        batch.draw(blanco, cx - w / 2f, cy - h / 2f, w / 2f, h / 2f, w, h,
                1f, 1f, grados, 0, 0, 1, 1, false, false);
    }

    /** Un rectangulo con textura y un color distinto en cada vertice (vBajo > vAlto en coordenadas de imagen). */
    private void quad(Texture t, float x0, float y0, float x1, float y1,
                      float uI, float vAlto, float uD, float vBajo,
                      float cBI, float cAI, float cAD, float cBD) {
        vert[0] = x0; vert[1] = y0; vert[2] = cBI; vert[3] = uI; vert[4] = vBajo;
        vert[5] = x0; vert[6] = y1; vert[7] = cAI; vert[8] = uI; vert[9] = vAlto;
        vert[10] = x1; vert[11] = y1; vert[12] = cAD; vert[13] = uD; vert[14] = vAlto;
        vert[15] = x1; vert[16] = y0; vert[17] = cBD; vert[18] = uD; vert[19] = vBajo;
        batch.draw(t, vert, 0, 20);
    }

    // ------------------------------------------------------------------ sombras y tarjetas

    /** Sombra suave y difuminada debajo de una tarjeta (el radio ya no hace falta: el desenfoque lo redondea). */
    public void sombra(float x, float y, float w, float h, float radio, float alfa) {
        sombraSuave(x, y - 5f, w, h, alfa);
    }

    /** Sombra difusa: el rectangulo (x, y, w, h) con un halo oscuro que se desvanece unos 20 px hacia afuera. */
    public void sombraSuave(float x, float y, float w, float h, float alfa) {
        if (w <= 0 || h <= 0 || alfa <= 0f) return;
        final float m = 22f;            // margen de la textura (px) que se desvanece
        float ww = Math.max(w + 2f * m, 52f), hh = Math.max(h + 2f * m, 52f);
        float x0 = x + w / 2f - ww / 2f, y0 = y + h / 2f - hh / 2f;
        float b = 26f;                  // borde de 9 partes, en texeles
        float bx = Math.min(b, ww / 2f), by = Math.min(b, hh / 2f);
        float tu = b / 64f;
        float c = bits(0x000000, alfa);
        float[] xs = {x0, x0 + bx, x0 + ww - bx, x0 + ww};
        float[] ys = {y0, y0 + by, y0 + hh - by, y0 + hh};
        float[] us = {0f, tu, 1f - tu, 1f};
        // v crece hacia abajo en la imagen: la fila 0 del dibujo (abajo) usa los v mas altos
        float[] vs = {1f, 1f - tu, tu, 0f};
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                quad(sombraTex, xs[i], ys[j], xs[i + 1], ys[j + 1], us[i], vs[j + 1], us[i + 1], vs[j], c, c, c, c);
            }
        }
    }

    /** Tarjeta con borde, sombra suave y degradado sutil (mas clara arriba). */
    public void panel(float x, float y, float w, float h, float radio, int relleno, int borde) {
        panel(x, y, w, h, radio, relleno, borde, 1f);
    }

    public void panel(float x, float y, float w, float h, float radio, int relleno, int borde, float alfa) {
        sombra(x, y, w, h, radio, 0.42f * alfa);
        redondeado(x, y, w, h, radio, borde, alfa);
        redondeadoDegradado(x + 1.5f, y + 1.5f, w - 3f, h - 3f, Math.max(1f, radio - 1.5f),
                mezclarRgb(relleno, 0x000000, 0.10f), mezclarRgb(relleno, 0xFFFFFF, 0.07f), alfa);
    }

    // ------------------------------------------------------------------ degradados y brillos

    /** Degradado vertical opaco y sin bandas: 'colorAbajo' en la base y 'colorArriba' en el tope. */
    public void degradado(float x, float y, float w, float h, int colorAbajo, int colorArriba) {
        degradado(x, y, w, h, colorAbajo, colorArriba, 1f);
    }

    public void degradado(float x, float y, float w, float h, int colorAbajo, int colorArriba, float alfa) {
        if (w <= 0 || h <= 0) return;
        float cB = bits(colorAbajo, alfa), cT = bits(colorArriba, alfa);
        quad(blanco, x, y, x + w, y + h, 0.5f, 0.5f, 0.5f, 0.5f, cB, cT, cT, cB);
    }

    /** Degradado horizontal sin bandas: 'colorIzq' a la izquierda y 'colorDer' a la derecha. */
    public void degradadoH(float x, float y, float w, float h, int colorIzq, int colorDer, float alfa) {
        if (w <= 0 || h <= 0) return;
        float cI = bits(colorIzq, alfa), cD = bits(colorDer, alfa);
        quad(blanco, x, y, x + w, y + h, 0.5f, 0.5f, 0.5f, 0.5f, cI, cI, cD, cD);
    }

    /** Degradado de transparencia (util para oscurecer bordes de una foto). */
    public void degradadoAlpha(float x, float y, float w, float h, int rgb, float alfaAbajo, float alfaArriba) {
        if (w <= 0 || h <= 0) return;
        float cB = bits(rgb, alfaAbajo), cT = bits(rgb, alfaArriba);
        quad(blanco, x, y, x + w, y + h, 0.5f, 0.5f, 0.5f, 0.5f, cB, cT, cT, cB);
    }

    /** Resplandor circular suave, para luces y botones importantes. */
    public void halo(float cx, float cy, float radio, int rgb, float alfa) {
        if (radio <= 0 || alfa <= 0f) return;
        color(rgb, Math.min(1f, alfa * 0.95f));
        batch.setColor(tmp);
        batch.draw(resplandor, cx - radio, cy - radio, radio * 2f, radio * 2f);
    }

    /** Mancha de luz o de sombra eliptica y suave (por ejemplo, la sombra de un personaje sobre el suelo). */
    public void manchaSuave(float cx, float cy, float rx, float ry, int rgb, float alfa) {
        if (rx <= 0 || ry <= 0 || alfa <= 0f) return;
        color(rgb, Math.min(1f, alfa));
        batch.setColor(tmp);
        batch.draw(resplandor, cx - rx, cy - ry, rx * 2f, ry * 2f);
    }

    /**
     * Haz de luz: trapecio entre dos tramos horizontales (arriba y abajo) con transparencia degradada.
     * Sirve para la luz que entra por las ventanas.
     */
    public void haz(float xIzqArriba, float xDerArriba, float yArriba,
                    float xIzqAbajo, float xDerAbajo, float yAbajo,
                    int rgb, float alfaArriba, float alfaAbajo) {
        float cT = bits(rgb, alfaArriba), cB = bits(rgb, alfaAbajo);
        vert[0] = xIzqAbajo; vert[1] = yAbajo; vert[2] = cB; vert[3] = 0.5f; vert[4] = 0.5f;
        vert[5] = xIzqArriba; vert[6] = yArriba; vert[7] = cT; vert[8] = 0.5f; vert[9] = 0.5f;
        vert[10] = xDerArriba; vert[11] = yArriba; vert[12] = cT; vert[13] = 0.5f; vert[14] = 0.5f;
        vert[15] = xDerAbajo; vert[16] = yAbajo; vert[17] = cB; vert[18] = 0.5f; vert[19] = 0.5f;
        batch.draw(blanco, vert, 0, 20);
    }

    /** Oscurece las esquinas de la escena (w x h) para dar profundidad. */
    public void vineta(float w, float h, float alfa) {
        batch.setColor(1f, 1f, 1f, alfa * alfaGlobal);
        batch.draw(vinetaTex, 0, 0, w, h);
    }

    // ------------------------------------------------------------------ imagenes

    /**
     * Dibuja la imagen cubriendo el rectangulo (x, y, w, h) sin deformarla; lo que sobra se recorta.
     * fx y fy (0 a 1) eligen que parte se ve cuando sobra: 0 = arriba/izquierda, 1 = abajo/derecha.
     * Si la textura es null (no se pudo cargar), pinta el color de respaldo.
     */
    public void imagenCubriendo(Texture t, float x, float y, float w, float h, float fx, float fy, int rgbRespaldo) {
        if (t == null) {
            rect(x, y, w, h, rgbRespaldo);
            return;
        }
        int tw = t.getWidth(), th = t.getHeight();
        float escala = Math.max(w / tw, h / th);
        int sw = Math.min(tw, Math.round(w / escala));
        int sh = Math.min(th, Math.round(h / escala));
        int sx = Math.round(fx * (tw - sw));
        int sy = Math.round(fy * (th - sh));
        batch.setColor(1f, 1f, 1f, alfaGlobal);
        batch.draw(t, x, y, w, h, sx, sy, sw, sh, false, false);
    }

    /** Dibuja la imagen completa dentro del rectangulo (x,y,w,h), centrada, sin recortar ni deformar. */
    public void imagenAjustando(Texture t, float x, float y, float w, float h, int rgbRespaldo) {
        if (t == null) {
            rect(x, y, w, h, rgbRespaldo);
            return;
        }
        int tw = t.getWidth(), th = t.getHeight();
        float escala = Math.min(w / tw, h / th);
        int sw = Math.round(tw * escala);
        int sh = Math.round(th * escala);
        float sx = x + (w - sw) / 2f;
        float sy = y + (h - sh) / 2f;
        batch.setColor(1f, 1f, 1f, alfaGlobal);
        batch.draw(t, sx, sy, sw, sh);
    }

    /**
     * Rellena el rectangulo repitiendo la imagen (baldosas). 'escala' es el tamano de cada repeticion
     * respecto al original (1 = tamano real). Si la textura es null, pinta el color de respaldo.
     */
    public void imagenRepetida(Texture t, float x, float y, float w, float h, float escala, int rgbRespaldo) {
        if (t == null) {
            rect(x, y, w, h, rgbRespaldo);
            return;
        }
        t.setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat);
        float u2 = w / (t.getWidth() * escala), vTop = 0f, vBottom = h / (t.getHeight() * escala);
        quad(t, x, y, x + w, y + h, 0f, vTop, u2, vBottom,
                bits(0xFFFFFF, 1f), bits(0xFFFFFF, 1f), bits(0xFFFFFF, 1f), bits(0xFFFFFF, 1f));
    }

    /** Como imagenRepetida pero con un tinte (multiplica el color) y transparencia. */
    public void imagenRepetida(Texture t, float x, float y, float w, float h, float escala, int tinte, float alfa) {
        if (t == null) return;
        t.setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat);
        float u2 = w / (t.getWidth() * escala), vBottom = h / (t.getHeight() * escala);
        float c = bits(tinte, alfa);
        quad(t, x, y, x + w, y + h, 0f, 0f, u2, vBottom, c, c, c, c);
    }

    // ------------------------------------------------------------------ texto

    private Fuente fuenteDe(boolean esTitulo) { return esTitulo ? titulo : texto; }

    private BitmapFont fuenteActual(boolean esTitulo) {
        return texto == null ? fuenteRespaldo : fuenteDe(esTitulo).f;
    }

    private float escalaFuente(Fuente fu, float escala) { return escala * fu.em / fu.atlas; }

    private void fijarEscala(boolean esTitulo, float escala) {
        if (texto == null) fuenteRespaldo.getData().setScale(ESCALA_BASE * escala);
        else fuenteDe(esTitulo).f.getData().setScale(escalaFuente(fuenteDe(esTitulo), escala));
    }

    /** Activa el shader de campo de distancia con el suavizado justo para este tamano. 'grosor' = contorno en px de juego. */
    private void activarShader(boolean esTitulo, float escala, float alfa, int contorno, float grosor) {
        if (texto == null) return;
        Fuente fu = fuenteDe(esTitulo);
        float sAtlas = escalaFuente(fu, escala);                     // px de juego por px de atlas
        float k = sAtlas * escalaPantalla;                           // px de pantalla por px de atlas
        float w = Math.max(0.015f, Math.min(0.45f, 0.8f / (k * 2f * fu.spread)));
        float o = grosor > 0f ? Math.min(0.46f - w, grosor / sAtlas / (2f * fu.spread)) : 0f;
        batch.setShader(shaderTexto);
        shaderTexto.setUniformf("u_suave", w);
        shaderTexto.setUniformf("u_contorno", Math.max(0f, o));
        if (o > 0f) {
            Color.rgb888ToColor(tmp2, contorno);
            shaderTexto.setUniformf("u_colorContorno", tmp2.r, tmp2.g, tmp2.b, Math.min(1f, alfa * alfaGlobal));
        }
    }

    private void desactivarShader() {
        if (texto != null) batch.setShader(null);
    }

    /** Texto con la parte alta de las mayusculas en (x, y). */
    private void textoPlano(boolean esTitulo, String s, float x, float y, int rgb, float escala,
                            float alfa, int contorno, float grosor) {
        fijarEscala(esTitulo, escala);
        BitmapFont f = fuenteActual(esTitulo);
        color(rgb, alfa);
        f.setColor(tmp);
        activarShader(esTitulo, escala, alfa, contorno, grosor);
        f.draw(batch, s, x, y);
        desactivarShader();
    }

    /** Texto centrado en (cx, cy). */
    private void textoCentradoInterno(boolean esTitulo, String s, float cx, float cy, int rgb, float escala,
                                      float alfa, int contorno, float grosor) {
        fijarEscala(esTitulo, escala);
        BitmapFont f = fuenteActual(esTitulo);
        // El color debe fijarse ANTES de medir: GlyphLayout copia el color de la fuente.
        color(rgb, alfa);
        f.setColor(tmp);
        medida.setText(f, s);
        activarShader(esTitulo, escala, alfa, contorno, grosor);
        f.draw(batch, medida, cx - medida.width / 2f, cy + medida.height / 2f);
        desactivarShader();
    }

    /** Texto con la parte alta de las mayusculas en y. */
    public void texto(String s, float x, float y, int rgb) { texto(s, x, y, rgb, 1f); }

    public void texto(String s, float x, float y, int rgb, float escala) {
        texto(s, x, y, rgb, escala, 1f);
    }

    public void texto(String s, float x, float y, int rgb, float escala, float alfa) {
        textoPlano(false, s, x, y, rgb, escala, alfa, 0, 0f);
    }

    /** Texto centrado en (cx, cy). */
    public void textoCentrado(String s, float cx, float cy, int rgb, float escala) {
        textoCentrado(s, cx, cy, rgb, escala, 1f);
    }

    public void textoCentrado(String s, float cx, float cy, int rgb, float escala, float alfa) {
        textoCentradoInterno(false, s, cx, cy, rgb, escala, alfa, 0, 0f);
    }

    /** Texto con un contorno grueso, ideal para titulos sobre imagenes. */
    public void textoContorno(String s, float x, float y, int rgb, float escala, int contorno) {
        textoPlano(false, s, x, y, rgb, escala, 1f, contorno, Math.max(1.5f, escala * 1.7f));
    }

    public void textoCentradoContorno(String s, float cx, float cy, int rgb, float escala, int contorno) {
        textoCentradoInterno(false, s, cx, cy, rgb, escala, 1f, contorno, Math.max(1.5f, escala * 1.7f));
    }

    /** Texto centrado con una sombra suave debajo. */
    public void textoCentradoSombra(String s, float cx, float cy, int rgb, float escala) {
        textoCentrado(s, cx + 1.2f, cy - 1.8f, 0x000000, escala, 0.50f);
        textoCentrado(s, cx, cy, rgb, escala);
    }

    /** Texto alineado a la izquierda con una sombra suave debajo. */
    public void textoSombra(String s, float x, float y, int rgb, float escala) {
        texto(s, x + 1.2f, y - 1.8f, 0x000000, escala, 0.50f);
        texto(s, x, y, rgb, escala);
    }

    // ---- fuente de titulos (mas gruesa y llamativa): rotulos, numeros grandes y encabezados

    public void titulo(String s, float x, float y, int rgb, float escala) {
        textoPlano(true, s, x, y, rgb, escala, 1f, 0, 0f);
    }

    public void tituloCentrado(String s, float cx, float cy, int rgb, float escala) {
        textoCentradoInterno(true, s, cx, cy, rgb, escala, 1f, 0, 0f);
    }

    /** Titulo centrado con contorno grueso y una sombra marcada debajo. */
    public void tituloCentradoContorno(String s, float cx, float cy, int rgb, float escala, int contorno) {
        float grosor = Math.max(1.6f, escala * 1.9f);
        textoCentradoInterno(true, s, cx + 0.5f, cy - 2.6f * Math.min(escala, 1.6f), 0x000000, escala, 0.40f, contorno, grosor);
        textoCentradoInterno(true, s, cx, cy, rgb, escala, 1f, contorno, grosor);
    }

    public void tituloContorno(String s, float x, float y, int rgb, float escala, int contorno) {
        textoPlano(true, s, x, y, rgb, escala, 1f, contorno, Math.max(1.5f, escala * 1.6f));
    }

    public float anchoTitulo(String s, float escala) {
        fijarEscala(true, escala);
        medida.setText(fuenteActual(true), s);
        return medida.width;
    }

    public float anchoTexto(String s, float escala) {
        fijarEscala(false, escala);
        medida.setText(fuenteActual(false), s);
        return medida.width;
    }

    public float altoTexto(String s, float escala) {
        fijarEscala(false, escala);
        medida.setText(fuenteActual(false), s);
        return medida.height;
    }

    // ------------------------------------------------------------------ controles

    /** Tecla dibujada como una tecla de teclado, centrada en (cx, cy). */
    public void tecla(String tecla, float cx, float cy) {
        float w = Math.max(18f, anchoTexto(tecla, 0.62f) + 10f);
        sombraSuave(cx - w / 2f, cy - 8f, w, 16f, 0.30f);
        redondeado(cx - w / 2f, cy - 8f, w, 16f, 4.5f, 0x0E1017, 0.95f);
        redondeadoDegradado(cx - w / 2f + 0.8f, cy - 7.2f, w - 1.6f, 14f, 3.8f, 0x2A2E42, 0x474C66, 0.98f);
        textoCentrado(tecla, cx, cy + 0.5f, 0xE6E9F5, 0.62f);
    }

    /**
     * Dibuja solo el cuerpo de un boton "gominola" con relieve y devuelve el desplazamiento vertical
     * (hover) que deben aplicar iconos y textos. Inactivo: se ve apagado pero opaco.
     */
    public float botonCuerpo(float x, float y, float w, float h, int rgb, boolean activo, boolean resaltado) {
        boolean hover = activo && ratonDentro(x, y, w, h);
        int base = activo ? rgb : mezclarRgb(rgb, 0x4E5266, 0.70f);
        float radio = Math.min(16f, h * 0.32f);
        float dy = hover ? 2f : 0f;
        if (resaltado && activo) {
            float pulso = 0.5f + 0.5f * (float) Math.sin(tiempo * 4.5f);
            halo(x + w / 2f, y + h / 2f, w * 0.66f, rgb, 0.30f + 0.20f * pulso);
        }
        sombraSuave(x + 2f, y - 4f + dy, w - 4f, h, activo ? 0.50f : 0.32f);
        redondeado(x, y - 3f + dy, w, h, radio, mezclarRgb(base, 0x000000, 0.52f));        // canto inferior
        redondeadoDegradado(x, y + dy, w, h, radio, mezclarRgb(base, 0x000000, 0.10f),
                mezclarRgb(base, 0xFFFFFF, hover ? 0.34f : 0.22f), 1f);
        // brillo superior en forma de gota alargada
        redondeadoDegradado(x + 3f, y + dy + h * 0.52f, w - 6f, h * 0.40f, Math.max(1f, radio - 4f),
                0xFFFFFF, 0xFFFFFF, 0f);
        degradadoAlpha(x + radio * 0.5f, y + dy + h * 0.5f, w - radio, h * 0.5f - 2.6f, 0xFFFFFF, 0f, hover ? 0.20f : 0.14f);
        rect(x + radio, y + dy + h - 2.6f, Math.max(0f, w - 2f * radio), 1.4f, 0xFFFFFF, activo ? 0.38f : 0.18f);
        return dy;
    }

    public void boton(String texto, float x, float y, float w, float h, int rgb, boolean activo) {
        boton(texto, x, y, w, h, rgb, activo, false);
    }

    public void boton(String texto, float x, float y, float w, float h, int rgb, boolean activo, boolean resaltado) {
        float dy = botonCuerpo(x, y, w, h, rgb, activo, resaltado);
        int base = activo ? rgb : mezclarRgb(rgb, 0x4E5266, 0.70f);
        int tinta = tinta(base);
        int colorTexto = activo ? tinta : mezclarRgb(tinta, base, 0.40f);
        if (tinta == 0xFFFFFF) textoCentrado(texto, x + w / 2f + 0.8f, y + dy + h / 2f - 0.2f, 0x000000, 1f, 0.30f);
        else textoCentrado(texto, x + w / 2f, y + dy + h / 2f - 0.8f, 0xFFFFFF, 1f, activo ? 0.28f : 0.10f);
        textoCentrado(texto, x + w / 2f, y + dy + h / 2f + 0.8f, colorTexto, 1f);
    }

    /** Negro o blanco, segun cual se lea mejor sobre el color de fondo. */
    public static int tinta(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255f;
        float g = ((rgb >> 8) & 0xFF) / 255f;
        float b = (rgb & 0xFF) / 255f;
        return (0.299f * r + 0.587f * g + 0.114f * b) > 0.6f ? 0x1B1D26 : 0xFFFFFF;
    }

    public static int mezclarRgb(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = Math.round(ar + (br - ar) * t);
        int g = Math.round(ag + (bg - ag) * t);
        int bl = Math.round(ab + (bb - ab) * t);
        return (r << 16) | (g << 8) | bl;
    }

    @Override
    public void dispose() {
        batch.dispose();
        if (texto != null) texto.f.dispose();
        if (titulo != null) titulo.f.dispose();
        if (fuenteRespaldo != null) fuenteRespaldo.dispose();
        if (shaderTexto != null) shaderTexto.dispose();
        blanco.dispose();
        circulo.dispose();
        resplandor.dispose();
        sombraTex.dispose();
        vinetaTex.dispose();
    }
}
