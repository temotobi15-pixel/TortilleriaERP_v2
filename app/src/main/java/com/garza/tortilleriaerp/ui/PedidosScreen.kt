package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.EstadoPedido
import com.garza.tortilleriaerp.data.LineaPedidoEntrada
import com.garza.tortilleriaerp.data.Pedido
import com.garza.tortilleriaerp.data.PedidoLinea
import com.garza.tortilleriaerp.data.Producto
import com.garza.tortilleriaerp.data.Unidad
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.cambiarEstadoPedido
import com.garza.tortilleriaerp.data.guardarPedidoConTicket
import com.garza.tortilleriaerp.data.sincronizarCatalogo
import com.garza.tortilleriaerp.util.hoyFechaDia
import com.garza.tortilleriaerp.util.pesos
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Pedidos para recoger en mostrador (posadas), sincronizados
 * entre tablets y con el tablero TV via Supabase. Cada pedido
 * tiene su ticket guardado POR_COBRAR en Ventas, enlazado:
 * editar uno actualiza el otro y cobrar el ticket marca el
 * pedido Entregado. Nunca hay entrega a domicilio.
 */
private enum class VistaPedidos { HOY, MANANA, PROXIMOS, ENTREGADOS }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PedidosScreen(db: AppDatabase, usuario: Usuario, onVolver: () -> Unit) {
    val alcance = rememberCoroutineScope()
    val hoy = hoyFechaDia()
    val manana = LocalDate.parse(hoy).plusDays(1).toString()
    val ayer = LocalDate.parse(hoy).minusDays(1).toString()
    var vista by remember { mutableStateOf(VistaPedidos.HOY) }
    var creando by remember { mutableStateOf(false) }
    var editando by remember { mutableStateOf<Pedido?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            sincronizarCatalogo(db)
            delay(45_000)
        }
    }
    val pedidos by db.pedidoDao().visibles(ayer)
        .collectAsState(initial = emptyList())
    val ids = pedidos.map { it.id }.ifEmpty { listOf(-1L) }
    val lineas by db.pedidoDao().lineasDe(ids)
        .collectAsState(initial = emptyList())
    val lineasPorPedido = lineas.groupBy { it.pedidoId }
    // Limite de capacidad kg/hora (Apariencia, solo Admin).
    val configuracion by db.configuracionDao().observar()
        .collectAsState(initial = null)
    val limiteKgHora =
        (configuracion?.capacidadPedidosKgHora ?: 20.0)
            .takeIf { it > 0 } ?: 20.0

    fun activo(p: Pedido) = p.estado == EstadoPedido.PENDIENTE ||
        p.estado == EstadoPedido.LISTO
    val visibles = when (vista) {
        // Hoy incluye los vencidos de dias anteriores que
        // siguen activos: no se pierden de vista.
        VistaPedidos.HOY -> pedidos.filter {
            it.fechaRecogida <= hoy && activo(it)
        }
        VistaPedidos.MANANA -> pedidos.filter {
            it.fechaRecogida == manana && activo(it)
        }
        VistaPedidos.PROXIMOS -> pedidos.filter {
            it.fechaRecogida > manana && activo(it)
        }
        VistaPedidos.ENTREGADOS -> pedidos.filter {
            it.estado == EstadoPedido.ENTREGADO ||
                it.estado == EstadoPedido.CANCELADO
        }.sortedWith(
            compareByDescending<Pedido> { it.fechaRecogida }
                .thenByDescending { it.horaRecogida }
        )
    }
    val sinSubir = pedidos.count { it.pendienteSubir }
    // Resumen para producir del dia en vista (hoy/manana).
    val fechaResumen = when (vista) {
        VistaPedidos.HOY -> hoy
        VistaPedidos.MANANA -> manana
        else -> null
    }
    val activosResumen = if (fechaResumen == null) emptyList()
    else pedidos.filter { it.fechaRecogida == fechaResumen && activo(it) }
    // Para producir solo cuentan los Pendientes: un Listo
    // ya se hizo. El por cobrar de abajo si incluye listos.
    val resumen = activosResumen
        .filter { it.estado == EstadoPedido.PENDIENTE }
        .flatMap { lineasPorPedido[it.id].orEmpty() }
        .groupBy { it.nombreProducto to it.unidad }
        .mapValues { (_, ls) -> ls.sumOf { it.cantidad } }
        .entries.sortedByDescending { it.value }

    Column(Modifier.fillMaxSize()) {
        EncabezadoGarza(
            titulo = "Pedidos", onVolver = onVolver,
            accionDerecha = { SemaforoPedidos(db) }
        )
        // Un solo scroll para toda la pantalla (pestanas,
        // resumen y lista); solo el encabezado queda fijo.
        // Antes el resumen ocupaba su espacio y la lista
        // scrolleaba en la franja restante, muy pequena.
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "pestanas") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(
                        VistaPedidos.HOY to "Hoy",
                        VistaPedidos.MANANA to "Mañana",
                        VistaPedidos.PROXIMOS to "Próximos",
                        VistaPedidos.ENTREGADOS to "Entregados"
                    ).forEach { (v, etiqueta) ->
                        FilterChip(
                            selected = vista == v,
                            onClick = { vista = v },
                            label = { Text(etiqueta) }
                        )
                    }
                    BotonGrande(
                        texto = "+ Nuevo pedido",
                        onClick = { creando = true },
                        modifier = Modifier.width(240.dp)
                    )
                }
            }
            if (sinSubir > 0) {
                item(key = "sin-subir") {
                    Text(
                        "⏳ $sinSubir pedido(s) sin subir todavía: se " +
                            "suben solos en cuanto haya internet y " +
                            "entonces aparecen en la tele y las demás " +
                            "tablets.",
                        color = RojoError,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (activosResumen.isNotEmpty()) {
                item(key = "resumen") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = SuperficieGarza
                        )
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                "Para producir " +
                                    if (vista == VistaPedidos.MANANA)
                                        "mañana" else "hoy",
                                fontWeight = FontWeight.Bold,
                                color = VerdeOscuro,
                                fontSize = 17.sp
                            )
                            if (resumen.isEmpty()) {
                                Text(
                                    "Nada pendiente de producir: " +
                                        "todo está listo.",
                                    color = CafeClaro
                                )
                            }
                            resumen.forEach { (clave, cantidad) ->
                                FilaMonto(
                                    etiqueta = clave.first,
                                    monto = formatoCantidad(
                                        cantidad, clave.second
                                    )
                                )
                            }
                            FilaMonto(
                                etiqueta = "Por cobrar de pedidos",
                                monto = pesos(
                                    activosResumen.sumOf {
                                        it.totalCentavos
                                    }
                                ) + if (activosResumen.any { pedido ->
                                        lineasPorPedido[pedido.id]
                                            .orEmpty().any { it.porPesar }
                                    }
                                ) " + por pesar" else "",
                                negrita = true
                            )
                        }
                    }
                }
            }
            if (fechaResumen != null) {
                item(key = "capacidad") {
                    TarjetaCapacidadDia(
                        fecha = fechaResumen,
                        pedidos = pedidos,
                        lineasPorPedido = lineasPorPedido,
                        limiteKgHora = limiteKgHora
                    )
                }
            }
            if (visibles.isEmpty()) {
                item(key = "vacio") {
                    Text(
                        when (vista) {
                            VistaPedidos.HOY ->
                                "Sin pedidos para hoy. Toca + Nuevo " +
                                    "pedido para anotar un encargo."
                            VistaPedidos.MANANA ->
                                "Sin pedidos para mañana."
                            VistaPedidos.PROXIMOS ->
                                "Sin pedidos de fechas futuras."
                            VistaPedidos.ENTREGADOS ->
                                "Todavía no hay pedidos entregados."
                        },
                        color = CafeClaro,
                        fontSize = 16.sp
                    )
                }
            }
            if (vista == VistaPedidos.PROXIMOS ||
                vista == VistaPedidos.ENTREGADOS
            ) {
                visibles.groupBy { it.fechaRecogida }
                    .forEach { (fecha, delDia) ->
                        item(key = "fecha-$fecha") {
                            Text(
                                fechaLegible(fecha),
                                fontWeight = FontWeight.Bold,
                                color = VerdeOscuro,
                                fontSize = 17.sp
                            )
                        }
                        if (vista == VistaPedidos.PROXIMOS) {
                            item(key = "capacidad-$fecha") {
                                TarjetaCapacidadDia(
                                    fecha = fecha,
                                    pedidos = pedidos,
                                    lineasPorPedido =
                                        lineasPorPedido,
                                    limiteKgHora = limiteKgHora
                                )
                            }
                        }
                        items(delDia, key = { it.id }) { pedido ->
                            TarjetaPedido(
                                pedido = pedido,
                                lineas = lineasPorPedido[pedido.id]
                                    .orEmpty(),
                                onEstado = { estado ->
                                    alcance.launch {
                                        cambiarEstadoPedido(
                                            db, pedido, estado
                                        )
                                    }
                                },
                                onEditar = { editando = pedido }
                            )
                        }
                    }
            } else {
                items(visibles, key = { it.id }) { pedido ->
                    TarjetaPedido(
                        pedido = pedido,
                        lineas = lineasPorPedido[pedido.id].orEmpty(),
                        onEstado = { estado ->
                            alcance.launch {
                                cambiarEstadoPedido(db, pedido, estado)
                            }
                        },
                        onEditar = { editando = pedido }
                    )
                }
            }
        }
    }

    if (creando) {
        DialogoPedido(
            db = db,
            titulo = "Nuevo pedido · recoger en mostrador",
            fechaInicial = when (vista) {
                VistaPedidos.MANANA -> manana
                else -> hoy
            },
            inicial = null,
            lineasIniciales = emptyList(),
            pedidosExistentes = pedidos,
            lineasExistentes = lineasPorPedido,
            limiteKgHora = limiteKgHora,
            onCancelar = { creando = false },
            onGuardar = { cliente, telefono, fecha, hora, nota, entradas ->
                alcance.launch {
                    guardarPedidoConTicket(
                        db, null, cliente, telefono, fecha, hora,
                        nota, entradas, usuario
                    )
                }
                creando = false
            }
        )
    }
    val pedidoEditar = editando
    if (pedidoEditar != null) {
        DialogoPedido(
            db = db,
            titulo = "Editar pedido · ${pedidoEditar.cliente}",
            fechaInicial = pedidoEditar.fechaRecogida,
            inicial = pedidoEditar,
            lineasIniciales = lineasPorPedido[pedidoEditar.id].orEmpty(),
            pedidosExistentes = pedidos,
            lineasExistentes = lineasPorPedido,
            limiteKgHora = limiteKgHora,
            onCancelar = { editando = null },
            onGuardar = { cliente, telefono, fecha, hora, nota, entradas ->
                alcance.launch {
                    guardarPedidoConTicket(
                        db, pedidoEditar, cliente, telefono, fecha,
                        hora, nota, entradas, usuario
                    )
                }
                editando = null
            }
        )
    }
}

private fun formatoCantidad(cantidad: Double, unidad: String): String =
    if (unidad == Unidad.PIEZA) "${cantidad.roundToLong()} piezas"
    else String.format("%.3f", cantidad).trimEnd('0').trimEnd('.') +
        if (unidad == Unidad.LITRO) " litros" else " kg"

private fun fechaLegible(fecha: String): String = try {
    LocalDate.parse(fecha).format(
        DateTimeFormatter.ofPattern(
            "EEE d MMM yyyy", Locale.forLanguageTag("es-419")
        )
    )
} catch (e: Exception) {
    fecha
}

@Composable
private fun TarjetaPedido(
    pedido: Pedido,
    lineas: List<PedidoLinea>,
    onEstado: (String) -> Unit,
    onEditar: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = SuperficieGarza)
    ) {
        // Celular vertical: la tarjeta es angosta, el precio
        // baja a su propio renglon y nunca se parte en
        // vertical; en tablet horizontal va en la misma fila.
        BoxWithConstraints {
            val estrecho = maxWidth < 520.dp
            Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${pedido.horaRecogida} · ${pedido.cliente}",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = CafeGarza,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    textoEstadoPedido(pedido.estado),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    color = when (pedido.estado) {
                        EstadoPedido.LISTO -> VerdeOscuro
                        EstadoPedido.CANCELADO -> RojoError
                        else -> CafeClaro
                    }
                )
                if (!estrecho) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        pesos(pedido.totalCentavos) +
                            if (lineas.any { it.porPesar })
                                " + por pesar" else "",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        color = VerdeOscuro
                    )
                }
            }
            if (estrecho) {
                Text(
                    pesos(pedido.totalCentavos) +
                        if (lineas.any { it.porPesar })
                            " + por pesar" else "",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    color = VerdeOscuro
                )
            }
            if (pedido.fechaRecogida < hoyFechaDia() &&
                (pedido.estado == EstadoPedido.PENDIENTE ||
                    pedido.estado == EstadoPedido.LISTO)
            ) {
                Text(
                    "⚠ Era para el " +
                        fechaLegible(pedido.fechaRecogida) +
                        " y sigue sin entregarse",
                    color = RojoError,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (pedido.pendienteSubir) {
                Text(
                    "⏳ Sin subir todavía (aún no se ve en la tele)",
                    color = RojoError,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                "Tomado por: " +
                    pedido.creadoPorNombre.ifBlank { "—" },
                color = CafeClaro,
                fontSize = 14.sp
            )
            if (pedido.telefono.isNotBlank()) {
                Text("Tel. ${pedido.telefono}", color = CafeClaro)
            }
            lineas.forEach { linea ->
                FilaMonto(
                    etiqueta = "${formatoCantidad(linea.cantidad, linea.unidad)}" +
                        " ${linea.nombreProducto}" +
                        if (linea.porPesar)
                            " · por pesar (se cobra al pesar)"
                        else "",
                    monto = if (linea.porPesar) "por pesar"
                    else pesos(linea.subtotalCentavos)
                )
            }
            if (pedido.nota.isNotBlank()) {
                Text("Nota: ${pedido.nota}", color = CafeClaro)
            }
            if (pedido.estado == EstadoPedido.LISTO) {
                // Sin boton Entregado: pasa a Entregado solo al
                // cobrar su ticket guardado en Ventas.
                Text(
                    "En espera de entrega · se entrega al " +
                        "cobrar su ticket en Ventas",
                    color = VerdeOscuro,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(8.dp))
            // Acciones segun estado (texto, esPrincipal, accion).
            val acciones: List<Triple<String, Boolean, () -> Unit>> =
                when (pedido.estado) {
                    EstadoPedido.PENDIENTE -> listOf(
                        Triple("Marcar listo", true) {
                            onEstado(EstadoPedido.LISTO)
                        },
                        Triple("Editar pedido", false) { onEditar() },
                        Triple("Cancelar", false) {
                            onEstado(EstadoPedido.CANCELADO)
                        }
                    )
                    EstadoPedido.LISTO -> listOf(
                        Triple("Editar pedido", false) { onEditar() },
                        Triple("Cancelar", false) {
                            onEstado(EstadoPedido.CANCELADO)
                        }
                    )
                    // Entregado = ya cobrado en Ventas: no se
                    // edita ni se reabre, o quedaria un pedido
                    // activo cuyo ticket ya se cobro (sin forma
                    // de cobrarlo otra vez) y la caja no cuadra.
                    EstadoPedido.ENTREGADO -> emptyList()
                    // Cancelado: primero reabrir y ya como
                    // pendiente se edita; editarlo cancelado
                    // resucitaba un ticket cobrable suelto.
                    EstadoPedido.CANCELADO -> listOf(
                        Triple("Reabrir como pendiente", false) {
                            onEstado(EstadoPedido.PENDIENTE)
                        }
                    )
                    else -> listOf(
                        Triple("Editar pedido", false) { onEditar() },
                        Triple("Reabrir como pendiente", false) {
                            onEstado(EstadoPedido.PENDIENTE)
                        }
                    )
                }
            // Celular vertical: principal a todo lo ancho y los
            // demas en 2 columnas (o apilados si el texto es
            // largo), para que ningun boton se parta. Tablet
            // horizontal: todos en una fila como antes.
            if (pedido.estado == EstadoPedido.ENTREGADO) {
                Text(
                    "Entregado y cobrado en Ventas",
                    color = VerdeOscuro,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            when {
                acciones.isEmpty() -> Unit
                estrecho && acciones.size >= 3 -> Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BotonAccionPedido(
                        acciones[0], Modifier.fillMaxWidth()
                    )
                    Row(
                        horizontalArrangement =
                            Arrangement.spacedBy(8.dp)
                    ) {
                        acciones.drop(1).forEach { accion ->
                            BotonAccionPedido(
                                accion, Modifier.weight(1f)
                            )
                        }
                    }
                }
                estrecho &&
                    acciones.any { it.first.length > 14 } -> Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    acciones.forEach { accion ->
                        BotonAccionPedido(
                            accion, Modifier.fillMaxWidth()
                        )
                    }
                }
                else -> Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    acciones.forEach { accion ->
                        BotonAccionPedido(
                            accion, Modifier.weight(1f)
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun BotonAccionPedido(
    accion: Triple<String, Boolean, () -> Unit>,
    modifier: Modifier = Modifier
) {
    if (accion.second) {
        BotonGrande(
            texto = accion.first,
            onClick = accion.third,
            modifier = modifier
        )
    } else {
        BotonSecundarioGarza(
            texto = accion.first,
            onClick = accion.third,
            modifier = modifier
        )
    }
}

private fun textoEstadoPedido(estado: String): String = when (estado) {
    EstadoPedido.PENDIENTE -> "Pendiente"
    EstadoPedido.LISTO -> "Listo"
    EstadoPedido.ENTREGADO -> "Entregado"
    EstadoPedido.CANCELADO -> "Cancelado"
    else -> estado
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DialogoPedido(
    db: AppDatabase,
    titulo: String,
    fechaInicial: String,
    inicial: Pedido?,
    lineasIniciales: List<PedidoLinea>,
    pedidosExistentes: List<Pedido> = emptyList(),
    lineasExistentes: Map<Long, List<PedidoLinea>> = emptyMap(),
    limiteKgHora: Double = 20.0,
    onCancelar: () -> Unit,
    onGuardar: (
        cliente: String, telefono: String, fecha: String,
        hora: String, nota: String,
        lineas: List<LineaPedidoEntrada>
    ) -> Unit
) {
    val hoy = hoyFechaDia()
    val manana = LocalDate.parse(hoy).plusDays(1).toString()
    var cliente by remember { mutableStateOf(inicial?.cliente ?: "") }
    var telefono by remember { mutableStateOf(inicial?.telefono ?: "") }
    var fecha by remember { mutableStateOf(fechaInicial) }
    var hora by remember { mutableStateOf(inicial?.horaRecogida ?: "12:00") }
    var nota by remember { mutableStateOf(inicial?.nota ?: "") }
    var buscar by remember { mutableStateOf("") }
    var cantidadTexto by remember { mutableStateOf("") }
    var mostrarCalendario by remember { mutableStateOf(false) }
    var mostrarReloj by remember { mutableStateOf(false) }
    var seleccionado by remember { mutableStateOf<Producto?>(null) }
    var unidadElegida by remember { mutableStateOf(Unidad.KG) }
    var error by remember { mutableStateOf<String?>(null) }
    var sugerenciasOcultas by remember { mutableStateOf(false) }
    var mostrarBuscador by remember {
        mutableStateOf(lineasIniciales.isEmpty())
    }
    val borrador = remember {
        mutableStateListOf<LineaPedidoEntrada>().apply {
            addAll(lineasIniciales.map {
                LineaPedidoEntrada(
                    productoId = it.productoId,
                    nombre = it.nombreProducto,
                    cantidad = it.cantidad,
                    unidad = it.unidad,
                    precioCentavos = it.precioUnitarioCentavos,
                    porPesar = it.porPesar,
                    unidadVenta = it.unidadVenta,
                    cantidadPedida = it.cantidadPedida,
                    unidadPedida = it.unidadPedida
                )
            })
        }
    }

    val conocidosCrudos by db.pedidoDao().clientesConocidos()
        .collectAsState(initial = emptyList())
    val conocidos = conocidosCrudos
        .map { it.copy(nombre = it.nombre.trim()) }
        .filter {
            it.nombre.isNotBlank() &&
                !it.nombre.equals("Público en general", true) &&
                !it.nombre.startsWith("Ticket #", true)
        }
        .groupBy { it.nombre.lowercase() }
        .values.map { grupo ->
            grupo.firstOrNull { it.telefono.isNotBlank() } ?: grupo.first()
        }
    val sugerencias = if (sugerenciasOcultas || cliente.isBlank()) {
        emptyList()
    } else {
        conocidos.filter {
            it.nombre.contains(cliente.trim(), ignoreCase = true) &&
                !it.nombre.equals(cliente.trim(), ignoreCase = true)
        }.take(5)
    }

    val productos by db.productoDao().activosTodos()
        .collectAsState(initial = emptyList())
    // Busqueda tolerante: sin acentos, singular/plural
    // ("gordita" encuentra Gorditas, "sopes" encuentra Sope)
    // y sin opciones repetidas identicas del catalogo.
    val resultados = if (buscar.isBlank()) emptyList()
    else {
        val termino = raizBusqueda(buscar)
        productos.filter { producto ->
            val texto = raizBusqueda(
                producto.nombre + " " + producto.variante
            )
            termino.split(" ").filter { it.isNotBlank() }
                .all { texto.contains(it) }
        }.distinctBy {
            raizBusqueda(it.nombre) + "|" +
                raizBusqueda(it.variante) + "|" +
                it.precioCentavos + "|" + it.unidad
        }.take(6)
    }

    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text(titulo) },
        text = {
            // Responsive: en celular vertical los campos se
            // apilan; en tablet landscape van en fila. Nada se
            // encima ni se corta.
            BoxWithConstraints {
                val angosto = maxWidth < 560.dp
                LazyColumn {
                    item {
                        if (angosto) {
                            OutlinedTextField(
                                value = cliente,
                                onValueChange = {
                                    cliente = it
                                    sugerenciasOcultas = false
                                },
                                label = { Text("Cliente") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = telefono,
                                onValueChange = { telefono = it },
                                label = { Text("Teléfono (opcional)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Phone
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = cliente,
                                    onValueChange = {
                                        cliente = it
                                        sugerenciasOcultas = false
                                    },
                                    label = { Text("Cliente") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = telefono,
                                    onValueChange = { telefono = it },
                                    label = {
                                        Text("Teléfono (opcional)")
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Phone
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        if (sugerencias.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Clientes ya anotados, toca uno:",
                                color = CafeClaro,
                                fontSize = 13.sp
                            )
                            FlowRow(
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp),
                                verticalArrangement =
                                    Arrangement.spacedBy(4.dp)
                            ) {
                                sugerencias.forEach { conocido ->
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            cliente = conocido.nombre
                                            if (conocido.telefono
                                                    .isNotBlank()
                                            ) {
                                                telefono =
                                                    conocido.telefono
                                            }
                                            sugerenciasOcultas = true
                                            error = null
                                        },
                                        label = { Text(conocido.nombre) }
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement =
                                Arrangement.spacedBy(8.dp),
                            verticalArrangement =
                                Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = fecha == hoy,
                                onClick = { fecha = hoy },
                                label = { Text("Hoy") }
                            )
                            FilterChip(
                                selected = fecha == manana,
                                onClick = { fecha = manana },
                                label = { Text("Mañana") }
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        if (angosto) {
                            CampoFecha(fecha) {
                                mostrarCalendario = true
                            }
                            Spacer(Modifier.height(8.dp))
                            CampoHora(hora) { mostrarReloj = true }
                        } else {
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp)
                            ) {
                                Box(Modifier.weight(1f)) {
                                    CampoFecha(fecha) {
                                        mostrarCalendario = true
                                    }
                                }
                                Box(Modifier.width(150.dp)) {
                                    CampoHora(hora) {
                                        mostrarReloj = true
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Productos del pedido" +
                                if (borrador.isEmpty()) ""
                                else " (${borrador.size})",
                            fontWeight = FontWeight.Bold,
                            color = CafeGarza,
                            fontSize = 16.sp
                        )
                        if (borrador.isNotEmpty()) {
                            borrador.forEachIndexed { indice, linea ->
                                Row(
                                    verticalAlignment =
                                        Alignment.CenterVertically
                                ) {
                                    Text(
                                        formatoCantidad(
                                            linea.cantidad, linea.unidad
                                        ) + " ${linea.nombre}" +
                                            if (linea.porPesar)
                                                " · se cobra al pesar"
                                            else "",
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        if (linea.porPesar)
                                            "por pesar"
                                        else pesos(
                                            linea.subtotalCentavos
                                        )
                                    )
                                    TextButton(onClick = {
                                        borrador.removeAt(indice)
                                        if (borrador.isEmpty()) {
                                            mostrarBuscador = true
                                        }
                                    }) {
                                        Text("Quitar", color = RojoError)
                                    }
                                }
                            }
                            FilaMonto(
                                etiqueta = "Total acumulado",
                                monto = pesos(
                                    borrador.sumOf {
                                        it.subtotalCentavos
                                    }
                                ) + if (borrador.any {
                                    it.porPesar
                                }) " + por pesar" else "",
                                negrita = true
                            )
                        }
                        if (!mostrarBuscador) {
                            Spacer(Modifier.height(6.dp))
                            BotonSecundarioGarza(
                                texto = "＋ Agregar más productos",
                                onClick = {
                                    mostrarBuscador = true
                                    error = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (mostrarBuscador) {
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = buscar,
                                onValueChange = { buscar = it },
                                label = {
                                    Text(
                                        if (borrador.isEmpty())
                                            "Buscar producto"
                                        else "Buscar otro producto"
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                "Toca el producto y luego pon " +
                                    "cantidad y unidad.",
                                color = CafeClaro,
                                fontSize = 13.sp
                            )
                        }
                    }
                    items(
                        if (mostrarBuscador) resultados else emptyList(),
                        key = { it.id }
                    ) { producto ->
                        val esSeleccionado =
                            seleccionado?.id == producto.id
                        OutlinedButton(
                            onClick = {
                                seleccionado = producto
                                unidadElegida = producto.unidad
                                error = null
                            },
                            modifier = Modifier.fillMaxWidth()
                                .then(
                                    if (esSeleccionado) Modifier
                                        .background(
                                            SeleccionGarza,
                                            RoundedCornerShape(14.dp)
                                        )
                                        .border(
                                            2.dp, VerdeOscuro,
                                            RoundedCornerShape(14.dp)
                                        )
                                    else Modifier
                                )
                        ) {
                            Text(
                                (if (esSeleccionado) "✓ " else "") +
                                    "${nombrePedido(producto)} · " +
                                    pesos(producto.precioCentavos) +
                                    sufijoUnidad(producto.unidad),
                                color = if (esSeleccionado)
                                    SobreSeleccionGarza else CafeGarza,
                                fontWeight = if (esSeleccionado)
                                    FontWeight.Bold
                                else FontWeight.Normal
                            )
                        }
                    }
                    if (seleccionado != null) {
                        item {
                            val producto = seleccionado!!
                            Spacer(Modifier.height(8.dp))
                            // Producto elegido, imposible de
                            // confundir antes de agregarlo.
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = SeleccionGarza
                                )
                            ) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(
                                        "✓ Seleccionado: " +
                                            nombrePedido(producto),
                                        fontWeight = FontWeight.Bold,
                                        color = SobreSeleccionGarza,
                                        fontSize = 18.sp
                                    )
                                    Text(
                                        pesos(producto.precioCentavos) +
                                            sufijoUnidad(producto.unidad) +
                                            if (unidadElegida !=
                                                producto.unidad
                                            ) " · en otra unidad: " +
                                                "se cobra al pesar"
                                            else "",
                                        color = SobreSeleccionGarza,
                                        fontSize = 16.sp
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp),
                                verticalArrangement =
                                    Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedTextField(
                                    value = cantidadTexto,
                                    onValueChange = {
                                        cantidadTexto = it
                                    },
                                    label = { Text("Cantidad") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType =
                                            KeyboardType.Decimal
                                    ),
                                    modifier = Modifier.width(150.dp)
                                )
                                listOf(
                                    Unidad.KG to "kg",
                                    Unidad.PIEZA to "piezas",
                                    Unidad.LITRO to "litros"
                                ).forEach { (unidad, etiqueta) ->
                                    FilterChip(
                                        selected =
                                            unidadElegida == unidad,
                                        onClick = {
                                            unidadElegida = unidad
                                        },
                                        label = { Text(etiqueta) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            BotonGrande(
                                texto = "Agregar al pedido",
                                onClick = {
                                    val cantidad = cantidadTexto.trim()
                                        .replace(",", ".")
                                        .toDoubleOrNull()
                                    if (cantidad == null ||
                                        cantidad <= 0
                                    ) {
                                        error = "Pon una cantidad " +
                                            "mayor que 0"
                                    } else {
                                        val nombreLinea =
                                            nombrePedido(producto)
                                        val porPesarLinea =
                                            unidadElegida !=
                                                producto.unidad
                                        val indiceExistente =
                                            borrador.indexOfFirst {
                                                it.nombre == nombreLinea &&
                                                    it.unidad ==
                                                    unidadElegida &&
                                                    it.porPesar ==
                                                    porPesarLinea &&
                                                    it.precioCentavos ==
                                                    producto.precioCentavos
                                            }
                                        if (indiceExistente >= 0) {
                                            val anterior =
                                                borrador[indiceExistente]
                                            borrador[indiceExistente] =
                                                anterior.copy(
                                                    cantidad =
                                                        anterior.cantidad +
                                                        cantidad
                                                )
                                        } else {
                                            borrador.add(
                                                LineaPedidoEntrada(
                                                    productoId = producto.id,
                                                    nombre = nombreLinea,
                                                    cantidad = cantidad,
                                                    unidad = unidadElegida,
                                                    precioCentavos =
                                                        producto
                                                            .precioCentavos,
                                                    porPesar =
                                                        porPesarLinea,
                                                    unidadVenta =
                                                        producto.unidad,
                                                    cantidadPedida =
                                                        if (porPesarLinea)
                                                            cantidad
                                                        else 0.0,
                                                    unidadPedida =
                                                        if (porPesarLinea)
                                                            unidadElegida
                                                        else ""
                                                )
                                            )
                                        }
                                        seleccionado = null
                                        buscar = ""
                                        cantidadTexto = ""
                                        mostrarBuscador = false
                                        error = null
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    item {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = nota,
                            onValueChange = { nota = it },
                            label = { Text("Nota (opcional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        FilaMonto(
                            etiqueta = "Total del pedido",
                            monto = pesos(
                                borrador.sumOf { it.subtotalCentavos }
                            ) + if (borrador.any { it.porPesar })
                                " + por pesar" else "",
                            negrita = true
                        )
                        if (fecha < hoy) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "⚠ Esa fecha ya pasó (" +
                                    fechaLegible(fecha) +
                                    "). Revisa si es la correcta; " +
                                    "igual se puede guardar.",
                                color = RojoError,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        AvisoCapacidadPedido(
                            fecha = fecha,
                            hora = hora,
                            borrador = borrador,
                            pedidosExistentes = pedidosExistentes,
                            lineasExistentes = lineasExistentes,
                            excluirPedidoId = inicial?.id,
                            limiteKgHora = limiteKgHora
                        )
                        if (error != null) {
                            Text(error!!, color = RojoError)
                        }
                    }
                }
            }
        },
        confirmButton = {
            BotonGrande(
                texto = if (inicial == null) "Guardar pedido"
                else "Guardar cambios",
                onClick = {
                    when {
                        cliente.isBlank() ->
                            error = "Pon el nombre del cliente"
                        seleccionado != null ->
                            error = "Toca Agregar al pedido para " +
                                "incluir ese producto, o busca otro"
                        borrador.isEmpty() ->
                            error = "Agrega al menos un producto"
                        else -> onGuardar(
                            cliente.trim(), telefono.trim(), fecha,
                            hora.padStart(5, '0'), nota.trim(),
                            borrador.toList()
                        )
                    }
                },
                modifier = Modifier.width(240.dp)
            )
        },
        dismissButton = {
            TextButton(onClick = onCancelar) { Text("Cancelar") }
        }
    )

    if (mostrarCalendario) {
        val estadoFecha = rememberDatePickerState(
            initialSelectedDateMillis = try {
                LocalDate.parse(fecha)
                    .atStartOfDay(ZoneOffset.UTC)
                    .toInstant().toEpochMilli()
            } catch (e: Exception) {
                null
            }
        )
        DatePickerDialog(
            onDismissRequest = { mostrarCalendario = false },
            confirmButton = {
                TextButton(onClick = {
                    estadoFecha.selectedDateMillis?.let { millis ->
                        fecha = Instant.ofEpochMilli(millis)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate().toString()
                    }
                    mostrarCalendario = false
                }) { Text("Aceptar") }
            },
            dismissButton = {
                TextButton(onClick = { mostrarCalendario = false }) {
                    Text("Cancelar")
                }
            }
        ) {
            DatePicker(state = estadoFecha, showModeToggle = false)
        }
    }

    if (mostrarReloj) {
        val partes = hora.split(":")
        val estadoHora = rememberTimePickerState(
            initialHour = partes.getOrNull(0)?.toIntOrNull() ?: 12,
            initialMinute = partes.getOrNull(1)?.toIntOrNull() ?: 0,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { mostrarReloj = false },
            title = { Text("Hora de recogida") },
            text = { TimePicker(state = estadoHora) },
            confirmButton = {
                TextButton(onClick = {
                    hora = String.format(
                        "%02d:%02d", estadoHora.hour, estadoHora.minute
                    )
                    mostrarReloj = false
                }) { Text("Aceptar") }
            },
            dismissButton = {
                TextButton(onClick = { mostrarReloj = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun CampoFecha(fecha: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = fechaLegible(fecha),
            onValueChange = {},
            readOnly = true,
            label = { Text("Fecha 📅") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Box(Modifier.matchParentSize().clickable { onClick() })
    }
}

@Composable
private fun CampoHora(hora: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = hora,
            onValueChange = {},
            readOnly = true,
            label = { Text("Hora 🕐") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Box(Modifier.matchParentSize().clickable { onClick() })
    }
}

private fun sufijoUnidad(unidad: String): String = when (unidad) {
    Unidad.PIEZA -> " /pieza"
    Unidad.LITRO -> " /litro"
    else -> " /kg"
}

private fun nombrePedido(producto: Producto): String {
    val variante = producto.variante.trim()
    val nombre = producto.nombre.trim()
    return when {
        variante.isBlank() -> nombre
        nombre.lowercase().contains(variante.lowercase()) -> nombre
        else -> "$nombre $variante"
    }
}

// Normaliza para buscar: minusculas, sin acentos y raiz
// singular de cada palabra (quita s/es final) para que
// "gordita" encuentre "Gorditas" y "sopes" encuentre "Sope".
private fun raizBusqueda(texto: String): String {
    val sinAcentos = java.text.Normalizer.normalize(
        texto.lowercase(), java.text.Normalizer.Form.NFD
    ).replace(Regex("\\p{Mn}+"), "")
    return sinAcentos.split(Regex("[^a-z0-9]+"))
        .filter { it.isNotBlank() }
        .joinToString(" ") { palabra ->
            when {
                palabra.length > 4 && palabra.endsWith("es") ->
                    palabra.dropLast(2)
                palabra.length > 3 && palabra.endsWith("s") ->
                    palabra.dropLast(1)
                else -> palabra
            }
        }
}

/*
 * Capacidad de pedidos (compilacion 5): 4 tortilleras hacen
 * 5 kg en 40-60 min cada una, o sea 20-30 kg por hora entre
 * todas. El limite conservador (20 kg/hora, ajustable por el
 * Admin en Apariencia) solo AVISA al capturar/editar y en el
 * resumen por hora; nunca bloquea guardar, porque el cliente
 * manda y a veces se puede apretar la produccion.
 *
 * Que cuenta como kilos:
 * - Lineas en kg (incluidas las por pesar pedidas en kg):
 *   su cantidad.
 * - Piezas de un producto que se vende por kg y van por
 *   pesar (10 largas, 50 gorditas): se estiman a 0.1 kg por
 *   pieza. Es una estimacion cautelosa para no prometer de
 *   mas; el peso real varia segun quien las haga.
 * - Litros por pesar de un producto por kg: 1 litro ~ 1 kg.
 * - Piezas/litros normales (sope por pieza, atole por
 *   litro): no cuentan como kilos de tortillera.
 * Solo cuentan pedidos PENDIENTES: un Listo ya se produjo.
 */
private const val KG_POR_PIEZA_POR_PESAR = 0.1

private fun kgEstimados(
    cantidad: Double,
    unidad: String,
    porPesar: Boolean,
    unidadVenta: String
): Double = when {
    unidad == Unidad.KG -> cantidad
    porPesar && unidad == Unidad.PIEZA &&
        unidadVenta == Unidad.KG ->
        cantidad * KG_POR_PIEZA_POR_PESAR
    porPesar && unidad == Unidad.LITRO &&
        unidadVenta == Unidad.KG -> cantidad
    else -> 0.0
}

private fun kgDeLinea(linea: PedidoLinea): Double = kgEstimados(
    linea.cantidad, linea.unidad, linea.porPesar, linea.unidadVenta
)

private fun kgDeEntrada(linea: LineaPedidoEntrada): Double =
    kgEstimados(
        linea.cantidad, linea.unidad, linea.porPesar,
        linea.unidadVenta
    )

private fun formatoKg(kg: Double): String =
    if (kg == kg.roundToLong().toDouble()) "${kg.roundToLong()} kg"
    else String.format(Locale.US, "%.1f", kg) + " kg"

private fun horaEntera(hora: String): Int =
    (hora.substringBefore(":").toIntOrNull() ?: 12).coerceIn(0, 23)

private fun kgComprometidos(
    fecha: String,
    hora: Int,
    pedidos: List<Pedido>,
    lineasPorPedido: Map<Long, List<PedidoLinea>>,
    excluirPedidoId: Long? = null
): Double = pedidos
    .filter {
        it.fechaRecogida == fecha &&
            it.estado == EstadoPedido.PENDIENTE &&
            horaEntera(it.horaRecogida) == hora &&
            it.id != excluirPedidoId
    }
    .sumOf { pedido ->
        lineasPorPedido[pedido.id].orEmpty().sumOf { kgDeLinea(it) }
    }

// Kilos comprometidos por hora del dia elegido, para ver de
// un vistazo que horas ya estan llenas antes de anotar mas.
@Composable
private fun TarjetaCapacidadDia(
    fecha: String,
    pedidos: List<Pedido>,
    lineasPorPedido: Map<Long, List<PedidoLinea>>,
    limiteKgHora: Double
) {
    val porHora = pedidos
        .filter {
            it.fechaRecogida == fecha &&
                it.estado == EstadoPedido.PENDIENTE
        }
        .groupBy { horaEntera(it.horaRecogida) }
        .mapValues { (_, delHora) ->
            delHora.sumOf { pedido ->
                lineasPorPedido[pedido.id].orEmpty()
                    .sumOf { kgDeLinea(it) }
            }
        }
        .filterValues { it > 0 }
        .entries.sortedBy { it.key }
    if (porHora.isEmpty()) return
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = SuperficieGarza
        )
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                "Kilos comprometidos por hora",
                fontWeight = FontWeight.Bold,
                color = VerdeOscuro,
                fontSize = 17.sp
            )
            Text(
                "Límite " + formatoKg(limiteKgHora) +
                    "/hora · solo pedidos pendientes; las " +
                    "piezas por pesar se estiman a 0.1 kg c/u",
                color = CafeClaro,
                fontSize = 13.sp
            )
            porHora.forEach { (hora, kg) ->
                val pasa = kg > limiteKgHora
                FilaMonto(
                    etiqueta = String.format(
                        "%02d:00-%02d:00", hora, (hora + 1) % 24
                    ),
                    monto = formatoKg(kg) +
                        if (pasa) " ⚠ pasa el límite" else "",
                    negrita = pasa,
                    color = if (pasa) RojoError else CafeGarza
                )
            }
        }
    }
}

// Aviso al capturar/editar: cuanto lleva esa hora, cuanto
// sumaria este pedido y, si pasa el límite, la siguiente
// hora con espacio. Nunca bloquea Guardar.
@Composable
private fun AvisoCapacidadPedido(
    fecha: String,
    hora: String,
    borrador: List<LineaPedidoEntrada>,
    pedidosExistentes: List<Pedido>,
    lineasExistentes: Map<Long, List<PedidoLinea>>,
    excluirPedidoId: Long?,
    limiteKgHora: Double
) {
    val kgEste = borrador.sumOf { kgDeEntrada(it) }
    if (kgEste <= 0) return
    val horaElegida = horaEntera(hora)
    val kgOtros = kgComprometidos(
        fecha, horaElegida, pedidosExistentes, lineasExistentes,
        excluirPedidoId
    )
    val kgTotal = kgOtros + kgEste
    val hayEstimadas = borrador.any {
        it.porPesar && it.unidad == Unidad.PIEZA &&
            it.unidadVenta == Unidad.KG
    }
    val notaEstimadas = if (hayEstimadas) {
        " Las piezas por pesar se estiman a 0.1 kg cada una."
    } else ""
    Spacer(Modifier.height(8.dp))
    if (kgTotal > limiteKgHora) {
        val sugerencia = (horaElegida + 1..20).firstOrNull { h ->
            kgComprometidos(
                fecha, h, pedidosExistentes, lineasExistentes,
                excluirPedidoId
            ) + kgEste <= limiteKgHora
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(
                containerColor = SuperficieGarza
            )
        ) {
            Column(Modifier.padding(12.dp)) {
                Text(
                    "⚠ Esa hora ya lleva " + formatoKg(kgOtros) +
                        " comprometidos; con este pedido (" +
                        formatoKg(kgEste) + ") serían " +
                        formatoKg(kgTotal) + " y el límite es " +
                        formatoKg(limiteKgHora) +
                        "/hora. Puede que no alcance a estar " +
                        "listo a tiempo." + notaEstimadas,
                    color = RojoError,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (sugerencia != null) {
                        val kgSugerencia = kgComprometidos(
                            fecha, sugerencia, pedidosExistentes,
                            lineasExistentes, excluirPedidoId
                        )
                        "Sugerencia: a las " +
                            String.format("%02d:00", sugerencia) +
                            " hay espacio (" +
                            formatoKg(kgSugerencia) +
                            " comprometidos). Igual puedes " +
                            "guardarlo a la hora elegida."
                    } else {
                        "Ninguna hora mas tarde hoy (hasta las " +
                            "20:00) tiene espacio para todo " +
                            "este pedido. Igual puedes " +
                            "guardarlo a la hora elegida."
                    },
                    color = CafeGarza
                )
            }
        }
    } else {
        Text(
            "Capacidad " +
                String.format("%02d:00", horaElegida) + ": " +
                formatoKg(kgOtros) + " comprometidos + " +
                formatoKg(kgEste) + " de este pedido = " +
                formatoKg(kgTotal) + " (limite " +
                formatoKg(limiteKgHora) + "/hora)." +
                notaEstimadas,
            color = CafeClaro,
            fontSize = 14.sp
        )
    }
}
