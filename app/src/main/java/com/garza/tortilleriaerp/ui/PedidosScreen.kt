package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.garza.tortilleriaerp.data.Pedido
import com.garza.tortilleriaerp.data.PedidoLinea
import com.garza.tortilleriaerp.data.Producto
import com.garza.tortilleriaerp.data.programarSubidaPedidos
import com.garza.tortilleriaerp.data.sincronizarCatalogo
import com.garza.tortilleriaerp.data.Unidad
import com.garza.tortilleriaerp.data.Usuario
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
 * Pedidos para recoger en mostrador (posadas). Se sincronizan
 * entre tablets via Supabase (2026-12-20): al crear o cambiar
 * estado suben solos, y al abrir esta pantalla (y cada 45 s
 * mientras este abierta) bajan los de las demas. Sin red se
 * sigue trabajando con lo local. Es el paso previo al tablero
 * Android TV. Nunca hay entrega a domicilio.
 */
private data class LineaPedidoBorrador(
    val nombre: String,
    val cantidad: Double,
    val unidad: String,
    val precioCentavos: Long
) {
    val subtotalCentavos: Long
        get() = (cantidad * precioCentavos).roundToLong()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PedidosScreen(db: AppDatabase, usuario: Usuario, onVolver: () -> Unit) {
    val alcance = rememberCoroutineScope()
    val hoy = hoyFechaDia()
    val manana = LocalDate.parse(hoy).plusDays(1).toString()
    var verManana by remember { mutableStateOf(false) }
    var creando by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            sincronizarCatalogo(db)
            delay(45_000)
        }
    }
    val pedidos by db.pedidoDao().hoyYManana(hoy, manana)
        .collectAsState(initial = emptyList())
    val ids = pedidos.map { it.id }.ifEmpty { listOf(-1L) }
    val lineas by db.pedidoDao().lineasDe(ids)
        .collectAsState(initial = emptyList())
    val lineasPorPedido = lineas.groupBy { it.pedidoId }

    val fechaVista = if (verManana) manana else hoy
    val delDia = pedidos.filter { it.fechaRecogida == fechaVista }
    val activos = delDia.filter {
        it.estado == EstadoPedido.PENDIENTE || it.estado == EstadoPedido.LISTO
    }
    // Resumen para producir: kg/piezas por producto, solo activos.
    val resumen = activos
        .flatMap { lineasPorPedido[it.id].orEmpty() }
        .groupBy { it.nombreProducto to it.unidad }
        .mapValues { (_, ls) -> ls.sumOf { it.cantidad } }
        .entries.sortedByDescending { it.value }

    Column(Modifier.fillMaxSize()) {
        EncabezadoGarza(titulo = "Pedidos", onVolver = onVolver)
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = !verManana,
                    onClick = { verManana = false },
                    label = { Text("Hoy") }
                )
                Spacer(Modifier.width(8.dp))
                FilterChip(
                    selected = verManana,
                    onClick = { verManana = true },
                    label = { Text("Mañana") }
                )
                Spacer(Modifier.weight(1f))
                BotonGrande(
                    texto = "+ Nuevo pedido",
                    onClick = { creando = true },
                    modifier = Modifier.width(240.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            if (resumen.isNotEmpty()) {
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
                                if (verManana) "mañana" else "hoy",
                            fontWeight = FontWeight.Bold,
                            color = VerdeOscuro,
                            fontSize = 17.sp
                        )
                        resumen.forEach { (clave, cantidad) ->
                            FilaMonto(
                                etiqueta = clave.first,
                                monto = formatoCantidad(cantidad, clave.second)
                            )
                        }
                        FilaMonto(
                            etiqueta = "Por cobrar de pedidos",
                            monto = pesos(activos.sumOf { it.totalCentavos }),
                            negrita = true
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            if (delDia.isEmpty()) {
                Text(
                    "Sin pedidos para " +
                        (if (verManana) "mañana" else "hoy") +
                        ". Toca + Nuevo pedido para anotar un encargo.",
                    color = CafeClaro,
                    fontSize = 16.sp
                )
            }
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(delDia, key = { it.id }) { pedido ->
                    TarjetaPedido(
                        pedido = pedido,
                        lineas = lineasPorPedido[pedido.id].orEmpty(),
                        onEstado = { estado ->
                            alcance.launch {
                                db.pedidoDao().cambiarEstado(
                                    pedido.id, estado,
                                    System.currentTimeMillis()
                                )
                                programarSubidaPedidos(db)
                            }
                        }
                    )
                }
            }
        }
    }

    if (creando) {
        DialogoNuevoPedido(
            db = db,
            fechaInicial = fechaVista,
            onCancelar = { creando = false },
            onGuardar = { cliente, telefono, fecha, hora, nota, borrador ->
                alcance.launch {
                    val id = db.pedidoDao().insertar(
                        Pedido(
                            cliente = cliente,
                            telefono = telefono,
                            fechaRecogida = fecha,
                            horaRecogida = hora,
                            totalCentavos =
                                borrador.sumOf { it.subtotalCentavos },
                            nota = nota,
                            creadoPorNombre = usuario.nombre,
                            creadoEn = System.currentTimeMillis(),
                            actualizadoEn = System.currentTimeMillis()
                        )
                    )
                    db.pedidoDao().insertarLineas(
                        borrador.map {
                            PedidoLinea(
                                pedidoId = id,
                                nombreProducto = it.nombre,
                                cantidad = it.cantidad,
                                unidad = it.unidad,
                                precioUnitarioCentavos = it.precioCentavos,
                                subtotalCentavos = it.subtotalCentavos
                            )
                        }
                    )
                    programarSubidaPedidos(db)
                }
                creando = false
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
    onEstado: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = SuperficieGarza)
    ) {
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
                    color = when (pedido.estado) {
                        EstadoPedido.LISTO -> VerdeOscuro
                        EstadoPedido.CANCELADO -> RojoError
                        else -> CafeClaro
                    }
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    pesos(pedido.totalCentavos),
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = VerdeOscuro
                )
            }
            if (pedido.telefono.isNotBlank()) {
                Text("Tel. ${pedido.telefono}", color = CafeClaro)
            }
            lineas.forEach { linea ->
                FilaMonto(
                    etiqueta = "${formatoCantidad(linea.cantidad, linea.unidad)}" +
                        " ${linea.nombreProducto}",
                    monto = pesos(linea.subtotalCentavos)
                )
            }
            if (pedido.nota.isNotBlank()) {
                Text("Nota: ${pedido.nota}", color = CafeClaro)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (pedido.estado) {
                    EstadoPedido.PENDIENTE -> {
                        BotonGrande(
                            texto = "Marcar listo",
                            onClick = { onEstado(EstadoPedido.LISTO) },
                            modifier = Modifier.weight(1f)
                        )
                        BotonSecundarioGarza(
                            texto = "Cancelar",
                            onClick = { onEstado(EstadoPedido.CANCELADO) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    EstadoPedido.LISTO -> {
                        BotonGrande(
                            texto = "Entregado en mostrador",
                            onClick = { onEstado(EstadoPedido.ENTREGADO) },
                            modifier = Modifier.weight(1f)
                        )
                        BotonSecundarioGarza(
                            texto = "Cancelar",
                            onClick = { onEstado(EstadoPedido.CANCELADO) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    else -> {
                        BotonSecundarioGarza(
                            texto = "Reabrir como pendiente",
                            onClick = { onEstado(EstadoPedido.PENDIENTE) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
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
private fun DialogoNuevoPedido(
    db: AppDatabase,
    fechaInicial: String,
    onCancelar: () -> Unit,
    onGuardar: (
        cliente: String, telefono: String, fecha: String,
        hora: String, nota: String,
        lineas: List<LineaPedidoBorrador>
    ) -> Unit
) {
    val hoy = hoyFechaDia()
    val manana = LocalDate.parse(hoy).plusDays(1).toString()
    var cliente by remember { mutableStateOf("") }
    var telefono by remember { mutableStateOf("") }
    var fecha by remember { mutableStateOf(fechaInicial) }
    var hora by remember { mutableStateOf("12:00") }
    var nota by remember { mutableStateOf("") }
    var buscar by remember { mutableStateOf("") }
    var cantidadTexto by remember { mutableStateOf("") }
    var mostrarCalendario by remember { mutableStateOf(false) }
    var mostrarReloj by remember { mutableStateOf(false) }
    var seleccionado by remember { mutableStateOf<Producto?>(null) }
    var unidadElegida by remember { mutableStateOf(Unidad.KG) }
    var error by remember { mutableStateOf<String?>(null) }
    var sugerenciasOcultas by remember { mutableStateOf(false) }
    // Tras agregar un producto el buscador se guarda y aparece
    // el boton "Agregar mas productos": asi se ve claro que el
    // pedido puede llevar varios, no solo uno.
    var mostrarBuscador by remember { mutableStateOf(true) }
    val borrador = remember { mutableStateListOf<LineaPedidoBorrador>() }

    // Clientes ya anotados (pedidos y POR_COBRAR), sin
    // duplicados y prefiriendo el que trae telefono.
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
    val resultados = if (buscar.isBlank()) emptyList()
    else productos.filter {
        it.nombre.contains(buscar, ignoreCase = true) ||
            it.variante.contains(buscar, ignoreCase = true)
    }.take(6)

    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("Nuevo pedido · recoger en mostrador") },
        text = {
            LazyColumn {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            label = { Text("Teléfono (opcional)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Phone
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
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
                        Box(Modifier.weight(1f)) {
                            OutlinedTextField(
                                value = fechaLegible(fecha),
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Fecha 📅") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Box(
                                Modifier.matchParentSize().clickable {
                                    mostrarCalendario = true
                                }
                            )
                        }
                        Box(Modifier.width(130.dp)) {
                            OutlinedTextField(
                                value = hora,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Hora 🕐") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Box(
                                Modifier.matchParentSize().clickable {
                                    mostrarReloj = true
                                }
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
                                            telefono = conocido.telefono
                                        }
                                        sugerenciasOcultas = true
                                        error = null
                                    },
                                    label = { Text(conocido.nombre) }
                                )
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
                                    ) + " ${linea.nombre}",
                                    modifier = Modifier.weight(1f)
                                )
                                Text(pesos(linea.subtotalCentavos))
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
                                borrador.sumOf { it.subtotalCentavos }
                            ),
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
                    OutlinedButton(
                        onClick = {
                            seleccionado = producto
                            unidadElegida = producto.unidad
                            error = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "${nombrePedido(producto)} · " +
                                pesos(producto.precioCentavos) +
                                when (producto.unidad) {
                                    Unidad.PIEZA -> " /pieza"
                                    Unidad.LITRO -> " /litro"
                                    else -> " /kg"
                                }
                        )
                    }
                }
                if (seleccionado != null) {
                    item {
                        val producto = seleccionado!!
                        Spacer(Modifier.height(6.dp))
                        Text(
                            nombrePedido(producto) + " · " +
                                pesos(producto.precioCentavos),
                            fontWeight = FontWeight.Bold,
                            color = CafeGarza
                        )
                        Row(
                            horizontalArrangement =
                                Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = cantidadTexto,
                                onValueChange = { cantidadTexto = it },
                                label = { Text("Cantidad") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal
                                ),
                                modifier = Modifier.width(150.dp)
                            )
                            listOf(
                                Unidad.KG to "kg",
                                Unidad.PIEZA to "piezas",
                                Unidad.LITRO to "litros"
                            ).forEach { (unidad, etiqueta) ->
                                FilterChip(
                                    selected = unidadElegida == unidad,
                                    onClick = { unidadElegida = unidad },
                                    label = { Text(etiqueta) }
                                )
                            }
                            BotonGrande(
                                texto = "Agregar al pedido",
                                onClick = {
                                    val cantidad = cantidadTexto.trim()
                                        .replace(",", ".").toDoubleOrNull()
                                    if (cantidad == null || cantidad <= 0) {
                                        error =
                                            "Pon una cantidad mayor que 0"
                                    } else {
                                        val nombreLinea =
                                            nombrePedido(producto)
                                        val indiceExistente =
                                            borrador.indexOfFirst {
                                                it.nombre == nombreLinea &&
                                                    it.unidad ==
                                                    unidadElegida &&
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
                                                LineaPedidoBorrador(
                                                    nombre = nombreLinea,
                                                    cantidad = cantidad,
                                                    unidad = unidadElegida,
                                                    precioCentavos =
                                                        producto
                                                            .precioCentavos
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
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                item {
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
                        monto = pesos(borrador.sumOf { it.subtotalCentavos }),
                        negrita = true
                    )
                    if (error != null) {
                        Text(error!!, color = RojoError)
                    }
                }
            }
        },
        confirmButton = {
            BotonGrande(
                texto = "Guardar pedido",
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

private fun nombrePedido(producto: Producto): String {
    val variante = producto.variante.trim()
    val nombre = producto.nombre.trim()
    return when {
        variante.isBlank() -> nombre
        nombre.lowercase().contains(variante.lowercase()) -> nombre
        else -> "$nombre $variante"
    }
}
