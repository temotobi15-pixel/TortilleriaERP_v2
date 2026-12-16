package com.garza.tortilleriaerp.util

import com.garza.tortilleriaerp.data.Unidad
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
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

fun horaTexto(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.US).format(Date(millis))

fun fechaHoraTexto(millis: Long): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(millis))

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
