package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.Configuracion
import com.garza.tortilleriaerp.data.EstadoTicket
import com.garza.tortilleriaerp.data.FormaPago
import com.garza.tortilleriaerp.data.TicketBorrador
import com.garza.tortilleriaerp.data.Unidad
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.PagoEntrada
import com.garza.tortilleriaerp.data.guardarTicket
import com.garza.tortilleriaerp.util.cantidadTexto
import com.garza.tortilleriaerp.util.compartirTicket
import com.garza.tortilleriaerp.util.pesos
import com.garza.tortilleriaerp.util.textoAPesosCentavos
import kotlinx.coroutines.launch

/*
 * Pantalla 5b — Cobrar (ficha en 18-fichas-pantallas-pendientes.txt).
 * Total en grande, Efectivo/Tarjeta/Transferencia, cantidades
 * rápidas calculadas desde el saldo, cambio en grande y verde,
 * "Faltan $X" en rojo con Confirmar bloqueado, "Exacto, sin
 * cambio". Tarjeta y transferencia: sin efectivo ni cambio, y no
 * entran a la caja. Si el ticket ya traía abonos, se cobra solo
 * el saldo. El efectivo recibido y el cambio se guardan en
 * el ticket (v9) y salen impresos.
 * Al cobrar SIEMPRE se pregunta si se imprime el ticket
 * (decisión de temotobi, 2026-12-15). Doble toque no cobra dos veces.
 *
 * SIN SCROLL EN HORIZONTAL (2026-12-19, prueba real): en la
 * tablet acostada la pantalla cabe completa en dos columnas:
 * izquierda cliente + líneas (área pequeña desplazable si son
 * muchas) + total; derecha método de pago, efectivo recibido,
 * montos rápidos, cambio, Confirmar y Volver, siempre
 * visibles sin desplazar. En vertical se compacta igual y
 * solo desplaza si el teléfono es muy bajo.
 */
// Una fila del cobro dividido: forma + monto. La ultima
// fila es el resto: viene prellenado y editable
// (compilacion 9); mientras restoAutomatico sea true su
// monto se recalcula solo al cambiar las demas filas, y
// si el vendedor lo teclea a mano deja de ser automatico
// hasta que toque otra fila o agregue/quite un pago.
private data class FilaPagoDividido(
    val formaPago: String,
    val texto: String = "",
    val restoAutomatico: Boolean = false,
    // Billete de ESTA parte en efectivo (compilacion 10):
    // cada fila efectivo lleva el suyo y su cambio, porque
    // pueden ser dos personas dividiendose el cobro. Vacio
    // = pago exacto, sin cambio. Tarjeta/transferencia no
    // muestran este campo.
    val billeteTexto: String = ""
)

// Centavos -> texto tecleable sin simbolo: 11000 -> "110.00".
private fun textoDeCentavos(centavos: Long): String =
    String.format(
        java.util.Locale.US, "%.2f", centavos / 100.0
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CobrarScreen(
    db: AppDatabase,
    usuario: Usuario,
    borrador: TicketBorrador,
    diaCerrado: Boolean,
    configuracion: Configuracion?,
    onVolver: () -> Unit,
    onCobrado: (folio: Long) -> Unit,
    onImprimir: ((folio: Long) -> Unit)? = null,
    onCompartir: ((folio: Long) -> Unit)? = null
) {
    val alcance = rememberCoroutineScope()
    val contextoCobro = LocalContext.current
    var formaPago by remember { mutableStateOf(FormaPago.EFECTIVO) }
    var recibidoTexto by remember { mutableStateOf("") }
    // Cobro dividido (compilacion 6): solo al tocar
    // "Dividir" cambia la columna derecha; el cobro de un
    // solo metodo queda identico a antes.
    var dividido by remember { mutableStateOf(false) }
    var filasDividido by remember {
        mutableStateOf(
            listOf(
                FilaPagoDividido(FormaPago.EFECTIVO),
                FilaPagoDividido(
                    FormaPago.TARJETA,
                    restoAutomatico = true
                )
            )
        )
    }
    var errorCobro by remember { mutableStateOf<String?>(null) }
    var procesando by remember { mutableStateOf(false) }
    // Cobrar integrado (37): la eleccion de ticket vive en
    // esta pantalla, No preseleccionado; ya no hay
    // pantallita despues de cobrar.
    var eleccionTicket by remember { mutableStateOf("NO") }
    val hayImpresora = onImprimir != null &&
        !configuracion?.impresoraMac.isNullOrBlank()
    // Peso/medida real de las lineas por pesar (indice -> texto).
    var medidasReales by remember {
        mutableStateOf(mapOf<Int, String>())
    }
    val borradorEfectivo = borrador.copy(
        lineas = borrador.lineas.mapIndexed { indice, linea ->
            if (!linea.porPesar) linea
            else {
                val medida = medidasReales[indice]
                    ?.replace(",", ".")?.toDoubleOrNull()
                if (medida == null || medida <= 0) linea
                else linea.copy(
                    cantidad = medida,
                    unidad = linea.unidadVenta.ifBlank { Unidad.KG },
                    porPesar = false
                )
            }
        }
    )
    val faltaPesar = borradorEfectivo.tienePorPesar

    // Se cobra el saldo: total menos abonos ya recibidos.
    val total = borradorEfectivo.saldoCentavos
    val recibido = textoAPesosCentavos(recibidoTexto)
    val esEfectivo = formaPago == FormaPago.EFECTIVO
    val cambio = if (esEfectivo && recibido != null) recibido - total else null
    // Sobra lo ya abonado (lo por pesar peso menos): no
    // confirmar en silencio.
    val sobraCentavos = (borradorEfectivo.montoAbonadoCentavos -
        borradorEfectivo.totalCentavos).coerceAtLeast(0)
    // Montos del dividido: cada fila tiene monto; la
    // ultima, si es resto automatico, vale total menos
    // las demas y se muestra prellenada en su campo.
    val montosSinResto = filasDividido.dropLast(1).map {
        textoAPesosCentavos(it.texto)
    }
    val restoDividido = total -
        montosSinResto.sumOf { it ?: 0L }
    val montosDividido: List<Long?> =
        filasDividido.mapIndexed { indice, fila ->
            if (indice == filasDividido.lastIndex &&
                fila.restoAutomatico
            ) restoDividido
            else textoAPesosCentavos(fila.texto)
        }
    val parteEfectivoDividido = filasDividido
        .zip(montosDividido)
        .filter { it.first.formaPago == FormaPago.EFECTIVO }
        .sumOf { it.second ?: 0L }
    // Billete y cambio por fila efectivo (compilacion 10):
    // vacio = exacto. El recibido total es la suma de los
    // billetes (o del monto exacto si no se tecleo billete).
    val billetesDividido = filasDividido.map { fila ->
        if (fila.formaPago != FormaPago.EFECTIVO ||
            fila.billeteTexto.isBlank()
        ) null else textoAPesosCentavos(fila.billeteTexto)
    }
    val recibidoDividido = filasDividido.indices.sumOf { i ->
        if (filasDividido[i].formaPago != FormaPago.EFECTIVO) 0L
        else billetesDividido[i] ?: (montosDividido[i] ?: 0L)
    }
    val cambioDividido = recibidoDividido - parteEfectivoDividido
    // Suma exacta: ni un centavo de mas ni de menos. Si
    // el resto se tecleo a mano y no cuadra, no confirma.
    val divididoValido = montosDividido.all {
        it != null && it > 0
    } && montosDividido.sumOf { it ?: 0L } == total &&
        filasDividido.indices.all { i ->
            filasDividido[i].formaPago != FormaPago.EFECTIVO ||
                filasDividido[i].billeteTexto.isBlank() ||
                (billetesDividido[i] != null &&
                    billetesDividido[i]!! >=
                    (montosDividido[i] ?: 0L))
        }
    val puedeConfirmar = !procesando && !diaCerrado &&
        !faltaPesar && sobraCentavos == 0L &&
        if (dividido) divididoValido
        else (!esEfectivo ||
            (recibido != null && recibido >= total))

    // Cobro expres (compilacion 5): botones de billetes
    // comunes que se SUMAN al tocarlos (200 + 200 = 400),
    // mas Exacto. En temporada casi nunca hay que teclear.

    fun confirmar() {
        if (!puedeConfirmar) return
        procesando = true
        errorCobro = null
        alcance.launch {
            val folio = if (dividido) {
                guardarTicket(
                    db, borradorEfectivo, EstadoTicket.COBRADO,
                    null, usuario.id,
                    // Recibido/cambio: solo parte efectivo.
                    recibidoCentavos = recibidoDividido,
                    cambioCentavos =
                        cambioDividido.coerceAtLeast(0),
                    pagos = filasDividido.zip(montosDividido)
                        .map { (fila, monto) ->
                            PagoEntrada(
                                fila.formaPago, monto ?: 0L
                            )
                        }
                )
            } else {
                guardarTicket(
                    db, borradorEfectivo, EstadoTicket.COBRADO,
                    formaPago, usuario.id,
                    recibidoCentavos = if (esEfectivo)
                        recibido ?: total else 0,
                    cambioCentavos = if (esEfectivo)
                        (cambio ?: 0).coerceAtLeast(0) else 0
                )
            }
            procesando = false
            if (folio <= 0) {
                errorCobro = "No se pudo cobrar: revisa los " +
                    "montos (la suma debe ser el saldo) o lo " +
                    "ya abonado. No se registro ningun pago."
                return@launch
            }
            // Ejecutar la eleccion hecha en Cobrar y salir:
            // sin dialogo posterior que nadie lee.
            when (eleccionTicket) {
                "IMPRIMIR" -> if (hayImpresora) {
                    onImprimir?.invoke(folio)
                }
                // Compartir (38): se espera a que la hoja
                // abra ANTES de volver a Ventas; antes la
                // accion se lanzaba y al salir de Cobrar se
                // perdia, regresaba sin compartir nada.
                "COMPARTIR" -> {
                    val error = compartirTicket(
                        contextoCobro, db, folio
                    )
                    if (error != null) errorCobro = error
                }
            }
            onCobrado(folio)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        EncabezadoGarza(titulo = "Cobrar", onVolver = onVolver)

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            val horizontal = maxWidth > maxHeight
            if (horizontal) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    DetalleCobro(
                        borrador = borradorEfectivo,
                        total = total,
                        medidasReales = medidasReales,
                        onMedidaReal = { indice, texto ->
                            medidasReales =
                                medidasReales + (indice to texto)
                        },
                        conAlturaFija = true,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                    ControlesCobro(
                        formaPago = formaPago,
                        onFormaPago = { formaPago = it },
                        esEfectivo = esEfectivo,
                        recibidoTexto = recibidoTexto,
                        onRecibido = { recibidoTexto = it },
                        total = total,
                        recibido = recibido,
                        cambio = cambio,
                        diaCerrado = diaCerrado,
                        procesando = procesando,
                        puedeConfirmar = puedeConfirmar,
                        faltaPesar = faltaPesar,
                        dividido = dividido,
                        onDividido = { dividido = it },
                        filasDividido = filasDividido,
                        onFilasDividido = { filasDividido = it },
                        montosDividido = montosDividido,
                        sobraCentavos = sobraCentavos,
                        errorCobro = errorCobro,
                        eleccionTicket = eleccionTicket,
                        onEleccionTicket = {
                            eleccionTicket = it
                        },
                        hayImpresora = hayImpresora,
                        puedeCompartir = onCompartir != null,
                        onConfirmar = { confirmar() },
                        onVolver = onVolver,
                        conAlturaFija = true,
                        modifier = Modifier
                            .weight(1.1f)
                            .fillMaxHeight()
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    DetalleCobro(
                        borrador = borradorEfectivo,
                        total = total,
                        medidasReales = medidasReales,
                        onMedidaReal = { indice, texto ->
                            medidasReales =
                                medidasReales + (indice to texto)
                        },
                        conAlturaFija = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    ControlesCobro(
                        formaPago = formaPago,
                        onFormaPago = { formaPago = it },
                        esEfectivo = esEfectivo,
                        recibidoTexto = recibidoTexto,
                        onRecibido = { recibidoTexto = it },
                        total = total,
                        recibido = recibido,
                        cambio = cambio,
                        diaCerrado = diaCerrado,
                        procesando = procesando,
                        puedeConfirmar = puedeConfirmar,
                        faltaPesar = faltaPesar,
                        dividido = dividido,
                        onDividido = { dividido = it },
                        filasDividido = filasDividido,
                        onFilasDividido = { filasDividido = it },
                        montosDividido = montosDividido,
                        sobraCentavos = sobraCentavos,
                        errorCobro = errorCobro,
                        eleccionTicket = eleccionTicket,
                        onEleccionTicket = {
                            eleccionTicket = it
                        },
                        hayImpresora = hayImpresora,
                        puedeCompartir = onCompartir != null,
                        onConfirmar = { confirmar() },
                        onVolver = onVolver,
                        conAlturaFija = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

}

// Columna izquierda: cliente, líneas y total. En horizontal
// las líneas van en área desplazable propia y el total queda
// fijo abajo; la pantalla completa nunca desplaza.
@Composable
private fun DetalleCobro(
    borrador: TicketBorrador,
    total: Long,
    medidasReales: Map<Int, String> = emptyMap(),
    onMedidaReal: (Int, String) -> Unit = { _, _ -> },
    conAlturaFija: Boolean,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            "Cliente: ${borrador.cliente}",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = CafeGarza
        )
        Spacer(Modifier.height(6.dp))
        if (conAlturaFija) {
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(borrador.lineas.indices.toList()) { indice ->
                    LineaCobro(
                        borrador, indice, medidasReales, onMedidaReal
                    )
                }
                item { ResumenCobro(borrador) }
            }
        } else {
            borrador.lineas.indices.forEach { indice ->
                LineaCobro(
                    borrador, indice, medidasReales, onMedidaReal
                )
            }
            ResumenCobro(borrador)
        }
        Spacer(Modifier.height(8.dp))
        Card(
            colors = CardDefaults.cardColors(
                containerColor = SuperficieGarza
            ),
            elevation = CardDefaults.cardElevation(2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = 16.dp, vertical = 12.dp
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    if (borrador.montoAbonadoCentavos > 0)
                        "Saldo a cobrar" else "Total a cobrar",
                    color = CafeClaro,
                    fontSize = 16.sp,
                    lineHeight = 21.sp
                )
                Text(
                    pesos(total) +
                        if (borrador.tienePorPesar)
                            " + por pesar" else "",
                    fontSize = 36.sp,
                    lineHeight = 44.sp,
                    fontWeight = FontWeight.Bold,
                    color = VerdeOscuro
                )
            }
        }
    }
}

@Composable
private fun LineaCobro(
    borrador: TicketBorrador,
    indice: Int,
    medidasReales: Map<Int, String>,
    onMedidaReal: (Int, String) -> Unit
) {
    val linea = borrador.lineas[indice]
    // La linea original por pesar se reconoce por
    // cantidadPedida: ya pesada muestra lo pedido y lo real.
    val eraPorPesar = linea.cantidadPedida > 0
    FilaMonto(
        etiqueta = "${linea.nombre} — " +
            if (linea.porPesar)
                "${cantidadTexto(linea.cantidad, linea.unidad)}" +
                    " · por pesar"
            else "${cantidadTexto(linea.cantidad, linea.unidad)}" +
                " x ${pesos(linea.precioUnitarioCentavos)}" +
                if (eraPorPesar) " (pidieron " +
                    cantidadTexto(
                        linea.cantidadPedida, linea.unidadPedida
                    ) + ")" else "",
        monto = if (linea.porPesar) "por pesar"
        else pesos(linea.subtotalCentavos)
    )
    if (linea.porPesar) {
        OutlinedTextField(
            value = medidasReales[indice] ?: "",
            onValueChange = { onMedidaReal(indice, it) },
            label = {
                Text(
                    "Peso real en " +
                        linea.unidadVenta.lowercase() +
                        " de ${linea.nombre}"
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun ResumenCobro(borrador: TicketBorrador) {
    if (borrador.descuentoAplicadoCentavos > 0 ||
        borrador.montoAbonadoCentavos > 0
    ) {
        Spacer(Modifier.height(6.dp))
        FilaMonto("Subtotal", pesos(borrador.subtotalCentavos))
        if (borrador.descuentoAplicadoCentavos > 0) {
            FilaMonto(
                "Descuento" +
                    if (borrador.descuentoMotivo.isNotBlank())
                        " (${borrador.descuentoMotivo})" else "",
                "-" + pesos(borrador.descuentoAplicadoCentavos),
                color = RojoError
            )
        }
        FilaMonto("Total del ticket", pesos(borrador.totalCentavos))
        if (borrador.montoAbonadoCentavos > 0) {
            FilaMonto(
                "Ya abonado",
                "-" + pesos(borrador.montoAbonadoCentavos)
            )
        }
    }
}

// Columna derecha: método, efectivo, montos rápidos, cambio
// y botones. Todo visible sin desplazar en horizontal.
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ControlesCobro(
    formaPago: String,
    onFormaPago: (String) -> Unit,
    esEfectivo: Boolean,
    recibidoTexto: String,
    onRecibido: (String) -> Unit,
    total: Long,
    recibido: Long?,
    cambio: Long?,
    diaCerrado: Boolean,
    procesando: Boolean,
    puedeConfirmar: Boolean,
    faltaPesar: Boolean = false,
    dividido: Boolean = false,
    onDividido: (Boolean) -> Unit = {},
    filasDividido: List<FilaPagoDividido> = emptyList(),
    onFilasDividido: (List<FilaPagoDividido>) -> Unit = {},
    montosDividido: List<Long?> = emptyList(),
    sobraCentavos: Long = 0,
    errorCobro: String? = null,
    eleccionTicket: String = "NO",
    onEleccionTicket: (String) -> Unit = {},
    hayImpresora: Boolean = false,
    puedeCompartir: Boolean = false,
    onConfirmar: () -> Unit,
    onVolver: () -> Unit,
    conAlturaFija: Boolean,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = !dividido &&
                    formaPago == FormaPago.EFECTIVO,
                onClick = {
                    onDividido(false)
                    onFormaPago(FormaPago.EFECTIVO)
                },
                label = { Text("Efectivo", fontSize = 16.sp) }
            )
            FilterChip(
                selected = !dividido &&
                    formaPago == FormaPago.TARJETA,
                onClick = {
                    onDividido(false)
                    onFormaPago(FormaPago.TARJETA)
                },
                label = { Text("Tarjeta", fontSize = 16.sp) }
            )
            FilterChip(
                selected = !dividido &&
                    formaPago == FormaPago.TRANSFERENCIA,
                onClick = {
                    onDividido(false)
                    onFormaPago(FormaPago.TRANSFERENCIA)
                },
                label = { Text("Transferencia", fontSize = 16.sp) }
            )
            FilterChip(
                selected = dividido,
                onClick = { onDividido(true) },
                label = { Text("Dividir", fontSize = 16.sp) }
            )
        }
        Spacer(Modifier.height(if (dividido) 4.dp else 10.dp))

        if (sobraCentavos > 0) {
            Text(
                "⚠ Sobra ${pesos(sobraCentavos)} ya abonado: " +
                    "lo abonado pasa del total. Revisa el " +
                    "ticket antes de cobrar.",
                color = RojoError,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
            Spacer(Modifier.height(8.dp))
        }
        if (errorCobro != null) {
            Text(
                errorCobro, color = RojoError,
                fontWeight = FontWeight.Bold, fontSize = 15.sp
            )
            Spacer(Modifier.height(8.dp))
        }

        if (dividido) {
            // Todo en una pantalla, sin scroll: cada pago en
            // una linea (metodo + monto), resto prellenado
            // editable. Compilacion 10: el billete va SOLO
            // en las filas en efectivo, cada una con su
            // cambio (pueden ser dos personas); tarjeta y
            // transferencia no muestran billete. Campos de
            // 64dp (56 con 3-4 pagos) para que la etiqueta
            // no corte los numeros.
            val alturaCampo = if (filasDividido.size <= 2)
                AlturaCampoGarza else 56.dp
            Column(
                modifier = if (conAlturaFija)
                    Modifier.weight(1f) else Modifier
            ) {
                filasDividido.forEachIndexed { indice, fila ->
                    val esResto =
                        indice == filasDividido.lastIndex
                    val montoFila = montosDividido
                        .getOrNull(indice)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        verticalAlignment =
                            Alignment.CenterVertically,
                        horizontalArrangement =
                            Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            FormaPago.EFECTIVO to "Efectivo",
                            FormaPago.TARJETA to "Tarjeta",
                            FormaPago.TRANSFERENCIA to "Transf."
                        ).forEach { (forma, etiqueta) ->
                            FilterChip(
                                selected =
                                    fila.formaPago == forma,
                                onClick = {
                                    onFilasDividido(
                                        filasDividido
                                            .mapIndexed { i, f ->
                                                if (i == indice)
                                                    f.copy(
                                                        formaPago =
                                                            forma,
                                                        billeteTexto =
                                                            if (forma ==
                                                                FormaPago
                                                                    .EFECTIVO
                                                            ) f.billeteTexto
                                                            else ""
                                                    )
                                                else f
                                            }
                                    )
                                },
                                label = {
                                    Text(
                                        etiqueta,
                                        fontSize = 14.sp
                                    )
                                }
                            )
                        }
                        OutlinedTextField(
                            value = if (esResto &&
                                fila.restoAutomatico
                            ) textoDeCentavos(
                                (montoFila ?: 0L)
                                    .coerceAtLeast(0)
                            ) else fila.texto,
                            onValueChange = { texto ->
                                onFilasDividido(
                                    filasDividido
                                        .mapIndexed { i, f ->
                                            when {
                                                i == indice ->
                                                    f.copy(
                                                        texto =
                                                            texto,
                                                        restoAutomatico =
                                                            false
                                                    )
                                                i == filasDividido
                                                    .lastIndex ->
                                                    f.copy(
                                                        restoAutomatico =
                                                            true
                                                    )
                                                else -> f
                                            }
                                        }
                                )
                            },
                            label = {
                                Text(
                                    if (esResto)
                                        "Resto ($)"
                                    else "Monto ($)",
                                    fontSize = 13.sp
                                )
                            },
                            singleLine = true,
                            isError = montoFila == null ||
                                montoFila <= 0,
                            textStyle = TextStyle(
                                fontSize = 18.sp,
                                lineHeight = 24.sp
                            ),
                            shape = FormaGarza,
                            keyboardOptions = KeyboardOptions(
                                keyboardType =
                                    KeyboardType.Decimal
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = alturaCampo)
                        )
                        if (filasDividido.size > 2) {
                            TextButton(
                                onClick = {
                                    val restantes =
                                        filasDividido
                                            .filterIndexed {
                                                i, _ ->
                                                i != indice
                                            }
                                    onFilasDividido(
                                        restantes.mapIndexed {
                                            i, f ->
                                            if (i ==
                                                restantes
                                                    .lastIndex
                                            ) f.copy(
                                                restoAutomatico =
                                                    true
                                            ) else f
                                        }
                                    )
                                },
                                contentPadding =
                                    PaddingValues(
                                        horizontal = 4.dp,
                                        vertical = 2.dp
                                    )
                            ) {
                                Text(
                                    "\u2715",
                                    color = RojoError,
                                    fontSize = 16.sp
                                )
                            }
                        }
                    }
                    if (fila.formaPago ==
                        FormaPago.EFECTIVO
                    ) {
                        val billete = if (
                            fila.billeteTexto.isBlank()
                        ) null else textoAPesosCentavos(
                            fila.billeteTexto
                        )
                        val cambioFila = if (billete == null ||
                            montoFila == null
                        ) null else billete - montoFila
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = 12.dp,
                                    top = 2.dp,
                                    bottom = 3.dp
                                ),
                            verticalAlignment =
                                Alignment.CenterVertically,
                            horizontalArrangement =
                                Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = fila.billeteTexto,
                                onValueChange = { texto ->
                                    onFilasDividido(
                                        filasDividido
                                            .mapIndexed { i, f ->
                                                if (i == indice)
                                                    f.copy(
                                                        billeteTexto =
                                                            texto
                                                    )
                                                else f
                                            }
                                    )
                                },
                                label = {
                                    Text(
                                        "Billete recibido " +
                                            "(vacío = exacto)",
                                        fontSize = 13.sp
                                    )
                                },
                                singleLine = true,
                                isError =
                                    fila.billeteTexto
                                        .isNotBlank() &&
                                        (billete == null ||
                                            cambioFila == null ||
                                            cambioFila < 0),
                                textStyle = TextStyle(
                                    fontSize = 18.sp,
                                    lineHeight = 24.sp
                                ),
                                shape = FormaGarza,
                                keyboardOptions =
                                    KeyboardOptions(
                                        keyboardType =
                                            KeyboardType.Decimal
                                    ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = alturaCampo)
                            )
                            Text(
                                when {
                                    fila.billeteTexto
                                        .isBlank() ->
                                        "Exacto, sin cambio"
                                    cambioFila == null ->
                                        "Cambio: \u2014"
                                    cambioFila < 0 ->
                                        "Faltan " +
                                            pesos(-cambioFila)
                                    cambioFila == 0L ->
                                        "Exacto, sin cambio"
                                    else -> "Cambio: " +
                                        pesos(cambioFila)
                                },
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    cambioFila != null &&
                                        cambioFila < 0 ->
                                        RojoError
                                    fila.billeteTexto
                                        .isBlank() ->
                                        CafeClaro
                                    else -> VerdeOscuro
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment =
                        Alignment.CenterVertically,
                    horizontalArrangement =
                        Arrangement.spacedBy(8.dp)
                ) {
                    if (filasDividido.size < 4) {
                        OutlinedButton(
                            onClick = {
                                onFilasDividido(
                                    filasDividido.dropLast(1) +
                                        FilaPagoDividido(
                                            FormaPago
                                                .TRANSFERENCIA
                                        ) +
                                        filasDividido.last()
                                            .copy(
                                                restoAutomatico =
                                                    true
                                            )
                                )
                            },
                            shape = FormaGarza,
                            contentPadding = PaddingValues(
                                horizontal = 12.dp,
                                vertical = 4.dp
                            ),
                            modifier = Modifier.height(44.dp)
                        ) { Text("+ Otro pago") }
                    }
                    val sumaDividido =
                        montosDividido.sumOf { it ?: 0L }
                    Text(
                        when {
                            sumaDividido == total ->
                                "Suma exacta " +
                                    pesos(total)
                            sumaDividido < total ->
                                "Faltan " +
                                    pesos(total - sumaDividido)
                            else -> "Sobran " +
                                pesos(sumaDividido - total)
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sumaDividido == total)
                            VerdeOscuro else RojoError,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else if (esEfectivo) {
            OutlinedTextField(
                value = recibidoTexto,
                onValueChange = onRecibido,
                label = { Text("Efectivo recibido ($)") },
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 20.sp,
                    lineHeight = 26.sp
                ),
                shape = FormaGarza,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
            )
            Spacer(Modifier.height(6.dp))
            // Billetes que se suman: toca los que te dan.
            // Exacto pone el total; Limpiar vuelve a cero
            // para teclear a mano si hace falta.
            fun sumarBillete(pesosBillete: Long) {
                val actual = recibido ?: 0L
                val nuevo = actual + pesosBillete * 100
                onRecibido(
                    if (nuevo % 100L == 0L) (nuevo / 100).toString()
                    else String.format(
                        java.util.Locale.US, "%.2f", nuevo / 100.0
                    )
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        onRecibido(
                            String.format(
                                java.util.Locale.US, "%.2f",
                                total / 100.0
                            )
                        )
                    },
                    modifier = Modifier.weight(1.3f).height(46.dp)
                ) {
                    Text(
                        "Exacto " +
                            pesos(total).removeSuffix(".00"),
                        fontWeight = FontWeight.Bold
                    )
                }
                listOf(20L, 50L, 100L).forEach { billete ->
                    OutlinedButton(
                        onClick = { sumarBillete(billete) },
                        modifier = Modifier.weight(1f)
                            .height(46.dp)
                    ) {
                        Text(
                            "$" + billete,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(200L, 500L, 1000L).forEach { billete ->
                    OutlinedButton(
                        onClick = { sumarBillete(billete) },
                        modifier = Modifier.weight(1f)
                            .height(46.dp)
                    ) {
                        Text(
                            "$" + billete,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                OutlinedButton(
                    onClick = { onRecibido("") },
                    modifier = Modifier.weight(1.3f)
                        .height(46.dp)
                ) { Text("Limpiar") }
            }
            Spacer(Modifier.height(6.dp))
            when {
                recibido == null -> Text(
                    "Cambio: —",
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    color = CafeClaro
                )
                cambio!! < 0 -> Text(
                    "Faltan ${pesos(-cambio)}",
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = RojoError
                )
                cambio == 0L -> Text(
                    "Exacto, sin cambio",
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = VerdeOscuro
                )
                else -> Text(
                    "Cambio: ${pesos(cambio)}",
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Bold,
                    color = VerdeOscuro
                )
            }
        } else {
            Text(
                if (formaPago == FormaPago.TRANSFERENCIA)
                    "Pago por transferencia: no entra a caja " +
                        "ni se da cambio."
                else "Pago con tarjeta: no se da cambio.",
                fontSize = 16.sp,
                color = CafeClaro
            )
        }

        if (diaCerrado) {
            Spacer(Modifier.height(8.dp))
            Text(
                "El día ya está cerrado. No se puede cobrar hoy.",
                color = RojoError,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(10.dp))
        // Eleccion de ticket integrada (37): tres botones
        // enormes, No preseleccionado. Confirmar cobra y
        // ejecuta esto; no sale otra pantallita.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "NO" to "No imprimir",
                "IMPRIMIR" to "Imprimir",
                "COMPARTIR" to "Compartir"
            ).forEach { (valor, etiqueta) ->
                val habilitado = when (valor) {
                    "IMPRIMIR" -> hayImpresora
                    "COMPARTIR" -> puedeCompartir
                    else -> true
                }
                FilterChip(
                    selected = eleccionTicket == valor,
                    enabled = habilitado,
                    onClick = { onEleccionTicket(valor) },
                    label = {
                        Text(
                            etiqueta,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                )
            }
        }
        if (conAlturaFija) Spacer(Modifier.height(6.dp))
        else Spacer(Modifier.height(16.dp))
        BotonGrande(
            texto = when {
                procesando -> "Cobrando..."
                faltaPesar -> "Pesa primero para cobrar"
                eleccionTicket == "COMPARTIR" ->
                    "Confirmar y compartir ${pesos(total)}"
                eleccionTicket == "IMPRIMIR" ->
                    "Confirmar e imprimir ${pesos(total)}"
                else -> "Confirmar cobro ${pesos(total)}"
            },
            onClick = onConfirmar,
            modifier = Modifier.fillMaxWidth(),
            habilitado = puedeConfirmar
        )
        Spacer(Modifier.height(8.dp))
        BotonSecundarioGarza(
            texto = "Volver a Ventas (no se borra el ticket)",
            onClick = onVolver,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
