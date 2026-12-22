package com.garza.tortilleriaerp.ui

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.EstadoPedido
import com.garza.tortilleriaerp.data.EstadoTicket
import com.garza.tortilleriaerp.data.Pedido
import com.garza.tortilleriaerp.data.resumenLineasPedido
import com.garza.tortilleriaerp.data.cambiarEstadoPedido
import com.garza.tortilleriaerp.data.saldoCentavos
import com.garza.tortilleriaerp.util.horaAmPm
import com.garza.tortilleriaerp.util.pesos
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Semaforo de pedidos (compilacion 2, ajuste compilacion
 * 3): boton fijo que NO desplaza la pantalla. Solo los
 * PENDIENTES cuentan como urgencia: rojo = pendientes
 * vencidos o a menos de 1 hora, amarillo = pendiente mas
 * proximo falta mas de 1 h y hasta 2 h, verde = sin
 * pendientes urgentes (aunque haya listos esperando).
 * Los ya marcados Listo aparecen en la lista como "En
 * espera de entrega" en verde, sin alerta. Contador tipo
 * chat = pendientes urgentes; al tocar se despliega la
 * lista en dialogo, sin mover la pantalla de atras.
 */
@Composable
fun SemaforoPedidos(db: AppDatabase) {
    val alcance = rememberCoroutineScope()
    val ayer = LocalDate.now().minusDays(1).toString()
    val pedidos by db.pedidoDao().visibles(ayer)
        .collectAsState(initial = emptyList())
    val ticketsPedidos by db.ticketDao().dePedidos()
        .collectAsState(initial = emptyList())
    val idsPedidos = pedidos.map { it.id }.ifEmpty { listOf(-1L) }
    val lineasPedidos by db.pedidoDao().lineasDe(idsPedidos)
        .collectAsState(initial = emptyList())
    val lineasPorPedido = lineasPedidos.groupBy { it.pedidoId }
    var ahora by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            ahora = LocalDateTime.now()
        }
    }
    var mostrar by remember { mutableStateOf(false) }
    var sonados by remember { mutableStateOf(setOf<Long>()) }

    fun minutosPara(pedido: Pedido): Long {
        val fecha = try {
            LocalDate.parse(pedido.fechaRecogida)
        } catch (e: Exception) {
            LocalDate.now()
        }
        val partes = pedido.horaRecogida.split(":")
        val hora = LocalTime.of(
            (partes.getOrNull(0)?.toIntOrNull() ?: 12).coerceIn(0, 23),
            (partes.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, 59)
        )
        return ChronoUnit.MINUTES.between(
            ahora, LocalDateTime.of(fecha, hora)
        )
    }

    val activos = pedidos.filter {
        it.estado == EstadoPedido.PENDIENTE ||
            it.estado == EstadoPedido.LISTO
    }.sortedBy { minutosPara(it) }
    // Solo pendientes urgen; un Listo ya esta hecho y solo
    // espera a que lo recojan y lo cobren.
    val pendientes = activos.filter {
        it.estado == EstadoPedido.PENDIENTE
    }
    val urgentes = pendientes.filter { minutosPara(it) < 60 }
    val proximos = pendientes.filter {
        minutosPara(it) in 60..120
    }
    val color = when {
        urgentes.isNotEmpty() -> Color(0xFFC62828)
        proximos.isNotEmpty() -> Color(0xFFF9A825)
        else -> Color(0xFF2E7D32)
    }
    val contador = urgentes.size

    LaunchedEffect(urgentes.map { it.id }) {
        val nuevos = urgentes.filter { it.id !in sonados }
        if (nuevos.isNotEmpty()) {
            sonados = sonados + nuevos.map { it.id }
            try {
                ToneGenerator(AudioManager.STREAM_NOTIFICATION, 60)
                    .startTone(ToneGenerator.TONE_PROP_BEEP, 250)
            } catch (e: Exception) {
                // Sin sonido queda el semaforo visual.
            }
        }
    }

    Box(
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .size(44.dp)
            .background(color, CircleShape)
            .clickable { mostrar = true },
        contentAlignment = Alignment.Center
    ) {
        Text("⚠", color = Color.White, fontSize = 22.sp)
        if (contador > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(Color.White, CircleShape)
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    contador.toString(),
                    color = color,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (mostrar) {
        AlertDialog(
            onDismissRequest = { mostrar = false },
            title = { Text("Pedidos próximos") },
            text = {
                // Pendientes proximos primero (urgencia real);
                // despues los listos en espera de entrega.
                val lista = activos.filter {
                    minutosPara(it) <= 120
                }.sortedWith(
                    compareBy<Pedido> {
                        if (it.estado == EstadoPedido.LISTO) 1
                        else 0
                    }.thenBy { minutosPara(it) }
                )
                if (lista.isEmpty()) {
                    Text(
                        "Sin pedidos en las próximas 2 horas. " +
                            "Todo tranquilo 🟢"
                    )
                } else {
                    LazyColumn {
                        items(lista, key = { it.id }) { pedido ->
                            val faltan = minutosPara(pedido)
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                            ) {
                                Text(
                                    "${horaAmPm(pedido.horaRecogida)} · " +
                                        pedido.cliente +
                                        if (pedido.estado ==
                                            EstadoPedido.LISTO
                                        ) " · listo" else "",
                                    fontWeight = FontWeight.Bold,
                                    color = CafeGarza,
                                    fontSize = 17.sp
                                )
                                // Que hay que hacer (14),
                                // no solo hora y nombre.
                                Text(
                                    resumenLineasPedido(
                                        lineasPorPedido[pedido.id]
                                            .orEmpty()
                                    ),
                                    color = CafeGarza,
                                    fontSize = 15.sp
                                )
                                val ticket = ticketsPedidos
                                    .firstOrNull {
                                        it.pedidoUuid ==
                                            pedido.uuid ||
                                            (pedido.ticketUuid
                                                .isNotBlank() &&
                                                it.uuid ==
                                                pedido.ticketUuid)
                                    }
                                val responsableTexto =
                                    if (pedido.asignadoUsuario
                                            .isBlank()
                                    ) "Sin responsable"
                                    else "Responsable: " +
                                        pedido.asignadoNombre
                                            .ifBlank {
                                                pedido
                                                    .asignadoUsuario
                                            }
                                val dineroTexto = when {
                                    ticket == null -> ""
                                    ticket.estado ==
                                        EstadoTicket.COBRADO &&
                                        ticket.saldoCentavos() ==
                                        0L ->
                                        " · Pagado · falta entregar"
                                    ticket.montoAbonadoCentavos >
                                        0 ->
                                        " · Abonado " +
                                            pesos(
                                                ticket
                                                    .montoAbonadoCentavos
                                            ) + " · Falta " +
                                            pesos(
                                                ticket
                                                    .saldoCentavos()
                                            )
                                    else -> ""
                                }
                                if (pedido.estado ==
                                    EstadoPedido.LISTO
                                ) {
                                    Text(
                                        "En espera de entrega" +
                                            " · " +
                                            responsableTexto +
                                            dineroTexto,
                                        color = VerdeOscuro,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else {
                                    Text(
                                        when {
                                            faltan > 0 ->
                                                "Faltan $faltan min"
                                            faltan == 0L ->
                                                "¡Ya es hora!"
                                            else -> "¡Ya es hora! " +
                                                "(${-faltan} min de " +
                                                "retraso)"
                                        } + " · " +
                                            responsableTexto +
                                            dineroTexto,
                                        color = if (faltan < 60)
                                            RojoError else CafeClaro,
                                        fontWeight = if (faltan < 60)
                                            FontWeight.Bold
                                        else FontWeight.Normal
                                    )
                                    // Marcar listo sin salir
                                    // de Ventas: misma funcion
                                    // que Pedidos; el dialogo
                                    // no se cierra y la lista
                                    // se refresca sola.
                                    // Entregado sigue solo al
                                    // cobrar en Ventas.
                                    BotonGrande(
                                        texto = "Marcar listo",
                                        onClick = {
                                            alcance.launch {
                                                cambiarEstadoPedido(
                                                    db, pedido,
                                                    EstadoPedido.LISTO
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { mostrar = false }) {
                    Text("Cerrar")
                }
            }
        )
    }
}
