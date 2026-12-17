package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
 * el saldo. El efectivo recibido y el cambio NO se guardan.
 * Al cobrar SIEMPRE se pregunta si se imprime el ticket
 * (decisión de temotobi, 2026-12-15). Doble toque no cobra dos veces.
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

    // Se cobra el saldo: total menos abonos ya recibidos.
    val total = borrador.saldoCentavos
    val recibido = textoAPesosCentavos(recibidoTexto)
    val esEfectivo = formaPago == FormaPago.EFECTIVO
    val cambio = if (esEfectivo && recibido != null) recibido - total else null
    val puedeConfirmar = !procesando && !diaCerrado &&
        (!esEfectivo || (recibido != null && recibido >= total))

    // Cantidades rápidas: Exacto y los billetes que cubren el total.
    val billetes = listOf(50L, 100L, 200L, 500L, 1000L)
    val rapidas = billetes
        .map { it * 100 }
        .filter { it > total }
        .take(3)

    fun confirmar() {
        if (!puedeConfirmar) return
        procesando = true
        alcance.launch {
            val folio = guardarTicket(
                db, borrador, EstadoTicket.COBRADO, formaPago, usuario.id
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
                .padding(16.dp)
        ) {
            val horizontal = maxWidth > maxHeight
            val contenido: @Composable () -> Unit = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        "Cliente: ${borrador.cliente}",
                        fontSize = 17.sp,
                        color = CafeGarza
                    )
                    Spacer(Modifier.height(8.dp))
                    borrador.lineas.forEach { linea ->
                        FilaMonto(
                            etiqueta = "${linea.nombre} — " +
                                "${cantidadTexto(linea.cantidad, linea.unidad)}" +
                                " x ${pesos(linea.precioUnitarioCentavos)}",
                            monto = pesos(linea.subtotalCentavos)
                        )
                    }
                    if (borrador.descuentoAplicadoCentavos > 0 ||
                        borrador.montoAbonadoCentavos > 0
                    ) {
                        Spacer(Modifier.height(8.dp))
                        FilaMonto(
                            "Subtotal", pesos(borrador.subtotalCentavos)
                        )
                        if (borrador.descuentoAplicadoCentavos > 0) {
                            FilaMonto(
                                "Descuento" +
                                    if (borrador.descuentoMotivo.isNotBlank())
                                        " (${borrador.descuentoMotivo})"
                                    else "",
                                "-" + pesos(
                                    borrador.descuentoAplicadoCentavos
                                ),
                                color = RojoError
                            )
                        }
                        FilaMonto(
                            "Total del ticket",
                            pesos(borrador.totalCentavos)
                        )
                        if (borrador.montoAbonadoCentavos > 0) {
                            FilaMonto(
                                "Ya abonado",
                                "-" + pesos(borrador.montoAbonadoCentavos)
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = Color.White
                        ),
                        elevation = CardDefaults.cardElevation(2.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                if (borrador.montoAbonadoCentavos > 0)
                                    "Saldo a cobrar" else "Total a cobrar",
                                color = CafeClaro
                            )
                            Text(
                                pesos(total),
                                fontSize = 42.sp,
                                fontWeight = FontWeight.Bold,
                                color = VerdeOscuro
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = formaPago == FormaPago.EFECTIVO,
                            onClick = { formaPago = FormaPago.EFECTIVO },
                            label = { Text("Efectivo", fontSize = 16.sp) }
                        )
                        FilterChip(
                            selected = formaPago == FormaPago.TARJETA,
                            onClick = { formaPago = FormaPago.TARJETA },
                            label = { Text("Tarjeta", fontSize = 16.sp) }
                        )
                        FilterChip(
                            selected = formaPago == FormaPago.TRANSFERENCIA,
                            onClick = {
                                formaPago = FormaPago.TRANSFERENCIA
                            },
                            label = {
                                Text("Transferencia", fontSize = 16.sp)
                            }
                        )
                    }
                    Spacer(Modifier.height(14.dp))

                    if (esEfectivo) {
                        OutlinedTextField(
                            value = recibidoTexto,
                            onValueChange = { recibidoTexto = it },
                            label = { Text("Efectivo recibido ($)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    recibidoTexto = String.format(
                                        java.util.Locale.US, "%.2f", total / 100.0
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Exacto") }
                            rapidas.forEach { monto ->
                                OutlinedButton(
                                    onClick = {
                                        recibidoTexto = (monto / 100).toString()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text(pesos(monto).removeSuffix(".00")) }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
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
                            fontSize = 17.sp,
                            color = CafeClaro
                        )
                    }

                    if (diaCerrado) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "El día ya está cerrado. No se puede cobrar hoy.",
                            color = RojoError,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(Modifier.height(20.dp))
                    BotonGrande(
                        texto = if (procesando) "Cobrando..."
                        else "Confirmar cobro ${pesos(total)}",
                        onClick = { confirmar() },
                        modifier = Modifier.fillMaxWidth(),
                        habilitado = puedeConfirmar
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onVolver,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text("Volver a Ventas (no se borra el ticket)")
                    }
                    Spacer(Modifier.width(0.dp))
                }
            }

            if (horizontal) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center
                ) { contenido() }
            } else {
                contenido()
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
