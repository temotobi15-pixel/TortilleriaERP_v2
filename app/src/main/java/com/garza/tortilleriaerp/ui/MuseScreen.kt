package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.EstadoPedido
import com.garza.tortilleriaerp.data.EstadoTicket
import com.garza.tortilleriaerp.data.TipoEventoMuse
import com.garza.tortilleriaerp.data.minutosParaRecogida
import com.garza.tortilleriaerp.data.Unidad
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.saldoCentavos
import com.garza.tortilleriaerp.util.horaAmPm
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
    // Datos medidos globales (compilacion 11): eventos de
    // todas las cajas + pedidos visibles (atrasados).
    val eventos by db.eventoMuseDao().desdeDia(desdeDia)
        .collectAsState(initial = emptyList())
    val pedidosVisibles by db.pedidoDao().visibles(desdeDia)
        .collectAsState(initial = emptyList())
    val hoyMuse = remember {
        formatoDia.format(Calendar.getInstance().time)
    }
    val tareasHoy by db.tareaActividadDao()
        .entreDias(hoyMuse, hoyMuse)
        .collectAsState(initial = emptyList())
    val encuestas by db.encuestaAptitudDao().todas()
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
        if (actual <= 0) return "hoy todavía sin ventas " +
            "(festivo o sin abrir): no comparo"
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

    // Ventas de hoy por hora, para la grafica de barras.
    val ventasPorHoraHoy = tickets
        .filter { it.fechaDia == hoy }
        .groupBy {
            Calendar.getInstance()
                .apply { timeInMillis = it.fechaHoraCreacion }
                .get(Calendar.HOUR_OF_DAY)
        }
        .mapValues { (_, delHora) ->
            delHora.sumOf { it.totalCentavos }
        }

    // Por cobrar: total, cantidad y el mas antiguo.
    val porCobrar = tickets.filter { it.estado == EstadoTicket.POR_COBRAR }
    val saldoPorCobrar = porCobrar.sumOf { it.saldoCentavos() }
    val masAntiguo = porCobrar.minByOrNull { it.fechaHoraCreacion }
    val diasAntiguo = masAntiguo?.let {
        ((System.currentTimeMillis() - it.fechaHoraCreacion) /
            (24L * 60 * 60 * 1000)).toInt()
    }

    // Recomendacion para manana (corregida 21 dic: salian
    // 218 kg, imposibles; Garza produce 50-120 kg al dia).
    // La formula anterior promediaba (media) los kg de dias
    // como manana en 70 dias +10%, sin tope: con el historial
    // corto de la app (uso real desde ~19 dic) un dia de
    // pruebas o atipico arrastraba la media, el respaldo
    // promediaba tambien hoy a medio dia, y contaban completos
    // los tickets devueltos.
    // Nueva: MEDIANA de kg de tortilla de dias COMPLETOS
    // recientes (28 dias, sin hoy), fuera dias atipicos de
    // mas de 150 kg (pruebas), devueltos y lineas por pesar.
    // Con al menos 2 dias como manana se usa su mediana; si
    // no, la de todos los dias completos. Colchon +10% y tope
    // de cordura de 120 kg (maximo normal de Garza). Sin
    // minimo: si la mediana sale baja, recomienda bajo, como
    // pidio temotobi el 20 dic ("no, dejalo asi").
    val diaSemanaManana = mananaCal.get(Calendar.DAY_OF_WEEK)
    val fechaPorTicket = tickets.associate { it.id to it.fechaDia }
    val estadoPorTicket = tickets.associate { it.id to it.estado }
    val hace28 = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, -28)
    }
    val desde28 = formatoDia.format(hace28.time)
    val kgTortillaPorDia = lineas
        .filter {
            it.unidad == Unidad.KG && !it.porPesar &&
                it.nombreProducto.contains("tortilla", ignoreCase = true) &&
                estadoPorTicket[it.ticketId] !=
                    EstadoTicket.DEVUELTO &&
                estadoPorTicket[it.ticketId] !=
                    EstadoTicket.DEVUELTO_PARCIAL
        }
        .groupBy { fechaPorTicket[it.ticketId] ?: "" }
        .mapValues { (_, ls) -> ls.sumOf { it.cantidad } }
    val diasCompletos = kgTortillaPorDia.filterKeys {
        it.isNotEmpty() && it != hoy && it >= desde28
    }.filterValues { it > 0 && it <= 150.0 }
    fun medianaKg(valores: Collection<Double>): Double? {
        if (valores.isEmpty()) return null
        val ordenados = valores.sorted()
        val mitad = ordenados.size / 2
        return if (ordenados.size % 2 == 1) ordenados[mitad]
        else (ordenados[mitad - 1] + ordenados[mitad]) / 2
    }
    val kgMismosDias = diasCompletos.filterKeys {
        diaSemana(it) == diaSemanaManana
    }.values
    val usaMismosDias = kgMismosDias.size >= 2
    val diasBaseRecomendacion = if (usaMismosDias) {
        kgMismosDias.size
    } else {
        diasCompletos.size
    }
    val kgSinTope = (if (usaMismosDias) {
        medianaKg(kgMismosDias)
    } else {
        medianaKg(diasCompletos.values)
    })?.times(1.10)
    // Sin base suficiente no se muestra numero (37): con
    // menos de 3 dias completos o una mediana bajo 30 kg
    // (Garza hace 50-120), recomendar seria inventar.
    val baseProduccionSuficiente =
        diasBaseRecomendacion >= 3 &&
            (kgSinTope ?: 0.0) >= 30.0
    val kgRecomendados = if (baseProduccionSuficiente) {
        kgSinTope?.coerceAtMost(120.0)
    } else {
        null
    }
    val recomendacionConTope = kgSinTope != null && kgSinTope > 120.0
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
    // Pausas/tickets abiertos (>5 min) no son venta lenta:
    // fuera de promedios, tipicas y "mas lentas" (37).
    val medidos = tickets.filter {
        it.duracionVentaSeg in 1..300
    }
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
    val formatoHora = SimpleDateFormat("h:mm a", Locale.US)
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

    // ---- Datos medidos, ultimos 7 dias, todas las cajas ----
    val hace7dias = formatoDia.format(
        Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -7)
        }.time
    )
    val eventos7 = eventos.filter { it.fechaDia >= hace7dias }
    fun conteoEvento(tipo: String): Int =
        eventos7.filter { it.tipo == tipo }.sumOf { it.cantidad }
    val sugerenciasAceptadas =
        conteoEvento(TipoEventoMuse.SUGERENCIA_ACEPTADA)
    val sugerenciasDescartadas =
        conteoEvento(TipoEventoMuse.SUGERENCIA_DESCARTADA)
    val pagosDivididos = conteoEvento(TipoEventoMuse.PAGO_DIVIDIDO)
    val ticketsEliminados =
        conteoEvento(TipoEventoMuse.TICKET_ELIMINADO)
    val pedidosCancelados =
        conteoEvento(TipoEventoMuse.PEDIDO_CANCELADO)
    val erroresSync = conteoEvento(TipoEventoMuse.ERROR_SYNC)
    val dictadosPedido = conteoEvento(TipoEventoMuse.VOZ_PEDIDO)
    val dictadosTarea = conteoEvento(TipoEventoMuse.VOZ_TAREA)
    val dictadosVoz = dictadosPedido + dictadosTarea

    // ---- Codigos de friccion, 7 dias (compilacion 32) ----
    // Formato numerico denso para leer en una foto:
    // F1 toques/flujo, F2 retrocesos wizard, T1 ms/paso,
    // T2 ms respuesta al toque, I1 ms carga de imagen;
    // S/P/C/E/V resumen los eventos de arriba. En T1/T2/I1
    // valorCentavos = suma de ms y cantidad = muestras
    // (ver convencion en Entidades.kt), promedio ponderado.
    fun eventosDe(tipo: String) =
        eventos7.filter { it.tipo == tipo }
    fun muestrasDe(tipo: String): Int =
        eventosDe(tipo).sumOf { it.cantidad }
    fun promedioMsDe(
        tipo: String,
        detalleEmpieza: String? = null
    ): Long? {
        val lista = eventosDe(tipo).filter {
            detalleEmpieza == null ||
                it.detalle.startsWith(detalleEmpieza)
        }
        val muestras = lista.sumOf { it.cantidad }
        if (muestras <= 0) return null
        return lista.sumOf { it.valorCentavos } / muestras
    }
    fun textoMs(ms: Long?): String =
        ms?.let { "${it}ms" } ?: "—"
    fun textoDecimal(valor: Double?): String =
        valor?.let {
            String.format(Locale.US, "%.1f", it)
        } ?: "—"
    // F1: un evento por flujo terminado, cantidad=toques.
    val flujosF1 = eventosDe(TipoEventoMuse.TOQUES_FLUJO)
    val f1Promedio = if (flujosF1.isNotEmpty()) {
        flujosF1.sumOf { it.cantidad }.toDouble() /
            flujosF1.size
    } else {
        null
    }
    // Desglose denso por detalle (max 4, peor primero):
    // "COBRAR=6100ms/40", "PEDIDO_2=9", "VENTA=6.2t/100".
    fun desgloseMs(tipo: String): String =
        eventosDe(tipo)
            .groupBy { it.detalle.ifBlank { "?" } }
            .map { (detalle, lista) ->
                val muestras = lista.sumOf { it.cantidad }
                val promedio = if (muestras > 0) {
                    lista.sumOf { it.valorCentavos } / muestras
                } else {
                    0L
                }
                Triple(detalle, promedio, muestras)
            }
            .sortedByDescending { it.second }
            .take(4)
            .joinToString(" ") {
                "${it.first}=${it.second}ms/${it.third}"
            }
    fun desgloseConteo(tipo: String): String =
        eventosDe(tipo)
            .groupBy { it.detalle.ifBlank { "?" } }
            .mapValues { (_, lista) ->
                lista.sumOf { it.cantidad }
            }
            .entries.sortedByDescending { it.value }
            .take(4)
            .joinToString(" ") { "${it.key}=${it.value}" }
    fun desgloseF1(): String =
        flujosF1.groupBy { it.detalle.ifBlank { "?" } }
            .map { (detalle, lista) ->
                Triple(
                    detalle,
                    lista.sumOf { it.cantidad }.toDouble() /
                        lista.size,
                    lista.size
                )
            }
            .sortedByDescending { it.second }
            .take(4)
            .joinToString(" ") {
                "${it.first}=${textoDecimal(it.second)}t" +
                    "/${it.third}"
            }
    // I1: promedio solo de cargas OK; errores aparte.
    val muestrasI1 = muestrasDe(TipoEventoMuse.CARGA_IMAGEN)
    val erroresI1 = eventosDe(TipoEventoMuse.CARGA_IMAGEN)
        .filter { it.detalle.startsWith("ERROR") }
        .sumOf { it.cantidad }
    val i1Promedio = promedioMsDe(
        TipoEventoMuse.CARGA_IMAGEN, "OK"
    ) ?: promedioMsDe(TipoEventoMuse.CARGA_IMAGEN)
    val i1PctError = if (muestrasI1 > 0) {
        erroresI1 * 100 / muestrasI1
    } else {
        0
    }
    val lineasCodigos = listOf(
        "F1=${textoDecimal(f1Promedio)}t(n=${flujosF1.size})" +
            " F2=" +
            conteoEvento(TipoEventoMuse.RETROCESO_WIZARD),
        "T1=" +
            textoMs(promedioMsDe(TipoEventoMuse.TIEMPO_PASO)) +
            "(n=${muestrasDe(TipoEventoMuse.TIEMPO_PASO)})" +
            " T2=" +
            textoMs(
                promedioMsDe(TipoEventoMuse.RESPUESTA_TOQUE)
            ) +
            "(n=${muestrasDe(TipoEventoMuse.RESPUESTA_TOQUE)})",
        "I1=${textoMs(i1Promedio)}(n=$muestrasI1)" +
            " I1err=$erroresI1/$muestrasI1($i1PctError%)",
        "S1=$sugerenciasAceptadas S2=$sugerenciasDescartadas" +
            " P1=$pagosDivididos C1=$ticketsEliminados" +
            " C2=$pedidosCancelados E1=$erroresSync" +
            " V1=$dictadosVoz"
    )
    val desglosesCodigos = listOf(
        "F1· " + desgloseF1(),
        "F2· " +
            desgloseConteo(TipoEventoMuse.RETROCESO_WIZARD),
        "T1· " + desgloseMs(TipoEventoMuse.TIEMPO_PASO),
        "T2· " + desgloseMs(TipoEventoMuse.RESPUESTA_TOQUE)
    ).filter { it.length > 4 }
    val pedidosAtrasados = pedidosVisibles.filter {
        (it.estado == EstadoPedido.PENDIENTE ||
            it.estado == EstadoPedido.LISTO) &&
            it.minutosParaRecogida() < 0
    }
    // Una misma caja puede traer uuids de distintas
    // epocas; para leerla se junta por nombre.
    val tiemposPorCaja = medidos
        .groupBy {
            it.origenTablet.trim().lowercase()
                .ifBlank { "caja sin nombre" }
        }
        .map { (_, ts) ->
            Triple(
                ts.firstOrNull {
                    it.origenTablet.isNotBlank()
                }?.origenTablet?.trim() ?: "Caja sin nombre",
                ts.map { it.duracionVentaSeg }.average(),
                ts.size
            )
        }.sortedByDescending { it.second }
    // Recomendaciones SOLO con datos medidos; si falta
    // historial se dice, no se inventa.
    val mejorasMedidas = mutableListOf<String>()
    if (pedidosAtrasados.isNotEmpty()) {
        mejorasMedidas.add(
            "Hay ${pedidosAtrasados.size} pedido(s) atrasado(s) " +
                "ahora: revisa el reparto y quién los tiene."
        )
    }
    if (erroresSync >= 50) {
        mejorasMedidas.add(
            "Hubo $erroresSync reintentos de sincronización " +
                "en 7 días. Si hoy todo sube y baja solo, " +
                "se resolvieron solos; si algo no aparece " +
                "en otra caja, revisamos el internet."
        )
    }
    val totalSugerencias =
        sugerenciasAceptadas + sugerenciasDescartadas
    if (totalSugerencias >= 10 &&
        sugerenciasAceptadas * 2 < totalSugerencias
    ) {
        mejorasMedidas.add(
            "Las sugerencias se descartan más de lo que se " +
                "aceptan ($sugerenciasAceptadas de " +
                "$totalSugerencias): ajustemos los pares o " +
                "apagamos la sugerencia."
        )
    }
    if (ticketsEliminados + pedidosCancelados >= 5) {
        mejorasMedidas.add(
            "Cancelaciones en 7 días: $ticketsEliminados " +
                "ticket(s) eliminado(s) y $pedidosCancelados " +
                "pedido(s) cancelado(s); si es por captura " +
                "equivocada, lo vemos juntos."
        )
    }
    if (tiemposPorCaja.size > 1) {
        val lenta = tiemposPorCaja.first()
        val rapida = tiemposPorCaja.last()
        if (lenta.second > rapida.second * 1.5 &&
            lenta.third >= 20 && rapida.third >= 20
        ) {
            mejorasMedidas.add(
                "La caja ${lenta.first} tarda en promedio " +
                    textoSeg(lenta.second.roundToLong().toInt()) +
                    " por venta contra " +
                    textoSeg(rapida.second.roundToLong().toInt()) +
                    " de ${rapida.first}: puede ser aparato, " +
                    "ubicación o costumbre."
            )
        }
    }
    if (totalSugerencias >= 10 &&
        sugerenciasAceptadas * 2 >= totalSugerencias
    ) {
        mejorasMedidas.add(
            "Las sugerencias están funcionando: " +
                "$sugerenciasAceptadas aceptadas contra " +
                "$sugerenciasDescartadas descartadas. " +
                "Se quedan."
        )
    }
    if (mejorasMedidas.isEmpty()) {
        mejorasMedidas.add(
            if (eventos7.isEmpty() && medidos.isEmpty()) {
                "Todavía junto datos: desde esta versión mido " +
                    "sugerencias, pagos divididos, " +
                    "cancelaciones y errores de sync en todas " +
                    "las cajas. En unos días te digo qué " +
                    "mejorar con números, no con corazonadas."
            } else {
                "Con lo medido en 7 días no veo un atorón " +
                    "claro 💜 Sigo midiendo."
            }
        )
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
            // Frase del dia de Muse (rota sola).
            val frasesMuse = listOf(
                "Hoy medimos, mañana mejoramos 💜",
                "Una cosa a la vez, pero bien hecha.",
                "La fila se mueve cuando nadie duda.",
                "Datos reales, decisiones tranquilas.",
                "Garza crece paso a paso, como la masa.",
                "Lo que se mide con cariño, mejora.",
                "Tú eres las manos, yo construyo 💜"
            )
            Text(
                frasesMuse[
                    java.time.LocalDate.now().dayOfYear %
                        frasesMuse.size
                ],
                fontSize = 16.sp, color = CafeClaro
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
                    detalle = if (mismosDias.size == 1) {
                        "solo 1 día como hoy en el historial"
                    } else {
                        comparacion(ventasHoy, promedioMismoDia)
                    },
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
                    valor = horaPico?.let { horaAmPm("$it:00") } ?: "—",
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
                                    if (d > 0) " (hace $d ${if (d == 1) "día" else "días"})" else " (hoy)"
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


            GraficaVentasPorHora(ventasPorHoraHoy)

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
                        "🔎 Datos medidos · 7 días · todas las cajas",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = VerdeOscuro
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "• Sugerencias: $sugerenciasAceptadas " +
                            "aceptadas, $sugerenciasDescartadas " +
                            "descartadas",
                        fontSize = 16.sp, color = CafeGarza
                    )
                    Text(
                        "• Pagos divididos: $pagosDivididos",
                        fontSize = 16.sp, color = CafeGarza
                    )
                    Text(
                        "• Cancelaciones: $ticketsEliminados " +
                            "ticket(s), $pedidosCancelados pedido(s)",
                        fontSize = 16.sp, color = CafeGarza
                    )
                    Text(
                        "• Dictados por voz: $dictadosVoz " +
                            "($dictadosPedido pedidos, " +
                            "$dictadosTarea tareas)",
                        fontSize = 16.sp, color = CafeGarza
                    )
                    Text(
                        "• Reintentos de sincronización: " +
                            "$erroresSync (se resuelven solos " +
                            "si vuelve la red)",
                        fontSize = 16.sp, color = CafeGarza
                    )
                    Text(
                        "• Pedidos atrasados ahora: " +
                            pedidosAtrasados.size,
                        fontSize = 16.sp, color = CafeGarza
                    )
                    if (tiemposPorCaja.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Tiempo de venta por caja:",
                            fontWeight = FontWeight.Bold,
                            color = VerdeOscuro
                        )
                        tiemposPorCaja.forEach { (nombre, prom, n) ->
                            Text(
                                "• $nombre: " +
                                    textoSeg(
                                        prom.roundToLong().toInt()
                                    ) + " promedio ($n medidas)",
                                fontSize = 15.sp, color = CafeGarza
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Productos agotados: todavía no hay señal " +
                            "en la app para medirlos; no te " +
                            "invento el dato.",
                        fontSize = 14.sp, color = CafeClaro
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Qué mejorar, según lo medido:",
                        fontWeight = FontWeight.Bold,
                        color = VerdeOscuro
                    )
                    mejorasMedidas.forEach { mejora ->
                        Text(
                            "• $mejora",
                            fontSize = 16.sp, color = CafeGarza
                        )
                    }
                }
            }

            // Codigos densos (compilacion 32): una sola foto
            // basta para leer la friccion de la semana.
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = SuperficieGarza
                ),
                elevation = CardDefaults.cardElevation(2.dp)
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text(
                        "🧾 Códigos · 7 días",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = VerdeOscuro
                    )
                    Spacer(Modifier.height(6.dp))
                    lineasCodigos.forEach { linea ->
                        Text(
                            linea,
                            fontSize = 17.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = CafeGarza
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    if (desglosesCodigos.isNotEmpty()) {
                        desglosesCodigos.forEach { linea ->
                            Text(
                                linea,
                                fontSize = 14.sp,
                                fontFamily = FontFamily.Monospace,
                                color = CafeGarza
                            )
                        }
                    } else {
                        Text(
                            "F1/F2/T1/T2/I1 aún sin datos: se " +
                                "llenan en cuanto la app empiece " +
                                "a medirlos.",
                            fontSize = 14.sp, color = CafeClaro
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "F1 toques/flujo · F2 retrocesos wizard" +
                            " · T1 ms/paso · T2 ms respuesta " +
                            "toque · I1 ms carga imagen · " +
                            "S1/S2 sugerencias sí/no · P1 pagos " +
                            "divididos · C1/C2 cancelaciones " +
                            "ticket/pedido · E1 errores sync · " +
                            "V1 dictados voz · n muestras/flujos",
                        fontSize = 12.sp, color = CafeClaro
                    )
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
                                "de 5 kg). Es la mediana de " +
                                (if (usaMismosDias) {
                                    "los ${nombreDia(diaSemanaManana)}s " +
                                        "recientes"
                                } else {
                                    if (
                                        diasBaseRecomendacion == 1
                                    ) {
                                        "un solo día completo " +
                                            "(muestra corta: " +
                                            "tómalo como pista, " +
                                            "no como orden; los " +
                                            "pedidos del día " +
                                            "mandan)"
                                    } else {
                                        "los últimos " +
                                            "$diasBaseRecomendacion " +
                                            "días completos"
                                    }
                                }) +
                                " más un colchón del 10%" +
                                (if (recomendacionConTope) {
                                    ", con tope de 120 kg porque la " +
                                        "cuenta salía más alta de lo " +
                                        "que Garza produce en un día " +
                                        "normal; si mañana es día " +
                                        "fuerte, súbelo a tu criterio"
                                } else {
                                    ", para que no te quedes corto " +
                                        "ni sobre demasiado"
                                }) + "."
                        } else {
                            "Todavía no tengo base suficiente para " +
                                "recomendarte kilos (solo " +
                                "$diasBaseRecomendacion día(s) " +
                                "completo(s) medidos); no te invento " +
                                "un número. Los pedidos del día " +
                                "mandan."
                        },
                        fontSize = 16.sp,
                        color = CafeGarza
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val cumplidasHoy = tareasHoy.count {
                    it.estado == "CUMPLIDA"
                }
                val pendientesHoy = tareasHoy.count {
                    it.estado == "PENDIENTE"
                }
                TarjetaMuse(
                    titulo = "✅ Actividades de hoy",
                    valor = if (tareasHoy.isEmpty()) "Sin tareas"
                        else "$cumplidasHoy de ${tareasHoy.size}",
                    detalle = if (tareasHoy.isEmpty())
                        "asigna la primera en Actividades"
                    else "$pendientesHoy pendiente(s) por marcar",
                    modifier = Modifier.weight(1f)
                )
                TarjetaMuse(
                    titulo = "🧭 Encuestas de aptitudes",
                    valor = if (encuestas.size == 1) {
                        "1 respuesta"
                    } else {
                        "${encuestas.size} respuestas"
                    },
                    detalle = when {
                        encuestas.isEmpty() ->
                            "cada empleado la responde en " +
                                "Actividades"
                        encuestas.size < 3 ->
                            "faltan respuestas para " +
                                "cruzarlas al asignar"
                        else ->
                            "ya puedo cruzarlas al asignar tareas"
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                "Esto lo calculo con los tickets de todas las cajas " +
                    "de los últimos 70 días. Entre más vendan con la app, más " +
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
                fontSize = when {
                    valor.length > 18 -> 17.sp
                    valor.length > 11 -> 20.sp
                    else -> 24.sp
                },
                lineHeight = 24.sp,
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

// Grafica simple de barras: ventas de hoy por hora. Sin
// librerias, solo cajas con altura proporcional al importe.
@Composable
private fun GraficaVentasPorHora(ventasPorHora: Map<Int, Long>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = SuperficieGarza
        ),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(
                "📊 Ventas de hoy por hora",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = VerdeOscuro
            )
            Spacer(Modifier.height(10.dp))
            if (ventasPorHora.isEmpty()) {
                Text(
                    "Todavía no hay ventas hoy; en cuanto vendan, " +
                        "aquí se dibuja el día hora por hora.",
                    fontSize = 14.sp,
                    color = CafeClaro
                )
            } else {
                val horas = ventasPorHora.keys.sorted()
                val maximo = ventasPorHora.values.maxOrNull() ?: 1L
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    horas.forEach { hora ->
                        val importe = ventasPorHora[hora] ?: 0L
                        val fraccion = if (maximo > 0)
                            importe.toFloat() / maximo else 0f
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment =
                                Alignment.CenterHorizontally
                        ) {
                            Text(
                                "$" + (importe / 100),
                                fontSize = 11.sp,
                                maxLines = 1,
                                color = CafeClaro
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .width(34.dp)
                                    .height(
                                        (18 + 92 * fraccion).dp
                                    )
                                    .background(
                                        VerdeGarza,
                                        androidx.compose.foundation.shape
                                            .RoundedCornerShape(
                                                topStart = 6.dp,
                                                topEnd = 6.dp
                                            )
                                    )
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                when {
                                    hora == 0 -> "12a"
                                    hora < 12 -> "${hora}a"
                                    hora == 12 -> "12p"
                                    else -> "${hora - 12}p"
                                },
                                fontSize = 12.sp,
                                maxLines = 1,
                                fontWeight = FontWeight.Bold,
                                color = CafeGarza
                            )
                        }
                    }
                }
            }
        }
    }
}
