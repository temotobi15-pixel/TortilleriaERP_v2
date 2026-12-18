package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.iniciarVigilanciaRed
import com.garza.tortilleriaerp.data.sincronizarCatalogo
import com.garza.tortilleriaerp.data.Categoria
import com.garza.tortilleriaerp.data.ColorCategoria
import com.garza.tortilleriaerp.data.EstadoTicket
import com.garza.tortilleriaerp.data.LineaBorrador
import com.garza.tortilleriaerp.data.Producto
import com.garza.tortilleriaerp.data.TicketBorrador
import com.garza.tortilleriaerp.data.Unidad
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.cargarBorrador
import com.garza.tortilleriaerp.data.guardarTicket
import com.garza.tortilleriaerp.util.cantidadTexto
import com.garza.tortilleriaerp.util.fechaHoraTexto
import com.garza.tortilleriaerp.util.pesos
import com.garza.tortilleriaerp.util.textoAPesosCentavos
import kotlin.math.roundToLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Pantalla 5 — Ventas / Tickets (APROBADA).
 * Pestañas Tortilla | Masa | Fritura, cuadros de producto, tocar
 * pide kg/piezas, líneas con Editar/Quitar, total, Cobrar,
 * Guardar sin cobrar / Tickets guardados (el mismo botón cambia
 * solo), Cancelar. Menú ☰: Recibos, Entrada/Retiro, Terminar turno.
 * Horizontal: productos izquierda, ticket derecha. Vertical: columna.
 *
 * El ticket en curso vive en App (borrador) para no perderse al ir
 * a Cobrar y volver.
 */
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
    onImprimir: ((folio: Long) -> Unit)? = null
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
    var categoria by remember { mutableStateOf(Categoria.FRITURA) }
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
    val categorias = (Categoria.TODAS +
        categoriasGuardadas.filter { it.activo }.map { it.nombre } +
        categoriasEnUso).distinctBy { it.lowercase() }
    val categoriaActual =
        if (categoria in categorias) categoria else categorias.first()

    // Room avisa solo cuando cambia la tabla: un producto nuevo
    // activo aparece en su pestaña sin reiniciar la app, venga
    // del alta en esta tablet o de la bajada automática.
    val flujoProductos = remember(categoriaActual) {
        db.productoDao().activosPorCategoria(categoriaActual)
    }
    val productos by flujoProductos
        .collectAsState(initial = emptyList())

    // Cobrar al momento NO exige cliente (ventas rápidas del día:
    // si el campo queda vacío va "Público en general"). Guardar sin
    // cobrar SÍ pide nombre, porque es una cuenta por cobrar.
    fun validar(exigirCliente: Boolean): Boolean {
        if (diaCerrado) {
            mensaje = "El día ya está cerrado. No se pueden registrar ventas hoy."
            return false
        }
        if (borrador.lineas.isEmpty()) {
            mensaje = "Falta un producto"
            return false
        }
        if (exigirCliente && borrador.cliente.isBlank()) {
            mensaje = "Pon el nombre del cliente para guardar sin cobrar"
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
        if (!validar(exigirCliente = false)) return
        val listo = if (borrador.cliente.isBlank())
            borrador.copy(cliente = "Público en general")
        else borrador
        onBorradorChange(listo)
        onCobrar(listo)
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
        Column(modifier = Modifier.fillMaxSize()) {
            EncabezadoGarza(
                titulo = "Ventas • Tickets",
                onVolver = onVolver,
                accionDerecha = {
                    IconButton(onClick = {
                        alcance.launch { estadoMenu.open() }
                    }) {
                        Icon(
                            Icons.Filled.Menu,
                            contentDescription = "Menú de Ventas",
                            tint = Color.White
                        )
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
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp)
            ) {
                val horizontal = maxWidth > maxHeight
                if (horizontal) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        PanelProductos(
                            categorias = categorias,
                            coloresCategoria = coloresCategoria,
                            categoria = categoriaActual,
                            onCategoria = { categoria = it },
                            productos = productos,
                            onProducto = { productoCantidad = it },
                            onGrupo = { grupoVariantes = it },
                            modifier = Modifier
                                .weight(1.4f)
                                .fillMaxHeight()
                        )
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
                            onGuardarOTickets = {
                                if (borrador.lineas.isEmpty()) {
                                    mostrarGuardados = true
                                } else if (validar(exigirCliente = true) && !guardando) {
                                    guardando = true
                                    alcance.launch {
                                        val folio = guardarTicket(
                                            db, borrador,
                                            EstadoTicket.POR_COBRAR, null,
                                            usuario.id
                                        )
                                        guardando = false
                                        onBorradorChange(TicketBorrador())
                                        mensaje =
                                            "Ticket guardado sin cobrar, folio $folio"
                                        // Siempre preguntar antes de
                                        // imprimir, si hay impresora.
                                        val mac = db.configuracionDao()
                                            .obtener()?.impresoraMac
                                        if (onImprimir != null &&
                                            !mac.isNullOrBlank()
                                        ) {
                                            folioParaImprimir = folio
                                        }
                                    }
                                }
                            },
                            onCancelar = {
                                onBorradorChange(TicketBorrador())
                                mensaje = null
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        PanelProductos(
                            categorias = categorias,
                            coloresCategoria = coloresCategoria,
                            categoria = categoriaActual,
                            onCategoria = { categoria = it },
                            productos = productos,
                            onProducto = { productoCantidad = it },
                            onGrupo = { grupoVariantes = it },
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
                            onGuardarOTickets = {
                                if (borrador.lineas.isEmpty()) {
                                    mostrarGuardados = true
                                } else if (validar(exigirCliente = true) && !guardando) {
                                    guardando = true
                                    alcance.launch {
                                        val folio = guardarTicket(
                                            db, borrador,
                                            EstadoTicket.POR_COBRAR, null,
                                            usuario.id
                                        )
                                        guardando = false
                                        onBorradorChange(TicketBorrador())
                                        mensaje =
                                            "Ticket guardado sin cobrar, folio $folio"
                                        // Siempre preguntar antes de
                                        // imprimir, si hay impresora.
                                        val mac = db.configuracionDao()
                                            .obtener()?.impresoraMac
                                        if (onImprimir != null &&
                                            !mac.isNullOrBlank()
                                        ) {
                                            folioParaImprimir = folio
                                        }
                                    }
                                }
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
            grupo = grupo,
            onCancelar = { grupoVariantes = null },
            onConfirmar = { producto, cantidad ->
                onBorradorChange(
                    borrador.copy(
                        lineas = borrador.lineas + LineaBorrador(
                            productoId = producto.id,
                            // Nombre + variante: el vendedor y el
                            // ticket impreso distinguen la opcion.
                            nombre = nombreConVariante(producto),
                            cantidad = cantidad,
                            unidad = producto.unidad,
                            precioUnitarioCentavos =
                                producto.precioCentavos
                        )
                    )
                )
                grupoVariantes = null
                mensaje = null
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

    // Tickets guardados (POR_COBRAR).
    if (mostrarGuardados) {
        val guardados by db.ticketDao().porCobrar()
            .collectAsState(initial = emptyList())
        AlertDialog(
            onDismissRequest = { mostrarGuardados = false },
            title = { Text("Tickets guardados sin cobrar") },
            text = {
                if (guardados.isEmpty()) {
                    Text("No hay tickets pendientes de cobro.")
                } else {
                    LazyColumn {
                        items(guardados, key = { it.id }) { ticket ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        alcance.launch {
                                            onBorradorChange(
                                                cargarBorrador(db, ticket)
                                            )
                                            mostrarGuardados = false
                                            mensaje = null
                                        }
                                    }
                                    .padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        "#${ticket.id} • ${ticket.cliente}",
                                        fontWeight = FontWeight.Bold,
                                        color = CafeGarza
                                    )
                                    Text(
                                        fechaHoraTexto(ticket.fechaHoraCreacion),
                                        fontSize = 13.sp,
                                        color = CafeClaro
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        pesos(
                                            ticket.totalCentavos -
                                                ticket.montoAbonadoCentavos
                                        ),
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
            },
            confirmButton = {
                TextButton(onClick = { mostrarGuardados = false }) {
                    Text("Cerrar")
                }
            }
        )
    }

    // Tras Guardar sin cobrar también se pregunta si se imprime.
    val folioImprimir = folioParaImprimir
    if (folioImprimir != null) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Ticket #$folioImprimir guardado") },
            text = { Text("¿Imprimir el ticket?") },
            confirmButton = {
                TextButton(onClick = {
                    folioParaImprimir = null
                    onImprimir?.invoke(folioImprimir)
                }) { Text("Sí, imprimir") }
            },
            dismissButton = {
                TextButton(onClick = { folioParaImprimir = null }) {
                    Text("No")
                }
            }
        )
    }
}

@Composable
private fun PanelProductos(
    categorias: List<String>,
    coloresCategoria: Map<String, String>,
    categoria: String,
    onCategoria: (String) -> Unit,
    productos: List<Producto>,
    onProducto: (Producto) -> Unit,
    onGrupo: (List<Producto>) -> Unit,
    modifier: Modifier = Modifier
) {
    // Agrupar por nombre normalizado dentro de la categoria:
    // "tortilla $32" y "tortilla $40" dejan de ser dos botones
    // duplicados y pasan a un solo boton con variantes, como
    // en Loyverse. El orden es el de primera aparicion.
    val grupos = productos.groupBy { nombreNormalizado(it.nombre) }
        .values.toList()
    Column(modifier = modifier) {
        ScrollableTabRow(
            selectedTabIndex = categorias.indexOf(categoria)
                .coerceAtLeast(0),
            containerColor = Color.White,
            edgePadding = 0.dp
        ) {
            categorias.forEach { cat ->
                Tab(
                    selected = cat == categoria,
                    onClick = { onCategoria(cat) },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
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
                                    FontWeight.Bold else FontWeight.Normal,
                                color = if (cat == categoria)
                                    VerdeOscuro else CafeClaro
                            )
                        }
                    }
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (productos.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Sin productos en esta categoría",
                    color = CafeClaro,
                    fontSize = 16.sp
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 130.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(
                    grupos,
                    key = { nombreNormalizado(it.first().nombre) }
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
                            .clickable {
                                if (esGrupo) onGrupo(grupo)
                                else onProducto(producto)
                            },
                        colors = CardDefaults.cardColors(
                            containerColor = Color.White
                        ),
                        elevation = CardDefaults.cardElevation(2.dp)
                    ) {
                        Column(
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
                                modifier = Modifier.padding(10.dp),
                                horizontalAlignment =
                                    Alignment.CenterHorizontally
                            ) {
                            FotoProducto(
                                productoFoto,
                                tamano = 72,
                                colorCategoria = coloresCategoria[
                                    producto.categoria.lowercase()
                                ] ?: ColorCategoria.GRIS
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                producto.nombre,
                                fontWeight = FontWeight.Bold,
                                color = CafeGarza,
                                textAlign = TextAlign.Center
                            )
                            if (esGrupo) {
                                Text(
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
                                    "desde " + pesos(desde) +
                                        if (!mismaUnidad) ""
                                        else if (producto.unidad == Unidad.KG)
                                            " /kg" else " /pieza",
                                    color = VerdeOscuro,
                                    fontWeight = FontWeight.Bold
                                )
                            } else {
                                Text(
                                    pesos(producto.precioCentavos) +
                                        if (producto.unidad == Unidad.KG)
                                            " /kg" else " /pieza",
                                    color = VerdeOscuro,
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
    onCancelar: () -> Unit,
    modifier: Modifier = Modifier
) {
    var mostrarDescuento by remember { mutableStateOf(false) }
    val estadoListaTicket = rememberLazyListState()
    // Al agregar un producto, la lista baja sola al último
    // renglón para que el vendedor siempre vea lo que acaba
    // de entrar al ticket.
    LaunchedEffect(borrador.lineas.size) {
        if (borrador.lineas.isNotEmpty()) {
            estadoListaTicket.animateScrollToItem(
                borrador.lineas.lastIndex
            )
        }
    }
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color.White),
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
            OutlinedTextField(
                value = borrador.cliente,
                onValueChange = { onBorradorChange(borrador.copy(cliente = it)) },
                label = { Text("Cliente / Pedido (opcional al cobrar)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))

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
                                    pesos(linea.subtotalCentavos),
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
                                    "${cantidadTexto(linea.cantidad, linea.unidad)}" +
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
                    pesos(borrador.totalCentavos),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = VerdeOscuro
                )
            }
            // Descuento ocasional: discreto, por defecto sin descuento.
            if (borrador.lineas.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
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
                texto = if (borrador.montoAbonadoCentavos > 0)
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
                OutlinedTextField(
                    value = texto,
                    onValueChange = { texto = it },
                    label = {
                        Text(if (esPieza) "Cantidad (piezas)" else "Cantidad (kg)")
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (esPieza) KeyboardType.Number
                        else KeyboardType.Decimal
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rapidas.forEach { cantidad ->
                        OutlinedButton(
                            onClick = {
                                texto = if (esPieza) cantidad.toLong().toString()
                                else cantidad.toString()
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
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = RojoError)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cantidad = texto.trim().replace(",", ".").toDoubleOrNull()
                when {
                    cantidad == null || cantidad <= 0 ->
                        error = "Pon una cantidad mayor que 0"
                    esPieza && cantidad % 1.0 != 0.0 ->
                        error = "Las piezas van en números enteros"
                    else -> onConfirmar(cantidad)
                }
            }) { Text("Agregar") }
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
                                Color(0xFFDFF2E3) else Color.White
                        ),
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
                                opcion.variante.trim()
                                    .ifBlank { "Normal" },
                                fontWeight = if (seleccionado)
                                    FontWeight.Bold
                                else FontWeight.Normal,
                                color = CafeGarza
                            )
                            Text(
                                pesos(opcion.precioCentavos) +
                                    if (opcion.unidad == Unidad.KG)
                                        " /kg" else " /pieza",
                                fontWeight = FontWeight.Bold,
                                color = VerdeOscuro
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Cantidad", color = VerdeOscuro,
                    fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = texto,
                    onValueChange = { texto = it },
                    label = {
                        Text(
                            if (esPieza) "Cantidad (piezas)"
                            else "Cantidad (kg)"
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (esPieza) KeyboardType.Number
                        else KeyboardType.Decimal
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rapidas.forEach { rapida ->
                        OutlinedButton(
                            onClick = {
                                texto = if (esPieza)
                                    rapida.toLong().toString()
                                else rapida.toString()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                if (esPieza) rapida.toLong().toString()
                                else rapida.toString()
                            )
                        }
                    }
                }
                if (cantidad != null && cantidad > 0) {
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
            TextButton(onClick = {
                when {
                    cantidad == null || cantidad <= 0 ->
                        error = "Pon una cantidad mayor que 0"
                    esPieza && cantidad % 1.0 != 0.0 ->
                        error = "Las piezas van en números enteros"
                    else -> onConfirmar(elegido, cantidad)
                }
            }) { Text("Agregar al ticket") }
        },
        dismissButton = {
            TextButton(onClick = onCancelar) { Text("Cancelar") }
        }
    )
}
