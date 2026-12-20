package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import java.time.LocalDate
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
    else String.format("%.3f", cantidad).trimEnd('0').trimEnd('.') + " kg"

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

@OptIn(ExperimentalMaterial3Api::class)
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
    var error by remember { mutableStateOf<String?>(null) }
    val borrador = remember { mutableStateListOf<LineaPedidoBorrador>() }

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
                            onValueChange = { cliente = it },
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
                        OutlinedTextField(
                            value = fecha,
                            onValueChange = { fecha = it },
                            label = { Text("Fecha AAAA-MM-DD") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = hora,
                            onValueChange = { hora = it },
                            label = { Text("Hora HH:mm") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number
                            ),
                            modifier = Modifier.width(130.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = buscar,
                            onValueChange = { buscar = it },
                            label = { Text("Buscar producto") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = cantidadTexto,
                            onValueChange = { cantidadTexto = it },
                            label = { Text("Cantidad kg/piezas") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal
                            ),
                            modifier = Modifier.width(170.dp)
                        )
                    }
                    Text(
                        "Pon la cantidad y toca el producto para agregarlo.",
                        color = CafeClaro,
                        fontSize = 13.sp
                    )
                }
                items(resultados, key = { it.id }) { producto ->
                    OutlinedButton(
                        onClick = {
                            val cantidad = cantidadTexto.trim()
                                .replace(",", ".").toDoubleOrNull()
                            if (cantidad == null || cantidad <= 0) {
                                error = "Pon primero una cantidad mayor que 0"
                            } else {
                                borrador.add(
                                    LineaPedidoBorrador(
                                        nombre = nombrePedido(producto),
                                        cantidad = cantidad,
                                        unidad = producto.unidad,
                                        precioCentavos = producto.precioCentavos
                                    )
                                )
                                buscar = ""
                                cantidadTexto = ""
                                error = null
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "${nombrePedido(producto)} · " +
                                pesos(producto.precioCentavos) +
                                if (producto.unidad == Unidad.KG) " /kg"
                                else " /pieza"
                        )
                    }
                }
                items(borrador.toList()) { linea ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${formatoCantidad(linea.cantidad, linea.unidad)}" +
                                " ${linea.nombre}",
                            modifier = Modifier.weight(1f)
                        )
                        Text(pesos(linea.subtotalCentavos))
                        TextButton(onClick = { borrador.remove(linea) }) {
                            Text("Quitar", color = RojoError)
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
                        borrador.isEmpty() ->
                            error = "Agrega al menos un producto"
                        !fecha.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) ->
                            error = "Fecha como AAAA-MM-DD"
                        !hora.matches(Regex("\\d{1,2}:\\d{2}")) ->
                            error = "Hora como HH:mm, ej. 13:30"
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
