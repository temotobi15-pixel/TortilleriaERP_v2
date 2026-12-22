package com.garza.tortilleriaerp.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.garza.tortilleriaerp.data.MomentoTarea
import com.garza.tortilleriaerp.data.Producto
import com.garza.tortilleriaerp.data.Unidad
import com.garza.tortilleriaerp.data.Usuario
import java.text.Normalizer
import java.time.LocalDate

/*
 * Dictado por voz (compilacion 14, prueba): usa el
 * reconocimiento del propio Android (sin llave ni costo).
 * Solo rellena el formulario; SIEMPRE se confirma en
 * pantalla antes de guardar. Si no hay reconocimiento,
 * permiso o internet, el camino manual sigue igual.
 */
@Composable
fun BotonVozGarza(
    texto: String,
    modifier: Modifier = Modifier,
    onTexto: (String) -> Unit,
    onError: (String) -> Unit
) {
    val lanzador = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { resultado ->
        val dicho = if (resultado.resultCode == Activity.RESULT_OK) {
            resultado.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
        } else ""
        if (dicho.isBlank()) {
            onError(
                "No se entendió el dictado. Inténtalo otra vez " +
                    "o sigue a mano, como siempre."
            )
        } else {
            onTexto(dicho)
        }
    }
    BotonGrande(
        texto = texto,
        onClick = {
            try {
                val intento = Intent(
                    RecognizerIntent.ACTION_RECOGNIZE_SPEECH
                ).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
                    putExtra(
                        RecognizerIntent.EXTRA_PROMPT,
                        "Di el pedido o la tarea"
                    )
                }
                lanzador.launch(intento)
            } catch (e: ActivityNotFoundException) {
                onError(
                    "Este aparato no tiene dictado por voz. " +
                        "Sigue a mano, como siempre."
                )
            } catch (e: Exception) {
                onError(
                    "No se pudo abrir el dictado. " +
                        "Sigue a mano, como siempre."
                )
            }
        },
        modifier = modifier
    )
}

data class LineaVozPedido(
    val producto: Producto,
    val cantidad: Double,
    val unidad: String
)

data class PedidoVoz(
    val cliente: String,
    val fecha: String,
    val hora: String,
    val lineas: List<LineaVozPedido>,
    val transcripcion: String
)

data class TareaVoz(
    val titulo: String,
    val empleados: List<Usuario>,
    val momento: String,
    val fecha: String,
    val transcripcion: String
)

private fun normalizarVoz(texto: String): String =
    Normalizer.normalize(texto.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("[^a-z0-9:./ ]"), " ")
        .replace(Regex(" +"), " ")
        .trim()

private fun raizVoz(palabra: String): String {
    var p = palabra
    if (p.length > 4 && p.endsWith("es")) p = p.dropLast(2)
    else if (p.length > 3 && p.endsWith("s")) p = p.dropLast(1)
    return p
}

private val numerosVoz = mapOf(
    "un" to 1.0, "uno" to 1.0, "una" to 1.0, "dos" to 2.0,
    "tres" to 3.0, "cuatro" to 4.0, "cinco" to 5.0,
    "seis" to 6.0, "siete" to 7.0, "ocho" to 8.0,
    "nueve" to 9.0, "diez" to 10.0, "once" to 11.0,
    "doce" to 12.0, "trece" to 13.0, "catorce" to 14.0,
    "quince" to 15.0, "dieciseis" to 16.0,
    "diecisiete" to 17.0, "dieciocho" to 18.0,
    "diecinueve" to 19.0, "veinte" to 20.0,
    "veintiuno" to 21.0, "veintidos" to 22.0,
    "veintitres" to 23.0, "veinticuatro" to 24.0,
    "veinticinco" to 25.0, "treinta" to 30.0,
    "cuarenta" to 40.0, "cincuenta" to 50.0,
    "sesenta" to 60.0, "setenta" to 70.0,
    "ochenta" to 80.0, "noventa" to 90.0,
    "cien" to 100.0, "ciento" to 100.0,
    "doscientos" to 200.0, "trescientos" to 300.0,
    "cuatrocientos" to 400.0, "quinientos" to 500.0,
    "medio" to 0.5, "media" to 0.5
)

// Numero justo antes de la posicion (digitos o palabras,
// compuestos tipo "ciento cincuenta" / "treinta y cinco").
private fun numeroAntes(tokens: List<String>, indice: Int): Double? {
    var i = indice - 1
    // Saltar la unidad si va entre numero y producto:
    // "3 kilos de tortillas".
    while (i >= 0 && tokens[i] in setOf(
            "kg", "kilo", "kilos", "pieza", "piezas",
            "litro", "litros", "de"
        )
    ) i--
    if (i < 0) return null
    tokens[i].replace(",", ".").toDoubleOrNull()?.let { return it }
    var total = 0.0
    var visto = false
    while (i >= 0) {
        val t = tokens[i]
        when {
            t == "y" && visto -> i--
            numerosVoz.containsKey(t) -> {
                total += numerosVoz.getValue(t)
                visto = true
                i--
            }
            else -> break
        }
    }
    return if (visto && total > 0) total else null
}

private fun unidadCerca(
    tokens: List<String>,
    indice: Int,
    defecto: String
): String {
    val ventana = tokens.subList(
        maxOf(0, indice - 4),
        minOf(tokens.size, indice + 4)
    )
    return when {
        ventana.any { it in setOf("kg", "kilo", "kilos") } ->
            Unidad.KG
        ventana.any { it in setOf("pieza", "piezas") } ->
            Unidad.PIEZA
        ventana.any { it in setOf("litro", "litros") } ->
            Unidad.LITRO
        else -> defecto
    }
}

fun interpretarPedidoVoz(
    dicho: String,
    productos: List<Producto>,
    hoy: String
): PedidoVoz {
    val texto = normalizarVoz(dicho)
    val tokens = texto.split(" ").filter { it.isNotBlank() }
    val raices = tokens.map { raizVoz(it) }

    // Productos mencionados: gana la coincidencia mas
    // completa (nombre + variante); sin variante dicha se
    // prefiere la Normal para no adivinar otra.
    val encontrados = mutableMapOf<Long, LineaVozPedido>()
    val puntajes = mutableMapOf<Long, Int>()
    productos.filter { it.activo }.forEach { producto ->
        val nombreTokens = normalizarVoz(producto.nombre)
            .split(" ").filter { it.isNotBlank() }
            .map { raizVoz(it) }
        if (nombreTokens.isEmpty()) return@forEach
        val varianteTokens = normalizarVoz(producto.variante)
            .split(" ").filter { it.isNotBlank() }
            .map { raizVoz(it) }
            .filter { it != "normal" }
        var indice = -1
        var puntos = 0
        // Frase completa del nombre, o su primera palabra.
        for (i in raices.indices) {
            if (i + nombreTokens.size <= raices.size &&
                raices.subList(i, i + nombreTokens.size) ==
                nombreTokens
            ) {
                indice = i
                puntos = nombreTokens.size * 2
                break
            }
        }
        if (indice < 0) {
            val i = raices.indexOf(nombreTokens.first())
            if (i >= 0) {
                indice = i
                puntos = 1
            }
        }
        if (indice < 0) return@forEach
        if (varianteTokens.isNotEmpty() &&
            varianteTokens.all { it in raices }
        ) puntos += 3
        if (producto.variante.equals("Normal", true)) puntos += 1
        val cantidad = numeroAntes(tokens, indice) ?: 1.0
        val unidadDefecto =
            if (producto.nombre.trim()
                    .equals("Sope normal", true)
            ) Unidad.PIEZA else producto.unidad
        val unidad = unidadCerca(tokens, indice, unidadDefecto)
        val anterior = puntajes[producto.id] ?: -1
        if (puntos > anterior) {
            puntajes[producto.id] = puntos
            encontrados[producto.id] = LineaVozPedido(
                producto, cantidad, unidad
            )
        }
    }
    // Mismo nombre con varias variantes y solo una cantidad
    // dicha: quedarse con la de mayor puntaje.
    val lineas = encontrados.values
        .groupBy { normalizarVoz(it.producto.nombre) }
        .values.map { grupo ->
            grupo.maxByOrNull { puntajes[it.producto.id] ?: 0 }
                ?: grupo.first()
        }

    // Cliente: "para <nombre>" hasta una palabra de corte.
    var cliente = ""
    val cortes = setOf(
        "hoy", "manana", "a", "el", "la", "con", "y",
        "kg", "kilo", "kilos", "pieza", "piezas"
    )
    val iPara = tokens.indexOf("para")
    if (iPara >= 0) {
        val partes = mutableListOf<String>()
        var i = iPara + 1
        while (i < tokens.size && partes.size < 3 &&
            tokens[i] !in cortes &&
            tokens[i].toDoubleOrNull() == null
        ) {
            partes.add(tokens[i])
            i++
        }
        cliente = partes.joinToString(" ") {
            it.replaceFirstChar { c -> c.uppercase() }
        }
    }

    val fecha = if ("manana" in tokens) {
        try {
            LocalDate.parse(hoy).plusDays(1).toString()
        } catch (e: Exception) {
            hoy
        }
    } else hoy

    // Hora: "a las 4", "4 pm", "10 de la manana".
    var hora = "12:00"
    val patron = Regex(
        "(\\d{1,2})(?::(\\d{2}))?\\s*" +
            "(am|pm|de la manana|de la tarde|de la noche)?"
    )
    val iLas = tokens.indexOf("las")
    val zona = if (iLas >= 0) {
        tokens.drop(iLas + 1).take(5).joinToString(" ")
    } else texto
    patron.find(zona)?.let { m ->
        var h = m.groupValues[1].toIntOrNull() ?: 12
        val min = m.groupValues[2].toIntOrNull() ?: 0
        val sufijo = m.groupValues[3]
        if ((sufijo == "pm" || sufijo.contains("tarde") ||
                sufijo.contains("noche")) && h in 1..11
        ) h += 12
        if (h in 0..23 && min in 0..59) {
            hora = String.format(
                java.util.Locale.US, "%02d:%02d", h, min
            )
        }
    }

    return PedidoVoz(cliente, fecha, hora, lineas, dicho.trim())
}

fun interpretarTareaVoz(
    dicho: String,
    empleados: List<Usuario>,
    plantillas: List<String>,
    hoy: String
): TareaVoz {
    val texto = normalizarVoz(dicho)
    val tokens = texto.split(" ").filter { it.isNotBlank() }
    val raices = tokens.map { raizVoz(it) }

    val asignados = empleados.filter { emp ->
        val nombre = normalizarVoz(emp.nombre)
            .split(" ").firstOrNull().orEmpty()
        nombre.isNotBlank() && nombre in tokens
    }

    val momento = when {
        texto.contains("final del turno") ||
            texto.contains("fin del turno") ||
            texto.contains("al final") -> MomentoTarea.FIN_TURNO
        else -> MomentoTarea.TODO_DIA
    }
    val fecha = if ("manana" in tokens) {
        try {
            LocalDate.parse(hoy).plusDays(1).toString()
        } catch (e: Exception) {
            hoy
        }
    } else hoy

    // Plantilla conocida si sus palabras clave aparecen;
    // si no, el dictado limpio de nombres y momento.
    val plantilla = plantillas.maxByOrNull { p ->
        normalizarVoz(p).split(" ")
            .filter { it.length > 3 }
            .count { raizVoz(it) in raices }
    }?.takeIf { p ->
        normalizarVoz(p).split(" ")
            .filter { it.length > 3 }
            .count { raizVoz(it) in raices } >= 2
    }
    val titulo = plantilla ?: run {
        val quitar = asignados.map {
            normalizarVoz(it.nombre).split(" ").firstOrNull()
                .orEmpty()
        }.toSet() + setOf(
            "para", "que", "durante", "todo", "el", "dia",
            "al", "final", "del", "turno", "hoy", "manana",
            "por", "favor", "y"
        )
        val limpio = tokens.filter { it !in quitar }
            .joinToString(" ")
            .trim()
        if (limpio.isBlank()) ""
        else limpio.replaceFirstChar { it.uppercase() }
    }

    return TareaVoz(titulo, asignados, momento, fecha, dicho.trim())
}
