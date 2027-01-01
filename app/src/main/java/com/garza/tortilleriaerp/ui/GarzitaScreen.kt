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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.garza.tortilleriaerp.data.LineaPedidoEntrada
import com.garza.tortilleriaerp.data.guardarPedidoConTicket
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
import kotlinx.coroutines.launch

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

// Prompt de Garzita (36): vive EN EL CODIGO, no se le
// escribe en el chat. Son las reglas que sigue siempre.
private const val PROMPT_GARZITA =
    "Soy Garzita, asistente de Garza Molino y Tortilleria. " +
        "Respondo corto, en espanol, sin inventar: precios, " +
        "pedidos y por cobrar salen de la base de datos. " +
        "Los pedidos solo se recogen en mostrador. Antes de " +
        "guardar un pedido muestro el resumen y espero un si. " +
        "Si no se algo, lo digo y pido que me ensenen. " +
        "Aprendo frases, alias y comandos para todos los " +
        "aparatos, y sugiero segun los patrones de Garza."

// Borrador de pedido que Garzita arma por chat (36): se
// completa por partes y solo se guarda tras confirmar.
private data class BorradorGarzita(
    val cliente: String = "",
    val fecha: String = "",
    val hora: String = "12:00",
    val horaDicha: Boolean = false,
    val lineas: List<LineaVozPedido> = emptyList(),
    val abonoCentavos: Long = 0,
    val nota: String = "",
    val telefono: String = ""
)

private fun horaDichaEn(texto: String): Boolean {
    val t = texto.lowercase(Locale.US)
    return Regex("(a las|alas)\\s*\\d").containsMatchIn(t) ||
        Regex("\\d{1,2}:\\d{2}").containsMatchIn(t) ||
        Regex("\\d\\s*(am|pm)").containsMatchIn(t) ||
        t.contains("mediodia") || t.contains("mediodía")
}

private fun nombreLineaGarzita(producto: Producto): String {
    val variante = producto.variante.trim()
    val nombre = producto.nombre.trim()
    return when {
        variante.isBlank() -> nombre
        nombre.lowercase(Locale.US)
            .contains(variante.lowercase(Locale.US)) -> nombre
        else -> "$nombre $variante"
    }
}

private fun unidadVentaGarzita(producto: Producto): String =
    if (producto.nombre.trim().equals("Sope normal", true)) {
        Unidad.PIEZA
    } else {
        producto.unidad
    }

private fun cantidadTexto(cantidad: Double): String =
    if (cantidad % 1.0 == 0.0) cantidad.toInt().toString()
    else cantidad.toString().trimEnd('0').trimEnd('.')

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
                    "puedo crear un pedido: di \"nuevo " +
                    "pedido para Karla, 2 kg de masa sal, " +
                    "manana a las 11\". Y aprendo comandos: " +
                    "aprende comando: karla = pedido de karla",
                mio = false
            )
        )
    }
    var texto by remember { mutableStateOf("") }
    var borrador by remember {
        mutableStateOf<BorradorGarzita?>(null)
    }
    val alcance = rememberCoroutineScope()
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

    fun resumenBorrador(b: BorradorGarzita): String {
        val lineasTxt = b.lineas.joinToString("\n") { lv ->
            val porPesar = lv.unidad != unidadVentaGarzita(lv.producto)
            val subtotal = if (porPesar) {
                "por pesar, se cobra al pesar"
            } else {
                pesos(
                    Math.round(
                        lv.cantidad * lv.producto.precioCentavos
                    )
                )
            }
            "• " + cantidadTexto(lv.cantidad) + " " +
                unidadTexto(lv.unidad) + " " +
                nombreLineaGarzita(lv.producto) + " — " + subtotal
        }
        val total = b.lineas.filter {
            it.unidad == unidadVentaGarzita(it.producto)
        }.sumOf {
            Math.round(it.cantidad * it.producto.precioCentavos)
        }
        return "Pedido para " + b.cliente + ", recoge " +
            b.fecha + " " + horaAmPm(b.hora) +
            " en mostrador:\n" + lineasTxt +
            "\nTotal conocido: " + pesos(total) +
            if (b.abonoCentavos > 0) {
                "\nAbono: " + pesos(b.abonoCentavos) +
                    " en efectivo"
            } else {
                ""
            } +
            if (b.telefono.isNotBlank()) {
                "\nTelefono: " + b.telefono
            } else {
                ""
            } +
            if (b.nota.isNotBlank()) {
                "\nNota: " + b.nota
            } else {
                ""
            } +
            "\n¿Lo guardo? Di si o no."
    }

    fun faltanteBorrador(b: BorradorGarzita): String? = when {
        b.cliente.isBlank() -> "¿A nombre de quien es el pedido?"
        b.lineas.isEmpty() ->
            "¿Que lleva? Ejemplo: 2 kg de masa sal"
        !b.horaDicha ->
            "¿A que hora recoge? Ejemplo: a las 11 am"
        else -> null
    }

    fun textoConAlias(textoCrudo: String): String {
        // Proteger fracciones (37): "1/2l" no debe volverse
        // "1 2l" al normalizar; la diagonal se guarda en un
        // marcador y se restaura para el interprete.
        // "y1/2l" pegado (40): separar la letra de la
        // fraccion antes de protegerla.
        val separado = textoCrudo.replace(
            Regex("([a-zA-Z])(\\d+\\s*/\\s*\\d+)"),
            "$1 $2"
        )
        val protegido = separado.replace(
            Regex("(\\d+)\\s*/\\s*(\\d+)"), "$1fraccion$2"
        )
        var resultado = normalizarGarzita(protegido)
        val alias = frasesAprendidas()
            .filterKeys { it.startsWith("alias:") }
            .entries.sortedByDescending { it.key.length }
        for ((clave, destino) in alias) {
            val apodo = clave.removePrefix("alias:")
            if (apodo.isNotBlank() && resultado.contains(apodo)) {
                resultado = resultado.replace(
                    apodo, normalizarGarzita(destino)
                )
            }
        }
        return resultado.replace(
            Regex("(\\d+)fraccion(\\d+)"), "$1/$2"
        )
    }

    // Nombre justo despues de "nuevo pedido" (37):
    // "nuevo pedido Gabriel 2kg..." -> Gabriel, sin
    // re-preguntar. Se corta al llegar la cantidad.
    fun nombreTrasPedido(textoCrudo: String): String {
        val norm = normalizarGarzita(textoCrudo)
        val disparadores = listOf(
            "nuevo pedido", "crear pedido", "crea un pedido",
            "crea pedido", "haz un pedido", "anota un pedido",
            "registra un pedido", "pedido para"
        )
        val tokens = norm.split(" ").filter { it.isNotBlank() }
        for (disp in disparadores) {
            val partes = disp.split(" ")
            val idx = tokens.windowed(partes.size)
                .indexOfFirst { it == partes }
            if (idx < 0) continue
            var j = idx + partes.size
            if (tokens.getOrNull(j) == "para") j++
            val noNombre = setOf(
                "kg", "kilo", "kilos", "litro", "litros",
                "medio", "media", "hoy", "manana", "de",
                "tortilla", "tortillas", "masa", "frijol",
                "papel", "bolsa", "hojas", "sopes", "sope"
            )
            val nombre = mutableListOf<String>()
            while (j < tokens.size && nombre.size < 3) {
                val t = tokens[j]
                if (t.any { it.isDigit() } || t in noNombre) {
                    break
                }
                nombre.add(t)
                j++
            }
            // Solo si despues viene cantidad o se acabo:
            // si sigue otra palabra rara, no inventar.
            val siguiente = tokens.getOrNull(j)
            if (nombre.isNotEmpty() &&
                (siguiente == null ||
                    siguiente.any { it.isDigit() } ||
                    siguiente in setOf(
                        "medio", "media", "un", "una", "dos",
                        "tres", "cuatro", "cinco"
                    ))
            ) {
                return nombre.joinToString(" ") {
                    it.replaceFirstChar { c -> c.uppercase() }
                }
            }
        }
        return ""
    }

    // Reglas aprendidas por correccion (37): clave global
    // "unidad:frijol:litro" -> "Frijol Cocido". Se aplica
    // al armar: la unidad dicha elige la variante aprendida.
    fun aplicarReglasUnidad(
        lineas: List<LineaVozPedido>
    ): List<LineaVozPedido> {
        val reglas = frasesAprendidas()
            .filterKeys { it.startsWith("unidad:") }
        if (reglas.isEmpty()) return lineas
        return lineas.map { lv ->
            val baseProd = normalizarGarzita(lv.producto.nombre)
                .split(" ").firstOrNull().orEmpty()
            val destino = reglas[
                "unidad:" + baseProd + ":" +
                    lv.unidad.lowercase(Locale.US)
            ] ?: reglas[
                "unidad:" + baseProd + ":litro"
            ] ?: return@map lv
            // Regla aprendida con variante en traste/frito
            // (40): fue eleccion del sistema, no del
            // cliente; no manda sobre la variante por
            // litro con precio.
            val destinoNorm = normalizarGarzita(destino)
            if (destinoNorm.contains("traste") ||
                destinoNorm.contains("frito")
            ) return@map lv
            val producto = productos.firstOrNull {
                normalizarGarzita(
                    it.nombre + " " + it.variante
                ) == normalizarGarzita(destino)
            } ?: return@map lv
            lv.copy(producto = producto)
        }
    }

    fun armarBorrador(
        textoCrudo: String,
        previo: BorradorGarzita?
    ): BorradorGarzita {
        val normCrudo = normalizarGarzita(textoCrudo)
        val notaPapel = when {
            normCrudo.contains("en papel") -> "en papel"
            normCrudo.contains("en bolsa") -> "en bolsa"
            else -> ""
        }
        val v = interpretarPedidoVoz(
            textoConAlias(textoCrudo)
                .replace(" en papel", " ")
                .replace(" en bolsa", " "),
            productos, hoy
        )
        val nombrePlano = textoCrudo.trim()
            .takeIf {
                previo != null && previo.cliente.isBlank() &&
                    it.isNotBlank() &&
                    it.none { c -> c.isDigit() } &&
                    it.split(" ").size <= 4
            }
        return BorradorGarzita(
            cliente = v.cliente.ifBlank {
                previo?.cliente?.ifBlank {
                    nombreTrasPedido(textoCrudo)
                        .ifBlank { nombrePlano ?: "" }
                } ?: nombreTrasPedido(textoCrudo)
                    .ifBlank { nombrePlano ?: "" }
            },
            fecha = if (previo != null &&
                !normalizarGarzita(textoCrudo).let {
                    it.contains("manana") || it.contains("hoy")
                }
            ) {
                previo.fecha
            } else {
                v.fecha
            },
            hora = if (horaDichaEn(textoCrudo)) v.hora
                else previo?.hora ?: v.hora,
            horaDicha = horaDichaEn(textoCrudo) ||
                (previo?.horaDicha ?: false),
            lineas = aplicarReglasUnidad(
                if (v.lineas.isNotEmpty()) {
                    (previo?.lineas ?: emptyList()) + v.lineas
                } else {
                    previo?.lineas ?: emptyList()
                }
            ),
            abonoCentavos = if (v.abonoCentavos > 0) {
                v.abonoCentavos
            } else {
                previo?.abonoCentavos ?: 0
            },
            nota = listOf(previo?.nota ?: "", v.nota, notaPapel)
                .filter { it.isNotBlank() }.distinct()
                .joinToString("; "),
            telefono = v.telefono.ifBlank {
                previo?.telefono ?: ""
            }
        )
    }

    fun avisoPatrones(): String {
        val activosHoy = pedidos.filter {
            it.fechaRecogida == hoy &&
                (it.estado == EstadoPedido.PENDIENTE ||
                    it.estado == EstadoPedido.LISTO)
        }.sortedBy { it.horaRecogida }
        val listos = activosHoy.filter {
            it.estado == EstadoPedido.LISTO
        }
        val proximo = activosHoy.firstOrNull {
            it.estado == EstadoPedido.PENDIENTE
        }
        val frecuente = pedidos
            .filter { it.estado != EstadoPedido.CANCELADO }
            .groupingBy { it.cliente }.eachCount()
            .maxByOrNull { it.value }
        val partes = mutableListOf<String>()
        if (listos.isNotEmpty()) {
            partes += listos.size.toString() +
                " pedido(s) listo(s) sin entregar: " +
                listos.joinToString(", ") { it.cliente }
        }
        if (proximo != null) {
            partes += "proximo por preparar: " +
                proximo.cliente + " " +
                horaAmPm(proximo.horaRecogida)
        }
        if (frecuente != null && frecuente.value >= 2) {
            partes += "cliente frecuente: " + frecuente.key +
                " (" + frecuente.value + " pedidos)"
        }
        return if (partes.isEmpty()) {
            "Sin patrones todavia: no hay pedidos activos hoy."
        } else {
            "Segun los patrones de Garza:\n• " +
                partes.joinToString("\n• ")
        }
    }

    fun responder(
        preguntaCruda: String,
        desdeComando: Boolean = false
    ): String {
        val pregunta = preguntaCruda.trim()
        val norm = normalizarGarzita(pregunta)

        // Borrador en curso: el mensaje completa lo que
        // falta (nombre, productos u hora). Si/no se maneja
        // en enviar(), porque guardar es asincrono.
        borrador?.let { actual ->
            if (faltanteBorrador(actual) != null &&
                !norm.startsWith("aprende") &&
                !norm.startsWith("olvida")
            ) {
                val nuevo = armarBorrador(pregunta, actual)
                borrador = nuevo
                return faltanteBorrador(nuevo)
                    ?: resumenBorrador(nuevo)
            }
        }

        if (norm.contains("tus reglas") ||
            norm.contains("quien eres") ||
            norm.contains("tu prompt")
        ) {
            return PROMPT_GARZITA
        }
        if (norm.contains("que me sugieres") ||
            norm.contains("sugerencia") ||
            norm == "patrones"
        ) {
            contarTema("patrones")
            return avisoPatrones()
        }
        if (norm == "comandos" ||
            norm.contains("que comandos")
        ) {
            val comandos = frasesAprendidas()
                .filterKeys { it.startsWith("comando:") }
            return if (comandos.isEmpty()) {
                "Todavia no me ensenan comandos. Ejemplo: " +
                    "aprende comando: karla = pedido de karla"
            } else {
                "Comandos que se:\n" + comandos.entries
                    .joinToString("\n") { (clave, accion) ->
                        "• " + clave.removePrefix("comando:") +
                            " -> " + accion
                    }
            }
        }

        // Comandos ensenables (36): la accion SI se ejecuta
        // como pregunta nueva, una sola vez (sin bucles).
        if (!desdeComando &&
            !norm.startsWith("aprende") &&
            !norm.startsWith("olvida")
        ) {
            val comando = frasesAprendidas().entries
                .filter { it.key.startsWith("comando:") }
                .map {
                    it.key.removePrefix("comando:") to it.value
                }
                .filter { (clave, _) ->
                    clave.length >= 3 &&
                        (norm == clave || norm.contains(clave))
                }
                .maxByOrNull { it.first.length }
            if (comando != null) {
                contarTema("comandos")
                return responder(comando.second, true)
            }
        }

        // Crear pedido directo por chat (36).
        val esCrearPedido = listOf(
            "nuevo pedido", "crear pedido", "crea un pedido",
            "crea pedido", "haz un pedido", "anota un pedido",
            "registra un pedido", "pedido para", "quiero pedir",
            "aparta"
        ).any { norm.contains(it) }
        if (esCrearPedido) {
            contarTema("crear-pedido")
            val nuevo = armarBorrador(pregunta, null)
            borrador = nuevo
            return faltanteBorrador(nuevo)
                ?: resumenBorrador(nuevo)
        }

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
                it == clave || it == "alias:" + clave ||
                    it == "comando:" + clave
            }
            olvidarFrase(clave)
            olvidarFrase("alias:" + clave)
            olvidarFrase("comando:" + clave)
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
                val esComando =
                    norm.startsWith("aprende comando")
                val clave = (when {
                    esAlias -> "alias:"
                    esComando -> "comando:"
                    else -> ""
                }) + normalizarGarzita(
                    partes[0].removePrefix("alias")
                        .removePrefix("comando")
                )
                guardarFrase(clave, partes[1].trim())
                return if (esComando) {
                    "Comando aprendido para todos los " +
                        "aparatos: cuando digas \"" +
                        partes[0].trim()
                            .removePrefix("comando").trim() +
                        "\" hare: " + partes[1].trim()
                } else if (esAlias) {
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
                "respuesta; aprende alias: apodo = producto; " +
                "aprende comando: karla = pedido de karla"
        }

        // Frases aprendidas: coincidencia exacta o contenida.
        val aprendidas = frasesAprendidas()
        aprendidas[norm]?.let { return it }
        for ((clave, respuesta) in aprendidas) {
            if (!clave.startsWith("alias:") &&
                !clave.startsWith("comando:") &&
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
                "• Crear pedido: \"nuevo pedido para Karla, " +
                "2 kg de masa sal, manana a las 11\" y te " +
                "pido confirmar antes de guardar\n" +
                "• Patrones: \"que me sugieres\"\n" +
                "Y aprendo para todos los aparatos: " +
                "aprende: pregunta = respuesta; aprende " +
                "alias: apodo = producto; aprende comando: " +
                "karla = pedido de karla; olvida: pregunta"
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
        texto = ""
        val norm = normalizarGarzita(limpia)
        val actual = borrador
        // Confirmacion del pedido armado por chat: solo
        // con el resumen completo y un si explicito.
        if (actual != null &&
            faltanteBorrador(actual) == null &&
            norm in listOf(
                "si", "si guardar", "guardar", "confirmo",
                "guardalo", "si guardalo"
            )
        ) {
            borrador = null
            mensajes.add(
                MensajeGarzita("Guardando...", mio = false)
            )
            alcance.launch {
                val id = try {
                    guardarPedidoConTicket(
                        db, null, actual.cliente,
                        actual.telefono, actual.fecha,
                        actual.hora, actual.nota,
                        actual.lineas.map { lv ->
                            val uv = unidadVentaGarzita(
                                lv.producto
                            )
                            val porPesar = lv.unidad != uv
                            LineaPedidoEntrada(
                                productoId = lv.producto.id,
                                nombre = nombreLineaGarzita(
                                    lv.producto
                                ),
                                cantidad = lv.cantidad,
                                unidad = lv.unidad,
                                precioCentavos =
                                    lv.producto.precioCentavos,
                                porPesar = porPesar,
                                unidadVenta = uv,
                                cantidadPedida =
                                    if (porPesar) lv.cantidad
                                    else 0.0,
                                unidadPedida =
                                    if (porPesar) lv.unidad
                                    else ""
                            )
                        },
                        usuario,
                        abonoCentavos = actual.abonoCentavos
                    )
                } catch (e: Exception) {
                    -1L
                }
                mensajes.add(
                    MensajeGarzita(
                        if (id > 0) {
                            "Pedido guardado para " +
                                actual.cliente + ", recoge " +
                                actual.fecha + " " +
                                horaAmPm(actual.hora) +
                                " en mostrador. Se sincroniza " +
                                "solo a los demas aparatos. " +
                                "Si ya existia uno igual, se " +
                                "fusiono en ese, no se duplico."
                        } else {
                            "No pude guardar el pedido " +
                                "(revisa fecha, hora o abono). " +
                                "No se guardo nada."
                        },
                        mio = false
                    )
                )
            }
            return
        }
        // Correccion del resumen (37): "no, masa 1 kg y
        // frijol cocido medio litro" corrige ESE borrador,
        // muestra el resumen otra vez y aprende solo lo
        // reutilizable (base+unidad -> variante), global.
        // Nunca aprende cantidades ni clientes.
        if (actual != null &&
            faltanteBorrador(actual) == null &&
            (norm.startsWith("no ") || norm.startsWith("no,") ||
                norm.startsWith("corrige") ||
                norm.startsWith("mejor "))
        ) {
            val correccion = limpia
                .replace(
                    Regex(
                        "^\\s*(no|corrige|mejor)[,\\s]+",
                        RegexOption.IGNORE_CASE
                    ), ""
                )
            val vCorr = interpretarPedidoVoz(
                textoConAlias(correccion), productos, hoy
            )
            if (vCorr.lineas.isNotEmpty()) {
                var lineasNuevas = actual.lineas
                val aprendido = mutableListOf<String>()
                vCorr.lineas.forEach { corr ->
                    val baseCorr =
                        normalizarGarzita(corr.producto.nombre)
                            .split(" ").firstOrNull().orEmpty()
                    val idx = lineasNuevas.indexOfFirst {
                        normalizarGarzita(it.producto.nombre)
                            .split(" ").firstOrNull() == baseCorr
                    }
                    lineasNuevas = if (idx >= 0) {
                        lineasNuevas.mapIndexed { i, lv ->
                            if (i == idx) corr else lv
                        }
                    } else {
                        lineasNuevas + corr
                    }
                    // Aprender solo si la variante es
                    // distintiva (cocido/crudo/dulce/sal...).
                    val varianteNorm =
                        normalizarGarzita(corr.producto.variante)
                    val nombreNorm =
                        normalizarGarzita(corr.producto.nombre)
                    val distintiva = listOf(
                        "cocido", "crudo", "dulce", "sal",
                        "preparada", "color", "harina"
                    ).any {
                        varianteNorm.contains(it) ||
                            nombreNorm.contains(it)
                    }
                    if (distintiva && baseCorr.isNotBlank()) {
                        guardarFrase(
                            "unidad:" + baseCorr + ":" +
                                corr.unidad.lowercase(Locale.US),
                            nombreLineaGarzita(corr.producto)
                        )
                        aprendido.add(
                            baseCorr + " en " +
                                unidadTexto(corr.unidad) +
                                " = " +
                                nombreLineaGarzita(corr.producto)
                        )
                    }
                }
                val corregido = actual.copy(
                    lineas = aplicarReglasUnidad(lineasNuevas)
                )
                borrador = corregido
                mensajes.add(
                    MensajeGarzita(
                        "Corregido 💜" +
                            if (aprendido.isNotEmpty()) {
                                " Aprendi para todos los " +
                                    "aparatos: " +
                                    aprendido.joinToString("; ")
                            } else {
                                ""
                            } +
                            "\n" + resumenBorrador(corregido),
                        mio = false
                    )
                )
                return
            }
        }
        if (actual != null && norm in listOf(
                "no", "cancelar", "descartar", "olvidalo"
            )
        ) {
            borrador = null
            mensajes.add(
                MensajeGarzita(
                    "Pedido descartado, no guarde nada.",
                    mio = false
                )
            )
            return
        }
        mensajes.add(
            MensajeGarzita(responder(limpia), mio = false)
        )
    }

    // Sugerencias ordenadas por lo que mas preguntan aqui.
    val sugerencias = remember(mensajes.size, pedidos) {
        val dinamicas = mutableListOf<String>()
        val proximo = pedidos.filter {
            it.fechaRecogida == hoy &&
                it.estado == EstadoPedido.PENDIENTE
        }.minByOrNull { it.horaRecogida }
        if (proximo != null) {
            dinamicas += "Pedido de " + proximo.cliente
        }
        if (pedidos.any {
                it.fechaRecogida == hoy &&
                    it.estado == EstadoPedido.LISTO
            }
        ) {
            dinamicas += "Pedidos listos"
        }
        dinamicas += "¿Que me sugieres?"
        dinamicas + listOf(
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
