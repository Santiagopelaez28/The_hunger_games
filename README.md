# The hunger games

The hunger games es un videojuego / simulador interactivo en el que el jugador tendrá la posibilidad de preparar las recetas solicitadas por los clientes, el jugador tiene la posibilidad de buscar las diferentes recetas en el recetario del juego y prepararlas acorde a sus ingredientes, cada cliente tiene un limite de paciencia, si el jugador realiza mal una receta o el cliente se va, pierde una de las cinco vidas disponibles; el juego permite al jugador incorporar mejoras al restaurante y comprar más ingredientes para ampliar su catalogo y desbloquear más posibles recetas.

## Cómo ejecutarlo

Requiere JDK 17 (Necesario para Gradle).

    ./gradlew lwjgl3:run
La primera vez Gradle descarga LibGDX, así que necesita internet.

## Controles

| Acción            | Mouse             | Teclado        |
|-------------------|-------------------|----------------|
| Atender / Entregar| botones           | ESPACIO        |
| Deshacer          | botón DESHACER    | RETROCESO      |
| Ingrediente       | botón del ingrediente | 1-9, 0, Q, E |
| Paginar ingredientes | flechas junto a INGREDIENTES | IZQ / DER |
| Recetario         | botón RECETAS (juego y tienda) | R  |
| Pausa             |                   | P              |

Sin un cliente en el mostrador la cocina permanece cerrada y los botones de
ingredientes no se muestran. Primero pulsa ATENDER (o ESPACIO) para que el
cliente pase al mostrador y revele su pedido.

## Dónde está cada estructura de datos (`core/.../logica/`)

| Estructura                  | Uso en el juego                                                            |
|-----------------------------|----------------------------------------------------------------------------|
| `ColaPrioridad<Cliente>` (min-heap) | Cola de clientes ordenada por prioridad: VIP Gold (1), VIP Silver (2), Común (3). El montículo compara prioridades y el cliente con mayor prioridad (valor más bajo) se atiende primero. Capacidad 10. |
| `Stack<Ingrediente>`            | Plato en construcción (LIFO). `deshacer()` quita el último ingrediente.      |
| `ListaDoble<Ingrediente>`       | Ingredientes disponibles; cada nodo enlaza al anterior y al siguiente. Crece al comprar y permite paginar los botones. |
| `ArbolAVL`                      | Historial de partidas finalizadas (`RegistroPartida`). Se autobalancea con rotaciones AVL y guarda los registros ordenados por puntaje descendente (desempate: día mayor primero), de modo que el recorrido en orden (izquierda, nodo, derecha) los entrega de mejor a peor. `top(5)` obtiene el Top 5 que muestra `FinScreen`. Ver [Top 5 mejores partidas](#top-5-mejores-partidas-árbol-avl). |
| `Grafo`                         | Mapa del restaurante: 11 nodos (estación, cocina, mostrador y 8 mesas) unidos por arcos ponderados en segundos. El chef se desplaza por él y el tiempo de cada viaje sale del camino más corto (Dijkstra, usando `ColaPrioridad` como cola de prioridad). Ver [Grafo del restaurante](#grafo-del-restaurante-desplazamiento-del-chef). |
| `Set<String>`, `Set<Mision>`, `Set<MejoraTemporal>` (`LinkedHashSet` / `HashSet`) | Conjuntos: estado de las mesas (libres = activas − ocupadas), mejoras compradas y activas, catálogo de misiones candidatas y mejoras temporales ganadas por misiones. Ver [Conjuntos](#conjuntos). |
| `Map<String, Receta>` (LinkedHashMap en `Recetario`) | Diccionario de recetas: el nombre es la clave y la `Receta` (tipo de plato + ingredientes en orden) es el valor. El globo del cliente en el mostrador muestra solo el nombre y la imagen de la receta; los ingredientes se consultan en el recetario. |

`ColaPrioridad`, `ArbolAVL`, `ListaDoble` y `Grafo` son implementaciones propias (`logica/`). Los conjuntos, el diccionario de recetas y la pila del plato usan las clases de `java.util` (`LinkedHashSet`, `HashSet`, `LinkedHashMap`, `Stack`).

## Organización

- `modelo/` y `logica/`: reglas del juego. No usan LibGDX, se pueden probar sin abrir ventana.
  - `modelo/Cliente`, `modelo/NivelCliente`: datos del cliente y su nivel VIP.
  - `modelo/Aspecto`: cómo se ve cada cliente (piel, pelo, peinado, camisa, accesorio). Incluye `Aspecto.vip()` para clientes VIP.
  - `logica/Mundo`: constantes de dificultad, lógica de llegada de clientes (VIP y comunes) y entrega de pedidos.
  - `logica/ColaPrioridad`: montículo min-heap para la cola de clientes por prioridad VIP.
  - `logica/Grafo`: grafo ponderado del restaurante (nodos, arcos y camino más corto con Dijkstra). `Mundo.construirGrafo()` lo arma y `Mundo.iniciarViaje()` lo usa para mover al chef.
  - `logica/RegistroPartida` y `logica/ArbolAVL`: historial de partidas ordenado por puntaje (árbol AVL) y Top 5 de mejores partidas.
- `pantallas/`: Menú, Juego, Tienda, Recetas y Fin. `ui/Pincel`: dibuja rectángulos, círculos, degradados, sombras suaves, brillos y texto.
- `ui/Dibujos`: dibuja los clientes, las hamburguesas (capa por capa), las pizzas, los hotdogs y los iconos de ingredientes.
- `modelo/Aspecto`: cómo se ve cada cliente (piel, pelo, peinado, camisa, accesorio). Se sortea al llegar.
- `modelo/Receta` y `modelo/TipoPlato`: nombre, tipo de plato e ingredientes en orden.
- `Mundo.java`: constantes de dificultad (`CAPACIDAD_COLA`, `DURACION_DIA`, `intervaloLlegada()`, `paciencia()`).
- `Catalogo.java`: ingredientes, precios, colores y los básicos del primer día.
- `Recetario.java`: diccionario de recetas y filtro de las que se pueden preparar con la despensa actual.

## Recetas

`Recetario.java` guarda las recetas en un `LinkedHashMap<String, Receta>`: el nombre es la clave y
la `Receta` (tipo de plato + lista de ingredientes en orden) es el valor. Los clientes solo piden
recetas que se puedan preparar con los ingredientes que ya tienes y nunca repiten la misma receta
dos veces seguidas.

Cada receta tiene un `TipoPlato` (`HAMBURGUESA`, `PIZZA` o `HOTDOG`) que decide cómo se dibuja en el
globo del pedido, el plato y el recetario. En la cola solo se ve al cliente y su paciencia: el
pedido se revela al pulsar ATENDER, cuando el cliente pasa al mostrador y se acerca a él. El globo muestra solo el nombre y la imagen de la receta: para ver los ingredientes hay que buscarlos en el recetario. La pizza se ve desde
arriba (masa, salsa, queso y toppings repartidos) y el hotdog de lado (pan, salchicha e
ingredientes).

El primer día empiezas con los básicos: Pan, Carne, Queso, Lechuga, Tomate, Masa, Salsa y Salchicha.
Con ellos ya hay hamburguesas, pizzas y hotdogs posibles. En la tienda se desbloquean Cebolla,
Pimiento, Huevo, Champinón, Tocineta, Pepperoni, Piña y Aguacate, que habilitan las recetas más
elaboradas.

La despensa es una `ListaDoble<Ingrediente>`. Cuando pasas de 12 ingredientes, los botones muestran
una página y las flechas junto a INGREDIENTES (o las teclas IZQ/DER) avanzan y retroceden caminando
por los nodos. Las teclas 1-9, 0, Q y E corresponden siempre a los botones visibles en esa página.

El botón RECETAS (o la tecla R) abre el recetario desde el juego o desde la tienda. Muestra
todas las recetas, marca las que están listas y dice qué ingredientes faltan. El juego queda en
pausa mientras lo consultas; las flechas del teclado cambian de página.

Para agregar una receta, añade una línea `receta("Nombre", TipoPlato.PIZZA, Catalogo.MASA, ...)` en
el bloque estático de `Recetario`. Para agregar un ingrediente nuevo, agrégalo en `Catalogo` y
dibújalo en `Dibujos.icono` (y en `Dibujos.capa` si también puede ir en una hamburguesa). Para un
tipo de plato nuevo, agrégalo a `TipoPlato` y dibújalo en `Dibujos.plato`.

## Sistema VIP y colas separadas

Cuando un cliente llega, puede ser:
- **Común** (prioridad 3): aspecto aleatorio normal, globo blanco.
- **VIP Silver** (prioridad 2): aspecto llamativo en tonos plateados, globo con borde plata.
- **VIP Gold** (prioridad 1): aspecto llamativo en tonos dorados, globo con borde dorado y corona sobre la cabeza.

Reglas de los clientes VIP:
- Son **menos frecuentes** que los comunes (15 % de probabilidad base).
- Se garantiza **al menos 2 VIPs por día** (subiendo la probabilidad mientras no se alcance el mínimo).
- No aparecen hasta pasados **10 segundos** de iniciado el día.
- Nunca llegan dos VIPs uno tras otro (el siguiente siempre es común).
- Tienen **25 % más de paciencia** que los comunes.
- En la zona de espera se dibujan en **dos filas separadas**: comunes arriba y VIPs abajo. La prioridad solo se usa para decidir a quién atender siguiente, no para el orden visual de dibujo.
- Si un VIP recibe un pedido **incorrecto** y el jugador tiene monedas suficientes, se hace un **reembolso de la mitad del valor de la receta** y el cliente no se va enfadado.

## Grafo del restaurante (desplazamiento del chef)

El salón es un grafo ponderado y dirigido (`logica/Grafo.java`) que `Mundo.construirGrafo()` arma al crear la partida. El chef no se teletransporta: para ir de un lugar a otro recorre el grafo y el viaje consume tiempo del día.

**Representación.** Es una lista de adyacencia: un `Map<String, Nodo>` con los nodos (`LinkedHashMap`, conserva el orden de inserción) y un `Map<String, List<Arco>>` con los arcos salientes de cada nodo.
- `Grafo.Nodo`: `id`, `nombre`, `tipo` (`ESTACION`, `MESA`, `COCINA` o `MOSTRADOR`) y la posición `(x, y)` en pantalla donde se dibuja.
- `Grafo.Arco`: `origen`, `destino` y `peso` en segundos (lo que tarda el chef en recorrerlo).
- `agregarArco` crea un arco en un solo sentido; `agregarArcoDoble` crea los dos sentidos con el mismo peso. Todos los pasillos del salón son de doble sentido.

**Nodos y conexiones.** Hay 11 nodos (`estacion`, `cocina`, `mostrador` y `mesa1`…`mesa8`) y 15 conexiones de doble sentido (30 arcos dirigidos):
- `estacion` ↔ `cocina`, `estacion` ↔ `mostrador` y `cocina` ↔ `mostrador`.
- `estacion` ↔ `mesa1` y `estacion` ↔ `mesa4`: las dos mesas más cercanas a la estación, que son la entrada al salón.
- Cada mesa con su vecina de la misma fila (`mesa1`-`mesa2`-`mesa3`, `mesa4`-`mesa5`-`mesa6`, `mesa7`-`mesa8`) y con la de la fila contigua (`mesa1`-`mesa4`, `mesa2`-`mesa5`, `mesa3`-`mesa6`, `mesa4`-`mesa7`, `mesa5`-`mesa8`).

**Pesos.** `Mundo.peso()` calcula el peso de cada arco como la distancia en píxeles entre los dos nodos × 0,006, redondeada y con un mínimo de 1 s. Con las posiciones actuales todos los arcos terminan pesando 1 s, así que el tiempo de un viaje es igual al número de pasillos recorridos: de la cocina a `mesa8` son 4 s (`cocina → estacion → mesa4 → mesa5 → mesa8`). Si se mueven los nodos o se cambia el factor, los pesos se recalculan solos y el camino más corto deja de coincidir con el de menos pasillos.

**Mesas activas.** Las 8 mesas existen siempre como nodos, pero solo se pueden usar las activas: 6 al empezar, +2 con la mejora `sala_ampliada` y +1 con la mejora temporal `MESA_EXTRA` de una misión (máximo 8). `Mundo.mesaActiva()` descarta los clics y los viajes hacia mesas inactivas.

**Camino más corto (Dijkstra).** `Grafo.caminoMasCorto(origen, destino)` devuelve la lista de ids del camino, o una lista vacía si no hay camino o algún id no existe. Reutiliza `ColaPrioridad` (el min-heap propio) como cola de prioridad con entradas `(nodo, distancia)`. Como el montículo no puede disminuir una clave, usa el enfoque perezoso: inserta una entrada nueva cada vez que mejora la distancia a un nodo y descarta las obsoletas al extraerlas. Termina al sacar el destino; su costo es O(E log E). Sobre él se apoyan dos métodos:
- `distancia(origen, destino)`: suma de los pesos del camino más corto (0 si origen y destino coinciden o no hay camino).
- `siguienteHacia(origen, destino)`: segundo nodo del camino, o `null` si el chef ya está en el destino o no hay camino.

**Cómo se usa en el juego.**
- Clic en la cocina, el mostrador o una mesa activa llama a `Mundo.iniciarViaje(destino)`: calcula el camino y su duración con Dijkstra y el chef viaja ese tiempo. Mientras viaja, el reloj del día sigue corriendo y no se puede empezar otro viaje.
- Con el chef en una mesa con un cliente esperando, TOMAR PEDIDO (o ESPACIO) toma su pedido. Los clientes de la cola solo se atienden en el mostrador.
- En la cocina se arma el plato. LISTO (ENTER) lo marca y el chef sale solo hacia el destino de entrega (`getDestinoEntrega()`: la mesa del cliente o el mostrador). El botón SALIR lleva al chef a la estación.
- ENTREGAR (ESPACIO) solo funciona cuando el chef ya llegó al destino (`enDestinoEntrega()`).
- CANCELAR, con el plato listo y el chef frente al cliente, descarta el plato, le quita al cliente el 10 % de su paciencia máxima (`PENALIZACION_CANCELAR`) y manda al chef de vuelta a la cocina por el camino más corto.

## Conjuntos

Los conjuntos del juego son `java.util.Set` (`HashSet` y `LinkedHashSet`), no una clase propia. Se usan donde importa que no haya repetidos o donde basta preguntar si un elemento está o no está:

| Conjunto | Tipo | Dónde | Para qué |
|----------|------|-------|----------|
| `mejorasCompradas` | `HashSet<String>` | `Mundo` | Ids de todas las mejoras compradas (incluye `seguro_comercial`, de un solo uso). Evita volver a ofrecerlas y da el total comprado. |
| `mejorasActivas` | `HashSet<String>` | `Mundo` | Ids de las mejoras permanentes con efecto (todas menos `seguro_comercial`, que solo devuelve una vida). `contains` decide si aplica cada bonificación (`sala_ampliada`, `cafe_clientes`, `proveedor_economico`…). Siempre es un subconjunto de `mejorasCompradas`. |
| `poolObligatorias`, `poolOpcionales` | `LinkedHashSet<Mision>` | `Misiones` | Catálogo de misiones candidatas, sin repetidos. Cada día se copian a una lista, se mezclan con `Collections.shuffle` y se toman 2 obligatorias y `1 + máx(1, día ÷ 3)` opcionales. |
| `mejorasTemporales` | `LinkedHashSet<MejoraTemporal>` | `Misiones` | Mejoras que otorgan algunas misiones al completarse (con cierta probabilidad). Solo se aplican al día siguiente; al ser un conjunto, una misma mejora no se acumula dos veces. Se expone como conjunto no modificable. |
| `yaNotificada` | `LinkedHashSet<Mision>` | `Misiones` | Misiones ya reportadas como completadas hoy, para no pagar su bono dos veces. |

`Mision` no redefine `equals` ni `hashCode`, así que los conjuntos de misiones distinguen por objeto y no por contenido. Alcanza porque cada misión del catálogo se crea una sola vez.

**Estado de las mesas.** `Mundo` expone el estado de las mesas como conjuntos de ids (`"mesa1"`…) y los combina con operaciones de conjuntos (unión y diferencia). Son `LinkedHashSet` para conservar el orden de las mesas, y cada llamada devuelve una copia nueva, así que modificarla no altera la partida:

| Conjunto (método de `Mundo`) | Definición |
|------------------------------|------------|
| `getMesasOcupadas()` | Mesas de `clientesMesa` ∪ la mesa en atención (el cliente sale de `clientesMesa` mientras se le toma el pedido). |
| `getMesasAtendiendo()` | La mesa donde el chef está tomando el pedido (0 o 1 elemento). |
| `getMesasComiendo()` | Mesas cuyo cliente ya recibió su pedido y sigue sentado comiendo (`mesasDespedida`). |
| `getMesasLibres()` | Mesas activas − ocupadas (`removeAll`). |
| `getMesasEsperandoPedido()` | Ocupadas − atendiendo − comiendo. |

`getMesasLibres()` alimenta el contador `LIBRES n/total` del HUD (`JuegoScreen.dibujarMesasLibres`), junto con el aviso «Liberando n» de las mesas cuyo cliente está terminando de comer. Es el único de estos conjuntos que consulta la interfaz hoy: `getMesasEsperandoPedido()` está disponible pero ningún código lo usa todavía.

Relacionado: `Recetario.disponibles()` filtra con `despensa.containsAll(receta.getIngredientes())`, es decir, receta ⊆ despensa, pero lo hace sobre una `List`, no sobre un `Set`.

## Top 5 mejores partidas (árbol AVL)

Cuando `Mundo` pasa a `FIN_JUEGO` (se acabaron las vidas), `JuegoScreen` llama a `FoodFlowGame.registrarPartidaFinalizada()`, que crea un `RegistroPartida` con las estadísticas de la partida y lo inserta en un **árbol AVL** (`logica/ArbolAVL.java`) antes de abrir `FinScreen`. El registro guarda:
- Día alcanzado
- Entregados, perdidos y monedas
- Mesas atendidas (pedidos entregados **correctamente** a clientes sentados en mesa)
- Puntaje = `100 × entregados + 300 × (día − 1) + 10 × mesas atendidas`

**Orden.** `RegistroPartida.compareTo` está invertido a propósito: el «menor» es la mejor partida. Compara por puntaje descendente y, si empatan, gana el que llegó a un día mayor. Por eso la mejor partida queda siempre en el extremo izquierdo del árbol y el recorrido en orden (**izquierda, nodo, derecha**) visita los registros de mejor a peor. Ejemplo: con puntajes 2240, 700 (día 2), 700 (día 1), 610 y 600, el orden del Top es justamente ese.

**Balanceo.** Cada nodo guarda su altura (hoja = 1, subárbol vacío = 0) y el factor de balance es `altura(izquierda) − altura(derecha)`. Tras cada inserción recursiva se recalcula la altura al volver por el camino y, si el factor sale de [−1, 1], se corrige con una rotación simple (izquierda-izquierda o derecha-derecha) o doble (izquierda-derecha o derecha-izquierda). Insertar cuesta O(log n). El árbol no permite eliminar registros sueltos; `limpiar()` lo vacía por completo.

**Duplicados.** Si el registro nuevo compara igual que uno existente, no se inserta. Esa comparación solo mira el puntaje y el día: dos partidas con el mismo puntaje y el mismo día cuentan como la misma aunque difieran en perdidos o monedas (o en cómo se reparte el puntaje entre entregados y mesas), y solo se conserva la primera.

**Top 5.** `top(limite)` hace ese recorrido en orden y se detiene al reunir `limite` registros (cuesta O(log n + límite)). El árbol no sabe nada del 5: es `FinScreen` quien pide `top(5)`. Cada fila muestra la posición (1.º en dorado, 2.º en plateado, 3.º en bronce y el resto en tono crema), el día, los entregados, los perdidos, las mesas atendidas y el puntaje. Las monedas se guardan en el registro pero no aparecen en el Top.

**Nuevo récord.** Antes de insertar, `registrarPartidaFinalizada()` consulta `top(1)`: si el puntaje supera estrictamente al mejor anterior (o es la primera partida registrada), `FinScreen` muestra «NUEVO RECORD».

**Alcance del historial.** `FoodFlowGame.arbolPartidas` se crea una sola vez en `create()` y sobrevive a `nuevaPartida()`, así que el Top acumula las partidas de la sesión. Vive solo en memoria: se pierde al cerrar el juego.

## Imágenes (carpeta `assets/`)

- `nubes.jpg`: paisaje que se ve por la ventana del restaurante.
- `madera.jpg`: suelo del restaurante y mostrador.
- `fondo_menu.png`: ilustración del menú principal (diner al atardecer).
- `fondo_tienda.png`: despensa de la tienda entre días.
- `fondo_fin.png`: calle de noche para la pantalla final.
- `restaurante_logo.*`: logo original del restaurante (opcional).
- `logo_chef.png`: versión reducida del logo (300 px) que se muestra en el menú y en la pausa (opcional).
- `suelo_baldosas.png`, `pared_friso.png`, `encimera_marmol.png`: texturas repetibles del salón (suelo de baldosas, pared con friso y tapa del mostrador).
- `azulejo_cocina.png`, `acero_cepillado.png`: texturas repetibles de la cocina (pared de azulejos y encimera de acero).
- `fuentes/texto.*` y `fuentes/titulo.*`: fuentes de campo de distancia (SDF) generadas desde **Nunito ExtraBold** (texto) y **Lilita One** (títulos), ambas con licencia SIL Open Font License 1.1.

Para cambiarlas, reemplaza el archivo con el mismo nombre o edita los nombres en `FoodFlowGame.create()`. Se buscan tal cual y con la primera letra en mayúscula (`Nubes.jpg`, `Madera.jpg`), así que también funcionan en Linux y macOS.
Se ajustan al área sin deformarse y se recortan para cubrir su espacio.
Si una imagen falta, el juego usa un color liso y sigue funcionando.

- `campana.wav` (opcional): sonido que suena al pulsar ATENDER. Si falta, el juego sigue sin sonido.

La ventana arranca en modo `960 x 540` y el juego se dibuja en `960 x 600` (3:2), escalado a la ventana.

## Notas

- Los textos usan fuentes de **campo de distancia** (`assets/fuentes/`) dibujadas con un pequeño shader en `Pincel`: se ven nítidos a cualquier tamaño y permiten contornos limpios. Cubren el latín básico y extendido (eñe, tildes, ¿ ¡ y •). Si esos archivos faltan, `Pincel` vuelve a la fuente por defecto de LibGDX y el juego sigue funcionando.
- Para cambiar la tipografía: genera otro par `.fnt` + `.png` con el mismo formato (cualquier herramienta que exporte BMFont con efecto *distance field*, p. ej. Hiero) y ajusta los tamaños en `Pincel.cargarFuentes()`.
- Los degradados usan colores por vértice (sin bandas) y las sombras y resplandores usan texturas suaves generadas al iniciar; `Pincel.panel`, `boton`, `botonCuerpo`, `sombraSuave`, `halo`, `manchaSuave`, `haz` y `vineta` son las piezas reutilizables.
- La interfaz, los clientes, el chef y la comida se dibujan con formas; los fondos son imágenes. La cara de cada cliente cambia con su paciencia: sonríe, se pone serio y se enoja.
- El chef ocupa un puesto fijo detras del mostrador y no se mueve horizontalmente; su silueta (toque alto) se asemeja al del logo del restaurante. Al pulsar ATENDER suena una campana y el cliente se acerca al mostrador. Los clientes de la cola se reparten en dos filas para que quepan los 10. Un mostrador vertical blanco separa al chef de los clientes.
- El primer Pan del plato es la base; cualquier otro Pan se dibuja como tapa con ajonjolí.
  En la pizza la base es la Masa y en el hotdog el Pan de los extremos es el pan de abajo y la tapa.
- Para ingredientes nuevos: agrégalos en `Catalogo` y dibújalos en `Dibujos.icono` (icono suelto de la tienda, botones y recetas); si pueden ir en una hamburguesa, también en `Dibujos.capa`.
- Para usar imágenes en vez de formas, ponlas en `assets/` y cárgalas con `Texture`.
