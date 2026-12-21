package com.garza.tortilleriaerp.util

import com.garza.tortilleriaerp.data.Unidad
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.time.LocalDate
import kotlin.math.roundToLong

// $214.29 — el dinero siempre viaja en centavos enteros.
fun pesos(centavos: Long): String =
    "$" + String.format(Locale.US, "%,.2f", centavos / 100.0)

// "214.29" o "214,29" -> 21429 centavos. Null si no es número.
fun textoAPesosCentavos(texto: String): Long? {
    val limpio = texto.trim().replace("$", "").replace(",", "")
    val valor = limpio.toDoubleOrNull() ?: return null
    if (valor < 0) return null
    return (valor * 100).roundToLong()
}

// Cantidad para mostrar: "2.018 kg" / "3 piezas" / "1 pieza"
fun cantidadTexto(cantidad: Double, unidad: String): String {
    return if (unidad == Unidad.PIEZA) {
        val n = cantidad.roundToLong()
        if (n == 1L) "1 pieza" else "$n piezas"
    } else {
        val texto = String.format(Locale.US, "%.3f", cantidad)
            .trimEnd('0').trimEnd('.')
        "$texto kg"
    }
}

// Subtotal de una línea, redondeado a centavos exactos.
fun subtotalCentavos(cantidad: Double, precioUnitarioCentavos: Long): Long =
    (cantidad * precioUnitarioCentavos).roundToLong()

fun hoyFechaDia(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

fun fechaDiaDe(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(millis))

// Horas SIEMPRE en 12h con AM/PM para quien las lee
// (despachadores se confunden con 24h, 21 dic). Solo
// presentacion: los datos guardados no cambian.
fun horaTexto(millis: Long): String =
    SimpleDateFormat("h:mm a", Locale.US).format(Date(millis))

fun fechaHoraTexto(millis: Long): String =
    SimpleDateFormat("dd/MM/yyyy h:mm a", Locale.US).format(Date(millis))

// "13:30" (24h, como se guarda horaRecogida) -> "1:30 PM".
// Si el texto no parsea, se devuelve tal cual.
fun horaAmPm(hora24: String): String {
    val partes = hora24.trim().split(":")
    val hora = partes.getOrNull(0)?.toIntOrNull() ?: return hora24
    val minuto = partes.getOrNull(1)?.toIntOrNull() ?: 0
    if (hora !in 0..23 || minuto !in 0..59) return hora24
    val sufijo = if (hora < 12) "AM" else "PM"
    val hora12 = when {
        hora == 0 -> 12
        hora > 12 -> hora - 12
        else -> hora
    }
    return String.format(Locale.US, "%d:%02d %s", hora12, minuto, sufijo)
}

// Rango [inicio, fin] en milisegundos de un día "yyyy-MM-dd".
fun rangoDelDia(fechaDia: String): Pair<Long, Long> {
    val formato = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val inicio = formato.parse(fechaDia) ?: Date()
    val calendario = Calendar.getInstance()
    calendario.time = inicio
    calendario.set(Calendar.HOUR_OF_DAY, 0)
    calendario.set(Calendar.MINUTE, 0)
    calendario.set(Calendar.SECOND, 0)
    calendario.set(Calendar.MILLISECOND, 0)
    val desde = calendario.timeInMillis
    calendario.add(Calendar.DAY_OF_YEAR, 1)
    val hasta = calendario.timeInMillis - 1
    return desde to hasta
}

// Fecha de pedido canonica "yyyy-MM-dd" o null si no se puede
// saber sin adivinar. Acepta la ya canonica, "yyyy-dd-MM" solo
// cuando el intercambio es inequivoco (dia > 12 y mes <= 12) y
// "dd/MM/yyyy"/"dd-MM-yyyy". "2026-24-20" da null a proposito:
// 24 y 20 no dicen cual es el mes, y adivinar moveria el pedido
// a otro dia. Ese pedido queda visible para corregirlo a mano.
fun normalizarFechaPedido(texto: String): String? {
    val limpio = texto.trim()
    fun valida(anio: Int, mes: Int, dia: Int): String? = try {
        LocalDate.of(anio, mes, dia).toString()
    } catch (e: Exception) {
        null
    }
    val iso = Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})$")
        .matchEntire(limpio)
    if (iso != null) {
        val (anio, a, b) = iso.destructured
        val anioN = anio.toInt(); val aN = a.toInt(); val bN = b.toInt()
        valida(anioN, aN, bN)?.let { return it }
        if (aN > 12 && bN in 1..12) return valida(anioN, bN, aN)
        return null
    }
    val latina = Regex("^(\\d{1,2})[/-](\\d{1,2})[/-](\\d{4})$")
        .matchEntire(limpio)
    if (latina != null) {
        val (dia, mes, anio) = latina.destructured
        return valida(anio.toInt(), mes.toInt(), dia.toInt())
    }
    return null
}

fun esFechaPedidoValida(texto: String): Boolean =
    normalizarFechaPedido(texto) == texto.trim()
