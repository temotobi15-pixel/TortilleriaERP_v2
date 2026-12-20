package com.garza.tortilleriaerp.ui

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.EstadoPedido
import com.garza.tortilleriaerp.util.hoyFechaDia
import java.time.LocalTime
import kotlinx.coroutines.delay

/*
 * Aviso discreto en la tablet cuando un pedido de hoy esta
 * proximo (faltan 15 min o ya es hora), igual que el tablero
 * TV pero sin interrumpir la venta: una franja arriba que se
 * puede cerrar, con un sonido suave una sola vez por pedido.
 */
@Composable
fun AvisoPedidosProximos(db: AppDatabase) {
    val hoy = hoyFechaDia()
    val activos by db.pedidoDao().activosDeHoy(hoy)
        .collectAsState(initial = emptyList())
    var ahoraMin by remember {
        mutableLongStateOf(
            LocalTime.now().hour * 60L + LocalTime.now().minute
        )
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            val t = LocalTime.now()
            ahoraMin = t.hour * 60L + t.minute
        }
    }
    var cerrados by remember { mutableStateOf(setOf<Long>()) }
    var sonados by remember { mutableStateOf(setOf<Long>()) }

    val proximos = activos.filter { pedido ->
        val partes = pedido.horaRecogida.split(":")
        val horaMin = (partes.getOrNull(0)?.toLongOrNull() ?: 0) * 60 +
            (partes.getOrNull(1)?.toLongOrNull() ?: 0)
        pedido.id !in cerrados && horaMin - ahoraMin <= 15
    }
    LaunchedEffect(proximos.map { it.id }) {
        val nuevos = proximos.filter { it.id !in sonados }
        if (nuevos.isNotEmpty()) {
            sonados = sonados + nuevos.map { it.id }
            try {
                val tono = ToneGenerator(
                    AudioManager.STREAM_NOTIFICATION, 60
                )
                tono.startTone(ToneGenerator.TONE_PROP_BEEP, 250)
            } catch (e: Exception) {
                // Sin sonido no pasa nada: queda el aviso visual.
            }
        }
    }
    if (proximos.isEmpty()) return
    Card(
        modifier = Modifier.fillMaxWidth().padding(
            horizontal = 12.dp, vertical = 6.dp
        ),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = SeleccionGarza
        )
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            proximos.take(3).forEach { pedido ->
                val partes = pedido.horaRecogida.split(":")
                val horaMin =
                    (partes.getOrNull(0)?.toLongOrNull() ?: 0) * 60 +
                        (partes.getOrNull(1)?.toLongOrNull() ?: 0)
                val faltan = horaMin - ahoraMin
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "🔔 Pedido de ${pedido.cliente} a las " +
                            "${pedido.horaRecogida}: " +
                            when {
                                faltan > 0 ->
                                    "faltan $faltan min"
                                faltan == 0L -> "¡ya es hora!"
                                else ->
                                    "¡ya es hora! (${-faltan} min " +
                                        "de retraso)"
                            } +
                            if (pedido.estado == EstadoPedido.LISTO)
                                " · listo" else "",
                        color = SobreSeleccionGarza,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        cerrados = cerrados + pedido.id
                    }) {
                        Text(
                            "Cerrar",
                            color = SobreSeleccionGarza,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
