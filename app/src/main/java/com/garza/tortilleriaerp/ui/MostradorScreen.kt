package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.EstadoPedido
import com.garza.tortilleriaerp.data.EstadoTicket
import com.garza.tortilleriaerp.data.Pedido
import com.garza.tortilleriaerp.data.PedidoLinea
import com.garza.tortilleriaerp.data.Rol
import com.garza.tortilleriaerp.data.Ticket
import com.garza.tortilleriaerp.data.Unidad
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.cambiarEstadoPedido
import com.garza.tortilleriaerp.data.saldoCentavos
import com.garza.tortilleriaerp.data.sincronizarCatalogo
import com.garza.tortilleriaerp.util.horaAmPm
import com.garza.tortilleriaerp.util.hoyFechaDia
import com.garza.tortilleriaerp.util.pesos
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

/*
 * Pantalla del empleado de mostrador (compilacion 9):
 * solo los pedidos asignados a quien entro, por hora de
 * recogida y con semaforo de urgencia. Marcar listo aqui
 * es el mismo cambiarEstadoPedido de Pedidos; Entregado
 * sigue solo al cobrar en Ventas (o boton con saldo $0 ya
 * pagado, igual que en Pedidos). No sustituye a Pedidos
 * general: es la vista corta de trabajo del despachador,
 * en tablet y en su celular.
 */
private enum class DiaMostrador { HOY, MANANA, PROXIMOS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MostradorScreen(
    db: AppDatabase,
    usuario: Usuario,
    onVolver: () -> Unit,
    onCompartirPedido: ((pedidoId: Long) -> Unit)? = null
) {
    val alcance = rememberCoroutineScope()
    val hoy = hoyFechaDia()
    val manana = LocalDate.parse(hoy).plusDays(1).toString()
    val ayer = LocalDate.parse(hoy).minusDays(1).toString()
    var dia by remember { mutableStateOf(DiaMostrador.HOY) }
    // Admin puede asomarse a todos los asignados; el
    // empleado siempre ve solo los suyos.
    var verTodos by remember { mutableStateOf(false) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    // Reloj para que el semaforo avance sin salir de la
    // pantalla (cada minuto basta).
    var ahora by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            sincronizarCatalogo(db)
            ahora = LocalDateTime.now()
            delay(45_000)
        }
    }
    val pedidos by db.pedidoDao().visibles(ayer)
        .collectAsState(initial = emptyList())
    val ids = pedidos.map { it.id }.ifEmpty { listOf(-1L) }
    val lineas by db.pedidoDao().lineasDe(ids)
        .collectAsState(initial = emptyList())
    val lineasPorPedido = lineas.groupBy { it.pedidoId }
    val ticketsPedidos by db.ticketDao().dePedidos()
        .collectAsState(initial = emptyList())
    val ticketPorUuid = ticketsPedidos
        .filter { it.uuid.isNotBlank() }
        .associateBy { it.uuid }
    // Canonico si hay duplicados del mismo pedido (23):
    // cobrado, luego por cobrar, eliminado al final; un
    // eliminado no tapa al ticket bueno.
    fun ticketDe(pedido: Pedido): Ticket? {
        val ligados = ticketsPedidos.filter {
            it.pedidoUuid.isNotBlank() &&
                it.pedidoUuid == pedido.uuid
        }
        return ligados.firstOrNull {
            it.uuid == pedido.ticketUuid &&
                it.estado != EstadoTicket.ELIMINADO
        } ?: ligados.firstOrNull {
            it.estado == EstadoTicket.COBRADO
        } ?: ligados.firstOrNull {
            it.estado == EstadoTicket.POR_COBRAR
        } ?: ticketPorUuid[pedido.ticketUuid]
            ?: ligados.firstOrNull()
    }

    fun activo(p: Pedido) =
        p.estado == EstadoPedido.PENDIENTE ||
            p.estado == EstadoPedido.LISTO
    val mios = pedidos.filter { pedido ->
        activo(pedido) &&
            (verTodos && usuario.rol == Rol.ADMIN ||
                pedido.asignadoUsuario.equals(
                    usuario.usuario, ignoreCase = true
                ))
    }
    val visibles = mios.filter { pedido ->
        when (dia) {
            // Hoy incluye vencidos de dias anteriores que
            // siguen activos: no se pierden de vista.
            DiaMostrador.HOY -> pedido.fechaRecogida <= hoy
            DiaMostrador.MANANA ->
                pedido.fechaRecogida == manana
            DiaMostrador.PROXIMOS ->
                pedido.fechaRecogida > manana
        }
    }.sortedWith(
        compareBy<Pedido> { it.fechaRecogida }
            .thenBy { it.horaRecogida }
    )
    val pendientesHoy = mios.count {
        it.estado == EstadoPedido.PENDIENTE &&
            it.fechaRecogida <= hoy
    }
    val listosHoy = mios.count {
        it.estado == EstadoPedido.LISTO &&
            it.fechaRecogida <= hoy
    }

    fun cambiarEstado(pedido: Pedido, estado: String) {
        alcance.launch {
            val hecho = cambiarEstadoPedido(db, pedido, estado)
            mensaje = if (hecho) null else
                "No se pudo cambiar el estado de " +
                    "${pedido.cliente}. Revisalo en Pedidos."
        }
    }

    Column(Modifier.fillMaxSize()) {
        EncabezadoGarza(
            titulo = "Mis pedidos",
            onVolver = onVolver,
            accionDerecha = { SemaforoPedidos(db) }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "resumen") {
                Text(
                    "Hola, ${usuario.nombre} · hoy tienes " +
                        "$pendientesHoy pendiente(s) y " +
                        "$listosHoy listo(s) en espera",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = CafeGarza
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement =
                        Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        DiaMostrador.HOY to "Hoy",
                        DiaMostrador.MANANA to "Mañana",
                        DiaMostrador.PROXIMOS to "Próximos"
                    ).forEach { (d, etiqueta) ->
                        FilterChip(
                            selected = dia == d,
                            onClick = { dia = d },
                            label = { Text(etiqueta) }
                        )
                    }
                    if (usuario.rol == Rol.ADMIN) {
                        FilterChip(
                            selected = verTodos,
                            onClick = { verTodos = !verTodos },
                            label = { Text("Ver todos") }
                        )
                    }
                }
                if (mensaje != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        mensaje!!,
                        color = RojoError,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (visibles.isEmpty()) {
                item(key = "vacio") {
                    Text(
                        when (dia) {
                            DiaMostrador.HOY ->
                                "No tienes pedidos asignados " +
                                    "para hoy. Cuando te " +
                                    "repartan uno, aparece " +
                                    "aqui solo."
                            DiaMostrador.MANANA ->
                                "No tienes pedidos asignados " +
                                    "para mañana."
                            DiaMostrador.PROXIMOS ->
                                "No tienes pedidos asignados " +
                                    "en los proximos dias."
                        },
                        fontSize = 16.sp,
                        color = CafeClaro
                    )
                }
            }
            items(visibles, key = { it.id }) { pedido ->
                TarjetaMostrador(
                    pedido = pedido,
                    lineas = lineasPorPedido[pedido.id]
                        .orEmpty(),
                    ticket = ticketDe(pedido),
                    hoy = hoy,
                    ahora = ahora,
                    mostrarResponsable = verTodos,
                    onEstado = { estado ->
                        cambiarEstado(pedido, estado)
                    },
                    onCompartir =
                        onCompartirPedido?.let { compartir ->
                            { compartir(pedido.id) }
                        }
                )
            }
        }
    }
}

private fun minutosPara(pedido: Pedido, ahora: LocalDateTime): Long =
    try {
        val destino = LocalDateTime.of(
            LocalDate.parse(pedido.fechaRecogida),
            LocalTime.parse(pedido.horaRecogida)
        )
        ChronoUnit.MINUTES.between(ahora, destino)
    } catch (e: Exception) {
        Long.MAX_VALUE
    }

private fun cantidadMostrador(
    cantidad: Double,
    unidad: String
): String =
    if (unidad == Unidad.PIEZA)
        "${cantidad.roundToLong()} piezas"
    else String.format("%.3f", cantidad)
        .trimEnd('0').trimEnd('.') +
        if (unidad == Unidad.LITRO) " litros" else " kg"

@Composable
private fun TarjetaMostrador(
    pedido: Pedido,
    lineas: List<PedidoLinea>,
    ticket: Ticket?,
    hoy: String,
    ahora: LocalDateTime,
    mostrarResponsable: Boolean,
    onEstado: (String) -> Unit,
    onCompartir: (() -> Unit)? = null
) {
    val abonado = ticket?.montoAbonadoCentavos ?: 0
    val saldo = ticket?.saldoCentavos() ?: pedido.totalCentavos
    val hayPorPesar = lineas.any { it.porPesar }
    val pagadoCompleto = ticket != null &&
        ticket.estado == EstadoTicket.COBRADO &&
        saldo == 0L && !hayPorPesar
    val faltan = minutosPara(pedido, ahora)
    // Semaforo igual que el de Ventas: solo Pendientes
    // cuentan urgencia; Listo ya es verde en espera.
    val colorSemaforo = when {
        pedido.estado == EstadoPedido.LISTO ->
            Color(0xFF2E7D32)
        faltan < 60 -> Color(0xFFC62828)
        faltan in 60..120 -> Color(0xFFF9A825)
        else -> Color(0xFF2E7D32)
    }
    val textoUrgencia = when {
        pedido.estado == EstadoPedido.LISTO ->
            "Listo · en espera de entrega"
        faltan < 0 -> "Vencido hace ${-faltan} min"
        faltan < 60 -> "Faltan $faltan min"
        faltan <= 120 -> "Faltan ${faltan / 60} h " +
            "${faltan % 60} min"
        else -> "Pendiente"
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = SuperficieGarza
        )
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(colorSemaforo)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "${horaAmPm(pedido.horaRecogida)} · " +
                        pedido.cliente,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = CafeGarza,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    pesos(pedido.totalCentavos) +
                        if (hayPorPesar) " + por pesar" else "",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = VerdeOscuro,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Text(
                textoUrgencia +
                    if (pedido.fechaRecogida < hoy)
                        " · era para el ${pedido.fechaRecogida}"
                    else if (pedido.fechaRecogida > hoy)
                        " · ${pedido.fechaRecogida}"
                    else "",
                color = colorSemaforo,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            if (mostrarResponsable) {
                Text(
                    "Responsable: " +
                        pedido.asignadoNombre.ifBlank {
                            pedido.asignadoUsuario.ifBlank {
                                "sin responsable"
                            }
                        },
                    color = CafeClaro,
                    fontSize = 14.sp
                )
            }
            Text(
                "Tomado por: " +
                    pedido.creadoPorNombre.ifBlank { "—" },
                color = CafeClaro,
                fontSize = 14.sp
            )
            if (abonado > 0 || pagadoCompleto) {
                Text(
                    when {
                        pagadoCompleto ->
                            "Pagado · falta entregar"
                        hayPorPesar ->
                            "Abonado ${pesos(abonado)} · " +
                                "Falta ${pesos(saldo)} + por pesar"
                        else ->
                            "Abonado ${pesos(abonado)} · " +
                                "Falta ${pesos(saldo)}"
                    },
                    color = VerdeOscuro,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            lineas.forEach { linea ->
                FilaMonto(
                    etiqueta = cantidadMostrador(
                        linea.cantidad, linea.unidad
                    ) + " " + linea.nombreProducto +
                        if (linea.porPesar)
                            " · por pesar (se cobra al pesar)"
                        else "",
                    monto = if (linea.porPesar) "por pesar"
                    else pesos(linea.subtotalCentavos)
                )
            }
            if (pedido.nota.isNotBlank()) {
                Text(
                    "Nota: ${pedido.nota}",
                    color = CafeClaro
                )
            }
            if (onCompartir != null) {
                Spacer(Modifier.height(8.dp))
                BotonSecundarioGarza(
                    texto = "Compartir ticket",
                    onClick = onCompartir,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(8.dp))
            when {
                pagadoCompleto -> BotonGrande(
                    texto = "Marcar entregado",
                    onClick = {
                        onEstado(EstadoPedido.ENTREGADO)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                pedido.estado == EstadoPedido.PENDIENTE ->
                    BotonGrande(
                        texto = "Marcar listo",
                        onClick = {
                            onEstado(EstadoPedido.LISTO)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                else -> Text(
                    "En espera de entrega · se entrega al " +
                        "cobrar su ticket en Ventas",
                    color = VerdeOscuro,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
