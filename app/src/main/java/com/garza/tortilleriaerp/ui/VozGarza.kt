package com.garza.tortilleriaerp.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.garza.tortilleriaerp.data.MomentoTarea
import com.garza.tortilleriaerp.data.Producto
import com.garza.tortilleriaerp.data.Unidad
import com.garza.tortilleriaerp.data.Usuario
import java.text.Normalizer
import java.time.LocalDate

/*
 * Dictado por voz (compilacion 20): escucha CONTINUA con el
 * reconocimiento del propio Android (sin llave ni costo).
 * Las pausas NO cancelan ni cortan la idea: cada segmento
 * se guarda ANTES de reiniciar la escucha, el texto parcial
 * nunca se borra aunque el resultado final venga vacio o
 * mas corto que lo que ya se veia en pantalla, y solo se
 * entrega al tocar Detener. Solo rellena el formulario;
 * SIEMPRE se confirma en pantalla antes de guardar. Sin
 * permiso, reconocimiento o internet, el camino manual
 * sigue igual.
 */

// Estado en un solo objeto estable: el listener se registra
// una vez y siempre lee/escribe el mismo estado, sin
// depender de la recomposicion en que nacio.
private class EstadoVoz {
    var escuchando by mutableStateOf(false)
    var quiereEscuchar by mutableStateOf(false)
    var entregado by mutableStateOf(true)
    // Segmentos ya cerrados (pausa, error o resultado final).
    var acumulado by mutableStateOf("")
    // Mejor texto del segmento que se esta escuchando.
    var parcial by mutableStateOf("")
}

private fun palabrasVoz(texto: String): List<String> =
    texto.trim().split(Regex("\\s+")).filter { it.isNotBlank() }

private fun clavePalabraVoz(palabra: String): String =
    Normalizer.normalize(
        palabra.lowercase(), Normalizer.Form.NFD
    ).replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("[^a-z0-9]"), "")

// Une dos pedazos sin duplicar el traslape: si el segundo
// repite el final del primero, esa parte va una sola vez.
private fun unirVoz(base: String, nuevo: String): String {
    val a = base.trim()
    val b = nuevo.trim()
    if (a.isBlank()) return b
    if (b.isBlank()) return a
    val pa = palabrasVoz(a)
    val pb = palabrasVoz(b)
    val ca = pa.map { clavePalabraVoz(it) }
    val cb = pb.map { clavePalabraVoz(it) }
    // El nuevo ya trae todo lo anterior (acumulativo).
    if (cb.size >= ca.size && cb.subList(0, ca.size) == ca) {
        return b
    }
    // El nuevo ya esta completo dentro de lo acumulado.
    if (ca.size >= cb.size) {
        for (i in 0..ca.size - cb.size) {
            if (ca.subList(i, i + cb.size) == cb) return a
        }
    }
    // El reconocedor a veces reemite la COLA ya dictada,
    // mas completa: "...a las 11 a.m con numero 44" y luego
    // "para el dia 24...con numero 443383 3074" otra vez.
    // Si el nuevo empieza con una frase larga que ya esta
    // al final de lo acumulado, esa cola se REEMPLAZA por
    // la version nueva; no se pega dos o tres veces.
    for (i in 0 until ca.size) {
        var comun = 0
        while (i + comun < ca.size && comun < cb.size &&
            ca[i + comun] == cb[comun]
        ) comun++
        if (comun >= 8 &&
            ca.size - (i + comun) <= 4 &&
            cb.size - comun <= 6
        ) {
            return (pa.take(i) + pb).joinToString(" ")
        }
    }
    // Traslape final/inicio mas largo.
    var traslape = 0
    val maximo = minOf(ca.size, cb.size)
    for (k in maximo downTo 1) {
        if (ca.subList(ca.size - k, ca.size) ==
            cb.subList(0, k)
        ) {
            traslape = k
            break
        }
    }
    return (pa + pb.drop(traslape)).joinToString(" ")
}

// Dentro de UN segmento, parcial y final son versiones de
// lo mismo: se queda la mas completa, nunca se pierde la
// cola que solo el parcial alcanzo a mostrar. Si el final
// es continuacion distinta, se une sin duplicar.
private fun mejorSegmentoVoz(
    parcial: String,
    final: String
): String {
    val p = parcial.trim()
    val f = final.trim()
    if (p.isBlank()) return f
    if (f.isBlank()) return p
    val pp = palabrasVoz(p)
    val pf = palabrasVoz(f)
    val cp = pp.map { clavePalabraVoz(it) }
    val cf = pf.map { clavePalabraVoz(it) }
    var comun = 0
    while (comun < minOf(cp.size, cf.size) &&
        cp[comun] == cf[comun]
    ) comun++
    val menor = minOf(cp.size, cf.size)
    return if (comun * 2 >= menor) {
        // Misma frase, dos versiones: la mas larga manda.
        if (pp.size >= pf.size) p else f
    } else {
        unirVoz(p, f)
    }
}

@Composable
fun BotonVozGarza(
    texto: String,
    modifier: Modifier = Modifier,
    onTexto: (String) -> Unit,
    onError: (String) -> Unit
) {
    val contexto = LocalContext.current
    val onTextoActual by rememberUpdatedState(onTexto)
    val onErrorActual by rememberUpdatedState(onError)
    val estado = remember { EstadoVoz() }
    val manejador = remember {
        Handler(Looper.getMainLooper())
    }
    val reconocedor = remember(contexto) {
        if (SpeechRecognizer.isRecognitionAvailable(contexto)) {
            SpeechRecognizer.createSpeechRecognizer(contexto)
        } else null
    }

    // Cierra el segmento actual guardando su mejor texto.
    // Se llama en resultado final Y en error: una pausa que
    // el sistema marca como error ya no pierde lo dictado.
    fun cerrarSegmento(final: String) {
        val segmento = mejorSegmentoVoz(estado.parcial, final)
        if (segmento.isNotBlank()) {
            estado.acumulado =
                unirVoz(estado.acumulado, segmento)
        }
        estado.parcial = ""
    }

    fun entregar() {
        if (estado.entregado) return
        estado.entregado = true
        estado.quiereEscuchar = false
        estado.escuchando = false
        manejador.removeCallbacksAndMessages(null)
        val total = unirVoz(estado.acumulado, estado.parcial)
        estado.acumulado = ""
        estado.parcial = ""
        if (total.isBlank()) {
            onErrorActual(
                "No se escuchó nada. Inténtalo otra vez " +
                    "o sigue a mano, como siempre."
            )
        } else {
            // Aunque el parser no reconozca productos, la
            // transcripcion llega y se muestra en pantalla.
            onTextoActual(total)
        }
    }

    fun arrancarSegmento() {
        val rec = reconocedor ?: run {
            estado.entregado = true
            estado.quiereEscuchar = false
            estado.escuchando = false
            onErrorActual(
                "Este aparato no tiene dictado por voz. " +
                    "Sigue a mano, como siempre."
            )
            return
        }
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
                    RecognizerIntent.EXTRA_PARTIAL_RESULTS, true
                )
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(
                    RecognizerIntent
                        .EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                    7000
                )
                putExtra(
                    RecognizerIntent
                        .EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                    7000
                )
            }
            rec.startListening(intento)
        } catch (e: Exception) {
            if (estado.acumulado.isNotBlank() ||
                estado.parcial.isNotBlank()
            ) {
                entregar()
            } else {
                estado.entregado = true
                estado.quiereEscuchar = false
                estado.escuchando = false
                onErrorActual(
                    "No se pudo abrir el dictado. " +
                        "Sigue a mano, como siempre."
                )
            }
        }
    }

    fun programarReinicio(esperaMs: Long = 500) {
        manejador.postDelayed({
            if (estado.quiereEscuchar && !estado.entregado) {
                arrancarSegmento()
            }
        }, esperaMs)
    }

    DisposableEffect(reconocedor) {
        reconocedor?.setRecognitionListener(
            object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(
                    buffer: ByteArray?
                ) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(
                    eventType: Int,
                    params: Bundle?
                ) {}
                override fun onPartialResults(
                    partialResults: Bundle?
                ) {
                    // La opcion mas larga, y nunca una mas
                    // corta que la que ya se ve en pantalla.
                    val dicho = partialResults
                        ?.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION
                        )
                        ?.maxByOrNull {
                            palabrasVoz(it).size
                        }?.trim().orEmpty()
                    if (dicho.isNotBlank()) {
                        estado.parcial = mejorSegmentoVoz(
                            estado.parcial, dicho
                        )
                    }
                }
                override fun onResults(results: Bundle?) {
                    val dicho = results
                        ?.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION
                        )
                        ?.maxByOrNull {
                            palabrasVoz(it).size
                        }?.trim().orEmpty()
                    // Aunque venga vacio o corto, el parcial
                    // guardado se conserva en cerrarSegmento.
                    cerrarSegmento(dicho)
                    if (estado.quiereEscuchar) {
                        // Pausa no cancela: sigue escuchando
                        // hasta que toquen Detener.
                        programarReinicio()
                    } else {
                        entregar()
                    }
                }
                override fun onError(error: Int) {
                    val reintentable = error in setOf(
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                        SpeechRecognizer.ERROR_CLIENT
                    )
                    // Primero guardar lo dictado; despues
                    // decidir. Asi la pausa no corta la idea.
                    cerrarSegmento("")
                    when {
                        estado.quiereEscuchar && reintentable ->
                            programarReinicio(
                                if (error ==
                                    SpeechRecognizer
                                        .ERROR_RECOGNIZER_BUSY
                                ) 900 else 500
                            )
                        !estado.quiereEscuchar -> entregar()
                        estado.acumulado.isNotBlank() ->
                            entregar()
                        else -> {
                            estado.entregado = true
                            estado.quiereEscuchar = false
                            estado.escuchando = false
                            onErrorActual(
                                "No se pudo dictar (revisa el " +
                                    "permiso de micrófono o el " +
                                    "internet). Sigue a mano, " +
                                    "como siempre."
                            )
                        }
                    }
                }
            }
        )
        onDispose {
            manejador.removeCallbacksAndMessages(null)
            try {
                reconocedor?.destroy()
            } catch (e: Exception) {
                // Cerrar nunca debe tumbar la pantalla.
            }
        }
    }

    fun iniciar() {
        estado.acumulado = ""
        estado.parcial = ""
        estado.entregado = false
        estado.quiereEscuchar = true
        estado.escuchando = true
        arrancarSegmento()
    }

    fun detener() {
        estado.quiereEscuchar = false
        try {
            reconocedor?.stopListening()
        } catch (e: Exception) {
            entregar()
            return
        }
        // Si el sistema no contesta, entregar lo acumulado
        // junto con el parcial que se ve en pantalla.
        manejador.postDelayed({
            if (estado.escuchando && !estado.entregado) {
                entregar()
            }
        }, 2000)
    }

    val permiso = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { concedido ->
        if (concedido) {
            iniciar()
        } else {
            onErrorActual(
                "Sin permiso de micrófono no hay dictado. " +
                    "Sigue a mano, como siempre."
            )
        }
    }

    Column(modifier = modifier) {
        BotonGrande(
            texto = if (estado.escuchando) {
                "⏹ Detener dictado"
            } else texto,
            onClick = {
                when {
                    estado.escuchando -> detener()
                    reconocedor == null -> onErrorActual(
                        "Este aparato no tiene dictado por " +
                            "voz. Sigue a mano, como siempre."
                    )
                    ContextCompat.checkSelfPermission(
                        contexto,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED ->
                        iniciar()
                    else -> permiso.launch(
                        Manifest.permission.RECORD_AUDIO
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        if (estado.escuchando) {
            Spacer(Modifier.height(6.dp))
            val visible = unirVoz(
                estado.acumulado, estado.parcial
            )
            Text(
                "🎤 Escuchando… habla con pausas y toca " +
                    "Detener al terminar." +
                    if (visible.isNotBlank()) {
                        "\n\"$visible\""
                    } else "",
                color = VerdeOscuro,
                fontSize = 14.sp
            )
        }
    }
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
    val transcripcion: String,
    val abonoCentavos: Long = 0,
    val nota: String = "",
    val telefono: String = ""
)

data class TareaVoz(
    val titulo: String,
    val empleados: List<Usuario>,
    val momento: String,
    val fecha: String,
    val transcripcion: String,
    val hora: String = ""
)

private fun normalizarVoz(texto: String): String =
    Normalizer.normalize(texto.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("[^a-z0-9:./,$ ]"), " ")
        .replace(Regex("([0-9])([a-z])"), "$1 $2")
        .replace(Regex("([a-z])([0-9])"), "$1 $2")
        .replace(Regex(" +"), " ")
        .trim()

private fun raizVoz(palabra: String): String {
    var p = palabra
    if (p.length > 4 && p.endsWith("es")) p = p.dropLast(2)
    else if (p.length > 3 && p.endsWith("s")) p = p.dropLast(1)
    // sope/sopes, dulce/dulces, grande/grandes: misma raiz.
    if (p.length > 3 && p.endsWith("e")) p = p.dropLast(1)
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
    "veintiuno" to 21.0, "veintiuna" to 21.0,
    "veintidos" to 22.0, "veintitres" to 23.0,
    "veinticuatro" to 24.0, "veinticinco" to 25.0,
    "veintiseis" to 26.0, "veintisiete" to 27.0,
    "veintiocho" to 28.0, "veintinueve" to 29.0,
    "treinta" to 30.0, "cuarenta" to 40.0,
    "cincuenta" to 50.0, "sesenta" to 60.0,
    "setenta" to 70.0, "ochenta" to 80.0,
    "noventa" to 90.0, "cien" to 100.0,
    "ciento" to 100.0, "doscientos" to 200.0,
    "doscientas" to 200.0, "trescientos" to 300.0,
    "trescientas" to 300.0, "cuatrocientos" to 400.0,
    "cuatrocientas" to 400.0, "quinientos" to 500.0,
    "quinientas" to 500.0, "seiscientos" to 600.0,
    "setecientos" to 700.0, "ochocientos" to 800.0,
    "novecientos" to 900.0, "mil" to 1000.0,
    "medio" to 0.5, "media" to 0.5
)

private val mesesVoz = mapOf(
    "enero" to 1, "febrero" to 2, "marzo" to 3,
    "abril" to 4, "mayo" to 5, "junio" to 6,
    "julio" to 7, "agosto" to 8, "septiembre" to 9,
    "setiembre" to 9, "octubre" to 10,
    "noviembre" to 11, "diciembre" to 12
)

// Numero en la posicion i (digitos o palabras compuestas:
// "ciento cincuenta", "treinta y cinco", "dos mil").
// Devuelve valor y cuantos tokens consume.
private fun numeroEnVoz(
    tokens: List<String>,
    i: Int
): Pair<Double, Int>? {
    if (i !in tokens.indices) return null
    val limpio = tokens[i].removePrefix("$")
    limpio.replace(",", ".").toDoubleOrNull()?.let {
        // Fraccion pegada al entero: "1 1/2".
        val frac = tokens.getOrNull(i + 1)
        if (frac != null && frac.contains("/")) {
            val partes = frac.split("/")
            val num = partes.getOrNull(0)?.toDoubleOrNull()
            val den = partes.getOrNull(1)?.toDoubleOrNull()
            if (num != null && den != null && den != 0.0) {
                return Pair(it + num / den, 2)
            }
        }
        return Pair(it, 1)
    }
    if (limpio.contains(":")) {
        val partes = limpio.split(":")
        val hh = partes.getOrNull(0)?.toDoubleOrNull()
        val mm = partes.getOrNull(1)?.toDoubleOrNull()
        if (hh != null && mm != null &&
            hh in 0.0..23.0 && mm in 0.0..59.0
        ) return Pair(hh, 1)
        return null
    }
    if (limpio.contains("/")) {
        val partes = limpio.split("/")
        val num = partes.getOrNull(0)?.toDoubleOrNull()
        val den = partes.getOrNull(1)?.toDoubleOrNull()
        // Fraccion de cocina (1/2, 3/4); 24/12 es fecha.
        if (num != null && den != null &&
            den in setOf(2.0, 3.0, 4.0, 8.0)
        ) {
            return Pair(num / den, 1)
        }
        return null
    }
    if (tokens[i] !in numerosVoz) return null
    var total = 0.0
    var actual = 0.0
    var j = i
    var visto = false
    while (j < tokens.size) {
        val t = tokens[j]
        when {
            t == "y" && visto &&
                tokens.getOrNull(j + 1) in numerosVoz &&
                tokens[j + 1] != "medio" &&
                tokens[j + 1] != "media" -> j++
            t == "mil" -> {
                actual = if (actual == 0.0) 1000.0
                else actual * 1000.0
                total += actual
                actual = 0.0
                visto = true
                j++
            }
            t in numerosVoz -> {
                actual += numerosVoz.getValue(t)
                visto = true
                j++
            }
            else -> break
        }
    }
    val valor = total + actual
    return if (visto && valor > 0) Pair(valor, j - i)
    else null
}

private data class CantidadVoz(
    val cantidad: Double,
    val unidad: String?,
    val consumidos: Int
)

// Cantidad al inicio de un segmento de producto, con su
// unidad si se dijo: "kilo y medio", "medio kilo",
// "dos kilos y medio", "tres cuartos de kilo",
// "dos manojos", "una docena", "500 gramos", "150".
private fun cantidadEnVoz(
    tokens: List<String>,
    i: Int
): CantidadVoz? {
    if (i !in tokens.indices) return null
    fun en(k: Int): String = tokens.getOrNull(k).orEmpty()
    val unidadesKg = setOf("kg", "kilo", "kilos")
    val unidadesLitro = setOf("litro", "litros", "l")
    // "kilo y medio de ..." / "litro y cuarto de ..."
    if (en(i) in unidadesKg || en(i) in unidadesLitro) {
        val unidad = if (en(i) in unidadesKg) Unidad.KG
        else Unidad.LITRO
        if (en(i + 1) == "y" &&
            (en(i + 2) == "medio" || en(i + 2) == "media")
        ) return CantidadVoz(1.5, unidad, 3)
        if (en(i + 1) == "y" && en(i + 2) == "cuarto") {
            return CantidadVoz(1.25, unidad, 3)
        }
        return CantidadVoz(1.0, unidad, 1)
    }
    // "medio kilo" / "media docena" / "cuarto de kilo"
    if (en(i) == "medio" || en(i) == "media") {
        return when {
            en(i + 1) in unidadesKg ->
                CantidadVoz(0.5, Unidad.KG, 2)
            en(i + 1) in unidadesLitro ->
                CantidadVoz(0.5, Unidad.LITRO, 2)
            en(i + 1) == "docena" ->
                CantidadVoz(6.0, Unidad.PIEZA, 2)
            else -> CantidadVoz(0.5, null, 1)
        }
    }
    if (en(i) == "cuarto") {
        var j = i + 1
        if (en(j) == "de") j++
        return when {
            en(j) in unidadesKg ->
                CantidadVoz(0.25, Unidad.KG, j - i + 1)
            en(j) in unidadesLitro ->
                CantidadVoz(0.25, Unidad.LITRO, j - i + 1)
            else -> CantidadVoz(0.25, null, 1)
        }
    }
    if (en(i) == "docena") {
        return CantidadVoz(12.0, Unidad.PIEZA, 1)
    }
    // Fraccion con unidad pegada (38): "1/2l de frijol",
    // "3/4kg de masa". Sin esto el "1/2l" se leia como
    // fecha 1/2 (1 de febrero) y el producto desaparecia.
    val fracUnidad = Regex(
        "^(\\d+)\\s*/\\s*(\\d+)" +
            "(l|litro|litros|kg|kilo|kilos)$"
    ).matchEntire(en(i))
    if (fracUnidad != null) {
        val num = fracUnidad.groupValues[1].toDouble()
        val den = fracUnidad.groupValues[2].toDouble()
        if (den != 0.0) {
            val unidad = if (
                fracUnidad.groupValues[3].startsWith("k")
            ) Unidad.KG else Unidad.LITRO
            return CantidadVoz(num / den, unidad, 1)
        }
    }
    val numero = numeroEnVoz(tokens, i) ?: return null
    var valor = numero.first
    var j = i + numero.second
    // "tres cuartos de kilo"
    if (en(j) == "cuartos" || en(j) == "cuarto") {
        var k = j + 1
        if (en(k) == "de") k++
        val unidad = when {
            en(k) in unidadesKg -> Unidad.KG
            en(k) in unidadesLitro -> Unidad.LITRO
            else -> null
        }
        val consumidos = if (unidad != null) k - i + 1
        else j - i + 1
        return CantidadVoz(valor * 0.25, unidad, consumidos)
    }
    // "dos y medio kilos" / "dos kilos y medio"
    var extra = 0.0
    if (en(j) == "y" &&
        (en(j + 1) == "medio" || en(j + 1) == "media")
    ) {
        extra = 0.5
        j += 2
    } else if (en(j) == "y" && en(j + 1) == "cuarto") {
        extra = 0.25
        j += 2
    }
    var unidad: String? = null
    when {
        en(j) in unidadesKg -> {
            unidad = Unidad.KG
            j++
        }
        en(j) in unidadesLitro -> {
            unidad = Unidad.LITRO
            j++
        }
        en(j) == "gramo" || en(j) == "gramos" ||
            en(j) == "gr" || en(j) == "g" -> {
            unidad = Unidad.KG
            valor /= 1000.0
            j++
        }
        en(j) in setOf(
            "pieza", "piezas", "pza", "pzas",
            "manojo", "manojos", "paquete", "paquetes",
            "bolsa", "bolsas"
        ) -> {
            unidad = Unidad.PIEZA
            j++
        }
        en(j) == "docena" || en(j) == "docenas" -> {
            unidad = Unidad.PIEZA
            valor *= 12.0
            j++
        }
    }
    if (extra == 0.0 && en(j) == "y" &&
        (en(j + 1) == "medio" || en(j + 1) == "media")
    ) {
        extra = 0.5
        j += 2
    } else if (extra == 0.0 && en(j) == "y" &&
        en(j + 1) == "cuarto"
    ) {
        extra = 0.25
        j += 2
    }
    return CantidadVoz(valor + extra, unidad, j - i)
}

fun interpretarPedidoVoz(
    dicho: String,
    productos: List<Producto>,
    hoy: String
): PedidoVoz {
    val texto = normalizarVoz(dicho)
    val tokens = texto.split(" ").filter { it.isNotBlank() }
    val originales = dicho.trim().split(Regex("[\\s,;]+"))
        .map { it.trim('.', ':', '"') }
        .filter { it.isNotBlank() }
    // Tokens ya explicados (cliente, abono, fecha, hora):
    // sus numeros NUNCA se vuelven productos.
    val apartados = BooleanArray(tokens.size)
    fun apartar(desde: Int, hastaExclusivo: Int) {
        for (k in desde until hastaExclusivo) {
            if (k in tokens.indices) apartados[k] = true
        }
    }
    val hoyFecha = try {
        LocalDate.parse(hoy)
    } catch (e: Exception) {
        LocalDate.now()
    }

    // ---- Telefono: "numero de telefono 44 33 23 16 37",
    // "celular 4433231637" o digitos en palabra. Se aparta
    // ANTES que abono/fecha/hora/productos para que sus
    // numeros nunca se vuelvan otra cosa del pedido.
    var telefono = ""
    val marcadoresTelefono = listOf(
        listOf("numero", "de", "telefono"),
        listOf("numero", "telefono"),
        listOf("con", "numero"),
        listOf("telefono"),
        listOf("celular"),
        listOf("whatsapp"),
        listOf("numero")
    )
    // Todas las repeticiones se apartan; el valor es el
    // primer numero completo de 10 digitos que aparezca.
    val candidatosTelefono = mutableListOf<String>()
    val digitosPalabra = mapOf(
        "cero" to "0", "uno" to "1", "una" to "1",
        "dos" to "2", "tres" to "3", "cuatro" to "4",
        "cinco" to "5", "seis" to "6", "siete" to "7",
        "ocho" to "8", "nueve" to "9"
    )
    val paresPalabra = mapOf(
        "diez" to "10", "once" to "11", "doce" to "12",
        "trece" to "13", "catorce" to "14",
        "quince" to "15", "dieciseis" to "16",
        "diecisiete" to "17", "dieciocho" to "18",
        "diecinueve" to "19", "veinte" to "20",
        "veintiuno" to "21", "veintiuna" to "21",
        "veintidos" to "22", "veintitres" to "23",
        "veinticuatro" to "24", "veinticinco" to "25",
        "veintiseis" to "26", "veintisiete" to "27",
        "veintiocho" to "28", "veintinueve" to "29",
        "treinta" to "30", "cuarenta" to "40",
        "cincuenta" to "50", "sesenta" to "60",
        "setenta" to "70", "ochenta" to "80",
        "noventa" to "90"
    )
    var iTelefono = 0
    while (iTelefono < tokens.size) {
        val marcador = marcadoresTelefono.firstOrNull { seq ->
            iTelefono + seq.size <= tokens.size &&
                tokens.subList(iTelefono, iTelefono + seq.size) ==
                seq
        }
        if (marcador == null) {
            iTelefono++
            continue
        }
        var j = iTelefono + marcador.size
        while (tokens.getOrNull(j) in
            setOf("es", "de", "del", "al")
        ) j++
        val digitos = StringBuilder()
        var k = j
        while (k < tokens.size && digitos.length < 24) {
            val t = tokens[k]
            val siguiente = tokens.getOrNull(k + 1)
            val trasSiguiente = tokens.getOrNull(k + 2)
            when {
                t.isNotEmpty() && t.all { it.isDigit() } -> {
                    digitos.append(
                        t.take(24 - digitos.length)
                    )
                    k++
                }
                // "cuarenta y cuatro" = 44, en pares.
                paresPalabra.containsKey(t) &&
                    siguiente == "y" &&
                    trasSiguiente != null &&
                    digitosPalabra.containsKey(trasSiguiente) &&
                    trasSiguiente != "cero" &&
                    (paresPalabra.getValue(t).toInt() % 10 == 0) -> {
                    digitos.append(
                        paresPalabra.getValue(t).first()
                    )
                    digitos.append(
                        digitosPalabra.getValue(trasSiguiente)
                    )
                    k += 3
                }
                paresPalabra.containsKey(t) -> {
                    digitos.append(paresPalabra.getValue(t))
                    k++
                }
                digitosPalabra.containsKey(t) -> {
                    digitos.append(digitosPalabra.getValue(t))
                    k++
                }
                else -> break
            }
        }
        if (k > j) {
            // Aunque venga incompleto se aparta: lo dicho
            // como telefono no debe inventar productos.
            apartar(iTelefono, k)
            val crudo = digitos.toString()
            // El reconocedor a veces repite el telefono
            // pegado o traslapado: "44 4483 3074 44 83 30 74"
            // son 18 digitos, pero el numero es el primero
            // de 10 y lo demas es su cola repetida. Tambien
            // "4444833074 4444833074" duplicado completo.
            val sinRepetir = when {
                crudo.length == 20 &&
                    crudo.take(10) == crudo.drop(10) ->
                    crudo.take(10)
                crudo.length in 11..19 &&
                    crudo.take(10).endsWith(crudo.drop(10)) ->
                    crudo.take(10)
                crudo.length in 13..22 &&
                    crudo.startsWith("52") &&
                    crudo.drop(2).take(10)
                        .endsWith(crudo.drop(12)) ->
                    crudo.drop(2).take(10)
                else -> crudo
            }
            val candidato = when {
                sinRepetir.length == 10 -> sinRepetir
                sinRepetir.length == 12 &&
                    sinRepetir.startsWith("52") ->
                    sinRepetir.drop(2)
                sinRepetir.length in 7..9 -> sinRepetir
                else -> ""
            }
            if (candidato.isNotBlank()) {
                candidatosTelefono.add(candidato)
            }
            // Seguir despues de esta cola: si el reconocedor
            // la repite, tambien queda apartada.
            iTelefono = k
            continue
        }
        iTelefono++
    }

    telefono = candidatosTelefono.firstOrNull {
        it.length == 10
    } ?: candidatosTelefono.firstOrNull().orEmpty()

    // ---- Abono: "deja $100", "abona cien pesos",
    // "100 de abono", "anticipo de 200".
    var abonoCentavos = 0L
    val marcadoresAbono = setOf(
        "deja", "dejo", "dejaron", "abono", "abona",
        "abonan", "abonaron", "anticipo", "deposito",
        "deposita", "depositaron", "aporta", "aporto",
        "aportaron", "pago",
        "paga", "pagaron", "pagado"
    )
    var iAbono = 0
    while (iAbono < tokens.size) {
        if (tokens[iAbono] in marcadoresAbono) {
            var j = iAbono + 1
            if (tokens.getOrNull(j) == "de") j++
            if (tokens.getOrNull(j) == "$") j++
            val monto = numeroEnVoz(tokens, j)
            if (monto != null) {
                // Repeticiones se apartan igual; el valor es
                // el primero y nunca un monto absurdo.
                if (abonoCentavos == 0L &&
                    monto.first in 0.0..50000.0
                ) {
                    abonoCentavos = kotlin.math
                        .round(monto.first * 100).toLong()
                }
                var fin = j + monto.second
                if (tokens.getOrNull(fin) == "pesos" ||
                    tokens.getOrNull(fin) == "peso"
                ) fin++
                apartar(iAbono, fin)
            }
        }
        iAbono++
    }
    if (abonoCentavos == 0L) {
        // "$100 de abono" (monto antes del marcador).
        for (i in tokens.indices) {
            if (tokens[i] == "abono" || tokens[i] == "anticipo") {
                var j = i - 1
                if (tokens.getOrNull(j) == "de") j--
                // Buscar el inicio del numero hacia atras.
                var inicio = j
                while (inicio > 0 &&
                    (tokens[inicio - 1] in numerosVoz ||
                        tokens[inicio - 1] == "y" ||
                        tokens[inicio - 1].startsWith("$"))
                ) inicio--
                val monto = numeroEnVoz(tokens, inicio)
                if (monto != null && inicio + monto.second > j) {
                    abonoCentavos = kotlin.math
                        .round(monto.first * 100).toLong()
                    apartar(inicio, i + 1)
                    break
                }
            }
        }
    }

    // ---- Fecha: hoy, manana, pasado manana,
    // "el 24 de diciembre", "24/12", "el 24", dia semana.
    var fecha = hoy
    var fechaDicha = false
    fun fijarFecha(f: LocalDate, desde: Int, fin: Int) {
        // La cola repetida se aparta TODAS las veces; el
        // valor se queda con la primera fecha dicha.
        if (!fechaDicha) {
            fecha = f.toString()
            fechaDicha = true
        }
        apartar(desde, fin)
    }
    var iFecha = 0
    while (iFecha < tokens.size) {
        val t = tokens[iFecha]
        when {
            apartados[iFecha] -> iFecha++
            t == "dia" &&
                numeroEnVoz(tokens, iFecha + 1) != null &&
                (numeroEnVoz(tokens, iFecha + 1)?.first
                    ?: 0.0) in 1.0..31.0 &&
                (numeroEnVoz(tokens, iFecha + 1)?.first
                    ?: 0.0) % 1.0 == 0.0 -> {
                // "el dia 24" / "para el dia 24" sin mes.
                val diaNum3 =
                    numeroEnVoz(tokens, iFecha + 1)!!
                try {
                    var finDia = iFecha + 1 + diaNum3.second
                    // "el dia 24 de diciembre": el mes dicho
                    // manda y tambien queda apartado.
                    val mesDia = if (
                        tokens.getOrNull(finDia) == "de"
                    ) {
                        mesesVoz[tokens.getOrNull(finDia + 1)]
                    } else null
                    if (mesDia != null) finDia += 2
                    var f = LocalDate.of(
                        hoyFecha.year,
                        mesDia ?: hoyFecha.monthValue,
                        diaNum3.first.toInt()
                    )
                    if (f < hoyFecha) {
                        f = if (mesDia != null) {
                            f.plusYears(1)
                        } else f.plusMonths(1)
                    }
                    var desde = iFecha
                    while (desde > 0 &&
                        tokens[desde - 1] in
                        setOf("el", "para") &&
                        !apartados[desde - 1]
                    ) desde--
                    fijarFecha(f, desde, finDia)
                } catch (e: Exception) {
                    iFecha++
                }
            }
            t == "pasado" &&
                tokens.getOrNull(iFecha + 1) == "manana" ->
                fijarFecha(
                    hoyFecha.plusDays(2), iFecha, iFecha + 2
                )
            t == "manana" && tokens.getOrNull(iFecha - 1) != "la" &&
                tokens.getOrNull(iFecha - 1) != "de" ->
                fijarFecha(
                    hoyFecha.plusDays(1), iFecha, iFecha + 1
                )
            t == "hoy" ->
                fijarFecha(hoyFecha, iFecha, iFecha + 1)
            else -> {
                // "24 de diciembre" / "veinticuatro de diciembre"
                val diaNum = numeroEnVoz(tokens, iFecha)
                val trasDia = if (diaNum != null) {
                    iFecha + diaNum.second
                } else -1
                val mes = if (trasDia >= 0 &&
                    tokens.getOrNull(trasDia) == "de"
                ) tokens.getOrNull(trasDia + 1)?.let { mesesVoz[it] }
                else null
                if (diaNum != null && mes != null &&
                    diaNum.first in 1.0..31.0 &&
                    diaNum.first % 1.0 == 0.0
                ) {
                    var anio = hoyFecha.year
                    var fin = trasDia + 2
                    val anioDicho = tokens.getOrNull(fin)
                        ?.toIntOrNull()
                    if (anioDicho != null && anioDicho > 2000) {
                        anio = anioDicho
                        fin++
                    } else if (tokens.getOrNull(fin) == "de" &&
                        (tokens.getOrNull(fin + 1)
                            ?.toIntOrNull() ?: 0) > 2000
                    ) {
                        anio = tokens[fin + 1].toInt()
                        fin += 2
                    }
                    try {
                        var f = LocalDate.of(
                            anio, mes, diaNum.first.toInt()
                        )
                        if (anioDicho == null && f < hoyFecha) {
                            f = f.plusYears(1)
                        }
                        val desde = if (iFecha > 0 &&
                            tokens[iFecha - 1] == "el" &&
                            !apartados[iFecha - 1]
                        ) iFecha - 1 else iFecha
                        fijarFecha(f, desde, fin)
                    } catch (e: Exception) {
                        iFecha++
                    }
                } else if (t.matches(
                        Regex("^\\d{1,2}/\\d{1,2}(/\\d{2,4})?$")
                    ) &&
                    // Fraccion de cocina (38): 1/2, 3/4 con
                    // denominador 2/3/4/8 y numerador menor
                    // es cantidad, nunca fecha.
                    !(t.split("/").let { partes ->
                        val n = partes.getOrNull(0)
                            ?.toIntOrNull() ?: 99
                        val d = partes.getOrNull(1)
                            ?.toIntOrNull() ?: 0
                        d in setOf(2, 3, 4, 8) && n < d
                    }) &&
                    tokens.getOrNull(iFecha + 1) !in setOf(
                        "kg", "kilo", "kilos", "litro", "litros",
                        "pieza", "piezas", "manojo", "manojos"
                    )
                ) {
                    val partes = t.split("/")
                    val d = partes.getOrNull(0)?.toIntOrNull()
                    val m = partes.getOrNull(1)?.toIntOrNull()
                    if (d != null && m != null &&
                        d in 1..31 && m in 1..12
                    ) {
                        try {
                            var f = LocalDate.of(
                                hoyFecha.year, m, d
                            )
                            if (f < hoyFecha) f = f.plusYears(1)
                            fijarFecha(f, iFecha, iFecha + 1)
                        } catch (e: Exception) {
                            iFecha++
                        }
                    } else iFecha++
                } else if ((t == "el" || t == "para") &&
                    numeroEnVoz(tokens, iFecha + 1) != null &&
                    (numeroEnVoz(tokens, iFecha + 1)?.first
                        ?: 0.0) in 1.0..31.0 &&
                    tokens.getOrNull(
                        iFecha + 1 +
                            (numeroEnVoz(tokens, iFecha + 1)
                                ?.second ?: 1)
                    ) !in setOf(
                        "kg", "kilo", "kilos", "pieza",
                        "piezas", "litro", "litros", "am",
                        "pm", "pesos"
                    )
                ) {
                    // "para el 24" sin mes: este mes o el que
                    // sigue si ya paso.
                    val diaNum2 =
                        numeroEnVoz(tokens, iFecha + 1)!!
                    try {
                        var f = LocalDate.of(
                            hoyFecha.year, hoyFecha.monthValue,
                            diaNum2.first.toInt()
                        )
                        if (f < hoyFecha) f = f.plusMonths(1)
                        fijarFecha(
                            f, iFecha,
                            iFecha + 1 + diaNum2.second
                        )
                    } catch (e: Exception) {
                        iFecha++
                    }
                } else {
                    val diasSemana = mapOf(
                        "lunes" to java.time.DayOfWeek.MONDAY,
                        "martes" to java.time.DayOfWeek.TUESDAY,
                        "miercoles" to
                            java.time.DayOfWeek.WEDNESDAY,
                        "jueves" to java.time.DayOfWeek.THURSDAY,
                        "viernes" to java.time.DayOfWeek.FRIDAY,
                        "sabado" to java.time.DayOfWeek.SATURDAY,
                        "domingo" to java.time.DayOfWeek.SUNDAY
                    )
                    val diaSemana = diasSemana[t]
                    if (diaSemana != null &&
                        tokens.getOrNull(iFecha - 1) in
                        setOf("el", "este", "para")
                    ) {
                        var f = hoyFecha
                        while (f.dayOfWeek != diaSemana) {
                            f = f.plusDays(1)
                        }
                        fijarFecha(f, iFecha - 1, iFecha + 1)
                    } else iFecha++
                }
            }
        }
    }

    // ---- Hora: "a las 10 a.m", "a las cuatro y media de
    // la tarde", "4 pm", "mediodia".
    var hora = "12:00"
    var horaDicha = false
    fun fijarHora(h0: Int, min: Int, sufijo: String) {
        if (horaDicha) return
        var h = h0
        if ((sufijo.startsWith("pm") || sufijo.startsWith("p.m") || sufijo == "tarde" ||
                sufijo == "noche") && h in 1..11
        ) h += 12
        if ((sufijo == "am" || sufijo.startsWith("a.m")) && h == 12) h = 0
        if (h in 0..23 && min in 0..59) {
            hora = String.format(
                java.util.Locale.US, "%02d:%02d", h, min
            )
        }
    }
    var iHora = 0
    while (iHora < tokens.size) {
        val t = tokens[iHora]
        if (apartados[iHora]) {
            iHora++
            continue
        }
        if (t == "mediodia") {
            if (!horaDicha) hora = "12:00"
            apartar(iHora, iHora + 1)
            horaDicha = true
            iHora++
            continue
        }
        if (t == "medianoche") {
            if (!horaDicha) hora = "00:00"
            apartar(iHora, iHora + 1)
            horaDicha = true
            iHora++
            continue
        }
        val trasLas = (t == "a" &&
            (tokens.getOrNull(iHora + 1) == "las" ||
                tokens.getOrNull(iHora + 1) == "la"))
        val inicioNum = if (trasLas) iHora + 2 else iHora
        val numHora = numeroEnVoz(tokens, inicioNum)
        if (numHora != null && numHora.first in 1.0..23.0 &&
            numHora.first % 1.0 == 0.0
        ) {
            var j = inicioNum + numHora.second
            var min = 0
            // "10:30" ya viene como un token.
            val tokenHora = tokens[inicioNum]
            if (tokenHora.contains(":")) {
                val partes = tokenHora.split(":")
                val hh = partes.getOrNull(0)?.toIntOrNull()
                val mm = partes.getOrNull(1)?.toIntOrNull()
                if (hh != null && mm != null) {
                    var sufijo = ""
                    if (tokens.getOrNull(j) in
                        setOf("am", "pm", "a.m", "p.m", "a.m.", "p.m.")
                    ) {
                        sufijo = tokens[j]
                        j++
                    }
                    fijarHora(hh, mm, sufijo)
                    apartar(iHora, j)
                    horaDicha = true
                    iHora = j
                    continue
                }
            }
            if (tokens.getOrNull(j) == "y" &&
                tokens.getOrNull(j + 1) == "media"
            ) {
                min = 30
                j += 2
            } else if (tokens.getOrNull(j) == "y" &&
                tokens.getOrNull(j + 1) == "cuarto"
            ) {
                min = 15
                j += 2
            } else if (tokens.getOrNull(j) == "con" &&
                numeroEnVoz(tokens, j + 1) != null
            ) {
                val minNum = numeroEnVoz(tokens, j + 1)!!
                if (minNum.first in 0.0..59.0) {
                    min = minNum.first.toInt()
                    j += 1 + minNum.second
                }
            }
            var sufijo = ""
            when {
                tokens.getOrNull(j) in setOf("am", "pm", "a.m", "p.m", "a.m.", "p.m.") -> {
                    sufijo = tokens[j]
                    j++
                }
                tokens.getOrNull(j) == "de" &&
                    tokens.getOrNull(j + 1) == "la" &&
                    tokens.getOrNull(j + 2) in setOf(
                        "manana", "tarde", "noche"
                    ) -> {
                    sufijo = tokens[j + 2]
                    j += 3
                }
                tokens.getOrNull(j) == "de" &&
                    tokens.getOrNull(j + 1) == "la" &&
                    tokens.getOrNull(j + 2) == "madrugada" -> {
                    sufijo = "am"
                    j += 3
                }
            }
            // Sin "a las" solo cuenta si trae am/pm o
            // "de la tarde/manana": un numero suelto es
            // cantidad de producto, no hora.
            if (trasLas || sufijo.isNotEmpty()) {
                fijarHora(numHora.first.toInt(), min, sufijo)
                apartar(iHora, j)
                horaDicha = true
                iHora = j
                continue
            }
        }
        iHora++
    }

    // ---- Cliente: "para <nombre>" y se corta en deja,
    // abono, fecha, hora... "deja" NO es apellido.
    var cliente = ""
    val cortesCliente = setOf(
        "deja", "dejo", "dejaron", "abono", "abona",
        "anticipo", "pago", "paga", "hoy", "manana",
        "para", "a", "el", "con", "telefono", "celular",
        "recoge", "recoger", "entrega", "entregar",
        "llevar", "mostrador", "y", "e", "aporta",
        "aporto", "dia", "numero", "nombre"
    )
    val marcadoresCliente = listOf(
        listOf("a", "nombre", "de"),
        listOf("nombre", "de"),
        listOf("cliente", "es"),
        listOf("para")
    )
    for (i in tokens.indices) {
        if (apartados[i]) continue
        val marcadorCliente = marcadoresCliente
            .firstOrNull { seq ->
                i + seq.size <= tokens.size &&
                    tokens.subList(i, i + seq.size) == seq
            } ?: continue
        val inicioNombre = i + marcadorCliente.size
        val siguiente = tokens.getOrNull(inicioNombre)
            .orEmpty()
        if (siguiente in setOf(
                "el", "la", "llevar", "recoger", "hoy",
                "manana", "que", "las", "atole", "tamal",
                "tamales", "pozole", "corundas", "sopes",
                "tortillas", "masa", "hoja", "hojas",
                "numero", "dia", "telefono", "celular"
            ) || siguiente.isBlank() ||
            apartados.getOrElse(inicioNombre) { true }
        ) continue
        val partes = mutableListOf<Int>()
        var j = inicioNombre
        while (j < tokens.size && partes.size < 4 &&
            !apartados[j] && tokens[j] !in cortesCliente &&
            numeroEnVoz(tokens, j) == null
        ) {
            // "Maria de la Luz": de/la entre nombres si.
            if (tokens[j] == "de" || tokens[j] == "la" ||
                tokens[j] == "los" || tokens[j] == "las"
            ) {
                if (partes.isEmpty() ||
                    tokens.getOrNull(j + 1) in cortesCliente ||
                    tokens.getOrNull(j + 1) == null
                ) break
            }
            partes.add(j)
            j++
        }
        // Quitar de/la colgando al final.
        while (partes.isNotEmpty() &&
            tokens[partes.last()] in
            setOf("de", "la", "los", "las")
        ) partes.removeAt(partes.lastIndex)
        if (partes.isNotEmpty()) {
            if (cliente.isBlank()) {
            cliente = partes.mapIndexed { orden, idx ->
                val original = if (
                    originales.size == tokens.size
                ) originales[idx] else ""
                val base = if (original.isNotBlank() &&
                    normalizarVoz(original) == tokens[idx]
                ) original else tokens[idx]
                if (orden > 0 && tokens[idx] in
                    setOf("de", "la", "los", "las")
                ) {
                    tokens[idx]
                } else {
                    base.replaceFirstChar { it.uppercase() }
                }
            }.joinToString(" ")
            }
            apartar(i, partes.last() + 1)
        }
    }

    // ---- Productos por segmento: cada cantidad manda
    // sobre las palabras que siguen hasta la siguiente
    // cantidad o lo apartado. Nada se busca "en todo el
    // dictado": asi "hoja" no inventa tamales ni "masa"
    // inventa atole.
    val activos = productos.filter { it.activo }
    fun tokensProducto(p: Producto): Pair<List<String>, List<String>> {
        val nombre = normalizarVoz(p.nombre).split(" ")
            .filter { it.isNotBlank() && it != "de" }
            .map { raizVoz(it) }
        val variante = normalizarVoz(p.variante).split(" ")
            .filter {
                it.isNotBlank() && it != "de" && it != "para"
            }
            .map { raizVoz(it) }
            .filter { it !in nombre }
        return Pair(nombre, variante)
    }
    fun buscarProducto(
        segmento: List<String>,
        unidadDicha: String? = null,
        cantidadDicha: Double? = null
    ): Producto? {
        if (segmento.isEmpty()) return null
        val raicesSeg = segmento.map { raizVoz(it) }
        val conjunto = raicesSeg.toSet()
        // Alias de mostrador.
        val conAlias = conjunto.toMutableSet()
        if ("sal" in conjunto) conAlias.add("salada")
        if ("salada" in conjunto) conAlias.add("sal")
        if ("hoja" in conjunto) conAlias.add("hoja")
        // Masa rosa/verde/amarilla ES masa de dulce.
        // OJO: conjunto trae RAICES (verde -> verd,
        // rosada -> rosada, amarilla -> amarilla).
        val coloresMasa = setOf(
            "rosa", "rosada", "rosado", "verd",
            "amarilla", "amarillo"
        )
        if (conjunto.any { it in coloresMasa } &&
            "masa" in conjunto
        ) {
            conAlias.add("dulc")
            conAlias.add("masa")
        }
        // "Masa normal" es la masa sencilla, la de
        // tortillas; no la preparada salada ni otra cosa.
        if ("masa" in conjunto && "normal" in conjunto &&
            conjunto.none {
                it in coloresMasa || it == "dulc" ||
                    it == "sal" || it == "salada" ||
                    it == "corunda" || it == "atol" ||
                    it == "preparada"
            }
        ) {
            conAlias.add("tortilla")
        }
        val distintivas = setOf(
            "dulc", "salada", "sal", "atol", "harina",
            "maiz", "chico", "chica", "grand", "normal",
            "pozolero", "pozolera", "preparada", "hoja",
            "color", "corunda"
        )
        var mejor: Producto? = null
        var mejorPuntos = 0
        activos.forEach { p ->
            val (nombre, variante) = tokensProducto(p)
            if (nombre.isEmpty()) return@forEach
            val completo = (nombre + variante).toSet()
            val coincideNombre = nombre.count { it in conAlias }
            // Sin palabra SUSTANTIVA del nombre no se
            // inventa el producto: "con" y "normal" solos
            // no son Cebolla con rabo Normal.
            val genericasNombre = setOf(
                "con", "sin", "normal", "preparada",
                "para", "de", "la", "el"
            )
            val coincideSustantivo = nombre
                .filter { it !in genericasNombre }
                .count { it in conAlias }
            if (coincideNombre == 0 ||
                coincideSustantivo == 0
            ) return@forEach
            var puntos = coincideNombre * 6
            puntos += variante.count { it in conAlias } * 8
            // Frase completa del nombre, en orden.
            if (nombre.size > 1 &&
                raicesSeg.windowed(nombre.size)
                    .any { it == nombre }
            ) puntos += 14
            if (nombre.size == 1 && nombre.first() in conjunto) {
                puntos += 6
            }
            // Lo distintivo dicho manda: dulce no es salada,
            // sal no es dulce, hoja no es tamal.
            distintivas.forEach { d ->
                if (d in conAlias && d in completo) puntos += 12
                if (d in conAlias && d !in completo &&
                    d in setOf(
                        "dulc", "salada", "atol", "hoja",
                        "color", "corunda"
                    )
                ) puntos -= 14
                // Variante no dicha no se inventa: tortillas
                // a secas no son "de color", masa a secas no
                // es de corundas ni de atole.
                if (d in completo && d !in conAlias &&
                    d in setOf(
                        "dulc", "atol", "hoja", "color",
                        "corunda"
                    )
                ) puntos -= 10
            }
            // Si dijeron masa, el producto es de masa:
            // "masa normal" no se vuelve tortillas aunque
            // el alias apunte a masa para tortillas.
            if ("masa" in conjunto && "masa" !in completo) {
                puntos -= 24
            }
            // "Masa normal" sin decir preparada es la masa
            // sencilla, no la preparada salada Normal.
            if ("masa" in conjunto && "normal" in conjunto &&
                "preparada" in completo &&
                "preparada" !in conjunto
            ) {
                puntos -= 16
            }
            if (normalizarVoz(p.variante)
                    .split(" ").contains("normal")
            ) puntos += 5
            // La unidad dicha manda (37): frijol en litros
            // es el que se vende por litro (cocido), no el
            // de kilo (crudo); masa en kg, el de kg.
            if (unidadDicha != null) {
                val unidadProducto = if (
                    p.nombre.trim()
                        .equals("Sope normal", true)
                ) Unidad.PIEZA else p.unidad
                // Variantes por litro con precio (40):
                // "Frijol Cocido 1/2 litro" se vende por
                // pieza, no por litro; castigarla por su
                // unidad hacia que "frijol" en litros no
                // encontrara NINGUN producto y la linea
                // desaparecia del resumen.
                val mencionaLitro = completo.any {
                    it in setOf("litro", "litros", "l")
                } || normalizarVoz(p.variante).contains("/")
                if (unidadProducto == unidadDicha ||
                    (unidadDicha == Unidad.LITRO &&
                        mencionaLitro)
                ) {
                    puntos += 22
                } else {
                    puntos -= 22
                }
                // La variante del tamano dicho manda:
                // medio litro -> "1/2 litro" con precio,
                // no "1L en Traste" por pesar.
                if (cantidadDicha != null &&
                    unidadDicha == Unidad.LITRO
                ) {
                    val varNorm = normalizarVoz(p.variante)
                    val tamano = when {
                        varNorm.contains("1/2") -> 0.5
                        varNorm.contains("3/4") -> 0.75
                        varNorm.contains("1/4") -> 0.25
                        Regex("(^| )1( |litro|l|$)")
                            .containsMatchIn(varNorm) -> 1.0
                        else -> null
                    }
                    if (tamano != null &&
                        kotlin.math.abs(
                            tamano - cantidadDicha
                        ) < 0.01
                    ) {
                        puntos += 18
                    }
                }
            }
            // En traste/frito no se inventa: solo si lo
            // dijeron.
            listOf("traste", "frito", "frita").forEach { d ->
                if (d in completo && d !in conAlias) {
                    puntos -= 14
                }
            }
            // Nombre con palabras no dichas (Hojas DE TAMAL
            // cuando solo dijeron "tamales") resta un poco.
            puntos -= (nombre.size - coincideNombre) * 2
            if (puntos > mejorPuntos) {
                mejorPuntos = puntos
                mejor = p
            }
        }
        return if (mejorPuntos > 0) mejor else null
    }

    val lineas = mutableListOf<LineaVozPedido>()
    fun agregarLinea(
        producto: Producto,
        cantidad: Double,
        unidadDicha: String?
    ) {
        val unidadDefecto = if (
            producto.nombre.trim().equals("Sope normal", true)
        ) Unidad.PIEZA else producto.unidad
        // Litros dichos, variante por pieza con precio
        // (40): 0.5 litro de "1/2 litro" = 1 pieza a su
        // precio, no "por pesar" sin sumar al total.
        var cantidadFinal = cantidad
        var unidad = unidadDicha ?: unidadDefecto
        if (unidadDicha == Unidad.LITRO &&
            unidadDefecto == Unidad.PIEZA
        ) {
            val varNorm = normalizarVoz(producto.variante)
            val tamano = when {
                varNorm.contains("1/2") -> 0.5
                varNorm.contains("3/4") -> 0.75
                varNorm.contains("1/4") -> 0.25
                Regex("(^| )1( |litro|l|$)")
                    .containsMatchIn(varNorm) -> 1.0
                else -> null
            }
            if (tamano != null && tamano > 0) {
                val piezas = cantidad / tamano
                if (kotlin.math.abs(
                        piezas - kotlin.math.round(piezas)
                    ) < 0.01 && piezas >= 1.0
                ) {
                    cantidadFinal = kotlin.math.round(piezas)
                    unidad = Unidad.PIEZA
                }
            }
        }
        val idx = lineas.indexOfFirst {
            it.producto.id == producto.id && it.unidad == unidad
        }
        if (idx >= 0) {
            val ant = lineas[idx]
            val limite = if (unidad == Unidad.PIEZA) {
                2000.0
            } else 200.0
            // Una suma absurda no entra: se queda lo ya
            // dictado bien, nunca miles de kilos.
            if (ant.cantidad + cantidadFinal <= limite) {
                lineas[idx] = ant.copy(
                    cantidad = ant.cantidad + cantidadFinal
                )
            }
        } else {
            lineas.add(LineaVozPedido(producto, cantidadFinal, unidad))
        }
    }

    // Inicios de segmento = cantidades no apartadas.
    val inicios = mutableListOf<Pair<Int, CantidadVoz>>()
    var iSeg = 0
    while (iSeg < tokens.size) {
        if (!apartados[iSeg]) {
            val cant = cantidadEnVoz(tokens, iSeg)
            if (cant != null && cant.cantidad > 0) {
                inicios.add(Pair(iSeg, cant))
                iSeg += cant.consumidos
                continue
            }
        }
        iSeg++
    }
    val notasColor = mutableListOf<String>()
    inicios.forEachIndexed { orden, (inicio, cant) ->
        val finSegmento = if (orden + 1 < inicios.size) {
            inicios[orden + 1].first
        } else tokens.size
        var desde = inicio + cant.consumidos
        // Saltar "de" entre cantidad y producto.
        while (desde < finSegmento &&
            tokens[desde] in setOf("de", "del")
        ) desde++
        // Metadata nunca es producto, aunque una cola
        // repetida se escape de lo apartado.
        val metadataSegmento = setOf(
            "con", "numero", "telefono", "celular",
            "whatsapp", "para", "el", "la", "los", "las",
            "de", "del", "dia", "am", "pm", "a.m", "p.m",
            "a", "nombre", "cliente", "hoy", "manana",
            "recoge", "recoger", "mostrador"
        ) + mesesVoz.keys
        val segmento = (desde until finSegmento)
            .filter { !apartados[it] }
            .map { tokens[it] }
            .filter { it !in metadataSegmento }
            .dropLastWhile { it == "y" || it == "e" }
        // Orden al reves: "masa de dulce kilo y medio" o
        // correccion "masa 1 kg y frijol cocido medio
        // litro": si tras la cantidad sigue "y <otro>", la
        // cantidad es del producto dicho ANTES, no del que
        // sigue. Solo ese tramo anterior aporta el color;
        // nunca se mira el segmento de otro producto, asi
        // una masa amarilla no hereda un "rosa" anterior.
        val antes = (maxOf(0, inicio - 4) until inicio)
            .filter { !apartados[it] }
            .map { tokens[it] }
            .dropWhile { it == "y" || it == "e" }
        val sigueOtro = (desde until finSegmento)
            .firstOrNull { !apartados[it] }
            ?.let { tokens[it] } in setOf("y", "e")
        val productoAntes = if (sigueOtro) {
            buscarProducto(antes, cant.unidad, cant.cantidad)
        } else {
            null
        }
        var producto = productoAntes
            ?: buscarProducto(segmento, cant.unidad, cant.cantidad)
        val productoAlReves = productoAntes != null ||
            producto == null
        if (producto == null) {
            producto = buscarProducto(antes, cant.unidad, cant.cantidad)
        }
        // Cantidad absurda (digitos de telefono vueltos
        // cantidad) se bloquea: no se anota ni se recorta
        // a un numero inventado.
        val limiteCantidad = if (
            cant.unidad == Unidad.PIEZA
        ) 2000.0 else 200.0
        if (producto != null &&
            cant.cantidad <= limiteCantidad
        ) {
            agregarLinea(producto, cant.cantidad, cant.unidad)
            // Color de la masa de dulce -> nota del pedido.
            // Solo el color dicho en ESTE segmento.
            val tokensColor = if (productoAlReves) antes
            else segmento
            val color = tokensColor.firstNotNullOfOrNull { tok ->
                when (tok) {
                    "rosa", "rosada", "rosado" -> "rosa"
                    "verde" -> "verde"
                    "amarilla", "amarillo" -> "amarilla"
                    else -> null
                }
            }
            val esMasaDulce = normalizarVoz(
                producto.nombre + " " + producto.variante
            ).contains("dulce")
            if (color != null && esMasaDulce) {
                val cantTxt = if (
                    cant.cantidad % 1.0 == 0.0
                ) {
                    cant.cantidad.toInt().toString()
                } else {
                    cant.cantidad.toString()
                        .trimEnd('0').trimEnd('.')
                }
                val unidadTxt = when (cant.unidad) {
                    Unidad.KG -> "kg"
                    Unidad.LITRO -> "litros"
                    Unidad.PIEZA -> "piezas"
                    else -> ""
                }
                notasColor.add(
                    "Masa de dulce $color: $cantTxt" +
                        if (unidadTxt.isNotBlank()) {
                            " $unidadTxt"
                        } else ""
                )
            }
        }
    }
    if (lineas.isEmpty()) {
        // Sin cantidades dichas: solo frase exacta de un
        // producto, cantidad 1, sin inventar.
        val resto = tokens.indices
            .filter { !apartados[it] }
            .map { tokens[it] }
        val producto = buscarProducto(resto)
        if (producto != null) agregarLinea(producto, 1.0, null)
    }

    return PedidoVoz(
        cliente, fecha, hora, lineas, dicho.trim(),
        abonoCentavos,
        nota = notasColor.distinct().joinToString("; "),
        telefono = telefono
    )
}

// Tarea dictada (compilacion 21): acomoda TODO en su box.
// "Miriam hacer manana el almuerzo a las 9 de la manana" ->
// tarea "Hacer almuerzo", asignada Myriam (Miriam es como
// el reconocedor oye Myriam), fecha manana, hora 09:00.
// La hora se aparta ANTES que la fecha: el "manana" de
// "9 de la manana" es la manana del dia, no el dia
// siguiente; el otro "manana" si es el dia siguiente.
fun interpretarTareaVoz(
    dicho: String,
    empleados: List<Usuario>,
    plantillas: List<String>,
    hoy: String
): TareaVoz {
    val texto = normalizarVoz(dicho)
    val tokens = texto.split(" ").filter { it.isNotBlank() }
    // Tokens ya explicados (hora, fecha, momento, nombre):
    // no vuelven al titulo de la tarea.
    val apartados = BooleanArray(tokens.size)
    fun apartar(desde: Int, hasta: Int) {
        for (k in desde until hasta) {
            if (k in tokens.indices) apartados[k] = true
        }
    }
    fun en(k: Int): String = tokens.getOrNull(k).orEmpty()

    // ---- Hora: "a las 9 de la manana", "a las nueve",
    // "4 y media de la tarde", "9 am", "mediodia".
    var hora = ""
    fun fijarHora(h0: Int, min: Int, sufijo: String) {
        if (hora.isNotBlank()) return
        var h = h0
        if ((sufijo.startsWith("pm") ||
                sufijo.startsWith("p.m") ||
                sufijo == "tarde" || sufijo == "noche") &&
            h in 1..11
        ) h += 12
        if ((sufijo == "am" || sufijo.startsWith("a.m")) &&
            h == 12
        ) h = 0
        if (h in 0..23 && min in 0..59) {
            hora = String.format(
                java.util.Locale.US, "%02d:%02d", h, min
            )
        }
    }
    var iHora = 0
    while (iHora < tokens.size) {
        val t = tokens[iHora]
        if (apartados[iHora]) {
            iHora++
            continue
        }
        if (t == "mediodia" || t == "medianoche") {
            if (hora.isBlank()) {
                hora = if (t == "mediodia") "12:00" else "00:00"
            }
            apartar(iHora, iHora + 1)
            iHora++
            continue
        }
        val trasLas = t == "a" &&
            (en(iHora + 1) == "las" || en(iHora + 1) == "la")
        val inicioNum = if (trasLas) iHora + 2 else iHora
        val numHora = numeroEnVoz(tokens, inicioNum)
        if (numHora != null && numHora.first in 1.0..23.0 &&
            numHora.first % 1.0 == 0.0
        ) {
            var j = inicioNum + numHora.second
            var min = 0
            val tokenHora = en(inicioNum)
            if (tokenHora.contains(":")) {
                val partes = tokenHora.split(":")
                val hh = partes.getOrNull(0)?.toIntOrNull()
                val mm = partes.getOrNull(1)?.toIntOrNull()
                if (hh != null && mm != null) {
                    var sufijo = ""
                    if (en(j) in setOf(
                            "am", "pm", "a.m", "p.m",
                            "a.m.", "p.m."
                        )
                    ) {
                        sufijo = en(j)
                        j++
                    }
                    fijarHora(hh, mm, sufijo)
                    apartar(iHora, j)
                    iHora = j
                    continue
                }
            }
            if (en(j) == "y" && en(j + 1) == "media") {
                min = 30
                j += 2
            } else if (en(j) == "y" && en(j + 1) == "cuarto") {
                min = 15
                j += 2
            } else if ((en(j) == "con" || en(j) == "y") &&
                numeroEnVoz(tokens, j + 1) != null
            ) {
                val minNum = numeroEnVoz(tokens, j + 1)!!
                if (minNum.first in 5.0..59.0 &&
                    minNum.first % 1.0 == 0.0
                ) {
                    min = minNum.first.toInt()
                    j += 1 + minNum.second
                }
            }
            var sufijo = ""
            when {
                en(j) in setOf(
                    "am", "pm", "a.m", "p.m", "a.m.", "p.m."
                ) -> {
                    sufijo = en(j)
                    j++
                }
                (en(j) == "de" || en(j) == "en") &&
                    en(j + 1) == "la" &&
                    en(j + 2) in setOf(
                        "manana", "tarde", "noche"
                    ) -> {
                    sufijo = en(j + 2)
                    j += 3
                }
                (en(j) == "de" || en(j) == "en") &&
                    en(j + 1) == "la" &&
                    en(j + 2) == "madrugada" -> {
                    sufijo = "am"
                    j += 3
                }
            }
            // Sin "a las" solo cuenta con am/pm o "de la
            // manana/tarde": un numero suelto no es hora.
            if (trasLas || sufijo.isNotEmpty()) {
                fijarHora(numHora.first.toInt(), min, sufijo)
                apartar(iHora, j)
                iHora = j
                continue
            }
        }
        iHora++
    }

    // ---- Fecha: hoy, manana, pasado manana, "el 24",
    // "24 de diciembre", "el jueves". El "manana" de la
    // hora ya quedo apartado arriba.
    val hoyFecha = try {
        LocalDate.parse(hoy)
    } catch (e: Exception) {
        LocalDate.now()
    }
    var fecha = hoy
    var fechaDicha = false
    fun fijarFecha(f: LocalDate, desde: Int, hasta: Int) {
        if (!fechaDicha) {
            fecha = f.toString()
            fechaDicha = true
        }
        apartar(desde, hasta)
    }
    var iFecha = 0
    while (iFecha < tokens.size) {
        val t = tokens[iFecha]
        when {
            apartados[iFecha] -> iFecha++
            t == "pasado" && en(iFecha + 1) == "manana" &&
                !apartados[iFecha + 1] -> fijarFecha(
                hoyFecha.plusDays(2), iFecha, iFecha + 2
            )
            t == "manana" -> fijarFecha(
                hoyFecha.plusDays(1), iFecha, iFecha + 1
            )
            t == "hoy" -> fijarFecha(
                hoyFecha, iFecha, iFecha + 1
            )
            else -> {
                var consumio = false
                // "el dia 24 (de diciembre)" / "dia 24"
                if (t == "dia" &&
                    numeroEnVoz(tokens, iFecha + 1) != null
                ) {
                    val diaNum = numeroEnVoz(tokens, iFecha + 1)!!
                    if (diaNum.first in 1.0..31.0 &&
                        diaNum.first % 1.0 == 0.0
                    ) {
                        var fin = iFecha + 1 + diaNum.second
                        val mes = if (en(fin) == "de") {
                            mesesVoz[en(fin + 1)]
                        } else null
                        if (mes != null) fin += 2
                        try {
                            var f = LocalDate.of(
                                hoyFecha.year,
                                mes ?: hoyFecha.monthValue,
                                diaNum.first.toInt()
                            )
                            if (f < hoyFecha) {
                                f = if (mes != null) {
                                    f.plusYears(1)
                                } else f.plusMonths(1)
                            }
                            var desde = iFecha
                            while (desde > 0 &&
                                en(desde - 1) in
                                setOf("el", "para") &&
                                !apartados[desde - 1]
                            ) desde--
                            fijarFecha(f, desde, fin)
                            consumio = true
                        } catch (e: Exception) {
                            // Dia imposible: no se inventa.
                        }
                    }
                }
                // "24 de diciembre"
                if (!consumio) {
                    val diaNum = numeroEnVoz(tokens, iFecha)
                    val trasDia = if (diaNum != null) {
                        iFecha + diaNum.second
                    } else -1
                    val mes = if (trasDia >= 0 &&
                        en(trasDia) == "de"
                    ) mesesVoz[en(trasDia + 1)] else null
                    if (diaNum != null && mes != null &&
                        diaNum.first in 1.0..31.0 &&
                        diaNum.first % 1.0 == 0.0
                    ) {
                        try {
                            var f = LocalDate.of(
                                hoyFecha.year, mes,
                                diaNum.first.toInt()
                            )
                            if (f < hoyFecha) f = f.plusYears(1)
                            val desde = if (iFecha > 0 &&
                                en(iFecha - 1) == "el" &&
                                !apartados[iFecha - 1]
                            ) iFecha - 1 else iFecha
                            fijarFecha(f, desde, trasDia + 2)
                            consumio = true
                        } catch (e: Exception) {
                            // Dia imposible: no se inventa.
                        }
                    }
                }
                // "para el 24" / "el 24" sin mes
                if (!consumio &&
                    (t == "el" || t == "para") &&
                    numeroEnVoz(tokens, iFecha + 1) != null
                ) {
                    val diaNum = numeroEnVoz(tokens, iFecha + 1)!!
                    val despues = en(
                        iFecha + 1 + diaNum.second
                    )
                    if (diaNum.first in 1.0..31.0 &&
                        diaNum.first % 1.0 == 0.0 &&
                        despues !in setOf(
                            "am", "pm", "a.m", "p.m", "kg",
                            "kilo", "kilos", "pesos"
                        )
                    ) {
                        try {
                            var f = LocalDate.of(
                                hoyFecha.year,
                                hoyFecha.monthValue,
                                diaNum.first.toInt()
                            )
                            if (f < hoyFecha) {
                                f = f.plusMonths(1)
                            }
                            fijarFecha(
                                f, iFecha,
                                iFecha + 1 + diaNum.second
                            )
                            consumio = true
                        } catch (e: Exception) {
                            // Dia imposible: no se inventa.
                        }
                    }
                }
                // "el jueves"
                if (!consumio) {
                    val diasSemana = mapOf(
                        "lunes" to java.time.DayOfWeek.MONDAY,
                        "martes" to java.time.DayOfWeek.TUESDAY,
                        "miercoles" to
                            java.time.DayOfWeek.WEDNESDAY,
                        "jueves" to java.time.DayOfWeek.THURSDAY,
                        "viernes" to java.time.DayOfWeek.FRIDAY,
                        "sabado" to java.time.DayOfWeek.SATURDAY,
                        "domingo" to java.time.DayOfWeek.SUNDAY
                    )
                    val diaSemana = diasSemana[t]
                    if (diaSemana != null && iFecha > 0 &&
                        en(iFecha - 1) in
                        setOf("el", "este", "para") &&
                        !apartados[iFecha - 1]
                    ) {
                        var f = hoyFecha
                        while (f.dayOfWeek != diaSemana) {
                            f = f.plusDays(1)
                        }
                        fijarFecha(f, iFecha - 1, iFecha + 1)
                        consumio = true
                    }
                }
                if (!consumio) iFecha++
            }
        }
    }

    // ---- Momento: hora dicha manda; si no, final del
    // turno o durante todo el dia.
    var esFinTurno = false
    val frasesFin = listOf(
        listOf("al", "final", "del", "turno"),
        listOf("fin", "del", "turno"),
        listOf("al", "terminar", "el", "turno"),
        listOf("al", "final")
    )
    val frasesTodoDia = listOf(
        listOf("durante", "todo", "el", "dia"),
        listOf("todo", "el", "dia"),
        listOf("durante", "el", "dia")
    )
    fun apartarFrases(frases: List<List<String>>): Boolean {
        var hallo = false
        for (frase in frases) {
            var i = 0
            while (i + frase.size <= tokens.size) {
                val coincide = frase.indices.all { k ->
                    tokens[i + k] == frase[k] &&
                        !apartados[i + k]
                }
                if (coincide) {
                    apartar(i, i + frase.size)
                    hallo = true
                    i += frase.size
                } else i++
            }
        }
        return hallo
    }
    if (apartarFrases(frasesFin)) esFinTurno = true
    apartarFrases(frasesTodoDia)
    val momento = when {
        hora.isNotBlank() -> MomentoTarea.HORA
        esFinTurno -> MomentoTarea.FIN_TURNO
        else -> MomentoTarea.TODO_DIA
    }

    // ---- Quien: nombre, usuario y como el reconocedor
    // oye al equipo (Miriam = Myriam, Vini = Viny...).
    // El nombre exacto manda sobre cualquier alias.
    val aliasPorNombre = mapOf(
        "myriam" to listOf(
            "miriam", "myrian", "mirian", "mariam"
        ),
        "marigu" to listOf(
            "mari", "maria guadalupe", "guadalupe"
        ),
        "viny" to listOf("vini", "vinny", "biny"),
        "osiris" to listOf("ociris", "osiri"),
        "manuel" to listOf("manolo"),
        "fabiola" to listOf("fabi"),
        "cristobal" to listOf("cristo"),
        "abraham" to listOf("abraan", "abran"),
        "eliza" to listOf("elisa"),
        "edilma" to listOf("edima", "edilna"),
        "luz" to listOf("lucy", "luci"),
        "mary" to listOf(
            "maricruz", "marycruz", "maria cruz"
        ),
        "mary cruz" to listOf(
            "maricruz", "marycruz", "maria cruz"
        ),
        "administrador" to listOf("admin")
    )
    fun buscarFrase(
        frase: String,
        reclamados: Set<Int>
    ): List<Int> {
        val partes = frase.split(" ")
            .filter { it.isNotBlank() }
        if (partes.isEmpty()) return emptyList()
        var i = 0
        while (i + partes.size <= tokens.size) {
            val coincide = partes.indices.all { k ->
                tokens[i + k] == partes[k] &&
                    !apartados[i + k] &&
                    (i + k) !in reclamados
            }
            if (coincide) {
                return (i until i + partes.size).toList()
            }
            i++
        }
        return emptyList()
    }
    val indicesPorEmpleado = mutableMapOf<String, List<Int>>()
    val reclamados = mutableSetOf<Int>()
    // 1) Nombre o usuario exactos (cualquier parte del
    // nombre: "Cruz" tambien es Mary Cruz).
    for (emp in empleados) {
        val candidatos = mutableListOf<String>()
        val nombreNorm = normalizarVoz(emp.nombre)
        if (nombreNorm.isNotBlank()) {
            candidatos.add(nombreNorm)
            candidatos.addAll(
                nombreNorm.split(" ")
                    .filter { it.length >= 3 }
            )
        }
        val usuarioNorm = normalizarVoz(emp.usuario)
        if (usuarioNorm.isNotBlank()) {
            candidatos.add(usuarioNorm)
        }
        for (cand in candidatos.distinct()) {
            val indices = buscarFrase(cand, reclamados)
            if (indices.isNotEmpty()) {
                indicesPorEmpleado[emp.usuario] = indices
                reclamados.addAll(indices)
                break
            }
        }
    }
    // 2) Alias del equipo para quien aun no aparecio.
    for (emp in empleados) {
        if (emp.usuario in indicesPorEmpleado) continue
        val nombreNorm = normalizarVoz(emp.nombre)
        val primero = nombreNorm.split(" ")
            .firstOrNull().orEmpty()
        val alias = (aliasPorNombre[nombreNorm].orEmpty() +
            aliasPorNombre[primero].orEmpty() +
            aliasPorNombre[normalizarVoz(emp.usuario)]
                .orEmpty()).distinct()
        for (cand in alias) {
            val indices = buscarFrase(cand, reclamados)
            if (indices.isNotEmpty()) {
                indicesPorEmpleado[emp.usuario] = indices
                reclamados.addAll(indices)
                break
            }
        }
    }
    // 3) Una letra de diferencia (como oye el
    // reconocedor), solo nombres largos y palabras que
    // no son de la tarea.
    fun distancia(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 1) {
            return 2
        }
        var i = 0
        var j = 0
        var dif = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) {
                i++
                j++
            } else {
                dif++
                if (dif > 1) return dif
                when {
                    a.length > b.length -> i++
                    b.length > a.length -> j++
                    else -> {
                        i++
                        j++
                    }
                }
            }
        }
        if (i < a.length || j < b.length) dif++
        return dif
    }
    val noEsNombre = setOf(
        "hacer", "lavar", "barrer", "limpiar", "llevar",
        "picar", "despachar", "acomodar", "entregar",
        "almuerzo", "comida", "cena", "masa", "tortilla",
        "tortillas", "pozole", "mostrador", "pedido",
        "pedidos", "cubeta", "cubetas", "trastes",
        "cocina", "verdura", "manana", "tarde", "noche",
        "turno", "final", "durante", "favor", "necesito",
        "quiero", "tiene", "debe", "favor", "gracias"
    )
    for (emp in empleados) {
        if (emp.usuario in indicesPorEmpleado) continue
        val primero = normalizarVoz(emp.nombre)
            .split(" ").firstOrNull().orEmpty()
        if (primero.length < 5) continue
        val indice = tokens.indices.firstOrNull { k ->
            !apartados[k] && k !in reclamados &&
                tokens[k].length >= 4 &&
                tokens[k] !in noEsNombre &&
                distancia(tokens[k], primero) <= 1
        }
        if (indice != null) {
            indicesPorEmpleado[emp.usuario] = listOf(indice)
            reclamados.add(indice)
        }
    }
    val asignados = empleados.filter {
        it.usuario in indicesPorEmpleado
    }
    reclamados.forEach { apartados[it] = true }

    // ---- Titulo limpio: plantilla conocida si se dijo,
    // si no el dictado sin nombre/fecha/hora/momento ni
    // relleno ("Hacer almuerzo", no toda la frase).
    val raicesLibres = tokens.indices
        .filter { !apartados[it] }
        .map { raizVoz(tokens[it]) }
    val plantilla = plantillas.maxByOrNull { p ->
        normalizarVoz(p).split(" ")
            .filter { it.length > 3 }
            .count { raizVoz(it) in raicesLibres }
    }?.takeIf { p ->
        val claves = normalizarVoz(p).split(" ")
            .filter { it.length > 3 }
        claves.isNotEmpty() &&
            claves.count { raizVoz(it) in raicesLibres } >=
            minOf(2, claves.size)
    }
    val titulo = plantilla ?: run {
        val quitar = setOf(
            "el", "la", "los", "las", "un", "una", "unos",
            "unas", "que", "por", "favor", "necesito",
            "quiero", "hay", "tiene", "tienen", "debe",
            "deben", "toca", "le", "les", "se", "me",
            "para", "y", "e", "o", "hoy", "manana"
        )
        val palabras = tokens.indices
            .filter { !apartados[it] }
            .map { tokens[it] }
            .filter { it !in quitar }
            .dropWhile { it == "a" || it == "de" }
            .dropLastWhile {
                it == "a" || it == "de" ||
                    it == "del" || it == "al"
            }
        val limpio = palabras.joinToString(" ").trim()
        if (limpio.isBlank()) ""
        else limpio.replaceFirstChar { it.uppercase() }
    }

    return TareaVoz(
        titulo, asignados, momento, fecha,
        dicho.trim(), hora
    )
}
