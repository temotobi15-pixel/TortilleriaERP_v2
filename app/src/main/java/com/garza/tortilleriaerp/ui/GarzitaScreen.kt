package com.garza.tortilleriaerp.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.EstadoPedido
import com.garza.tortilleriaerp.data.Pedido
import com.garza.tortilleriaerp.data.Producto
import com.garza.tortilleriaerp.data.Ticket
import com.garza.tortilleriaerp.data.Unidad
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.garzitaConteoTema
import com.garza.tortilleriaerp.data.garzitaGuardarFrase
import com.garza.tortilleriaerp.data.programarSubidaGarzita
import com.garza.tortilleriaerp.data.sincronizarCatalogo
import com.garza.tortilleriaerp.util.horaAmPm
import com.garza.tortilleriaerp.util.hoyFechaDia
import com.garza.tortilleriaerp.util.pesos
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/*
 * Garzita (34, global en 35): chat simple. Responde desde
 * la BD de este aparato: precios del catalogo, pedidos de
 * hoy/manana y tickets por cobrar.
 *
 * Aprende dos cosas, GLOBALES entre aparatos (cache en
 * SharedPreferences + tabla garzita_aprendido en Supabase,
 * ver Sincronizacion.kt; sin red responde con lo local y
 * lo pendiente sube solo):
 * 1) Frases que le ensenan: "aprende: pregunta = respuesta".
 *    Luego reconoce la pregunta aunque cambien acentos o
 *    mayusculas. Tambien alias de producto:
 *    "aprende alias: la normal = tortilla normal".
 * 2) Patrones de uso: cuenta que temas preguntan mas y
 *    pone esos botones de sugerencia primero.
 *
 * No inventa: si no sabe, lo dice y pide que le ensenen.
 */

private data class MensajeGarzita(val texto: String, val mio: Boolean)

private fun normalizarGarzita(texto: String): String {
    val sinAcentos = Normalizer.normalize(
        texto.lowercase(Locale.US), Normalizer.Form.NFD
    ).replace(Regex("\\p{Mn}+"), "")
    return sinAcentos.replace(Regex("[^a-z0-9 ]"), " ")
        .replace(Regex("\\s+"), " ").trim()
}

private fun fechaMasDias(dias: Int): String {
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_YEAR, dias)
    return SimpleDateFormat("yyyy-MM-dd", Locale.US)
        .format(cal.time)
}

private fun unidadTexto(unidad: String): String = when (unidad) {
    Unidad.KG -> "kg"
    Unidad.PIEZA -> "pieza"
    Unidad.LITRO -> "litro"
    else -> unidad.lowercase(Locale.US)
}

@Composable
fun GarzitaScreen(
    db: AppDatabase,
    usuario: Usuario,
    onVolver: () -> Unit
) {
    val contexto = LocalContext.current
    val prefs = remember {
        contexto.getSharedPreferences(
            "garzita", Context.MODE_PRIVATE
        )
    }
    val productos by db.productoDao().activosTodos()
        .collectAsState(initial = emptyList())
    val hoy = remember { hoyFechaDia() }
    val pedidos by db.pedidoDao().desdeFecha(hoy)
        .collectAsState(initial = emptyList())
    val porCobrar by db.ticketDao().porCobrar()
        .collectAsState(initial = emptyList())

    // Al abrir, bajar lo que Garzita aprendio en otros
    // aparatos (y subir lo pendiente de este).
    LaunchedEffect(Unit) { sincronizarCatalogo(db) }
    val mensajes = remember {
        mutableStateListOf(
            MensajeGarzita(
                "Hola, ${usuario.nombre}. Soy Garzita. " +
                    "Preguntame precios, pedidos de hoy " +
                    "o cuanto hay por cobrar. Tambien " +
                    "puedes ensenarme: aprende: " +
                    "pregunta = respuesta",
                mio = false
            )
        )
    }
    var texto by remember { mutableStateOf("") }
    val estadoLista = rememberLazyListState()
    LaunchedEffect(mensajes.size) {
        if (mensajes.isNotEmpty()) {
            estadoLista.animateScrollToItem(mensajes.size - 1)
        }
    }

    fun frasesAprendidas(): Map<String, String> {
        val guardadas = prefs.getStringSet("frases", emptySet())
            ?: emptySet()
        return guardadas.mapNotNull { linea ->
            val partes = linea.split("\u001F", limit = 2)
            if (partes.size == 2) partes[0] to partes[1]
            else null
        }.toMap()
    }

    fun guardarFrase(clave: String, respuesta: String) {
        garzitaGuardarFrase(contexto, clave, respuesta)
        programarSubidaGarzita(db)
    }

    fun olvidarFrase(clave: String) {
        garzitaGuardarFrase(contexto, clave, "", activo = false)
        programarSubidaGarzita(db)
    }

    fun contarTema(tema: String) {
        val clave = "tema_" + tema
        prefs.edit()
            .putInt(clave, prefs.getInt(clave, 0) + 1)
            .apply()
        programarSubidaGarzita(db)
    }

    fun responder(preguntaCruda: String): String {
        val pregunta = preguntaCruda.trim()
        val norm = normalizarGarzita(pregunta)

        // Olvidar frase/alias en TODOS los aparatos.
        if (norm.startsWith("olvida")) {
            val resto = pregunta.substringAfter(":", "")
                .trim()
            if (resto.isBlank()) {
                return "Olvidar asi: olvida: la pregunta " +
                    "que me ensenaron"
            }
            val clave = normalizarGarzita(resto)
            val existe = frasesAprendidas().keys.any {
                it == clave || it == "alias:" + clave
            }
            olvidarFrase(clave)
            olvidarFrase("alias:" + clave)
            return if (existe) {
                "Olvidado en todos los aparatos: \"" +
                    resto + "\""
            } else {
                "No tenia aprendido \"" + resto +
                    "\", pero queda olvidado igual."
            }
        }

        // Ensenar frase o alias.
        if (norm.startsWith("aprende")) {
            val resto = pregunta.substringAfter(":", "")
                .trim()
            val partes = resto.split("=", limit = 2)
            if (partes.size == 2 &&
                partes[0].isNotBlank() &&
                partes[1].isNotBlank()
            ) {
                val esAlias = norm.startsWith("aprende alias")
                val clave = (if (esAlias) "alias:" else "") +
                    normalizarGarzita(
                        partes[0].removePrefix("alias")
                    )
                guardarFrase(clave, partes[1].trim())
                return if (esAlias) {
                    "Aprendido para todos los aparatos: " +
                        "cuando digas \"" +
                        partes[0].trim() + "\" buscare \"" +
                        partes[1].trim() + "\"."
                } else {
                    "Aprendido para todos los aparatos. " +
                        "Cuando me preguntes \"" +
                        partes[0].trim() + "\" respondere: " +
                        partes[1].trim()
                }
            }
            return "Ensenarme asi: aprende: pregunta = " +
                "respuesta. Ejemplo: aprende: a que hora " +
                "abrimos = a las 6:30"
        }

        // Frases aprendidas: coincidencia exacta o contenida.
        val aprendidas = frasesAprendidas()
        aprendidas[norm]?.let { return it }
        for ((clave, respuesta) in aprendidas) {
            if (!clave.startsWith("alias:") &&
                clave.length >= 4 &&
                (norm.contains(clave) || clave.contains(norm))
            ) {
                return respuesta
            }
        }

        if (norm in listOf(
                "hola", "buenas", "buenos dias",
                "buenas tardes", "que onda"
            )
        ) {
            return "Hola. ¿Que necesitas: un precio, " +
                "los pedidos de hoy o lo por cobrar?"
        }
        if (norm.contains("gracias")) {
            return "De nada. Aqui sigo."
        }
        if (norm.contains("ayuda") ||
            norm.contains("que sabes") ||
            norm.contains("que puedes")
        ) {
            return "Se responder, con datos de este " +
                "aparato:\n• Precios: \"precio de la masa\"\n" +
                "• Pedidos: \"pedidos de hoy\", \"pedidos " +
                "listos\", \"pedido de Karla\"\n" +
                "• Por cobrar: \"cuanto hay por cobrar\"\n" +
                "Y aprendo frases para todos los " +
                "aparatos: aprende: pregunta = respuesta; " +
                "olvida: pregunta"
        }

        // Por cobrar.
        if (norm.contains("por cobrar") ||
            norm.contains("deben") ||
            norm.contains("adeudo")
        ) {
            contarTema("porcobrar")
            return respuestaPorCobrar(porCobrar)
        }

        // Pedidos.
        if (norm.contains("pedido")) {
            contarTema("pedidos")
            val fecha = if (norm.contains("manana")) {
                fechaMasDias(1)
            } else {
                hoy
            }
            val delDia = pedidos.filter {
                it.fechaRecogida == fecha &&
                    it.estado != EstadoPedido.CANCELADO
            }
            val filtrados = when {
                norm.contains("listo") -> delDia.filter {
                    it.estado == EstadoPedido.LISTO
                }
                norm.contains("pendiente") -> delDia.filter {
                    it.estado == EstadoPedido.PENDIENTE
                }
                norm.contains("entregado") -> delDia.filter {
                    it.estado == EstadoPedido.ENTREGADO
                }
                else -> delDia.filter {
                    it.estado == EstadoPedido.PENDIENTE ||
                        it.estado == EstadoPedido.LISTO
                }
            }
            // "pedido de <nombre>": busca por cliente.
            val nombreBuscado = norm.substringAfter(
                "pedido de ", ""
            ).trim()
            if (nombreBuscado.isNotBlank() &&
                nombreBuscado !in listOf("hoy", "manana")
            ) {
                val deCliente = pedidos.filter {
                    it.estado != EstadoPedido.CANCELADO &&
                        normalizarGarzita(it.cliente)
                            .contains(nombreBuscado)
                }
                if (deCliente.isEmpty()) {
                    return "No tengo pedidos de \"" +
                        nombreBuscado + "\" en este aparato."
                }
                return deCliente.joinToString("\n") {
                    lineaPedido(it, conFecha = true)
                }
            }
            val cuando = if (fecha == hoy) "hoy" else "manana"
            if (filtrados.isEmpty()) {
                return "No hay pedidos activos para " +
                    cuando + " en este aparato."
            }
            return "Pedidos de " + cuando + " (" +
                filtrados.size + "):\n" +
                filtrados.joinToString("\n") {
                    lineaPedido(it, conFecha = false)
                }
        }

        // Precios: "precio de X", "cuanto cuesta X" o
        // solo el nombre del producto.
        val terminoCrudo = norm
            .replace("precio de la", " ")
            .replace("precio del", " ")
            .replace("precio de", " ")
            .replace("cuanto cuesta la", " ")
            .replace("cuanto cuesta el", " ")
            .replace("cuanto cuesta", " ")
            .replace("cuanto vale", " ")
            .replace("precio", " ")
            .replace(Regex("\\s+"), " ").trim()
        if (terminoCrudo.isNotBlank()) {
            val alias = aprendidas["alias:" + terminoCrudo]
            val termino = if (alias != null) {
                normalizarGarzita(alias)
            } else {
                terminoCrudo
            }
            val encontrados = buscarProductos(
                productos, termino
            )
            if (encontrados.isNotEmpty()) {
                contarTema("precios")
                return encontrados.take(8).joinToString("\n") {
                    val variante = if (
                        it.variante.isNotBlank() &&
                        normalizarGarzita(it.variante) != "normal"
                    ) {
                        " · " + it.variante
                    } else {
                        ""
                    }
                    it.nombre + variante + ": " +
                        pesos(it.precioCentavos) + " / " +
                        unidadTexto(it.unidad)
                }
            }
            if (norm.contains("precio") ||
                norm.contains("cuesta") ||
                norm.contains("vale")
            ) {
                return "No encontre \"" + terminoCrudo +
                    "\" en el catalogo de este aparato."
            }
        }

        return "Eso todavia no lo se. Puedo responder " +
            "precios, pedidos de hoy y por cobrar. " +
            "Si quieres, ensename: aprende: " + pregunta +
            " = tu respuesta"
    }

    fun enviar(pregunta: String) {
        val limpia = pregunta.trim()
        if (limpia.isBlank()) return
        mensajes.add(MensajeGarzita(limpia, mio = true))
        mensajes.add(
            MensajeGarzita(responder(limpia), mio = false)
        )
        texto = ""
    }

    // Sugerencias ordenadas por lo que mas preguntan aqui.
    val sugerencias = remember(mensajes.size) {
        listOf(
            "precios" to "Precio de tortillas",
            "pedidos" to "Pedidos de hoy",
            "porcobrar" to "¿Cuanto hay por cobrar?"
        ).sortedByDescending { (tema, _) ->
            garzitaConteoTema(contexto, tema)
        }.map { it.second } + "Ayuda"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        EncabezadoGarza(
            titulo = "Garzita",
            onVolver = onVolver
        )
        LazyColumn(
            state = estadoLista,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(mensajes) { mensaje ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (mensaje.mio) {
                        Arrangement.End
                    } else {
                        Arrangement.Start
                    }
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .background(
                                if (mensaje.mio) VerdeGarza
                                else DivisorGarza,
                                FormaGarza
                            )
                            .padding(
                                horizontal = 14.dp,
                                vertical = 10.dp
                            )
                    ) {
                        if (!mensaje.mio) {
                            Text(
                                "Garzita",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = CafeClaro
                            )
                        }
                        Text(
                            mensaje.texto,
                            fontSize = 16.sp,
                            lineHeight = 21.sp,
                            color = if (mensaje.mio) {
                                Color.White
                            } else {
                                CafeGarza
                            }
                        )
                    }
                }
            }
        }
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(sugerencias) { sugerencia ->
                FilterChip(
                    selected = false,
                    onClick = { enviar(sugerencia) },
                    label = { Text(sugerencia) }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = texto,
                onValueChange = { texto = it },
                label = { Text("Preguntale a Garzita") },
                modifier = Modifier.weight(1f),
                singleLine = false,
                maxLines = 3
            )
            BotonGrande(
                texto = "Enviar",
                onClick = { enviar(texto) }
            )
        }
    }
}

private fun lineaPedido(
    pedido: Pedido,
    conFecha: Boolean
): String {
    val estado = when (pedido.estado) {
        EstadoPedido.PENDIENTE -> "Pendiente"
        EstadoPedido.LISTO -> "Listo"
        EstadoPedido.ENTREGADO -> "Entregado"
        else -> pedido.estado
    }
    val fecha = if (conFecha) {
        pedido.fechaRecogida + " "
    } else {
        ""
    }
    return "• " + horaAmPm(pedido.horaRecogida) + " " +
        fecha + pedido.cliente + " — " + estado +
        " — " + pesos(pedido.totalCentavos)
}

private fun respuestaPorCobrar(
    porCobrar: List<Ticket>
): String {
    val conSaldo = porCobrar.map {
        it to (it.totalCentavos - it.montoAbonadoCentavos)
    }.filter { it.second > 0 }
    if (conSaldo.isEmpty()) {
        return "No hay nada por cobrar en este aparato."
    }
    val total = conSaldo.sumOf { it.second }
    val detalle = conSaldo
        .sortedByDescending { it.second }
        .take(10)
        .joinToString("\n") { (ticket, saldo) ->
            "• #" + ticket.id + " " + ticket.cliente +
                " — " + pesos(saldo)
        }
    return "Por cobrar: " + pesos(total) + " en " +
        conSaldo.size + " ticket(s).\n" + detalle
}

private fun buscarProductos(
    productos: List<Producto>,
    termino: String
): List<Producto> {
    val palabras = termino.split(" ")
        .filter { it.length >= 3 }
    if (palabras.isEmpty()) return emptyList()
    return productos.map { producto ->
        val nombre = normalizarGarzita(
            producto.nombre + " " + producto.variante
        )
        val puntos = palabras.count { palabra ->
            nombre.contains(palabra) ||
                nombre.split(" ").any {
                    it.startsWith(palabra) ||
                        palabra.startsWith(it)
                }
        }
        producto to puntos
    }.filter { it.second > 0 }
        .sortedWith(
            compareByDescending<Pair<Producto, Int>> {
                it.second
            }.thenBy { it.first.nombre }
        )
        .map { it.first }
}
