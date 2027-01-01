package com.garza.tortilleriaerp.ui

import android.content.Context

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.zIndex
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.iniciarVigilanciaRed
import com.garza.tortilleriaerp.data.programarSubidaAutomatica
import com.garza.tortilleriaerp.data.programarSubidaConfig
import com.garza.tortilleriaerp.data.guardarConfigGlobal
import com.garza.tortilleriaerp.data.leerConfigGlobal
import com.garza.tortilleriaerp.data.Rol
import com.garza.tortilleriaerp.data.sincronizarCatalogo
import com.garza.tortilleriaerp.data.ColorCategoria
import com.garza.tortilleriaerp.data.EstadoTicket
import com.garza.tortilleriaerp.data.LineaBorrador
import com.garza.tortilleriaerp.data.Producto
import com.garza.tortilleriaerp.data.TicketBorrador
import com.garza.tortilleriaerp.data.UsoVariante
import com.garza.tortilleriaerp.data.Unidad
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.cargarBorrador
import com.garza.tortilleriaerp.data.eliminarTicketGuardado
import com.garza.tortilleriaerp.data.TipoEventoMuse
import com.garza.tortilleriaerp.data.guardarBorradorComoPedido
import com.garza.tortilleriaerp.data.guardarTicket
import com.garza.tortilleriaerp.data.registrarEventoMuse
import com.garza.tortilleriaerp.util.cantidadTexto
import com.garza.tortilleriaerp.util.fechaHoraTexto
import com.garza.tortilleriaerp.util.horaAmPm
import com.garza.tortilleriaerp.util.hoyFechaDia
import com.garza.tortilleriaerp.util.pesos
import com.garza.tortilleriaerp.util.textoAPesosCentavos
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Pantalla 5 — Ventas / Tickets (APROBADA).
 * Pestañas Tortilla | Masa | Fritura, cuadros de producto, tocar
 * pide kg/litros (por pieza entra +1 por toque, sin
 * teclado), líneas con Editar/Quitar, total, Cobrar,
 * Guardar sin cobrar / Tickets guardados (el mismo botón cambia
 * solo), Cancelar. Menú ☰: Recibos, Entrada/Retiro, Terminar turno.
 * Horizontal: productos izquierda, ticket derecha. Vertical: columna.
 *
 * El ticket en curso vive en App (borrador) para no perderse al ir
 * a Cobrar y volver.
 *
 * LO MÁS FRECUENTE (2026-12-19, estilo Loyverse): primera
 * pestaña con los favoritos elegidos aunque sean de categorías
 * diferentes. El Admin entra a "Editar frecuentes": la X de un
 * cuadro lo quita y un cuadro vacío agrega cualquier producto
 * (buscador); "Hecho" sale. Se sincroniza a todas las tablets
 * (frecuente/frecuente_orden en Supabase). Precargados una sola
 * vez con los favoritos que temotobi tenía en Loyverse.
 */

const val PESTANA_FRECUENTES = "Lo más frecuente"

// Favoritos de su pantalla de Loyverse (foto 2026-12-19), en
// ese orden. Solo se precargan los que existan en el catálogo.
val FRECUENTES_PRECARGA = listOf(
    "\$1 de Tortillas", "Tortillas", "Papel/Bolsa", "Masa",
    "Frijol Cocido", "Salsas", "Plato Sopa", "Queso Fresco",
    "1/4kg Queso Oaxaca", "Tortillas de Harina", "Sope normal",
    "Plato de Pozole", "1 Peso", "1L Atole Blanco", "Totopos"
)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VentasScreen(
    db: AppDatabase,
    usuario: Usuario,
    borrador: TicketBorrador,
    onBorradorChange: (TicketBorrador) -> Unit,
    diaCerrado: Boolean,
    onVolver: () -> Unit,
    onCobrar: (TicketBorrador) -> Unit,
    onRecibos: () -> Unit,
    onCaja: () -> Unit,
    onTurno: () -> Unit,
    onImprimir: ((folio: Long) -> Unit)? = null,
    onCompartir: ((folio: Long) -> Unit)? = null
) {
    val alcance = rememberCoroutineScope()
    val estadoMenu = rememberDrawerState(DrawerValue.Closed)

    // Sync automática: al abrir Ventas se baja el catálogo y
    // se revisa cada 45 s mientras Ventas esté abierta; la
    // vigilancia de red sincroniza en cuanto vuelve internet.
    // La bajada solo actualiza el catálogo en Room: el ticket
    // en curso no se toca. Sin internet se vende con lo local.
    val contextoVentas = LocalContext.current
    LaunchedEffect(Unit) {
        iniciarVigilanciaRed(contextoVentas, db)
        while (true) {
            sincronizarCatalogo(db)
            delay(45_000)
        }
    }
    var categoria by remember { mutableStateOf(PESTANA_FRECUENTES) }
    // Detalle 21 dic: cada vendedor acomoda el orden de las
    // pestanas de categorias a su gusto, en su propio aparato
    // y con su propio usuario (tablet compartida: cada quien
    // ve el suyo). Solo preferencias locales: NO se sincroniza,
    // NO toca Room ni el catalogo, cualquier vendedor puede
    // (no solo Admin). Se reordena en un modo deliberado
    // ("Ordenar" al final de las pestanas, flechas en cada
    // categoria, "Hecho" para salir) para no mover nada por
    // accidente vendiendo. "Lo mas frecuente" queda fija
    // primero: no es una categoria.
    var ordenandoCategorias by remember { mutableStateOf(false) }
    // Orden de categorias GLOBAL (38): el mismo en todas
    // las tablets; si aun no hay config global se usa el
    // orden local viejo de este usuario como semilla.
    var ordenCategoriasGuardado by remember(usuario.usuario) {
        mutableStateOf(
            leerConfigGlobal(contextoVentas, "orden_categorias")
                ?.first?.split("|")?.filter { it.isNotBlank() }
                ?: contextoVentas.getSharedPreferences(
                    "garza_ventas", Context.MODE_PRIVATE
                ).getString(
                    "orden_categorias_" +
                        usuario.usuario.lowercase(),
                    null
                )?.split("\u001F")?.filter { it.isNotBlank() }
                ?: emptyList()
        )
    }
    // Modo edición de favoritos (solo Admin, estilo Loyverse).
    var editandoFrecuentes by remember { mutableStateOf(false) }
    var eligiendoFrecuente by remember { mutableStateOf(false) }
    // Lupa de búsqueda rápida de productos (fin de día 19 dic).
    var buscando by remember { mutableStateOf(false) }

    // Precarga de favoritos, una sola vez y solo desde la
    // tablet Admin (que es la que sube el catálogo): marca los
    // de la foto de Loyverse que existan. Si el Admin luego
    // quita todos, no vuelven solos.
    LaunchedEffect(Unit) {
        val config = db.configuracionDao().obtener()
        if (config != null && config.esTabletAdmin &&
            !config.frecuentesPrecargados
        ) {
            val todos = db.productoDao().todosAhora()
            if (todos.isNotEmpty()) {
                if (todos.none { it.frecuente }) {
                    FRECUENTES_PRECARGA.forEachIndexed { orden, nombre ->
                        todos.filter {
                            it.activo && nombreNormalizado(it.nombre) ==
                                nombreNormalizado(nombre)
                        }.forEach {
                            db.productoDao().marcarFrecuente(
                                it.id, true, orden
                            )
                        }
                    }
                    programarSubidaAutomatica(db)
                }
                db.configuracionDao().actualizar(
                    config.copy(frecuentesPrecargados = true)
                )
            }
        }
    }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var productoCantidad by remember { mutableStateOf<Producto?>(null) }
    // Grupo con variantes (estilo Loyverse): un solo boton en
    // Ventas y al tocarlo se despliegan las opciones.
    var grupoVariantes by remember {
        mutableStateOf<List<Producto>?>(null)
    }
    var lineaEditando by remember { mutableStateOf<Int?>(null) }
    var mostrarGuardados by remember { mutableStateOf(false) }
    var guardando by remember { mutableStateOf(false) }
    var folioParaImprimir by remember { mutableStateOf<Long?>(null) }
    var hayImpresoraGuardado by remember {
        mutableStateOf(false)
    }

    // Pestañas: base + categorías dadas de alta en Productos +
    // las que ya usan los productos (arreglo 7).
    val flujoCategorias = remember { db.categoriaDao().todas() }
    val categoriasGuardadas by flujoCategorias
        .collectAsState(initial = emptyList())
    // Color de cada categoría (arreglo 8, estilo Loyverse).
    val coloresCategoria = categoriasGuardadas.associate {
        it.nombre.lowercase() to it.color
    }
    val flujoCategoriasEnUso = remember {
        db.productoDao().categoriasEnUso()
    }
    val categoriasEnUso by flujoCategoriasEnUso
        .collectAsState(initial = emptyList())
    // Categoría eliminada (activo=false) sin productos en uso:
    // ya no sale como pestaña en ninguna tablet.
    val eliminadas = categoriasGuardadas.filter { !it.activo }
        .map { it.nombre.lowercase() }.toSet()
    // Categoría eliminada NO aparece en Ventas, aunque queden
    // productos con ese texto o sea una base (Tortilla/Masa/
    // Fritura): antes la excepción de "en uso" y las base fijas
    // la hacían seguir saliendo tras borrarla.
    val categoriasCatalogo = (
        categoriasGuardadas.filter { it.activo }.map { it.nombre } +
            categoriasEnUso
        ).distinctBy { it.lowercase() }
        .filterNot { it.lowercase() in eliminadas }
        .filterNot { it == PESTANA_FRECUENTES }
    // Orden personal del vendedor: primero las que ya acomodo
    // (si una desaparecio del catalogo simplemente no sale y
    // no rompe nada); las nuevas que aparezcan van al final,
    // en el orden del catalogo, sin perder lo guardado.
    val enOrdenGuardado = ordenCategoriasGuardado.mapNotNull {
        guardada ->
        categoriasCatalogo.firstOrNull {
            it.equals(guardada, ignoreCase = true)
        }
    }.distinctBy { it.lowercase() }
    val categorias = listOf(PESTANA_FRECUENTES) + enOrdenGuardado +
        categoriasCatalogo.filterNot { cat ->
            enOrdenGuardado.any { it.equals(cat, ignoreCase = true) }
        }
    fun marcarConfigAplicada(nombre: String) {
        val ts = leerConfigGlobal(contextoVentas, nombre)
            ?.second ?: return
        contextoVentas.getSharedPreferences(
            "garza_ventas", Context.MODE_PRIVATE
        ).edit().putLong("config_ts_" + nombre, ts).apply()
    }
    fun configAplicadaTs(nombre: String): Long =
        contextoVentas.getSharedPreferences(
            "garza_ventas", Context.MODE_PRIVATE
        ).getLong("config_ts_" + nombre, 0L)
    fun moverCategoria(nombre: String, delta: Int) {
        val lista = categorias.drop(1).toMutableList()
        val desde = lista.indexOfFirst {
            it.equals(nombre, ignoreCase = true)
        }
        val hasta = desde + delta
        if (desde < 0 || hasta !in lista.indices) return
        val movida = lista.removeAt(desde)
        lista.add(hasta, movida)
        ordenCategoriasGuardado = lista
        contextoVentas.getSharedPreferences(
            "garza_ventas", Context.MODE_PRIVATE
        ).edit().putString(
            "orden_categorias_" + usuario.usuario.lowercase(),
            lista.joinToString("\u001F")
        ).apply()
        // Global (38): viaja a las demas tablets y gana
        // el cambio mas reciente.
        guardarConfigGlobal(
            contextoVentas, "orden_categorias",
            lista.joinToString("|")
        )
        marcarConfigAplicada("orden_categorias")
        programarSubidaConfig(db)
    }
    // Publica la lista global de frecuentes (uuids en
    // orden). La lista nueva reemplaza entera a la vieja:
    // un frecuente quitado no resucita en otra tablet.
    suspend fun publicarFrecuentes() {
        val uuids = db.productoDao().todosAhora()
            .filter { it.frecuente && it.uuid.isNotBlank() }
            .sortedWith(
                compareBy({ it.frecuenteOrden }, { it.nombre })
            ).map { it.uuid }
        guardarConfigGlobal(
            contextoVentas, "frecuentes",
            uuids.joinToString("|")
        )
        marcarConfigAplicada("frecuentes")
        programarSubidaConfig(db)
    }
    // Aplica config global bajada de otra tablet, si es
    // mas nueva que la ultima aplicada aqui. Corre al
    // abrir Ventas y cada pocos segundos mientras esta
    // abierta (la sync baja cada 45 s).
    LaunchedEffect(Unit) {
        while (true) {
            try {
                val cats = leerConfigGlobal(
                    contextoVentas, "orden_categorias"
                )
                if (cats != null && cats.second >
                    configAplicadaTs("orden_categorias") &&
                    !ordenandoCategorias
                ) {
                    ordenCategoriasGuardado = cats.first
                        .split("|").filter { it.isNotBlank() }
                    marcarConfigAplicada("orden_categorias")
                }
                val frec = leerConfigGlobal(
                    contextoVentas, "frecuentes"
                )
                if (frec != null && frec.second >
                    configAplicadaTs("frecuentes") &&
                    !editandoFrecuentes
                ) {
                    val uuids = frec.first.split("|")
                        .filter { it.isNotBlank() }
                    val ordenPorUuid = uuids.withIndex()
                        .associate { it.value to it.index }
                    db.productoDao().todosAhora().forEach { prod ->
                        val orden = ordenPorUuid[prod.uuid]
                        val debeSer = orden != null
                        if (prod.frecuente != debeSer ||
                            (debeSer &&
                                prod.frecuenteOrden != orden)
                        ) {
                            db.productoDao().marcarFrecuente(
                                prod.id, debeSer, orden ?: 0
                            )
                        }
                    }
                    marcarConfigAplicada("frecuentes")
                }
            } catch (e: Exception) {
                // Config global nunca atora Ventas.
            }
            delay(8_000)
        }
    }
    val categoriaActual =
        if (categoria in categorias) categoria else categorias.first()
    val esFrecuentes = categoriaActual == PESTANA_FRECUENTES

    // Room avisa solo cuando cambia la tabla: un producto nuevo
    // activo aparece en su pestaña sin reiniciar la app, venga
    // del alta en esta tablet o de la bajada automática.
    val flujoProductos = remember(categoriaActual) {
        if (categoriaActual == PESTANA_FRECUENTES)
            db.productoDao().frecuentes()
        else db.productoDao().activosPorCategoria(categoriaActual)
    }
    val productos by flujoProductos
        .collectAsState(initial = emptyList())
    // Para el buscador de favoritos (solo se usa al agregar).
    val flujoActivos = remember { db.productoDao().activosTodos() }
    val productosActivos by flujoActivos
        .collectAsState(initial = emptyList())
    // Precarga de miniaturas (38): calentar cache al
    // abrir Ventas para cambiar de pantalla sin espera.
    LaunchedEffect(productosActivos.size) {
        if (productosActivos.isNotEmpty()) {
            precargarImagenesProductos(
                contextoVentas, productosActivos
            )
        }
    }
    // Uso reciente de variantes (compilacion 8): ultimos 70
    // dias de tickets locales, igual ventana que la seccion
    // Muse. Sirve solo para ordenar el dialogo de variantes
    // de mas pedida a menos y preseleccionar la mas usada;
    // sin historial el orden queda como hoy.
    val desdeDiaUso = remember {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -70)
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }
    val flujoUsoVariantes = remember(desdeDiaUso) {
        db.ticketDetalleDao().usoRecientePorProducto(desdeDiaUso)
    }
    val usoVariantes by flujoUsoVariantes
        .collectAsState(initial = emptyList())
    val usoPorProducto = remember(usoVariantes) {
        usoVariantes.associateBy { it.productoId }
    }
    // "Usualmente se vende con" (compilacion 9): pares
    // aprendidos de los tickets locales (70 dias, minimo 2
    // veces juntos) y, si aun no hay historial, la regla
    // segura de temotobi: tortilla -> Papel/Bolsa. Es solo
    // una sugerencia discreta bajo el ticket: un toque la
    // agrega, ignorarla no estorba y nada entra solo.
    val flujoPares = remember(desdeDiaUso) {
        db.ticketDetalleDao().paresUsuales(desdeDiaUso)
    }
    val paresUsuales by flujoPares
        .collectAsState(initial = emptyList())
    var sugerenciaDescartada by remember {
        mutableStateOf<String?>(null)
    }
    val ultimaLinea = borrador.lineas.lastOrNull()
    val idsEnTicket = borrador.lineas.map { it.productoId }.toSet()
    val productoSugerido: Producto? = run {
        if (ultimaLinea == null) return@run null
        val aprendido = paresUsuales
            .filter {
                it.productoId == ultimaLinea.productoId &&
                    it.acompananteId !in idsEnTicket
            }
            .maxByOrNull { it.veces }
            ?.let { par ->
                productosActivos.firstOrNull {
                    it.id == par.acompananteId
                }
            }
        if (aprendido != null) return@run aprendido
        // Regla segura: tortilla (no harina) lleva papel.
        val nombreUltima = nombreNormalizado(ultimaLinea.nombre)
        val esTortilla = nombreUltima.contains("tortilla") &&
            !nombreUltima.contains("harina")
        if (!esTortilla) return@run null
        val papeles = productosActivos.filter {
            nombreNormalizado(it.nombre) == "papel/bolsa" &&
                it.id !in idsEnTicket
        }
        // La variante de papel mas usada; sin historial,
        // la primera del catalogo.
        papeles.maxByOrNull {
            usoPorProducto[it.id]?.lineas ?: 0
        } ?: papeles.firstOrNull()
    }
    val claveSugerencia = if (ultimaLinea != null &&
        productoSugerido != null
    ) "${ultimaLinea.productoId}->${productoSugerido.id}"
    else null
    val sugerenciaVisible =
        if (claveSugerencia != null &&
            claveSugerencia != sugerenciaDescartada
        ) productoSugerido else null
    // Estilo de tarjetas de frecuentes elegido en Apariencia
    // (por tablet): FONDO / IZQUIERDA / ARRIBA.
    val flujoConfig = remember { db.configuracionDao().observar() }
    val configActual by flujoConfig.collectAsState(initial = null)
    val estiloFrecuentes = configActual?.estiloFrecuentes ?: "FONDO"

    // Detalle 21 dic: producto por PIEZA (no granel) se agrega
    // +1 por toque, sin abrir cantidad/teclado; toques repetidos
    // suman en la misma linea (que pasa al final del ticket
    // para que siempre se vea lo que acaba de entrar). KG y
    // LITRO siguen pidiendo cantidad como hasta hoy. Nunca se
    // suma sobre una linea por pesar: esas solo nacen en
    // Pedidos y se cobran al pesar.
    fun agregarUnaPieza(producto: Producto, nombre: String) {
        val indice = borrador.lineas.indexOfFirst { linea ->
            linea.productoId == producto.id &&
                linea.nombre == nombre &&
                linea.unidad == Unidad.PIEZA &&
                linea.precioUnitarioCentavos ==
                    producto.precioCentavos &&
                !linea.porPesar && linea.unidadVenta.isBlank()
        }
        val lineas = if (indice >= 0) {
            val linea = borrador.lineas[indice]
            borrador.lineas.filterIndexed { i, _ -> i != indice } +
                linea.copy(cantidad = linea.cantidad + 1.0)
        } else {
            borrador.lineas + LineaBorrador(
                productoId = producto.id,
                nombre = nombre,
                cantidad = 1.0,
                unidad = producto.unidad,
                precioUnitarioCentavos = producto.precioCentavos
            )
        }
        onBorradorChange(
            borrador.copy(
                inicioVentaEn = if (borrador.lineas.isEmpty())
                    System.currentTimeMillis()
                else borrador.inicioVentaEn,
                lineas = lineas
            )
        )
        mensaje = null
    }

    // Toque en un cuadro de producto (categoria, frecuentes o
    // lupa): pieza entra directo +1; granel pide cantidad.
    // Medicion Muse 37: toques por venta (F1) y ms de
    // respuesta al toque (T2). Nunca bloquea la venta.
    var toquesVenta by remember { mutableStateOf(0) }
    fun tocarProducto(producto: Producto) {
        val inicioToque = System.nanoTime()
        toquesVenta++
        if (producto.unidad == Unidad.PIEZA)
            agregarUnaPieza(producto, producto.nombre)
        else productoCantidad = producto
        // T2 (38): hasta el siguiente cuadro dibujado,
        // no solo lo que tarda la funcion (daba 0 ms).
        alcance.launch {
            withFrameNanos { }
            val msToque = ((System.nanoTime() - inicioToque) /
                1_000_000).coerceAtLeast(1)
            registrarEventoMuse(
                db, TipoEventoMuse.RESPUESTA_TOQUE,
                detalle = "VENTAS", valorCentavos = msToque,
                usuarioNombre = usuario.nombre
            )
        }
    }

    // Ni cobrar ni guardar exigen cliente (detalle 21 dic):
    // al cobrar va "Público en general" y al guardar sin
    // cobrar, si el campo va vacio, se autorrellena con
    // fecha + hora + folio (ver guardarTicket). Si escribio
    // cliente, se respeta tal cual en ambos casos.
    fun validar(): Boolean {
        if (diaCerrado) {
            mensaje = "El día ya está cerrado. No se pueden registrar ventas hoy."
            return false
        }
        if (borrador.lineas.isEmpty()) {
            mensaje = "Falta un producto"
            return false
        }
        if (borrador.totalCentavos < borrador.montoAbonadoCentavos) {
            mensaje = "El total no puede quedar menor que los abonos " +
                "ya recibidos (${pesos(borrador.montoAbonadoCentavos)})"
            return false
        }
        return true
    }

    fun cobrar() {
        if (!validar()) return
        if (toquesVenta > 0) {
            val toques = toquesVenta
            toquesVenta = 0
            alcance.launch {
                registrarEventoMuse(
                    db, TipoEventoMuse.TOQUES_FLUJO,
                    detalle = "VENTA", cantidad = toques,
                    usuarioNombre = usuario.nombre
                )
            }
        }
        val conTiempo = borrador.copy(
            inicioCobroEn = System.currentTimeMillis()
        )
        val listo = if (conTiempo.cliente.isBlank())
            conTiempo.copy(cliente = "Público en general")
        else conTiempo
        onBorradorChange(listo)
        onCobrar(listo)
    }

    // Guardar sin cobrar (compilacion 9): ya no hay campo
    // cliente en el panel (quitaba espacio). Al guardar
    // sale un flotante con el cliente YA LLENO: si el
    // ticket trae cliente/pedido se conserva; si no, la
    // referencia "#folio - fecha hora" lista para guardar
    // de un toque o escribir el nombre encima.
    var mostrarGuardarCliente by remember {
        mutableStateOf(false)
    }
    var clienteGuardarTexto by remember { mutableStateOf("") }
    var estampaGuardar by remember { mutableStateOf("") }
    var folioPrevistoGuardar by remember { mutableStateOf(0L) }

    fun pedirGuardar() {
        if (borrador.lineas.isEmpty()) {
            mostrarGuardados = true
            return
        }
        if (!validar() || guardando) return
        alcance.launch {
            val folioPrevisto = borrador.ticketId
                ?: (db.ticketDao().maxId() + 1)
            folioPrevistoGuardar = folioPrevisto
            estampaGuardar = "#$folioPrevisto \u00B7 " +
                fechaHoraTexto(System.currentTimeMillis())
            clienteGuardarTexto =
                borrador.cliente.ifBlank { estampaGuardar }
            mostrarGuardarCliente = true
        }
    }

    fun guardarConCliente() {
        if (guardando) return
        val texto = clienteGuardarTexto.trim()
            .ifBlank { estampaGuardar }
        val eraEstampa = texto == estampaGuardar
        mostrarGuardarCliente = false
        guardando = true
        alcance.launch {
            val folio = guardarTicket(
                db, borrador.copy(cliente = texto),
                EstadoTicket.POR_COBRAR, null,
                usuario.id
            )
            // Si el folio real no fue el previsto (otra
            // tablet metio un ticket en el inter) y el
            // cliente era la estampa automatica, se corrige
            // con el folio verdadero. Un nombre escrito a
            // mano nunca se toca.
            if (eraEstampa && folio > 0 &&
                folio != folioPrevistoGuardar
            ) {
                val corregida = "#$folio \u00B7 " +
                    estampaGuardar.substringAfter("\u00B7 ")
                db.ticketDao().actualizarCliente(
                    folio, corregida,
                    System.currentTimeMillis()
                )
            }
            guardando = false
            onBorradorChange(TicketBorrador())
            mensaje =
                "Ticket guardado sin cobrar, folio $folio"
            val mac = db.configuracionDao()
                .obtener()?.impresoraMac
            hayImpresoraGuardado =
                onImprimir != null && !mac.isNullOrBlank()
            if (folio > 0 &&
                (hayImpresoraGuardado || onCompartir != null)
            ) {
                folioParaImprimir = folio
            }
        }
    }

    // Guardar como pedido: el ticket en curso se vuelve
    // pedido para recoger (nombre + fecha/hora AM/PM, hoy
    // por defecto) con su ticket POR_COBRAR enlazado. No
    // toca Guardar sin cobrar: es un boton aparte y solo
    // sale con productos en el ticket.
    var mostrarGuardarPedido by remember { mutableStateOf(false) }
    var clientePedidoTexto by remember { mutableStateOf("") }
    var fechaPedidoTexto by remember { mutableStateOf("") }
    // "HH:mm" 24h como se guarda; se muestra en AM/PM.
    var horaPedidoTexto by remember { mutableStateOf("12:00") }
    var errorGuardarPedido by remember {
        mutableStateOf<String?>(null)
    }
    var mostrarCalendarioPedido by remember {
        mutableStateOf(false)
    }
    var mostrarRelojPedido by remember { mutableStateOf(false) }

    fun pedirGuardarComoPedido() {
        if (borrador.lineas.isEmpty()) return
        if (!validar() || guardando) return
        // Nombre ya escrito se conserva; la estampa
        // "#folio - fecha" y "Publico en general" no son
        // nombre de pedido: el campo arranca vacio.
        val clienteActual = borrador.cliente.trim()
        clientePedidoTexto = if (
            clienteActual.startsWith("#") ||
            clienteActual.equals("Público en general", true)
        ) "" else clienteActual
        fechaPedidoTexto = hoyFechaDia()
        val ahoraCal = Calendar.getInstance()
        horaPedidoTexto = String.format(
            Locale.US, "%02d:%02d",
            ahoraCal.get(Calendar.HOUR_OF_DAY),
            ahoraCal.get(Calendar.MINUTE)
        )
        errorGuardarPedido = null
        mostrarGuardarPedido = true
    }

    fun guardarComoPedido() {
        if (guardando) return
        val nombre = clientePedidoTexto.trim()
        if (nombre.isBlank()) {
            errorGuardarPedido =
                "Falta el nombre de quien recoge"
            return
        }
        guardando = true
        errorGuardarPedido = null
        alcance.launch {
            val pedidoId = guardarBorradorComoPedido(
                db, borrador, nombre,
                fechaPedidoTexto, horaPedidoTexto, usuario
            )
            guardando = false
            if (pedidoId > 0) {
                mostrarGuardarPedido = false
                onBorradorChange(TicketBorrador())
                val fechaMensaje = try {
                    LocalDate.parse(fechaPedidoTexto).format(
                        DateTimeFormatter.ofPattern(
                            "EEE d MMM",
                            Locale.forLanguageTag("es-419")
                        )
                    )
                } catch (e: Exception) {
                    fechaPedidoTexto
                }
                mensaje = "Pedido guardado para $nombre · " +
                    fechaMensaje + " " +
                    horaAmPm(horaPedidoTexto) +
                    " (ticket por cobrar en Ventas)"
            } else {
                // No se guardo nada: el borrador sigue
                // intacto y el flotante queda abierto.
                errorGuardarPedido = when (pedidoId) {
                    -3L -> "Este ticket ya es de un pedido: " +
                        "editalo en Pedidos."
                    -4L -> "Ya hay un pedido igual para " +
                        "$nombre a esa hora: revisalo en " +
                        "Pedidos antes de duplicarlo."
                    -2L -> "Revisa la fecha de recogida."
                    else -> "No se pudo guardar como pedido. " +
                        "Revisa el total y los abonos."
                }
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = estadoMenu,
        drawerContent = {
            ModalDrawerSheet {
                Text(
                    "Menú de Ventas",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = CafeGarza,
                    modifier = Modifier.padding(16.dp)
                )
                NavigationDrawerItem(
                    label = { Text("Recibos") },
                    selected = false,
                    onClick = {
                        alcance.launch { estadoMenu.close() }
                        onRecibos()
                    }
                )
                NavigationDrawerItem(
                    label = { Text("Entrada / Retiro de caja") },
                    selected = false,
                    onClick = {
                        alcance.launch { estadoMenu.close() }
                        onCaja()
                    }
                )
                NavigationDrawerItem(
                    label = { Text("Terminar turno") },
                    selected = false,
                    onClick = {
                        alcance.launch { estadoMenu.close() }
                        onTurno()
                    }
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                NavigationDrawerItem(
                    label = {
                        Text("Sincronizar catálogo ahora (respaldo)")
                    },
                    selected = false,
                    onClick = {
                        alcance.launch {
                            estadoMenu.close()
                            mensaje = sincronizarCatalogo(db).mensaje
                        }
                    }
                )
                NavigationDrawerItem(
                    label = { Text("Volver a Inicio") },
                    selected = false,
                    onClick = {
                        alcance.launch { estadoMenu.close() }
                        onVolver()
                    }
                )
            }
        }
    ) {
        // Detalle 21 dic: las alertas (semaforo), la lupa y
        // las rayitas van a la IZQUIERDA de la barra. En
        // horizontal la barra solo cubre la columna de
        // productos y el panel del ticket sube hasta el
        // margen superior de la pantalla, aprovechando el
        // area que antes quedaba en desuso sobre el ticket
        // (foto 13:25: el ticket se veia recortado por esa
        // franja). En vertical la barra sigue arriba de todo
        // y el ticket va abajo, como hoy.
        val barraSuperiorVentas: @Composable () -> Unit = {
            EncabezadoGarza(
                titulo = "Ventas",
                onVolver = onVolver,
                // Correccion 21 dic tarde: flecha + logo +
                // GARZA a la izquierda; alerta, lupa y
                // rayitas a la DERECHA de la barra, pegados
                // al area del ticket sin meterse en ella
                // (en horizontal la barra solo cubre la
                // columna de productos).
                accionDerecha = {
                    Row(
                        verticalAlignment =
                            androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        SemaforoPedidos(db)
                        IconButton(onClick = { buscando = true }) {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription =
                                    "Buscar producto",
                                tint = Color.White
                            )
                        }
                        IconButton(onClick = {
                            alcance.launch { estadoMenu.open() }
                        }) {
                            Icon(
                                Icons.Filled.Menu,
                                contentDescription =
                                    "Menú de Ventas",
                                tint = Color.White
                            )
                        }
                    }
                }
            )
            IndicadorSincronizacion(
                modifier = Modifier.padding(
                    horizontal = 16.dp, vertical = 4.dp
                )
            )
            if (diaCerrado) {
                Text(
                    "El día ya está cerrado. Las ventas se registran mañana.",
                    color = RojoError,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(
                        horizontal = 16.dp, vertical = 8.dp
                    )
                )
            }
        }
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val horizontal = maxWidth > maxHeight
            if (horizontal) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .weight(1.4f)
                            .fillMaxHeight()
                    ) {
                        barraSuperiorVentas()
                        PanelProductos(
                            categorias = categorias,
                            coloresCategoria = coloresCategoria,
                            categoria = categoriaActual,
                            onCategoria = { categoria = it },
                            ordenandoCategorias =
                                ordenandoCategorias,
                            onOrdenandoCategorias = {
                                ordenandoCategorias = it
                            },
                            onMoverCategoria = { nombre, delta ->
                                moverCategoria(nombre, delta)
                            },
                            productos = productos,
                            onProducto = { tocarProducto(it) },
                            onGrupo = { grupoVariantes = it },
                            esFrecuentes = esFrecuentes,
                            estiloFrecuentes = estiloFrecuentes,
                            esAdmin = usuario.rol == Rol.ADMIN,
                            editandoFrecuentes = editandoFrecuentes,
                            onEditarFrecuentes = {
                                editandoFrecuentes = it
                            },
                            onQuitarFrecuente = { grupo ->
                                alcance.launch {
                                    grupo.forEach {
                                        db.productoDao()
                                            .marcarFrecuente(
                                                it.id, false, 0
                                            )
                                    }
                                    publicarFrecuentes()
                                }
                            },
                            onAgregarFrecuente = {
                                eligiendoFrecuente = true
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(
                                    start = 12.dp, top = 4.dp,
                                    bottom = 12.dp
                                )
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                        PanelTicket(
                            borrador = borrador,
                            onBorradorChange = onBorradorChange,
                            mensaje = mensaje,
                            guardando = guardando,
                            onEditarLinea = { indice ->
                                lineaEditando = indice
                            },
                            onQuitarLinea = { indice ->
                                onBorradorChange(
                                    borrador.copy(
                                        lineas = borrador.lineas
                                            .filterIndexed { i, _ -> i != indice }
                                    )
                                )
                            },
                            onCobrar = { cobrar() },
                            onGuardarOTickets = { pedirGuardar() },
                            onGuardarComoPedido = {
                                pedirGuardarComoPedido()
                            },
                            sugerencia = sugerenciaVisible,
                            onSugerencia = {
                                val sugerido = sugerenciaVisible
                                if (sugerido != null) {
                                    // Medicion Muse (v20).
                                    alcance.launch {
                                        registrarEventoMuse(
                                            db,
                                            TipoEventoMuse
                                                .SUGERENCIA_ACEPTADA,
                                            detalle = sugerido.nombre,
                                            valorCentavos =
                                                sugerido
                                                    .precioCentavos,
                                            usuarioNombre =
                                                usuario.nombre
                                        )
                                    }
                                    if (sugerido.unidad ==
                                        Unidad.PIEZA
                                    ) {
                                        agregarUnaPieza(
                                            sugerido,
                                            nombreConVariante(
                                                sugerido
                                            )
                                        )
                                    } else {
                                        productoCantidad = sugerido
                                    }
                                }
                            },
                            onDescartarSugerencia = {
                                alcance.launch {
                                    registrarEventoMuse(
                                        db,
                                        TipoEventoMuse
                                            .SUGERENCIA_DESCARTADA,
                                        detalle =
                                            sugerenciaVisible
                                                ?.nombre ?: "",
                                        usuarioNombre =
                                            usuario.nombre
                                    )
                                }
                                sugerenciaDescartada =
                                    claveSugerencia
                            },
                            onCancelar = {
                                onBorradorChange(TicketBorrador())
                                mensaje = null
                            },
                            // Hasta el margen superior: sin
                            // padding arriba, la tarjeta del
                            // ticket aprovecha toda la franja
                            // que antes ocupaba la barra.
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(
                                    end = 12.dp, bottom = 12.dp
                                )
                        )
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    barraSuperiorVentas()
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(12.dp)
                    ) {
                        PanelProductos(
                            categorias = categorias,
                            coloresCategoria = coloresCategoria,
                            categoria = categoriaActual,
                            onCategoria = { categoria = it },
                            ordenandoCategorias =
                                ordenandoCategorias,
                            onOrdenandoCategorias = {
                                ordenandoCategorias = it
                            },
                            onMoverCategoria = { nombre, delta ->
                                moverCategoria(nombre, delta)
                            },
                            productos = productos,
                            onProducto = { tocarProducto(it) },
                            onGrupo = { grupoVariantes = it },
                            esFrecuentes = esFrecuentes,
                            estiloFrecuentes = estiloFrecuentes,
                            esAdmin = usuario.rol == Rol.ADMIN,
                            editandoFrecuentes = editandoFrecuentes,
                            onEditarFrecuentes = {
                                editandoFrecuentes = it
                            },
                            onQuitarFrecuente = { grupo ->
                                alcance.launch {
                                    grupo.forEach {
                                        db.productoDao()
                                            .marcarFrecuente(
                                                it.id, false, 0
                                            )
                                    }
                                    publicarFrecuentes()
                                }
                            },
                            onAgregarFrecuente = {
                                eligiendoFrecuente = true
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                        Spacer(Modifier.height(12.dp))
                        PanelTicket(
                            borrador = borrador,
                            onBorradorChange = onBorradorChange,
                            mensaje = mensaje,
                            guardando = guardando,
                            onEditarLinea = { indice ->
                                lineaEditando = indice
                            },
                            onQuitarLinea = { indice ->
                                onBorradorChange(
                                    borrador.copy(
                                        lineas = borrador.lineas
                                            .filterIndexed { i, _ -> i != indice }
                                    )
                                )
                            },
                            onCobrar = { cobrar() },
                            onGuardarOTickets = { pedirGuardar() },
                            onGuardarComoPedido = {
                                pedirGuardarComoPedido()
                            },
                            sugerencia = sugerenciaVisible,
                            onSugerencia = {
                                val sugerido = sugerenciaVisible
                                if (sugerido != null) {
                                    alcance.launch {
                                        registrarEventoMuse(
                                            db,
                                            TipoEventoMuse
                                                .SUGERENCIA_ACEPTADA,
                                            detalle = sugerido.nombre,
                                            valorCentavos =
                                                sugerido
                                                    .precioCentavos,
                                            usuarioNombre =
                                                usuario.nombre
                                        )
                                    }
                                    if (sugerido.unidad ==
                                        Unidad.PIEZA
                                    ) {
                                        agregarUnaPieza(
                                            sugerido,
                                            nombreConVariante(
                                                sugerido
                                            )
                                        )
                                    } else {
                                        productoCantidad = sugerido
                                    }
                                }
                            },
                            onDescartarSugerencia = {
                                alcance.launch {
                                    registrarEventoMuse(
                                        db,
                                        TipoEventoMuse
                                            .SUGERENCIA_DESCARTADA,
                                        detalle =
                                            sugerenciaVisible
                                                ?.nombre ?: "",
                                        usuarioNombre =
                                            usuario.nombre
                                    )
                                }
                                sugerenciaDescartada =
                                    claveSugerencia
                            },
                            onCancelar = {
                                onBorradorChange(TicketBorrador())
                                mensaje = null
                            },
                            modifier = Modifier
                                .weight(1.2f)
                                .fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    // Flotante de cliente al guardar sin cobrar: viene
    // lleno (nombre si ya habia, si no "#folio - fecha
    // hora"); guardar de un toque o escribir el nombre.
    if (mostrarGuardarCliente) {
        AlertDialog(
            onDismissRequest = {
                mostrarGuardarCliente = false
            },
            title = { Text("Guardar ticket sin cobrar") },
            text = {
                Column {
                    Text(
                        "Cliente (ya viene lleno; cambialo " +
                            "solo si quieres poner nombre)",
                        color = CafeClaro,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = clienteGuardarTexto,
                        onValueChange = {
                            clienteGuardarTexto = it
                        },
                        label = { Text("Cliente") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                BotonGrande(
                    texto = "Guardar",
                    onClick = { guardarConCliente() },
                    modifier = Modifier.width(200.dp)
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    mostrarGuardarCliente = false
                }) { Text("Cancelar") }
            }
        )
    }

    // Flotante de Guardar como pedido: nombre + fecha
    // (hoy por defecto, calendario) + hora de recogida
    // en AM/PM (reloj 12h, se guarda 24h como en Pedidos).
    if (mostrarGuardarPedido) {
        val fechaLegiblePedido = try {
            LocalDate.parse(fechaPedidoTexto).format(
                DateTimeFormatter.ofPattern(
                    "EEE d MMM yyyy",
                    Locale.forLanguageTag("es-419")
                )
            )
        } catch (e: Exception) {
            fechaPedidoTexto
        }
        AlertDialog(
            onDismissRequest = {
                if (!guardando) mostrarGuardarPedido = false
            },
            title = { Text("Guardar como pedido") },
            text = {
                Column {
                    Text(
                        "Se guarda como pedido para recoger " +
                            "en mostrador y su ticket queda " +
                            "por cobrar en Ventas.",
                        color = CafeClaro,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = clientePedidoTexto,
                        onValueChange = {
                            clientePedidoTexto = it
                            errorGuardarPedido = null
                        },
                        label = { Text("Nombre de quien recoge") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = fechaLegiblePedido,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Fecha 📅") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Box(
                            Modifier.matchParentSize().clickable {
                                mostrarCalendarioPedido = true
                            }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = horaAmPm(horaPedidoTexto),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Hora de recogida 🕐") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Box(
                            Modifier.matchParentSize().clickable {
                                mostrarRelojPedido = true
                            }
                        )
                    }
                    if (errorGuardarPedido != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            errorGuardarPedido ?: "",
                            color = RojoError,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            },
            confirmButton = {
                BotonGrande(
                    texto = "Guardar pedido",
                    onClick = { guardarComoPedido() },
                    modifier = Modifier.width(220.dp),
                    habilitado = !guardando
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { mostrarGuardarPedido = false },
                    enabled = !guardando
                ) { Text("Cancelar") }
            }
        )
    }
    if (mostrarCalendarioPedido) {
        val estadoFechaPedido = rememberDatePickerState(
            initialSelectedDateMillis = try {
                LocalDate.parse(fechaPedidoTexto)
                    .atStartOfDay(ZoneOffset.UTC)
                    .toInstant().toEpochMilli()
            } catch (e: Exception) {
                null
            }
        )
        DatePickerDialog(
            onDismissRequest = {
                mostrarCalendarioPedido = false
            },
            confirmButton = {
                TextButton(onClick = {
                    estadoFechaPedido.selectedDateMillis
                        ?.let { millis ->
                            fechaPedidoTexto =
                                Instant.ofEpochMilli(millis)
                                    .atZone(ZoneOffset.UTC)
                                    .toLocalDate().toString()
                        }
                    mostrarCalendarioPedido = false
                }) { Text("Aceptar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    mostrarCalendarioPedido = false
                }) { Text("Cancelar") }
            }
        ) {
            DatePicker(
                state = estadoFechaPedido,
                showModeToggle = false
            )
        }
    }
    if (mostrarRelojPedido) {
        val partesHoraPedido = horaPedidoTexto.split(":")
        val estadoHoraPedido = rememberTimePickerState(
            initialHour = partesHoraPedido.getOrNull(0)
                ?.toIntOrNull() ?: 12,
            initialMinute = partesHoraPedido.getOrNull(1)
                ?.toIntOrNull() ?: 0,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { mostrarRelojPedido = false },
            title = { Text("Hora de recogida") },
            text = { TimePicker(state = estadoHoraPedido) },
            confirmButton = {
                TextButton(onClick = {
                    horaPedidoTexto = String.format(
                        Locale.US, "%02d:%02d",
                        estadoHoraPedido.hour,
                        estadoHoraPedido.minute
                    )
                    mostrarRelojPedido = false
                }) { Text("Aceptar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    mostrarRelojPedido = false
                }) { Text("Cancelar") }
            }
        )
    }

    // Pedir cantidad al tocar un cuadro de producto.
    val producto = productoCantidad
    if (producto != null) {
        DialogoCantidad(
            titulo = producto.nombre,
            unidad = producto.unidad,
            cantidadInicial = null,
            onCancelar = { productoCantidad = null },
            onConfirmar = { cantidad ->
                onBorradorChange(
                    borrador.copy(
                        inicioVentaEn = if (borrador.lineas.isEmpty())
                            System.currentTimeMillis()
                        else borrador.inicioVentaEn,
                        lineas = borrador.lineas + LineaBorrador(
                            productoId = producto.id,
                            nombre = producto.nombre,
                            cantidad = cantidad,
                            unidad = producto.unidad,
                            precioUnitarioCentavos = producto.precioCentavos
                        )
                    )
                )
                productoCantidad = null
                mensaje = null
            }
        )
    }

    // Grupo con variantes: elegir variante + cantidad y agregar.
    val grupo = grupoVariantes
    if (grupo != null && grupo.isNotEmpty()) {
        DialogoVariantes(
            // Mas pedida primero: el dialogo preselecciona la
            // primera, asi que la mas usada queda elegida por
            // defecto (ej. Tortilla Normal, no Color).
            grupo = ordenarVariantesPorUso(grupo, usoPorProducto),
            onCancelar = { grupoVariantes = null },
            onConfirmar = { producto, cantidad ->
                // Variante por pieza: +1 directo a la variante
                // elegida, sumando en su linea si ya estaba.
                // Variante por kg/litro: cantidad como hoy.
                if (producto.unidad == Unidad.PIEZA) {
                    agregarUnaPieza(
                        producto, nombreConVariante(producto)
                    )
                } else {
                    onBorradorChange(
                        borrador.copy(
                            inicioVentaEn =
                                if (borrador.lineas.isEmpty())
                                    System.currentTimeMillis()
                                else borrador.inicioVentaEn,
                            lineas = borrador.lineas + LineaBorrador(
                                productoId = producto.id,
                                // Nombre + variante: el vendedor
                                // y el ticket impreso distinguen
                                // la opcion.
                                nombre = nombreConVariante(producto),
                                cantidad = cantidad,
                                unidad = producto.unidad,
                                precioUnitarioCentavos =
                                    producto.precioCentavos
                            )
                        )
                    )
                    mensaje = null
                }
                grupoVariantes = null
            }
        )
    }

    // Lupa: buscar cualquier producto activo y agregarlo al
    // ticket sin cambiar de pestaña.
    if (buscando) {
        DialogoBuscarProducto(
            productosActivos = productosActivos,
            onCancelar = { buscando = false },
            onElegir = { grupo ->
                buscando = false
                if (grupo.size > 1) grupoVariantes = grupo
                else tocarProducto(grupo.first())
            }
        )
    }

    // Agregar un favorito desde un cuadro vacío (solo Admin).
    if (eligiendoFrecuente) {
        DialogoAgregarFrecuente(
            productosActivos = productosActivos,
            onCancelar = { eligiendoFrecuente = false },
            onElegir = { grupo ->
                eligiendoFrecuente = false
                alcance.launch {
                    val orden = (productosActivos
                        .filter { it.frecuente }
                        .maxOfOrNull { it.frecuenteOrden } ?: -1) + 1
                    grupo.forEach {
                        db.productoDao()
                            .marcarFrecuente(it.id, true, orden)
                    }
                    publicarFrecuentes()
                }
            }
        )
    }

    // Editar cantidad de una línea ya agregada.
    val indiceEditar = lineaEditando
    if (indiceEditar != null && indiceEditar in borrador.lineas.indices) {
        val linea = borrador.lineas[indiceEditar]
        DialogoCantidad(
            titulo = linea.nombre,
            unidad = linea.unidad,
            cantidadInicial = linea.cantidad,
            onCancelar = { lineaEditando = null },
            onConfirmar = { cantidad ->
                onBorradorChange(
                    borrador.copy(
                        lineas = borrador.lineas.mapIndexed { i, l ->
                            if (i == indiceEditar) l.copy(cantidad = cantidad)
                            else l
                        }
                    )
                )
                lineaEditando = null
            }
        )
    }

    // Tickets guardados (POR_COBRAR), compartidos entre
    // tablets: al abrir se sincroniza para ver también los
    // guardados en las demás y quitar los ya cobrados fuera.
    var ticketAEliminar by remember {
        mutableStateOf<com.garza.tortilleriaerp.data.Ticket?>(null)
    }
    var eliminarEsDuplicado by remember {
        mutableStateOf(false)
    }
    // 0 = tickets sin cobrar (venta guardada),
    // 1 = tickets de pedidos. Separados (24): mezclados
    // la lista se volvia confusa en el mostrador.
    var pestanaGuardados by remember {
        mutableStateOf(0)
    }
    if (mostrarGuardados) {
        LaunchedEffect(Unit) { sincronizarCatalogo(db) }
        val guardados by db.ticketDao().porCobrar()
            .collectAsState(initial = emptyList())
        val idsPorPesar by db.ticketDetalleDao()
            .ticketIdsConPorPesar()
            .collectAsState(initial = emptyList())
        val sinCobrar = guardados.filter {
            it.pedidoUuid.isBlank()
        }
        val dePedidos = guardados.filter {
            it.pedidoUuid.isNotBlank()
        }
        val visibles = if (pestanaGuardados == 1) {
            dePedidos
        } else {
            sinCobrar
        }
        AlertDialog(
            onDismissRequest = { mostrarGuardados = false },
            title = { Text("Tickets guardados") },
            text = {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement =
                            Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            modifier = Modifier.weight(1f),
                            selected = pestanaGuardados == 0,
                            onClick = { pestanaGuardados = 0 },
                            label = {
                                Text(
                                    "Sin cobrar (" +
                                        sinCobrar.size + ")"
                                )
                            }
                        )
                        FilterChip(
                            modifier = Modifier.weight(1f),
                            selected = pestanaGuardados == 1,
                            onClick = { pestanaGuardados = 1 },
                            label = {
                                Text(
                                    "📦 De pedidos (" +
                                        dePedidos.size + ")"
                                )
                            }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (visibles.isEmpty()) {
                        Text(
                            if (pestanaGuardados == 1)
                                "No hay tickets de pedidos " +
                                    "pendientes de cobro."
                            else
                                "No hay tickets sin cobrar."
                        )
                    } else {
                    LazyColumn(
                        modifier = Modifier
                            .heightIn(max = 460.dp)
                    ) {
                        items(visibles, key = { it.id }) { ticket ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        alcance.launch {
                                            val cargado =
                                                cargarBorrador(db, ticket)
                                            if (cargado.lineas.isEmpty()) {
                                                // Ticket de otra tablet
                                                // cuyas líneas aún no
                                                // bajan: no abrirlo con
                                                // total en cero.
                                                mensaje = "Ese ticket aún " +
                                                    "se está sincronizando; " +
                                                    "espera unos segundos " +
                                                    "y vuelve a abrirlo."
                                                mostrarGuardados = false
                                            } else {
                                                onBorradorChange(cargado)
                                                mostrarGuardados = false
                                                mensaje = null
                                            }
                                        }
                                    }
                                    .padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        "#${ticket.id} • ${ticket.cliente}" +
                                            if (ticket.pedidoUuid.isNotBlank())
                                                " · 📦 Pedido" else "",
                                        fontWeight = FontWeight.Bold,
                                        color = CafeGarza
                                    )
                                    Text(
                                        fechaHoraTexto(ticket.fechaHoraCreacion) +
                                            if (ticket.origenTablet.isNotBlank())
                                                " • " + ticket.origenTablet
                                            else "",
                                        fontSize = 13.sp,
                                        color = CafeClaro
                                    )
                                }
                                if (onCompartir != null) {
                                    TextButton(onClick = {
                                        onCompartir(ticket.id)
                                    }) {
                                        Text("Compartir")
                                    }
                                }
                                // Basurita tambien con abono
                                // si es Admin (23): antes los
                                // de pedido con abono quedaban
                                // anidados sin poder quitarse.
                                if (ticket.montoAbonadoCentavos == 0L ||
                                    usuario.rol == Rol.ADMIN
                                ) {
                                    IconButton(onClick = {
                                        eliminarEsDuplicado =
                                            ticket.pedidoUuid
                                                .isNotBlank() &&
                                                guardados.count {
                                                    it.pedidoUuid ==
                                                        ticket.pedidoUuid
                                                } > 1
                                        ticketAEliminar = ticket
                                    }) {
                                        Icon(
                                            Icons.Filled.Delete,
                                            contentDescription =
                                                "Eliminar ticket guardado",
                                            tint = RojoError
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        pesos(
                                            ticket.totalCentavos -
                                                ticket.montoAbonadoCentavos
                                        ) + if (ticket.id in idsPorPesar)
                                            " + por pesar" else "",
                                        fontWeight = FontWeight.Bold,
                                        color = VerdeOscuro
                                    )
                                    if (ticket.montoAbonadoCentavos > 0) {
                                        Text(
                                            "saldo de " +
                                                pesos(ticket.totalCentavos),
                                            fontSize = 12.sp,
                                            color = CafeClaro
                                        )
                                    }
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { mostrarGuardados = false }) {
                    Text("Cerrar")
                }
            }
        )
    }

    // Confirmar eliminar ticket guardado: desaparece en todas
    // las tablets (baja lógica sincronizada).
    val aEliminar = ticketAEliminar
    if (aEliminar != null) {
        AlertDialog(
            onDismissRequest = { ticketAEliminar = null },
            title = { Text("Eliminar ticket guardado") },
            text = {
                Text(
                    "¿Eliminar el ticket #${aEliminar.id} de " +
                        "${aEliminar.cliente} por " +
                        pesos(aEliminar.totalCentavos) + "?" +
                        (if (aEliminar.montoAbonadoCentavos > 0) {
                            " Tiene abono de " + pesos(
                                aEliminar.montoAbonadoCentavos
                            ) + ": ese dinero no se borra " +
                                "del corte; devuélvelo o " +
                                "regístralo aparte si aplica."
                        } else "") +
                        when {
                            eliminarEsDuplicado ->
                                " Queda otro ticket de este " +
                                    "pedido: el pedido no " +
                                    "se cancela."
                            aEliminar.pedidoUuid.isNotBlank() ->
                                " También se cancela el " +
                                    "pedido ligado."
                            else -> ""
                        } +
                        " Desaparecerá en todas las tablets."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    ticketAEliminar = null
                    alcance.launch {
                        if (eliminarTicketGuardado(
                                db, aEliminar.id,
                                esAdmin = usuario.rol == Rol.ADMIN
                            )
                        ) {
                            mensaje = "Ticket #${aEliminar.id} eliminado"
                            sincronizarCatalogo(db)
                        } else {
                            mensaje = "No se pudo eliminar: " +
                                "con abono solo puede el Admin"
                        }
                    }
                }) { Text("Sí, eliminar", color = RojoError) }
            },
            dismissButton = {
                TextButton(onClick = { ticketAEliminar = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Tras Guardar sin cobrar: imprimir y/o compartir el
    // ticket como imagen (WhatsApp) para reenviarlo a mano.
    val folioImprimir = folioParaImprimir
    if (folioImprimir != null) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Ticket #$folioImprimir guardado") },
            text = {
                Column {
                    Text(
                        if (hayImpresoraGuardado)
                            "¿Imprimir o compartir el ticket?"
                        else "¿Compartir el ticket?"
                    )
                    if (hayImpresoraGuardado &&
                        onCompartir != null
                    ) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = {
                            folioParaImprimir = null
                            onImprimir?.invoke(folioImprimir)
                        }) { Text("Sí, imprimir") }
                    }
                }
            },
            confirmButton = {
                if (onCompartir != null) {
                    TextButton(onClick = {
                        folioParaImprimir = null
                        onCompartir(folioImprimir)
                    }) { Text("Compartir") }
                } else {
                    TextButton(onClick = {
                        folioParaImprimir = null
                        onImprimir?.invoke(folioImprimir)
                    }) { Text("Sí, imprimir") }
                }
            },
            dismissButton = {
                TextButton(onClick = { folioParaImprimir = null }) {
                    Text("No")
                }
            }
        )
    }
}


/*
 * Tarjeta de "Lo mas frecuente" en el estilo elegido en
 * Apariencia (por tablet):
 *  A FONDO: foto llena la tarjeta, franja abajo nombre+precio.
 *  B IZQUIERDA: foto alta a la izquierda, texto a la derecha.
 *  C ARRIBA: foto grande arriba, nombre una linea y precio.
 * Siempre caben las 15 en una pantalla (celda fija del grid),
 * con franja de color de categoria y nombre+precio visibles.
 */
@Composable
private fun TarjetaFrecuente(
    grupo: List<Producto>,
    producto: Producto,
    productoFoto: Producto,
    estilo: String,
    colorCategoria: String
) {
    val esGrupo = grupo.size > 1
    val precioTexto = if (esGrupo) {
        val desde = grupo.minOf { it.precioCentavos }
        val mismaUnidad = grupo.all { it.unidad == producto.unidad }
        "${grupo.size} var. · desde " + pesos(desde) +
            if (!mismaUnidad) ""
            else if (producto.unidad == Unidad.KG) " /kg"
            else if (producto.unidad == Unidad.LITRO) " /litro"
            else " /pieza"
    } else {
        pesos(producto.precioCentavos) +
            if (producto.unidad == Unidad.KG) " /kg"
            else if (producto.unidad == Unidad.LITRO) " /litro"
            else " /pieza"
    }
    val franjaCategoria = colorDeCategoria(colorCategoria)
    when (estilo) {
        "IZQUIERDA" -> Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .fillMaxHeight()
                    .background(franjaCategoria)
            )
            FotoProductoFlexible(
                productoFoto,
                modifier = Modifier
                    .weight(0.85f)
                    .fillMaxHeight(),
                colorCategoria = colorCategoria
            )
            Column(
                modifier = Modifier
                    .weight(1.15f)
                    .fillMaxHeight()
                    .padding(7.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    producto.nombre,
                    fontWeight = FontWeight.Bold,
                    color = CafeGarza,
                    fontSize = 15.sp,
                    lineHeight = 17.sp,
                    maxLines = 3,
                    overflow = androidx.compose.ui.text.style
                        .TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    precioTexto,
                    color = VerdeOscuro,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    lineHeight = 16.sp,
                    maxLines = 2
                )
            }
        }
        "ARRIBA" -> Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .background(franjaCategoria)
            )
            FotoProductoFlexible(
                productoFoto,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .clip(FormaGarza),
                colorCategoria = colorCategoria
            )
            Text(
                producto.nombre,
                fontWeight = FontWeight.Bold,
                color = CafeGarza,
                textAlign = TextAlign.Center,
                fontSize = 15.sp,
                lineHeight = 17.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style
                    .TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            )
            Text(
                precioTexto,
                color = VerdeOscuro,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                fontSize = 14.sp,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
        else -> Box(modifier = Modifier.fillMaxSize()) {
            FotoProductoFlexible(
                productoFoto,
                modifier = Modifier.fillMaxSize(),
                colorCategoria = colorCategoria
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .background(franjaCategoria)
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(SuperficieGarza.copy(alpha = 0.96f))
                    .padding(horizontal = 7.dp, vertical = 4.dp)
            ) {
                Text(
                    producto.nombre,
                    fontWeight = FontWeight.Bold,
                    color = CafeGarza,
                    fontSize = 14.sp,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style
                        .TextOverflow.Ellipsis
                )
                Text(
                    precioTexto,
                    color = VerdeOscuro,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    lineHeight = 16.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PanelProductos(
    categorias: List<String>,
    coloresCategoria: Map<String, String>,
    categoria: String,
    onCategoria: (String) -> Unit,
    // Orden personal de pestanas (detalle 21 dic): modo
    // deliberado con flechas, para cualquier vendedor.
    ordenandoCategorias: Boolean = false,
    onOrdenandoCategorias: (Boolean) -> Unit = {},
    onMoverCategoria: (String, Int) -> Unit = { _, _ -> },
    productos: List<Producto>,
    onProducto: (Producto) -> Unit,
    onGrupo: (List<Producto>) -> Unit,
    modifier: Modifier = Modifier,
    // Lo más frecuente: favoritos de cualquier categoría; el
    // Admin los acomoda con Editar (X quita, cuadro vacío
    // agrega, Hecho sale), como en Loyverse.
    esFrecuentes: Boolean = false,
    estiloFrecuentes: String = "FONDO",
    esAdmin: Boolean = false,
    editandoFrecuentes: Boolean = false,
    onEditarFrecuentes: (Boolean) -> Unit = {},
    onQuitarFrecuente: (List<Producto>) -> Unit = {},
    onAgregarFrecuente: () -> Unit = {}
) {
    // Agrupar por nombre normalizado + categoría: "tortilla
    // $32" y "tortilla $40" dejan de ser dos botones duplicados
    // y pasan a un solo boton con variantes, como en Loyverse.
    // La categoría va en la llave para que en Lo más frecuente
    // no se mezclen productos homónimos de categorías distintas.
    // El orden es el de primera aparicion (en frecuentes, el
    // orden guardado de la cuadrícula).
    // Duplicados exactos (compilacion 10): mismo nombre,
    // variante, precio y unidad, con categoria igual salvo
    // singular/plural (Fritura/Frituras), se ven una sola
    // vez. Si el precio difiere se muestran ambos: nunca
    // se esconde un precio distinto. No se borra nada.
    val sinDuplicados = productos.distinctBy {
        nombreNormalizado(it.nombre) + "|" +
            nombreNormalizado(it.variante) + "|" +
            it.precioCentavos + "|" + it.unidad + "|" +
            nombreNormalizado(it.categoria)
                .removeSuffix("s")
    }
    val grupos = sinDuplicados.groupBy {
        nombreNormalizado(it.nombre) + "|" + it.categoria.lowercase()
    }.values.toList()
    val editando = esFrecuentes && esAdmin && editandoFrecuentes
    Column(modifier = modifier) {
        // Categorias (37): sin flechas ni pestana Ordenar.
        // Toque cambia de categoria; dejar pulsado y
        // arrastrar mueve la pestana (orden por usuario y
        // aparato). "Lo mas frecuente" fija primero.
        val anchosPestana = remember {
            mutableStateMapOf<String, Int>()
        }
        var pestanaArrastrando by remember {
            mutableStateOf<String?>(null)
        }
        var arrastreX by remember { mutableStateOf(0f) }
        var finArrastreMs by remember { mutableStateOf(0L) }
        val categoriasActuales by rememberUpdatedState(categorias)
        val scrollPestanas = rememberScrollState()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SuperficieGarza)
                // Scroll siempre activo (39): apagarlo a
                // mitad del gesto recreaba el scrollable y
                // cancelaba el arrastre. El detector de la
                // pestana consume los movimientos ya
                // levantada, asi el scroll no se la lleva.
                .horizontalScroll(scrollPestanas),
            verticalAlignment = Alignment.CenterVertically
        ) {
            categorias.forEach { cat -> key(cat) {
                val esFija = cat == PESTANA_FRECUENTES
                val arrastrandoEsta = pestanaArrastrando == cat
                Column(
                    modifier = Modifier
                        .zIndex(if (arrastrandoEsta) 1f else 0f)
                        .onGloballyPositioned {
                            if (anchosPestana[cat] !=
                                it.size.width
                            ) {
                                anchosPestana[cat] =
                                    it.size.width
                            }
                        }
                        // graphicsLayer lee el estado en la
                        // fase de dibujo: la pestana sigue
                        // el dedo sin recomponer la fila.
                        .graphicsLayer {
                            translationX =
                                if (arrastrandoEsta)
                                    arrastreX else 0f
                            val escala =
                                if (arrastrandoEsta) 1.08f
                                else 1f
                            scaleX = escala
                            scaleY = escala
                            shadowElevation =
                                if (arrastrandoEsta) 12f
                                else 0f
                        }
                        .background(
                            if (arrastrandoEsta)
                                VerdeGarza.copy(alpha = 0.18f)
                            else Color.Transparent
                        )
                        .then(
                            if (esFija) Modifier.clickable {
                                onCategoria(cat)
                            }
                            // UN solo pointerInput (39): antes
                            // combinedClickable quedaba dentro
                            // del detector de arrastre y se
                            // comia la pulsacion larga y los
                            // movimientos; salia el aviso pero
                            // la pestana no se movia. Toque y
                            // arrastre conviven aqui dentro.
                            else Modifier.pointerInput(cat) {
                                coroutineScope {
                                    launch {
                                        detectTapGestures(
                                            onTap = {
                                                val ahora =
                                                    System
                                                        .currentTimeMillis()
                                                if (pestanaArrastrando ==
                                                        null &&
                                                    ahora -
                                                        finArrastreMs >
                                                        400L
                                                ) {
                                                    onCategoria(cat)
                                                }
                                            }
                                        )
                                    }
                                    launch {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = {
                                                pestanaArrastrando =
                                                    cat
                                                arrastreX = 0f
                                                onOrdenandoCategorias(
                                                    true
                                                )
                                            },
                                            onDragEnd = {
                                                pestanaArrastrando =
                                                    null
                                                arrastreX = 0f
                                                finArrastreMs =
                                                    System
                                                        .currentTimeMillis()
                                                onOrdenandoCategorias(
                                                    false
                                                )
                                            },
                                            onDragCancel = {
                                                pestanaArrastrando =
                                                    null
                                                arrastreX = 0f
                                                finArrastreMs =
                                                    System
                                                        .currentTimeMillis()
                                                onOrdenandoCategorias(
                                                    false
                                                )
                                            },
                                            onDrag = { cambio, delta ->
                                                cambio.consume()
                                                arrastreX += delta.x
                                                // Intercambio paso
                                                // a paso al cruzar
                                                // media vecina.
                                                var seguir = true
                                                while (seguir) {
                                                    seguir = false
                                                    val indice =
                                                        categoriasActuales
                                                            .indexOf(cat)
                                                    if (indice < 1) {
                                                        break
                                                    }
                                                    val umbral =
                                                        (anchosPestana[cat]
                                                            ?: 160) / 2f
                                                    if (arrastreX >
                                                            umbral &&
                                                        indice <
                                                            categoriasActuales
                                                                .lastIndex
                                                    ) {
                                                        val vecina =
                                                            categoriasActuales[
                                                                indice + 1
                                                            ]
                                                        onMoverCategoria(
                                                            cat, 1
                                                        )
                                                        arrastreX -=
                                                            (anchosPestana[
                                                                vecina
                                                            ] ?: 160)
                                                                .toFloat()
                                                        seguir = true
                                                    } else if (
                                                        arrastreX <
                                                            -umbral &&
                                                        indice > 1
                                                    ) {
                                                        val vecina =
                                                            categoriasActuales[
                                                                indice - 1
                                                            ]
                                                        onMoverCategoria(
                                                            cat, -1
                                                        )
                                                        arrastreX +=
                                                            (anchosPestana[
                                                                vecina
                                                            ] ?: 160)
                                                                .toFloat()
                                                        seguir = true
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        )
                        .padding(
                            horizontal = 14.dp, vertical = 8.dp
                        ),
                    horizontalAlignment =
                        Alignment.CenterHorizontally
                ) {
                    Row(
                        verticalAlignment =
                            Alignment.CenterVertically
                    ) {
                        if (esFija) {
                            Text("★", color = VerdeOscuro)
                        } else Box(
                            modifier = Modifier
                                .size(12.dp)
                                .background(
                                    colorDeCategoria(
                                        coloresCategoria[
                                            cat.lowercase()
                                        ] ?: ColorCategoria.GRIS
                                    ),
                                    CircleShape
                                )
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            cat,
                            fontWeight = if (cat == categoria)
                                FontWeight.Bold
                            else FontWeight.Normal,
                            color = if (cat == categoria)
                                VerdeOscuro else CafeClaro,
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(
                                if (cat == categoria)
                                    VerdeOscuro
                                else Color.Transparent
                            )
                    )
                }
            } }
        }
        if (ordenandoCategorias) {
            Text(
                "Suelta para dejarla ahi. El orden se " +
                    "aplica en todas las tablets.",
                color = CafeClaro,
                fontSize = 13.sp,
                modifier = Modifier.padding(
                    horizontal = 4.dp, vertical = 6.dp
                )
            )
        }
        // Frecuentes (37): sin boton grande. Dejar pulsado
        // un frecuente (Admin) entra a editar, tipo Android;
        // solo entonces sale esta fila chica con Hecho.
        if (editando) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Toca la X para quitar un favorito o un " +
                        "cuadro vacio para agregar otro",
                    color = CafeClaro,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
                OutlinedButton(
                    onClick = { onEditarFrecuentes(false) }
                ) { Text("Hecho") }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (productos.isEmpty() && !editando) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (esFrecuentes)
                        "Todavía no hay favoritos. " +
                            if (esAdmin)
                                "Deja pulsado un frecuente para editarlos."
                            else "El Admin los elige en su tablet."
                    else "Sin productos en esta categoría",
                    color = CafeClaro,
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            // Lo más frecuente: áreas definidas que caben todas
            // sin scroll (columnas fijas y alto de celda según
            // filas). Las demás categorías siguen adaptativas.
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val columnasFijas = if (maxWidth > 520.dp) 5 else 4
            val celdas = grupos.size +
                if (editando) (20 - grupos.size).coerceIn(1, 20) else 0
            val filas = if (esFrecuentes)
                ((celdas + columnasFijas - 1) / columnasFijas)
                    .coerceAtLeast(1) else 1
            val altoCelda = if (esFrecuentes)
                (maxHeight - 10.dp * (filas - 1)) / filas else 0.dp
            // En frecuentes la foto se achica segun el alto de
            // la celda: nombre (2 lineas) y precio siempre
            // visibles, como en las demas categorias, sin
            // scroll. Antes el contenido se recortaba y solo
            // se veia la imagen.
            val tamanoFotoFrecuentes =
                ((altoCelda.value - 82f).toInt()).coerceIn(26, 54)
            LazyVerticalGrid(
                columns = if (esFrecuentes)
                    GridCells.Fixed(columnasFijas)
                else GridCells.Adaptive(minSize = 130.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                userScrollEnabled = !esFrecuentes,
                modifier = Modifier.fillMaxSize()
            ) {
                items(
                    grupos,
                    key = {
                        nombreNormalizado(it.first().nombre) + "|" +
                            it.first().categoria.lowercase()
                    }
                ) { grupo ->
                    val producto = grupo.first()
                    val esGrupo = grupo.size > 1
                    // Para la foto del botón: la primera variante
                    // que tenga imagen (URL o foto local), así un
                    // grupo se ve con foto aunque la primera
                    // variante no tenga.
                    val productoFoto = grupo.firstOrNull {
                        !it.imagenUrl.isNullOrBlank() ||
                            !it.fotoRuta.isNullOrBlank()
                    } ?: producto
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (esFrecuentes)
                                    Modifier.height(altoCelda)
                                else Modifier
                            )
                            .combinedClickable(
                                enabled = !editando,
                                onClick = {
                                    if (esGrupo) onGrupo(grupo)
                                    else onProducto(producto)
                                },
                                onLongClick = {
                                    if (esFrecuentes && esAdmin) {
                                        onEditarFrecuentes(true)
                                    }
                                }
                            ),
                        colors = CardDefaults.cardColors(
                            containerColor = SuperficieGarza
                        ),
                        elevation = CardDefaults.cardElevation(2.dp)
                    ) {
                        Box(
                            modifier = if (esFrecuentes)
                                Modifier.fillMaxSize() else Modifier
                        ) {
                        if (esFrecuentes) {
                            TarjetaFrecuente(
                                grupo = grupo,
                                producto = producto,
                                productoFoto = productoFoto,
                                estilo = estiloFrecuentes,
                                colorCategoria = coloresCategoria[
                                    producto.categoria.lowercase()
                                ] ?: ColorCategoria.GRIS
                            )
                        } else Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Franja con el color de su categoría.
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .background(
                                        colorDeCategoria(
                                            coloresCategoria[
                                                producto.categoria
                                                    .lowercase()
                                            ] ?: ColorCategoria.GRIS
                                        )
                                    )
                            )
                            Column(
                                modifier = Modifier.padding(
                                    if (esFrecuentes) 5.dp else 10.dp
                                ),
                                horizontalAlignment =
                                    Alignment.CenterHorizontally
                            ) {
                            FotoProducto(
                                productoFoto,
                                tamano = if (esFrecuentes)
                                    tamanoFotoFrecuentes else 72,
                                colorCategoria = coloresCategoria[
                                    producto.categoria.lowercase()
                                ] ?: ColorCategoria.GRIS
                            )
                            Spacer(Modifier.height(
                                if (esFrecuentes) 3.dp else 6.dp
                            ))
                            Text(
                                producto.nombre,
                                fontWeight = FontWeight.Bold,
                                color = CafeGarza,
                                textAlign = TextAlign.Center,
                                fontSize = if (esFrecuentes)
                                    13.sp else 16.sp,
                                lineHeight = if (esFrecuentes)
                                    15.sp else 19.sp,
                                maxLines = 2,
                                overflow =
                                    androidx.compose.ui.text.style
                                        .TextOverflow.Ellipsis
                            )
                            if (esGrupo) {
                                if (!esFrecuentes) Text(
                                    "${grupo.size} variantes",
                                    color = CafeClaro,
                                    fontSize = 13.sp
                                )
                                val desde = grupo.minOf {
                                    it.precioCentavos
                                }
                                val mismaUnidad =
                                    grupo.all { it.unidad == producto.unidad }
                                Text(
                                    (if (esFrecuentes)
                                        "${grupo.size} var. · "
                                    else "") +
                                        "desde " + pesos(desde) +
                                        if (!mismaUnidad) ""
                                        else if (producto.unidad == Unidad.KG)
                                            " /kg"
                                        else if (producto.unidad ==
                                            Unidad.LITRO
                                        ) " /litro" else " /pieza",
                                    color = VerdeOscuro,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (esFrecuentes)
                                        13.sp else 15.sp,
                                    maxLines = 1
                                )
                            } else {
                                Text(
                                    pesos(producto.precioCentavos) +
                                        if (producto.unidad == Unidad.KG)
                                            " /kg"
                                        else if (producto.unidad ==
                                            Unidad.LITRO
                                        ) " /litro" else " /pieza",
                                    color = VerdeOscuro,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (esFrecuentes)
                                        13.sp else 15.sp,
                                    maxLines = 1
                                )
                            }
                            }
                        }
                        if (editando) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(4.dp)
                                    .size(30.dp)
                                    .background(
                                        SuperficieGarza, CircleShape
                                    )
                                    .border(
                                        1.dp, CafeClaro, CircleShape
                                    )
                                    .clickable {
                                        onQuitarFrecuente(grupo)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "✕",
                                    color = RojoError,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        }
                    }
                }
                if (editando) {
                    // Cuadros vacíos para agregar, como en
                    // Loyverse: se completa la cuadrícula de 20
                    // (5 x 4 de su foto) y siempre queda al
                    // menos uno.
                    val vacios = (20 - grupos.size)
                        .coerceIn(1, 20)
                    items(vacios) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (esFrecuentes)
                                        Modifier.height(altoCelda)
                                    else Modifier.heightIn(min = 150.dp)
                                )
                                .border(
                                    2.dp, CafeClaro,
                                    FormaGarza
                                )
                                .clickable { onAgregarFrecuente() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "+",
                                fontSize = 34.sp,
                                color = CafeClaro,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun PanelTicket(
    borrador: TicketBorrador,
    onBorradorChange: (TicketBorrador) -> Unit,
    mensaje: String?,
    guardando: Boolean,
    onEditarLinea: (Int) -> Unit,
    onQuitarLinea: (Int) -> Unit,
    onCobrar: () -> Unit,
    onGuardarOTickets: () -> Unit,
    onGuardarComoPedido: () -> Unit = {},
    onCancelar: () -> Unit,
    // Sugerencia "usualmente se vende con" (compilacion 9).
    sugerencia: Producto? = null,
    onSugerencia: () -> Unit = {},
    onDescartarSugerencia: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var mostrarDescuento by remember { mutableStateOf(false) }
    val estadoListaTicket = rememberLazyListState()
    // Al agregar un producto, la lista baja sola al último
    // renglón para que el vendedor siempre vea lo que acaba
    // de entrar al ticket.
    // Tambien al sumar +1 en una linea existente (el tamano
    // no cambia, pero el total si): esa linea queda al final.
    LaunchedEffect(borrador.lineas.size, borrador.totalCentavos) {
        if (borrador.lineas.isNotEmpty()) {
            estadoListaTicket.animateScrollToItem(
                borrador.lineas.lastIndex
            )
        }
    }
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = SuperficieGarza),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
        ) {
            if (borrador.ticketId != null) {
                Text(
                    "Ticket guardado #${borrador.ticketId}",
                    fontSize = 13.sp,
                    color = CafeClaro
                )
                Spacer(Modifier.height(4.dp))
            }
            // Sin campo cliente en el panel (compilacion 9):
            // quitaba espacio de lineas. Si el ticket ya
            // trae cliente/pedido se ve en una linea; al
            // guardar sin cobrar sale el flotante prellenado.
            if (borrador.cliente.isNotBlank()) {
                Text(
                    "Cliente: ${borrador.cliente}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = CafeGarza,
                    maxLines = 1
                )
                Spacer(Modifier.height(4.dp))
            }

            if (borrador.lineas.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Toca un producto para agregarlo",
                        color = CafeClaro
                    )
                }
            } else {
                // La lista ocupa todo el espacio disponible y se
                // desplaza; Total y botones quedan fijos abajo.
                // Líneas compactas: nombre + importe, y debajo
                // cantidad x precio = importe, para ver todo el
                // ticket y responder rápido cuánto fue de cada
                // cosa sin que el último renglón quede cortado.
                LazyColumn(
                    state = estadoListaTicket,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    items(
                        borrador.lineas.indices.toList(),
                        key = { it }
                    ) { indice ->
                        val linea = borrador.lineas[indice]
                        Column(
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement =
                                    Arrangement.SpaceBetween,
                                verticalAlignment =
                                    Alignment.CenterVertically
                            ) {
                                Text(
                                    linea.nombre,
                                    fontWeight = FontWeight.Bold,
                                    color = CafeGarza,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    if (linea.porPesar) "por pesar"
                                    else pesos(linea.subtotalCentavos),
                                    fontWeight = FontWeight.Bold,
                                    color = CafeGarza
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment =
                                    Alignment.CenterVertically
                            ) {
                                Text(
                                    if (linea.porPesar)
                                        "${cantidadTexto(linea.cantidad, linea.unidad)}" +
                                            " · se cobra al pesar (" +
                                            pesos(
                                                linea
                                                    .precioUnitarioCentavos
                                            ) + " por " +
                                            linea.unidadVenta.lowercase() +
                                            ")"
                                    else "${cantidadTexto(linea.cantidad, linea.unidad)}" +
                                        " x ${pesos(linea.precioUnitarioCentavos)}" +
                                        " = ${pesos(linea.subtotalCentavos)}",
                                    fontSize = 13.sp,
                                    color = CafeClaro,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { onEditarLinea(indice) },
                                    contentPadding = PaddingValues(
                                        horizontal = 6.dp, vertical = 2.dp
                                    ),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text("Editar", fontSize = 13.sp)
                                }
                                TextButton(
                                    onClick = { onQuitarLinea(indice) },
                                    contentPadding = PaddingValues(
                                        horizontal = 6.dp, vertical = 2.dp
                                    ),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text(
                                        "Quitar",
                                        fontSize = 13.sp,
                                        color = RojoError
                                    )
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }

            // Chip discreto "usualmente se vende con": un
            // toque agrega, la X lo descarta por esta vez,
            // ignorarlo no mueve nada del ticket.
            if (sugerencia != null &&
                borrador.lineas.isNotEmpty()
            ) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onSugerencia,
                        shape = FormaGarza,
                        contentPadding = PaddingValues(
                            horizontal = 12.dp, vertical = 4.dp
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                    ) {
                        Text(
                            "Usualmente con " +
                                nombreConVariante(sugerencia) +
                                " \u00B7 +" +
                                pesos(
                                    sugerencia.precioCentavos
                                ) +
                                if (sugerencia.unidad ==
                                    Unidad.PIEZA
                                ) "" else "/" +
                                    sugerencia.unidad.lowercase(),
                            fontSize = 14.sp,
                            maxLines = 1
                        )
                    }
                    TextButton(
                        onClick = onDescartarSugerencia,
                        contentPadding = PaddingValues(
                            horizontal = 6.dp, vertical = 2.dp
                        ),
                        modifier = Modifier.height(40.dp)
                    ) {
                        Text(
                            "\u2715",
                            fontSize = 15.sp,
                            color = CafeClaro
                        )
                    }
                }
            }

            if (mensaje != null) {
                Spacer(Modifier.height(6.dp))
                Text(mensaje, color = VerdeOscuro, fontSize = 14.sp)
            }

            Spacer(Modifier.height(8.dp))
            if (borrador.descuentoAplicadoCentavos > 0) {
                FilaMonto("Subtotal", pesos(borrador.subtotalCentavos))
                FilaMonto(
                    "Descuento" + if (borrador.descuentoMotivo.isNotBlank())
                        " (${borrador.descuentoMotivo})" else "",
                    "-" + pesos(borrador.descuentoAplicadoCentavos),
                    color = RojoError
                )
            }
            if (borrador.montoAbonadoCentavos > 0) {
                FilaMonto(
                    "Ya abonado",
                    "-" + pesos(borrador.montoAbonadoCentavos)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Total", fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = CafeGarza)
                Text(
                    pesos(borrador.totalCentavos) +
                        if (borrador.tienePorPesar)
                            " + por pesar" else "",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = VerdeOscuro
                )
            }
            // Descuento ocasional: discreto, por defecto sin descuento.
            if (borrador.lineas.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Deshacer el ultimo producto de un toque,
                    // sin abrir la linea: en mostrador los
                    // errores pasan y corregirlos debe ser rapido.
                    OutlinedButton(
                        onClick = {
                            // Si la ultima linea es por pieza y
                            // lleva mas de 1 (toques +1 sumados),
                            // deshacer resta 1 unidad; si no,
                            // quita la linea completa como hoy.
                            val ultima = borrador.lineas.lastOrNull()
                            val nuevas = if (ultima != null &&
                                ultima.unidad == Unidad.PIEZA &&
                                !ultima.porPesar &&
                                ultima.cantidad > 1.0
                            ) {
                                borrador.lineas.dropLast(1) +
                                    ultima.copy(
                                        cantidad = ultima.cantidad - 1.0
                                    )
                            } else borrador.lineas.dropLast(1)
                            onBorradorChange(
                                borrador.copy(
                                    lineas = nuevas,
                                    inicioVentaEn = if (nuevas.isEmpty())
                                        0 else borrador.inicioVentaEn
                                )
                            )
                        },
                        shape = FormaGarza,
                        modifier = Modifier.height(44.dp)
                    ) {
                        Text("↩ Deshacer último", fontSize = 14.sp)
                    }
                    TextButton(onClick = { mostrarDescuento = true }) {
                        Text(
                            if (borrador.descuentoAplicadoCentavos > 0)
                                "Cambiar descuento" else "Descuento",
                            fontSize = 14.sp,
                            color = CafeClaro
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            BotonGrande(
                texto = if (borrador.tienePorPesar)
                    "Cobrar (pesar primero)"
                else if (borrador.montoAbonadoCentavos > 0)
                    "Cobrar saldo ${pesos(borrador.saldoCentavos)}"
                    else "Cobrar ${pesos(borrador.totalCentavos)}",
                onClick = onCobrar,
                modifier = Modifier.fillMaxWidth(),
                habilitado = borrador.lineas.isNotEmpty()
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onGuardarOTickets,
                    enabled = !guardando,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Text(
                        if (borrador.lineas.isEmpty())
                            "Tickets guardados"
                        else "Guardar sin cobrar",
                        fontSize = 15.sp
                    )
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onCancelar,
                    modifier = Modifier
                        .weight(0.6f)
                        .height(50.dp)
                ) {
                    Text("Cancelar", fontSize = 15.sp, color = RojoError)
                }
            }
            // Guardar como pedido: fila propia, solo con
            // productos, sin apretar Guardar sin cobrar.
            if (borrador.lineas.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onGuardarComoPedido,
                    enabled = !guardando,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text("Guardar como pedido", fontSize = 15.sp)
                }
            }
        }
    }

    if (mostrarDescuento) {
        DialogoDescuento(
            borrador = borrador,
            onCancelar = { mostrarDescuento = false },
            onAplicar = { descuento, motivo ->
                onBorradorChange(
                    borrador.copy(
                        descuentoCentavos = descuento,
                        descuentoMotivo = motivo
                    )
                )
                mostrarDescuento = false
            }
        )
    }
}

// Diálogo para pedir kg o piezas, con cantidades rápidas.
/*
 * Campo de cantidad con teclado de Android: cantidades sugeridas
 * ARRIBA del campo y foco automatico al abrir, para que el
 * teclado (Decimal en kg, Number en piezas) se despliegue solo
 * sin tocar el campo.
 */
@Composable
private fun CampoCantidad(
    texto: String,
    esPieza: Boolean,
    rapidas: List<Double>,
    onTexto: (String) -> Unit
) {
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        rapidas.forEach { cantidad ->
            OutlinedButton(
                onClick = {
                    onTexto(
                        if (esPieza) cantidad.toLong().toString()
                        else cantidad.toString()
                    )
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    if (esPieza) cantidad.toLong().toString()
                    else cantidad.toString()
                )
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = texto,
        onValueChange = { onTexto(it) },
        label = {
            Text(if (esPieza) "Cantidad (piezas)" else "Cantidad (kg)")
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (esPieza) KeyboardType.Number
            else KeyboardType.Decimal
        ),
        modifier = Modifier.fillMaxWidth().focusRequester(foco)
    )
}

@Composable
fun DialogoCantidad(
    titulo: String,
    unidad: String,
    cantidadInicial: Double?,
    onCancelar: () -> Unit,
    onConfirmar: (Double) -> Unit
) {
    var texto by remember {
        mutableStateOf(
            cantidadInicial?.let {
                if (unidad == Unidad.PIEZA) it.toLong().toString()
                else it.toString()
            } ?: ""
        )
    }
    var error by remember { mutableStateOf<String?>(null) }
    val esPieza = unidad == Unidad.PIEZA
    val rapidas = if (esPieza) listOf(1.0, 2.0, 5.0, 10.0)
    else listOf(0.5, 1.0, 2.0, 3.0, 5.0)

    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text(titulo) },
        text = {
            Column {
                CampoCantidad(texto, esPieza, rapidas) { texto = it }
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = RojoError)
                }
            }
        },
        confirmButton = {
            BotonGrande(texto = "Agregar", onClick = {
                val cantidad = texto.trim().replace(",", ".").toDoubleOrNull()
                when {
                    cantidad == null || cantidad <= 0 ->
                        error = "Pon una cantidad mayor que 0"
                    esPieza && cantidad % 1.0 != 0.0 ->
                        error = "Las piezas van en números enteros"
                    else -> onConfirmar(cantidad)
                }
            }, modifier = Modifier.width(220.dp))
        },
        dismissButton = {
            TextButton(onClick = onCancelar) { Text("Cancelar") }
        }
    )
}

/*
 * Descuento ocasional sobre el total del ticket: porcentaje o
 * monto fijo, con motivo opcional. Se guarda como monto en
 * centavos calculado al aplicar; si luego cambian las líneas,
 * el monto se conserva (tope: el subtotal). Quitar lo deja en 0.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DialogoDescuento(
    borrador: TicketBorrador,
    onCancelar: () -> Unit,
    onAplicar: (descuentoCentavos: Long, motivo: String) -> Unit
) {
    var esPorcentaje by remember { mutableStateOf(true) }
    var valorTexto by remember { mutableStateOf("") }
    var motivo by remember { mutableStateOf(borrador.descuentoMotivo) }
    var error by remember { mutableStateOf<String?>(null) }

    fun montoCalculado(): Long? {
        return if (esPorcentaje) {
            val porcentaje = valorTexto.trim().replace(",", ".")
                .toDoubleOrNull() ?: return null
            if (porcentaje <= 0 || porcentaje > 100) null
            else (borrador.subtotalCentavos * porcentaje / 100.0)
                .roundToLong()
        } else {
            textoAPesosCentavos(valorTexto)
                ?.takeIf { it > 0 && it <= borrador.subtotalCentavos }
        }
    }

    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("Descuento al ticket") },
        text = {
            Column {
                Text(
                    "Subtotal: ${pesos(borrador.subtotalCentavos)}",
                    color = CafeClaro
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = esPorcentaje,
                        onClick = { esPorcentaje = true },
                        label = { Text("Porcentaje %") }
                    )
                    FilterChip(
                        selected = !esPorcentaje,
                        onClick = { esPorcentaje = false },
                        label = { Text("Monto $") }
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = valorTexto,
                    onValueChange = { valorTexto = it },
                    label = {
                        Text(
                            if (esPorcentaje) "Porcentaje (ej. 10)"
                            else "Monto a descontar ($)"
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = motivo,
                    onValueChange = { motivo = it },
                    label = { Text("Motivo (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                val monto = montoCalculado()
                if (monto != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Descuento: -${pesos(monto)}  •  " +
                            "Total: ${pesos(borrador.subtotalCentavos - monto)}",
                        fontWeight = FontWeight.Bold,
                        color = VerdeOscuro
                    )
                }
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = RojoError)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val monto = montoCalculado()
                if (monto == null) {
                    error = if (esPorcentaje)
                        "Pon un porcentaje entre 1 y 100"
                    else "Pon un monto mayor que $0 y no mayor " +
                        "que el subtotal"
                } else {
                    onAplicar(monto, motivo.trim())
                }
            }) { Text("Aplicar descuento") }
        },
        dismissButton = {
            Row {
                if (borrador.descuentoAplicadoCentavos > 0) {
                    TextButton(onClick = { onAplicar(0, "") }) {
                        Text("Quitar descuento", color = RojoError)
                    }
                }
                TextButton(onClick = onCancelar) { Text("Cancelar") }
            }
        }
    )
}


// Nombre normalizado para agrupar variantes: sin espacios de
// sobra y sin importar mayusculas ("Tortilla" = " tortilla ").
private fun nombreNormalizado(nombre: String): String =
    nombre.trim().lowercase().replace(Regex("\\s+"), " ")

// Nombre de la linea del ticket cuando se elige una variante:
// "Tortillas Taco", "Tortillas Normal". Si la variante ya viene
// en el nombre o es vacia, se deja el nombre tal cual.
private fun nombreConVariante(producto: Producto): String {
    val variante = producto.variante.trim()
    val nombre = producto.nombre.trim()
    return when {
        variante.isBlank() -> nombre
        nombre.lowercase().contains(variante.lowercase()) -> nombre
        else -> "$nombre $variante"
    }
}

// Orden de variantes por uso reciente (compilacion 8):
// mas lineas en tickets primero, empate por cantidad total
// (kg/piezas/litros segun la variante) y empate final por el
// orden actual del grupo, para que sin historial nada se
// mueva. No toca precios ni nombres, solo el orden visual y
// cual queda preseleccionada.
private fun ordenarVariantesPorUso(
    grupo: List<Producto>,
    usoPorProducto: Map<Long, UsoVariante>
): List<Producto> {
    if (grupo.size < 2 || usoPorProducto.isEmpty()) return grupo
    return grupo.withIndex()
        .sortedWith(
            compareByDescending<IndexedValue<Producto>> {
                usoPorProducto[it.value.id]?.lineas ?: 0
            }.thenByDescending {
                usoPorProducto[it.value.id]?.cantidad ?: 0.0
            }.thenBy { it.index }
        )
        .map { it.value }
}

/*
 * Variantes estilo Loyverse: al tocar el boton de un producto
 * con variantes se despliegan las opciones (variante + precio),
 * se elige una, se pone la cantidad (kg o piezas segun la
 * variante elegida) y se agrega al ticket. Los modificadores
 * tipo Papel/Bolsa quedan para un paso siguiente.
 */
@Composable
private fun DialogoVariantes(
    grupo: List<Producto>,
    onCancelar: () -> Unit,
    onConfirmar: (Producto, Double) -> Unit
) {
    var elegido by remember(grupo) { mutableStateOf(grupo.first()) }
    var texto by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val esPieza = elegido.unidad == Unidad.PIEZA
    val rapidas = if (esPieza) listOf(1.0, 2.0, 5.0, 10.0)
    else listOf(0.5, 1.0, 2.0, 3.0, 5.0)
    val cantidad = texto.trim().replace(",", ".").toDoubleOrNull()

    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text(grupo.first().nombre.trim()) },
        text = {
            Column {
                Text("Variantes", color = VerdeOscuro,
                    fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                grupo.forEach { opcion ->
                    val seleccionado = opcion.id == elegido.id
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable { elegido = opcion },
                        colors = CardDefaults.cardColors(
                            containerColor = if (seleccionado)
                                SeleccionGarza else SuperficieGarza
                        ),
                        shape = FormaGarza,
                        elevation = CardDefaults.cardElevation(1.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement =
                                Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                (if (seleccionado) "✓ " else "") +
                                    opcion.variante.trim()
                                        .ifBlank { "Normal" },
                                fontWeight = if (seleccionado)
                                    FontWeight.Bold
                                else FontWeight.Normal,
                                color = if (seleccionado)
                                    SobreSeleccionGarza else CafeGarza
                            )
                            Text(
                                pesos(opcion.precioCentavos) +
                                    if (opcion.unidad == Unidad.KG)
                                        " /kg"
                                    else if (opcion.unidad ==
                                        Unidad.LITRO
                                    ) " /litro" else " /pieza",
                                fontWeight = FontWeight.Bold,
                                color = if (seleccionado)
                                    SobreSeleccionGarza else VerdeOscuro
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (esPieza) {
                    // Por pieza no se pide cantidad: el boton
                    // agrega 1 a la variante elegida y tocar
                    // de nuevo suma otro en la misma linea.
                    Text(
                        "Se agrega 1 pieza. Para mas, toca el " +
                            "producto otra vez o edita la linea " +
                            "del ticket.",
                        color = CafeClaro
                    )
                } else {
                    Text("Cantidad", color = VerdeOscuro,
                        fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    CampoCantidad(texto, esPieza, rapidas) {
                        texto = it
                    }
                }
                if (!esPieza && cantidad != null && cantidad > 0) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Total: " + pesos(
                            (cantidad * elegido.precioCentavos)
                                .roundToLong()
                        ),
                        fontWeight = FontWeight.Bold,
                        color = VerdeOscuro
                    )
                }
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = RojoError)
                }
            }
        },
        confirmButton = {
            BotonGrande(
                texto = if (esPieza) "Agregar 1"
                    else "Agregar al ticket",
                onClick = {
                    when {
                        esPieza -> onConfirmar(elegido, 1.0)
                        cantidad == null || cantidad <= 0 ->
                            error = "Pon una cantidad mayor que 0"
                        else -> onConfirmar(elegido, cantidad)
                    }
                },
                modifier = Modifier.width(240.dp)
            )
        },
        dismissButton = {
            TextButton(onClick = onCancelar) { Text("Cancelar") }
        }
    )
}

// Buscador para agregar un favorito: cualquier producto activo
// que todavía no esté en Lo más frecuente, agrupado por nombre
// + categoría (las variantes entran juntas, como en Loyverse).
@Composable
private fun DialogoAgregarFrecuente(
    productosActivos: List<Producto>,
    onCancelar: () -> Unit,
    onElegir: (List<Producto>) -> Unit
) {
    var busqueda by remember { mutableStateOf("") }
    val grupos = productosActivos
        .groupBy {
            nombreNormalizado(it.nombre) + "|" +
                it.categoria.lowercase()
        }
        .values
        .filter { grupo -> grupo.none { it.frecuente } }
        .filter { grupo ->
            val texto = busqueda.trim()
            texto.isBlank() ||
                grupo.first().nombre.contains(texto, ignoreCase = true) ||
                grupo.first().categoria.contains(texto, ignoreCase = true)
        }
        .sortedBy { it.first().nombre.lowercase() }
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("Agregar a Lo más frecuente") },
        text = {
            Column {
                OutlinedTextField(
                    value = busqueda,
                    onValueChange = { busqueda = it },
                    label = { Text("Buscar producto o categoría") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                if (grupos.isEmpty()) {
                    Text(
                        "No hay productos para agregar con ese nombre.",
                        color = CafeClaro
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                ) {
                    items(
                        grupos,
                        key = {
                            nombreNormalizado(it.first().nombre) +
                                "|" + it.first().categoria.lowercase()
                        }
                    ) { grupo ->
                        val producto = grupo.first()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onElegir(grupo) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    producto.nombre,
                                    fontWeight = FontWeight.Bold,
                                    color = CafeGarza
                                )
                                Text(
                                    producto.categoria +
                                        if (grupo.size > 1)
                                            " • ${grupo.size} variantes"
                                        else "",
                                    color = CafeClaro,
                                    fontSize = 13.sp
                                )
                            }
                            Text(
                                "desde " +
                                    pesos(grupo.minOf { it.precioCentavos }),
                                color = VerdeOscuro,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        HorizontalDivider(color = DivisorGarza)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onCancelar) { Text("Cancelar") }
        }
    )
}

// Lupa de búsqueda rápida: cualquier producto activo, sin
// importar acentos ni categoría; al tocarlo sigue el flujo
// normal (cantidad o variantes).
@Composable
private fun DialogoBuscarProducto(
    productosActivos: List<Producto>,
    onCancelar: () -> Unit,
    onElegir: (List<Producto>) -> Unit
) {
    var busqueda by remember { mutableStateOf("") }
    fun sinAcentos(s: String): String =
        java.text.Normalizer.normalize(
            s.lowercase(), java.text.Normalizer.Form.NFD
        ).replace(Regex("\\p{Mn}+"), "")
    val grupos = productosActivos
        .groupBy {
            nombreNormalizado(it.nombre) + "|" +
                it.categoria.lowercase()
        }
        .values
        .filter { grupo ->
            val texto = sinAcentos(busqueda.trim())
            texto.isBlank() || grupo.any {
                sinAcentos(it.nombre).contains(texto) ||
                    sinAcentos(it.variante).contains(texto) ||
                    sinAcentos(it.categoria).contains(texto)
            }
        }
        .sortedBy { it.first().nombre.lowercase() }
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("Buscar producto") },
        text = {
            Column {
                OutlinedTextField(
                    value = busqueda,
                    onValueChange = { busqueda = it },
                    label = { Text("Nombre del producto") },
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            Icons.Filled.Search,
                            contentDescription = null
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                if (grupos.isEmpty()) {
                    Text(
                        "Sin productos con ese nombre.",
                        color = CafeClaro
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                ) {
                    items(
                        grupos,
                        key = {
                            nombreNormalizado(it.first().nombre) +
                                "|" + it.first().categoria.lowercase()
                        }
                    ) { grupo ->
                        val producto = grupo.first()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onElegir(grupo) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    producto.nombre,
                                    fontWeight = FontWeight.Bold,
                                    color = CafeGarza
                                )
                                Text(
                                    producto.categoria +
                                        if (grupo.size > 1)
                                            " • ${grupo.size} variantes"
                                        else "",
                                    color = CafeClaro,
                                    fontSize = 13.sp
                                )
                            }
                            Text(
                                "desde " + pesos(
                                    grupo.minOf { it.precioCentavos }
                                ),
                                color = VerdeOscuro,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onCancelar) { Text("Cancelar") }
        }
    )
}
