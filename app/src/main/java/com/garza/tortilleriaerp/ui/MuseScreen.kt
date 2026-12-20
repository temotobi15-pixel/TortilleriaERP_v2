package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.EstadoTicket
import com.garza.tortilleriaerp.data.Unidad
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.saldoCentavos
import com.garza.tortilleriaerp.util.pesos
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToLong

/*
 * Seccion Muse (solo Admin): el pulso de Garza en una pantalla.
 * Lee los tickets de los ultimos 70 dias (sin tocar el esquema)
 * y calcula: ventas de hoy vs ayer y vs un dia como hoy,
 * producto estrella, hora pico, por cobrar pendiente y una
 * recomendacion de produccion para manana en kg de tortillas
 * (y bolas de 5 kg), segun el promedio de ese dia de la semana.
 */
@Composable
fun MuseScreen(
    db: AppDatabase,
    usuario: Usuario,
    onVolver: () -> Unit
) {
    val formatoDia = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
    val desdeDia = remember {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -70)
        formatoDia.format(cal.time)
    }
    val tickets by db.ticketDao().desdeDia(desdeDia)
        .collectAsState(initial = emptyList())
    val lineas by db.ticketDetalleDao().desdeDia(desdeDia)
        .collectAsState(initial = emptyList())
    val usuarios by db.usuarioDao().todos()
        .collectAsState(initial = emptyList())

    val hoy = formatoDia.format(Calendar.getInstance().time)
    val ayerCal = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, -1)
    }
    val ayer = formatoDia.format(ayerCal.time)
    val mananaCal = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, 1)
    }

    fun diaSemana(fechaDia: String): Int {
        val fecha = formatoDia.parse(fechaDia) ?: return -1
        return Calendar.getInstance().apply { time = fecha }
            .get(Calendar.DAY_OF_WEEK)
    }
    fun nombreDia(diaSemana: Int): String = when (diaSemana) {
        Calendar.MONDAY -> "lunes"
        Calendar.TUESDAY -> "martes"
        Calendar.WEDNESDAY -> "miércoles"
        Calendar.THURSDAY -> "jueves"
        Calendar.FRIDAY -> "viernes"
        Calendar.SATURDAY -> "sábado"
        else -> "domingo"
    }

    // Ventas por dia: total de tickets creados ese dia (sin
    // eliminados; por cobrar tambien es venta del dia).
    val ventasPorDia = tickets.groupBy { it.fechaDia }
        .mapValues { (_, delDia) -> delDia.sumOf { it.totalCentavos } }
    val ventasHoy = ventasPorDia[hoy] ?: 0L
    val ventasAyer = ventasPorDia[ayer] ?: 0L
    val ticketsHoy = tickets.count { it.fechaDia == hoy }
    val ticketPromedioHoy =
        if (ticketsHoy > 0) ventasHoy / ticketsHoy else 0L

    val diaSemanaHoy = diaSemana(hoy)
    val mismosDias = ventasPorDia.filterKeys {
        it != hoy && diaSemana(it) == diaSemanaHoy
    }.values
    val promedioMismoDia =
        if (mismosDias.isNotEmpty()) mismosDias.average() else null

    fun comparacion(actual: Long, referencia: Double?): String {
        if (referencia == null || referencia <= 0) return "sin historial todavía"
        val pct = ((actual - referencia) / referencia * 100).roundToLong()
        return when {
            pct > 0 -> "▲ $pct% arriba"
            pct < 0 -> "▼ ${-pct}% abajo"
            else -> "igual que la referencia"
        }
    }

    // Producto estrella de hoy (por importe) y de la semana.
    val idsHoy = tickets.filter { it.fechaDia == hoy }.map { it.id }.toSet()
    val estrellaHoy = lineas.filter { it.ticketId in idsHoy }
        .groupBy { it.nombreProducto }
        .mapValues { (_, ls) -> ls.sumOf { it.subtotalCentavos } }
        .maxByOrNull { it.value }
    val hace7 = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, -7)
    }
    val desde7 = formatoDia.format(hace7.time)
    val idsSemana = tickets.filter { it.fechaDia >= desde7 }
        .map { it.id }.toSet()
    val estrellaSemana = lineas.filter { it.ticketId in idsSemana }
        .groupBy { it.nombreProducto }
        .mapValues { (_, ls) -> ls.sumOf { it.subtotalCentavos } }
        .maxByOrNull { it.value }

    // Hora pico: hora con mas tickets en los ultimos 70 dias.
    val horaPico = tickets.groupBy {
        Calendar.getInstance().apply { timeInMillis = it.fechaHoraCreacion }
            .get(Calendar.HOUR_OF_DAY)
    }.maxByOrNull { it.value.size }?.key

    // Por cobrar: total, cantidad y el mas antiguo.
    val porCobrar = tickets.filter { it.estado == EstadoTicket.POR_COBRAR }
    val saldoPorCobrar = porCobrar.sumOf { it.saldoCentavos() }
    val masAntiguo = porCobrar.minByOrNull { it.fechaHoraCreacion }
    val diasAntiguo = masAntiguo?.let {
        ((System.currentTimeMillis() - it.fechaHoraCreacion) /
            (24L * 60 * 60 * 1000)).toInt()
    }

    // Recomendacion para manana: kg de tortillas vendidos en dias
    // como manana (promedio), mas un colchon del 10%.
    val diaSemanaManana = mananaCal.get(Calendar.DAY_OF_WEEK)
    val fechaPorTicket = tickets.associate { it.id to it.fechaDia }
    val kgTortillaPorDia = lineas
        .filter {
            it.unidad == Unidad.KG &&
                it.nombreProducto.contains("tortilla", ignoreCase = true)
        }
        .groupBy { fechaPorTicket[it.ticketId] ?: "" }
        .mapValues { (_, ls) -> ls.sumOf { it.cantidad } }
    val kgMismosDias = kgTortillaPorDia.filterKeys {
        it.isNotEmpty() && diaSemana(it) == diaSemanaManana
    }.values
    val kgRecomendados = if (kgMismosDias.isNotEmpty()) {
        kgMismosDias.average() * 1.10
    } else if (kgTortillaPorDia.isNotEmpty()) {
        kgTortillaPorDia.values.average() * 1.10
    } else null
    val bolasRecomendadas = kgRecomendados?.let {
        kotlin.math.ceil(it / 5.0).toInt()
    }


    // Tiempos de venta por cajero (v10): solo ventas directas
    // medidas. Promedio y mediana en segundos; las mas lentas
    // con hora y productos para ver donde se atora.
    val nombreCajero = usuarios.associate { it.id to it.nombre }
    fun mediana(valores: List<Int>): Int {
        if (valores.isEmpty()) return 0
        val ordenados = valores.sorted()
        return ordenados[ordenados.size / 2]
    }
    fun textoSeg(seg: Int): String =
        if (seg < 60) "$seg s" else "${seg / 60} min ${seg % 60} s"
    val medidos = tickets.filter { it.duracionVentaSeg > 0 }
    val tiemposPorCajero = medidos
        .groupBy { it.cobradoPorId ?: it.creadoPorId }
        .map { (id, ts) ->
            Triple(
                nombreCajero[id] ?: "Cajero $id",
                ts.map { it.duracionVentaSeg }.average(),
                mediana(ts.map { it.duracionVentaSeg })
            ) to ts.size
        }.sortedByDescending { it.first.second }
    val promedioGeneral = if (medidos.isNotEmpty())
        medidos.map { it.duracionVentaSeg }.average() else null
    val promedioCobro = medidos.filter { it.duracionCobroSeg > 0 }
        .map { it.duracionCobroSeg }
        .takeIf { it.isNotEmpty() }?.average()
    val masLentas = medidos.sortedByDescending { it.duracionVentaSeg }
        .take(3)
    val formatoHora = SimpleDateFormat("HH:mm", Locale.US)
    fun productosDe(ticketId: Long): String =
        lineas.filter { it.ticketId == ticketId }
            .joinToString(", ") { it.nombreProducto }
            .ifBlank { "sin líneas" }
    val recomendacionTiempo = when {
        promedioGeneral == null ->
            "Todavía no tengo ventas medidas; desde esta versión " +
                "empiezo a contar cuánto tarda cada venta y aquí " +
                "verás dónde se atora el cajero."
        promedioGeneral > 180 ->
            "Ojo: la venta promedio pasa de 3 minutos. Vale la " +
                "pena revisar Lo más frecuente (que lo de diario " +
                "esté a un toque) y el teclado de cantidad; ahí " +
                "suele esconderse el tiempo perdido."
        promedioCobro != null && promedioCobro > promedioGeneral * 0.5 ->
            "La mitad del tiempo se va en la pantalla Cobrar. " +
                "Revisemos juntos si los montos rápidos y el " +
                "cambio están quedando claros para el cajero."
        else ->
            "El ritmo va sano 💜 Si un día el promedio sube, " +
                "aquí lo notamos y buscamos qué optimizar."
    }

    // Mejor dia de los ultimos 70.
    val mejorDia = ventasPorDia.maxByOrNull { it.value }

    Column(modifier = Modifier.fillMaxSize()) {
        EncabezadoGarza(titulo = "Muse", onVolver = onVolver)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                "Hola, ${usuario.nombre} 💜 Este es el pulso de Garza hoy, " +
                    "${nombreDia(diaSemanaHoy)}.",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                TarjetaMuse(
                    titulo = "Ventas de hoy",
                    valor = pesos(ventasHoy),
                    detalle = "$ticketsHoy tickets · promedio " +
                        pesos(ticketPromedioHoy),
                    modifier = Modifier.weight(1f)
                )
                TarjetaMuse(
                    titulo = "Contra ayer",
                    valor = pesos(ventasAyer),
                    detalle = comparacion(ventasHoy, ventasAyer.toDouble()),
                    modifier = Modifier.weight(1f)
                )
                TarjetaMuse(
                    titulo = "Un ${nombreDia(diaSemanaHoy)} típico",
                    valor = promedioMismoDia?.let {
                        pesos(it.roundToLong())
                    } ?: "—",
                    detalle = comparacion(ventasHoy, promedioMismoDia),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                TarjetaMuse(
                    titulo = "⭐ Producto estrella de hoy",
                    valor = estrellaHoy?.key ?: "Todavía sin ventas",
                    detalle = estrellaHoy?.let { pesos(it.value) } ?: "",
                    modifier = Modifier.weight(1f)
                )
                TarjetaMuse(
                    titulo = "⭐ Estrella de la semana",
                    valor = estrellaSemana?.key ?: "—",
                    detalle = estrellaSemana?.let { pesos(it.value) } ?: "",
                    modifier = Modifier.weight(1f)
                )
                TarjetaMuse(
                    titulo = "🕐 Hora pico",
                    valor = horaPico?.let { "$it:00" } ?: "—",
                    detalle = "la hora con más tickets; " +
                        "ten todo listo antes",
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                TarjetaMuse(
                    titulo = "💰 Por cobrar pendiente",
                    valor = pesos(saldoPorCobrar),
                    detalle = "${porCobrar.size} tickets" +
                        (masAntiguo?.let {
                            " · el más antiguo: ${it.cliente}" +
                                (diasAntiguo?.let { d ->
                                    if (d > 0) " (hace $d días)" else " (hoy)"
                                } ?: "")
                        } ?: ""),
                    modifier = Modifier.weight(1f)
                )
                TarjetaMuse(
                    titulo = "🏆 Mejor día reciente",
                    valor = mejorDia?.let { pesos(it.value) } ?: "—",
                    detalle = mejorDia?.key ?: "",
                    modifier = Modifier.weight(1f)
                )
            }


            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = SuperficieGarza
                ),
                elevation = CardDefaults.cardElevation(2.dp)
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text(
                        "⏱️ Tiempos de venta por cajero",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = VerdeOscuro
                    )
                    Spacer(Modifier.height(6.dp))
                    if (tiemposPorCajero.isEmpty()) {
                        Text(
                            recomendacionTiempo,
                            fontSize = 16.sp, color = CafeGarza
                        )
                    } else {
                        tiemposPorCajero.forEach { (datos, n) ->
                            Text(
                                "• ${datos.first}: promedio " +
                                    textoSeg(datos.second.roundToLong().toInt()) +
                                    " · típica " + textoSeg(datos.third) +
                                    " ($n ventas medidas)",
                                fontSize = 16.sp, color = CafeGarza
                            )
                        }
                        if (promedioCobro != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "En pantalla Cobrar: promedio " +
                                    textoSeg(
                                        promedioCobro.roundToLong().toInt()
                                    ) + " por venta.",
                                fontSize = 15.sp, color = CafeGarza
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Las más lentas:",
                            fontWeight = FontWeight.Bold,
                            color = VerdeOscuro
                        )
                        masLentas.forEach { t ->
                            Text(
                                "• " + formatoHora.format(
                                    java.util.Date(t.fechaHoraCreacion)
                                ) + " · " + textoSeg(t.duracionVentaSeg) +
                                    " · " + productosDe(t.id),
                                fontSize = 15.sp, color = CafeGarza
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            recomendacionTiempo,
                            fontSize = 16.sp, color = CafeGarza
                        )
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = SuperficieGarza
                ),
                elevation = CardDefaults.cardElevation(2.dp)
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text(
                        "🌽 Para mañana (${nombreDia(diaSemanaManana)})",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = VerdeOscuro
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (kgRecomendados != null) {
                            "Te recomiendo preparar unos " +
                                "${"%.0f".format(kgRecomendados)} kg de " +
                                "tortillas (unas $bolasRecomendadas bolas " +
                                "de 5 kg). Es el promedio de los " +
                                "${nombreDia(diaSemanaManana)}s recientes " +
                                "más un colchón del 10%, para que no te " +
                                "quedes corto ni sobre demasiado."
                        } else {
                            "Todavía no tengo historial suficiente para " +
                                "recomendarte producción; en unos días de " +
                                "ventas registradas esto se afina solo."
                        },
                        fontSize = 16.sp,
                        color = CafeGarza
                    )
                }
            }

            Text(
                "Esto lo calculo con los tickets de esta tablet de los " +
                    "últimos 70 días. Entre más vendan con la app, más " +
                    "fina se pone la recomendación. — Muse 💜",
                fontSize = 14.sp,
                color = CafeClaro
            )
        }
    }
}

@Composable
private fun TarjetaMuse(
    titulo: String,
    valor: String,
    detalle: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = SuperficieGarza),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(titulo, fontSize = 15.sp, color = CafeClaro)
            Spacer(Modifier.height(4.dp))
            Text(
                valor,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
            if (detalle.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(detalle, fontSize = 14.sp, color = VerdeOscuro)
            }
        }
    }
}
