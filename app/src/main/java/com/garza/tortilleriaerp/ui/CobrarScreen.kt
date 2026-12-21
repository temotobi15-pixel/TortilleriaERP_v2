package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.Color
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
import com.garza.tortilleriaerp.data.guardarTicket
import com.garza.tortilleriaerp.util.cantidadTexto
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
    onImprimir: ((folio: Long) -> Unit)? = null
) {
    val alcance = rememberCoroutineScope()
    var formaPago by remember { mutableStateOf(FormaPago.EFECTIVO) }
    var recibidoTexto by remember { mutableStateOf("") }
    var procesando by remember { mutableStateOf(false) }
    var folioParaImprimir by remember { mutableStateOf<Long?>(null) }
    var folioSinImpresora by remember { mutableStateOf<Long?>(null) }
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
    val puedeConfirmar = !procesando && !diaCerrado && !faltaPesar &&
        (!esEfectivo || (recibido != null && recibido >= total))

    // Cobro expres (compilacion 5): botones de billetes
    // comunes que se SUMAN al tocarlos (200 + 200 = 400),
    // mas Exacto. En temporada casi nunca hay que teclear.

    fun confirmar() {
        if (!puedeConfirmar) return
        procesando = true
        alcance.launch {
            val folio = guardarTicket(
                db, borradorEfectivo, EstadoTicket.COBRADO, formaPago,
                usuario.id,
                recibidoCentavos = if (esEfectivo)
                    recibido ?: total else 0,
                cambioCentavos = if (esEfectivo)
                    (cambio ?: 0).coerceAtLeast(0) else 0
            )
            procesando = false
            // Siempre preguntar antes de imprimir si hay una
            // impresora guardada en Diseño del ticket. Sin
            // impresora, aviso breve y la venta sigue normal.
            if (onImprimir != null &&
                !configuracion?.impresoraMac.isNullOrBlank()
            ) {
                folioParaImprimir = folio
            } else {
                folioSinImpresora = folio
            }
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
                        onConfirmar = { confirmar() },
                        onVolver = onVolver,
                        conAlturaFija = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    // Sin impresora configurada: aviso breve, no bloquea nada.
    val folioAviso = folioSinImpresora
    if (folioAviso != null) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Ticket #$folioAviso cobrado") },
            text = {
                Text(
                    "Sin impresora configurada. Se elige en " +
                        "Diseño del ticket."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    folioSinImpresora = null
                    onCobrado(folioAviso)
                }) { Text("Aceptar") }
            }
        )
    }

    // Preguntar siempre antes de imprimir (paso 5).
    val folio = folioParaImprimir
    if (folio != null) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Ticket #$folio cobrado") },
            text = { Text("¿Imprimir ticket?") },
            confirmButton = {
                TextButton(onClick = {
                    folioParaImprimir = null
                    onImprimir?.invoke(folio)
                    onCobrado(folio)
                }) { Text("Sí, imprimir") }
            },
            dismissButton = {
                TextButton(onClick = {
                    folioParaImprimir = null
                    onCobrado(folio)
                }) { Text("No") }
            }
        )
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
                    horizontal = 16.dp, vertical = 8.dp
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    if (borrador.montoAbonadoCentavos > 0)
                        "Saldo a cobrar" else "Total a cobrar",
                    color = CafeClaro,
                    fontSize = 16.sp
                )
                Text(
                    pesos(total) +
                        if (borrador.tienePorPesar)
                            " + por pesar" else "",
                    fontSize = 36.sp,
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
@OptIn(ExperimentalMaterial3Api::class)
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
    onConfirmar: () -> Unit,
    onVolver: () -> Unit,
    conAlturaFija: Boolean,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = formaPago == FormaPago.EFECTIVO,
                onClick = { onFormaPago(FormaPago.EFECTIVO) },
                label = { Text("Efectivo", fontSize = 16.sp) }
            )
            FilterChip(
                selected = formaPago == FormaPago.TARJETA,
                onClick = { onFormaPago(FormaPago.TARJETA) },
                label = { Text("Tarjeta", fontSize = 16.sp) }
            )
            FilterChip(
                selected = formaPago == FormaPago.TRANSFERENCIA,
                onClick = { onFormaPago(FormaPago.TRANSFERENCIA) },
                label = { Text("Transferencia", fontSize = 16.sp) }
            )
        }
        Spacer(Modifier.height(10.dp))

        if (esEfectivo) {
            OutlinedTextField(
                value = recibidoTexto,
                onValueChange = onRecibido,
                label = { Text("Efectivo recibido ($)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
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
                    modifier = Modifier.weight(1.3f)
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
                    ) {
                        Text(
                            "$" + billete,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(200L, 500L, 1000L).forEach { billete ->
                    OutlinedButton(
                        onClick = { sumarBillete(billete) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            "$" + billete,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                OutlinedButton(
                    onClick = { onRecibido("") },
                    modifier = Modifier.weight(1.3f)
                ) { Text("Limpiar") }
            }
            Text(
                "Toca los billetes que te dan: se suman solos.",
                color = CafeClaro,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(10.dp))
            when {
                recibido == null -> Text(
                    "Cambio: —",
                    fontSize = 22.sp,
                    color = CafeClaro
                )
                cambio!! < 0 -> Text(
                    "Faltan ${pesos(-cambio)}",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = RojoError
                )
                cambio == 0L -> Text(
                    "Exacto, sin cambio",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = VerdeOscuro
                )
                else -> Text(
                    "Cambio: ${pesos(cambio)}",
                    fontSize = 32.sp,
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

        if (conAlturaFija) Spacer(Modifier.weight(1f))
        else Spacer(Modifier.height(16.dp))
        BotonGrande(
            texto = when {
                procesando -> "Cobrando..."
                faltaPesar -> "Pesa primero para cobrar"
                else -> "Confirmar cobro ${pesos(total)}"
            },
            onClick = onConfirmar,
            modifier = Modifier.fillMaxWidth(),
            habilitado = puedeConfirmar
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = onVolver,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text("Volver a Ventas (no se borra el ticket)")
        }
    }
}
