package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.room.withTransaction
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.Devolucion
import com.garza.tortilleriaerp.data.EstadoTicket
import com.garza.tortilleriaerp.data.FormaPago
import com.garza.tortilleriaerp.data.PagoTicket
import com.garza.tortilleriaerp.data.Ticket
import com.garza.tortilleriaerp.data.TicketDetalle
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.programarSubidaVentas
import com.garza.tortilleriaerp.data.registrarAbono
import com.garza.tortilleriaerp.data.saldoCentavos
import com.garza.tortilleriaerp.data.textoFormaPago
import com.garza.tortilleriaerp.util.cantidadTexto
import com.garza.tortilleriaerp.util.fechaHoraTexto
import com.garza.tortilleriaerp.util.hoyFechaDia
import com.garza.tortilleriaerp.util.pesos
import com.garza.tortilleriaerp.util.rangoDelDia
import com.garza.tortilleriaerp.util.subtotalCentavos
import com.garza.tortilleriaerp.util.textoAPesosCentavos
import kotlinx.coroutines.launch
import java.util.UUID

/*
 * Menú de Ventas 5c — Recibos (ficha en 18-fichas-pantallas-pendientes.txt).
 * Por defecto los tickets con movimiento de hoy; búsqueda por
 * cliente o folio en todo el historial, incluidos POR_COBRAR.
 * Devolución total o parcial con motivo; el ticket queda DEVUELTO
 * o DEVUELTO_PARCIAL, nunca se borra. Si recibió efectivo, la
 * devolución sale de la caja de hoy.
 * A un POR_COBRAR se le registran abonos parciales (efectivo,
 * tarjeta o transferencia) hasta que el saldo llega a cero.
 */
@Composable
fun RecibosScreen(
    db: AppDatabase,
    usuario: Usuario,
    onVolver: () -> Unit,
    // Reimpresión (paso 5). En el paso 4 va null y no se muestra.
    onReimprimir: ((folio: Long) -> Unit)? = null,
    // Con el día cerrado no se registran abonos (paso 5 lo pasa).
    diaCerrado: Boolean = false,
    // Recibo de abono impreso (paso 5). Siempre se pregunta antes.
    onImprimirAbono: ((folio: Long) -> Unit)? = null,
    // Compartir ticket como imagen/texto (22).
    onCompartir: ((folio: Long) -> Unit)? = null
) {
    var busqueda by remember { mutableStateOf("") }
    var seleccionado by remember { mutableStateOf<Ticket?>(null) }

    val (desde, hasta) = remember { rangoDelDia(hoyFechaDia()) }
    val recibosHoy by db.ticketDao().recibosEntre(desde, hasta)
        .collectAsState(initial = emptyList())
    val resultadosBusqueda by db.ticketDao().buscarRecibos(busqueda.trim())
        .collectAsState(initial = emptyList())
    val recibos = if (busqueda.isBlank()) recibosHoy else resultadosBusqueda

    val ticket = seleccionado
    if (ticket != null) {
        DetalleRecibo(
            db = db,
            usuario = usuario,
            ticketInicial = ticket,
            onVolver = { seleccionado = null },
            onReimprimir = onReimprimir,
            diaCerrado = diaCerrado,
            onImprimirAbono = onImprimirAbono,
            onCompartir = onCompartir
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        EncabezadoGarza(titulo = "Recibos", onVolver = onVolver)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            OutlinedTextField(
                value = busqueda,
                onValueChange = { busqueda = it },
                label = { Text("Buscar por cliente o folio") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            if (recibos.isEmpty()) {
                Text(
                    if (busqueda.isBlank())
                        "Hoy todavía no hay tickets con movimiento"
                    else "Sin resultados para \"$busqueda\"",
                    color = CafeClaro,
                    fontSize = 16.sp
                )
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(recibos, key = { it.id }) { recibo ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { seleccionado = recibo },
                        colors = CardDefaults.cardColors(
                            containerColor = SuperficieGarza
                        ),
                        elevation = CardDefaults.cardElevation(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "#${recibo.id} • ${recibo.cliente}",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CafeGarza
                                )
                                Text(
                                    fechaHoraTexto(
                                        recibo.fechaHoraCobro
                                            ?: recibo.fechaHoraCreacion
                                    ) + " • " +
                                        textoFormaPago(recibo.formaPago),
                                    fontSize = 13.sp,
                                    color = CafeClaro
                                )
                                if (recibo.estado == EstadoTicket.POR_COBRAR) {
                                    Text(
                                        "POR COBRAR • Saldo " +
                                            pesos(recibo.saldoCentavos()) +
                                            if (recibo.montoAbonadoCentavos > 0)
                                                " (abonado " + pesos(
                                                    recibo.montoAbonadoCentavos
                                                ) + ")"
                                            else "",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CafeGarza
                                    )
                                } else if (
                                    recibo.estado != EstadoTicket.COBRADO
                                ) {
                                    Text(
                                        if (recibo.estado == EstadoTicket.DEVUELTO)
                                            "DEVUELTO"
                                        else "DEVUELTO PARCIAL " +
                                            "(${pesos(recibo.montoDevueltoCentavos)})",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = RojoError
                                    )
                                }
                            }
                            Text(
                                pesos(
                                    if (recibo.estado ==
                                        EstadoTicket.POR_COBRAR
                                    ) recibo.saldoCentavos()
                                    else recibo.totalCentavos
                                ),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = VerdeOscuro
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetalleRecibo(
    db: AppDatabase,
    usuario: Usuario,
    ticketInicial: Ticket,
    onVolver: () -> Unit,
    onReimprimir: ((folio: Long) -> Unit)? = null,
    diaCerrado: Boolean = false,
    onImprimirAbono: ((folio: Long) -> Unit)? = null,
    onCompartir: ((folio: Long) -> Unit)? = null
) {
    val alcance = rememberCoroutineScope()
    var ticket by remember { mutableStateOf(ticketInicial) }
    var detalles by remember { mutableStateOf<List<TicketDetalle>>(emptyList()) }
    var devoluciones by remember { mutableStateOf<List<Devolucion>>(emptyList()) }
    var pagos by remember { mutableStateOf<List<PagoTicket>>(emptyList()) }
    var abonoTexto by remember { mutableStateOf("") }
    var abonoForma by remember { mutableStateOf(FormaPago.EFECTIVO) }
    var preguntarImprimirAbono by remember { mutableStateOf(false) }
    var motivo by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmarTotal by remember { mutableStateOf(false) }
    var procesando by remember { mutableStateOf(false) }
    // Cantidad a devolver por línea (texto, para el campo de cada línea).
    val cantidades = remember { mutableStateMapOf<Long, String>() }

    fun recargar() {
        alcance.launch {
            db.ticketDao().porId(ticketInicial.id)?.let { ticket = it }
            detalles = db.ticketDetalleDao().deTicket(ticketInicial.id)
            devoluciones = db.devolucionDao().deTicket(ticketInicial.id)
            pagos = db.pagoTicketDao().deTicket(ticketInicial.id)
        }
    }
    LaunchedEffect(ticketInicial.id) { recargar() }

    val restante = ticket.totalCentavos - ticket.montoDevueltoCentavos
    val puedeDevolver = restante > 0 &&
        (ticket.estado == EstadoTicket.COBRADO ||
            ticket.estado == EstadoTicket.DEVUELTO_PARCIAL)
    val esPorCobrar = ticket.estado == EstadoTicket.POR_COBRAR

    // Monto de la devolución parcial según cantidades escritas.
    fun montoParcial(): Long = detalles.sumOf { linea ->
        val cantidad = cantidades[linea.id]
            ?.trim()?.replace(",", ".")?.toDoubleOrNull() ?: 0.0
        if (cantidad > 0) subtotalCentavos(cantidad, linea.precioUnitarioCentavos)
        else 0L
    }

    fun registrarDevolucion(monto: Long, detalleTexto: String) {
        if (procesando) return
        procesando = true
        alcance.launch {
            val nuevoDevuelto = ticket.montoDevueltoCentavos + monto
            val nuevoEstado = if (nuevoDevuelto >= ticket.totalCentavos)
                EstadoTicket.DEVUELTO else EstadoTicket.DEVUELTO_PARCIAL
            db.withTransaction {
                db.devolucionDao().insertar(
                    Devolucion(
                        ticketId = ticket.id,
                        tipo = if (nuevoEstado == EstadoTicket.DEVUELTO)
                            "TOTAL" else "PARCIAL",
                        montoCentavos = monto,
                        motivo = motivo.trim(),
                        usuarioId = usuario.id,
                        fechaHora = System.currentTimeMillis(),
                        detalleLineas = detalleTexto,
                        uuid = UUID.randomUUID().toString(),
                        actualizadoEn = System.currentTimeMillis(),
                        pendienteSubir = true,
                        origenTablet = ticket.origenTablet
                    )
                )
                db.ticketDao().actualizar(
                    ticket.copy(
                        estado = nuevoEstado,
                        montoDevueltoCentavos = nuevoDevuelto,
                        uuid = ticket.uuid.takeIf { it.isNotBlank() }
                            ?: UUID.randomUUID().toString(),
                        actualizadoEn = System.currentTimeMillis(),
                        pendienteSubir = true
                    )
                )
            }
            // Subida automática (fase 2a), sin bloquear.
            programarSubidaVentas(db)
            procesando = false
            motivo = ""
            cantidades.clear()
            error = null
            recargar()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        EncabezadoGarza(
            titulo = "Recibo #${ticket.id}",
            onVolver = onVolver
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                "Cliente: ${ticket.cliente}",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
            Text(
                if (esPorCobrar)
                    "Por cobrar desde " +
                        fechaHoraTexto(ticket.fechaHoraCreacion) +
                        " • Saldo " + pesos(ticket.saldoCentavos())
                else "Cobrado: " + fechaHoraTexto(
                    ticket.fechaHoraCobro ?: ticket.fechaHoraCreacion
                ) + " • " + textoFormaPago(ticket.formaPago),
                color = CafeClaro
            )
            if (onReimprimir != null || onCompartir != null) {
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement =
                        Arrangement.spacedBy(8.dp)
                ) {
                    if (onReimprimir != null) {
                        OutlinedButton(
                            onClick = { onReimprimir(ticket.id) }
                        ) {
                            Text(
                                if (esPorCobrar) "Imprimir cuenta"
                                else "Reimprimir recibo"
                            )
                        }
                    }
                    if (onCompartir != null) {
                        OutlinedButton(
                            onClick = { onCompartir(ticket.id) }
                        ) { Text("Compartir") }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            detalles.forEach { linea ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            linea.nombreProducto,
                            fontWeight = FontWeight.Bold,
                            color = CafeGarza
                        )
                        Text(
                            "${cantidadTexto(linea.cantidad, linea.unidad)}" +
                                " x ${pesos(linea.precioUnitarioCentavos)}" +
                                " = ${pesos(linea.subtotalCentavos)}",
                            fontSize = 14.sp,
                            color = CafeClaro
                        )
                    }
                    if (puedeDevolver) {
                        OutlinedTextField(
                            value = cantidades[linea.id] ?: "",
                            onValueChange = { cantidades[linea.id] = it },
                            label = { Text("Devolver") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal
                            ),
                            modifier = Modifier.width(120.dp)
                        )
                    }
                }
                HorizontalDivider()
            }

            Spacer(Modifier.height(10.dp))
            if (ticket.descuentoCentavos > 0) {
                FilaMonto(
                    "Subtotal",
                    pesos(detalles.sumOf { it.subtotalCentavos })
                )
                FilaMonto(
                    "Descuento" + if (ticket.descuentoMotivo.isNotBlank())
                        " (${ticket.descuentoMotivo})" else "",
                    "-" + pesos(ticket.descuentoCentavos),
                    color = RojoError
                )
            }
            FilaMonto(
                if (esPorCobrar) "Total del ticket" else "Total cobrado",
                pesos(ticket.totalCentavos),
                negrita = true
            )
            if (ticket.montoAbonadoCentavos > 0) {
                FilaMonto("Abonado", pesos(ticket.montoAbonadoCentavos))
            }
            if (ticket.recibidoCentavos > 0) {
                FilaMonto(
                    "Pagaron con", pesos(ticket.recibidoCentavos)
                )
                FilaMonto("Cambio", pesos(ticket.cambioCentavos))
            }
            if (esPorCobrar) {
                FilaMonto(
                    "Saldo por cobrar",
                    pesos(ticket.saldoCentavos()),
                    negrita = true,
                    color = VerdeOscuro
                )
            }
            if (ticket.montoDevueltoCentavos > 0) {
                FilaMonto(
                    "Ya devuelto",
                    pesos(ticket.montoDevueltoCentavos),
                    color = RojoError
                )
                FilaMonto("Queda por devolver", pesos(restante))
            }

            if (devoluciones.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Devoluciones registradas",
                    fontWeight = FontWeight.Bold,
                    color = CafeGarza
                )
                devoluciones.forEach { devolucion ->
                    Text(
                        "${fechaHoraTexto(devolucion.fechaHora)} • " +
                            "${pesos(devolucion.montoCentavos)} • " +
                            devolucion.motivo +
                            if (devolucion.detalleLineas.isNotBlank())
                                " (${devolucion.detalleLineas})" else "",
                        fontSize = 14.sp,
                        color = CafeClaro
                    )
                }
            }

            if (pagos.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Pagos registrados",
                    fontWeight = FontWeight.Bold,
                    color = CafeGarza
                )
                pagos.forEach { pago ->
                    Text(
                        "${fechaHoraTexto(pago.fechaHora)} • " +
                            (if (pago.esAbono) "Abono" else "Pago") +
                            " ${pesos(pago.montoCentavos)} • " +
                            textoFormaPago(pago.formaPago),
                        fontSize = 14.sp,
                        color = CafeClaro
                    )
                }
            }

            if (esPorCobrar) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "Registrar abono",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = CafeGarza
                )
                Text(
                    "Saldo: ${pesos(ticket.saldoCentavos())}. " +
                        "El efectivo entra a la caja de hoy; tarjeta " +
                        "y transferencia quedan registradas sin " +
                        "tocar caja.",
                    fontSize = 14.sp,
                    color = CafeClaro
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = abonoTexto,
                    onValueChange = { abonoTexto = it },
                    label = { Text("Monto del abono ($)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            abonoTexto = String.format(
                                java.util.Locale.US, "%.2f",
                                ticket.saldoCentavos() / 100.0
                            )
                        }
                    ) { Text("Todo el saldo") }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FormaPago.TODAS.forEach { forma ->
                        FilterChip(
                            selected = abonoForma == forma,
                            onClick = { abonoForma = forma },
                            label = { Text(textoFormaPago(forma)) }
                        )
                    }
                }
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = RojoError)
                }
                if (diaCerrado) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "El día ya está cerrado: el abono se " +
                            "registra mañana.",
                        color = RojoError,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(12.dp))
                BotonGrande(
                    texto = "Registrar abono",
                    onClick = {
                        val monto = textoAPesosCentavos(abonoTexto)
                        when {
                            monto == null || monto <= 0 ->
                                error = "Pon un monto mayor que $0"
                            monto > ticket.saldoCentavos() ->
                                error = "El abono pasa del saldo (" +
                                    pesos(ticket.saldoCentavos()) + ")"
                            procesando -> Unit
                            else -> {
                                procesando = true
                                error = null
                                alcance.launch {
                                    val saldo = registrarAbono(
                                        db, ticket.id, monto,
                                        abonoForma, usuario.id
                                    )
                                    procesando = false
                                    if (saldo < 0) {
                                        error = "No se pudo registrar " +
                                            "el abono"
                                    } else {
                                        abonoTexto = ""
                                        recargar()
                                        if (onImprimirAbono != null) {
                                            preguntarImprimirAbono = true
                                        }
                                    }
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    habilitado = !procesando && !diaCerrado
                )
            }

            if (puedeDevolver) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "Hacer una devolución",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = CafeGarza
                )
                Text(
                    "Escribe cuánto se devuelve de cada línea (arriba) " +
                        "o devuelve todo lo que queda.",
                    fontSize = 14.sp,
                    color = CafeClaro
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = motivo,
                    onValueChange = { motivo = it },
                    label = { Text("Motivo (obligatorio)") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = RojoError)
                }
                Spacer(Modifier.height(12.dp))
                BotonGrande(
                    texto = "Devolver parcial ${pesos(montoParcial())}",
                    onClick = {
                        val monto = montoParcial()
                        val exceso = detalles.any { linea ->
                            val cantidad = cantidades[linea.id]
                                ?.trim()?.replace(",", ".")?.toDoubleOrNull()
                                ?: 0.0
                            cantidad > linea.cantidad
                        }
                        when {
                            motivo.isBlank() ->
                                error = "Pon el motivo de la devolución"
                            exceso ->
                                error = "No puedes devolver más de lo vendido " +
                                    "en una línea"
                            monto <= 0 ->
                                error = "Escribe cuánto se devuelve de " +
                                    "alguna línea"
                            monto > restante ->
                                error = "La devolución pasa de lo que queda " +
                                    "(${pesos(restante)})"
                            else -> {
                                val detalleTexto = detalles.mapNotNull { linea ->
                                    val cantidad = cantidades[linea.id]
                                        ?.trim()?.replace(",", ".")
                                        ?.toDoubleOrNull() ?: 0.0
                                    if (cantidad > 0)
                                        "${linea.nombreProducto} " +
                                            cantidadTexto(cantidad, linea.unidad)
                                    else null
                                }.joinToString(", ")
                                registrarDevolucion(monto, detalleTexto)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    habilitado = !procesando
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        if (motivo.isBlank()) {
                            error = "Pon el motivo de la devolución"
                        } else {
                            confirmarTotal = true
                        }
                    },
                    enabled = !procesando,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(
                        "Devolver todo lo que queda (${pesos(restante)})",
                        color = RojoError
                    )
                }
            } else if (!esPorCobrar) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "Este ticket ya se devolvió por completo.",
                    color = CafeClaro
                )
            }
        }
    }

    if (confirmarTotal) {
        AlertDialog(
            onDismissRequest = { confirmarTotal = false },
            title = { Text("Devolver ${pesos(restante)}") },
            text = {
                Text(
                    "Se registrará la devolución del ticket #${ticket.id} " +
                        "con motivo: ${motivo.trim()}" +
                        if (pagos.any {
                                it.formaPago == FormaPago.EFECTIVO
                            })
                            "\n\nEl dinero sale de la caja de hoy."
                        else "\n\nNo fue en efectivo: no toca la caja."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmarTotal = false
                    registrarDevolucion(restante, "Devolución total")
                }) { Text("Sí, devolver") }
            },
            dismissButton = {
                TextButton(onClick = { confirmarTotal = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Siempre se pregunta si se imprime (decisión de temotobi).
    if (preguntarImprimirAbono) {
        AlertDialog(
            onDismissRequest = { preguntarImprimirAbono = false },
            title = { Text("Abono registrado") },
            text = { Text("¿Imprimir el recibo de abono?") },
            confirmButton = {
                TextButton(onClick = {
                    preguntarImprimirAbono = false
                    onImprimirAbono?.invoke(ticket.id)
                }) { Text("Sí, imprimir") }
            },
            dismissButton = {
                TextButton(onClick = {
                    preguntarImprimirAbono = false
                }) { Text("No") }
            }
        )
    }
}
