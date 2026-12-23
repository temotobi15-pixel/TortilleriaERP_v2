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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.CierreDia
import com.garza.tortilleriaerp.data.EstadoTicket
import com.garza.tortilleriaerp.data.FormaPago
import com.garza.tortilleriaerp.data.ResumenDia
import com.garza.tortilleriaerp.data.Rol
import com.garza.tortilleriaerp.data.Ticket
import com.garza.tortilleriaerp.data.TicketBorrador
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.VentaPorUsuario
import com.garza.tortilleriaerp.data.cargarBorrador
import com.garza.tortilleriaerp.data.programarSubidaVentas
import com.garza.tortilleriaerp.data.registrarAbono
import com.garza.tortilleriaerp.data.resumenDelDia
import com.garza.tortilleriaerp.data.saldoCentavos
import com.garza.tortilleriaerp.data.textoFormaPago
import com.garza.tortilleriaerp.util.fechaHoraTexto
import com.garza.tortilleriaerp.util.hoyFechaDia
import com.garza.tortilleriaerp.util.imprimirAbono
import com.garza.tortilleriaerp.util.imprimirCorte
import com.garza.tortilleriaerp.util.pesos
import com.garza.tortilleriaerp.util.rangoDelDia
import com.garza.tortilleriaerp.util.textoAPesosCentavos
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID

/*
 * Pantalla 7 — Administración (ficha en 18-fichas-pantallas-pendientes.txt),
 * recortada a ventas: totales de hoy, desglose de caja, ventas por
 * usuario (quién cobró), POR_COBRAR pendientes con botón Cobrar y
 * Cierre del día. Producción se agrega el próximo año.
 * Después del cierre no se registran ventas de ese día; el Admin
 * puede reabrir y queda registrado quién lo hizo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdministracionScreen(
    db: AppDatabase,
    usuario: Usuario,
    onVolver: () -> Unit,
    onCobrarPendiente: (TicketBorrador) -> Unit
) {
    val alcance = rememberCoroutineScope()
    var resumen by remember { mutableStateOf<ResumenDia?>(null) }
    var ventasPorUsuario by remember {
        mutableStateOf<List<VentaPorUsuario>>(emptyList())
    }
    var confirmarCierre by remember { mutableStateOf(false) }
    var efectivoContado by remember { mutableStateOf("") }
    val contexto = LocalContext.current
    var confirmarReapertura by remember { mutableStateOf(false) }
    var procesando by remember { mutableStateOf(false) }
    var ticketAbono by remember { mutableStateOf<Ticket?>(null) }
    var ticketAEliminar by remember { mutableStateOf<Ticket?>(null) }
    var abonoTexto by remember { mutableStateOf("") }
    var abonoForma by remember { mutableStateOf(FormaPago.EFECTIVO) }
    var abonoError by remember { mutableStateOf<String?>(null) }
    var folioImprimirAbono by remember { mutableStateOf<Long?>(null) }

    val porCobrar by db.ticketDao().porCobrar()
        .collectAsState(initial = emptyList())
    val cierreHoy by db.cierreDiaDao().observar(hoyFechaDia())
        .collectAsState(initial = null)
    val usuarios by db.usuarioDao().todos().collectAsState(initial = emptyList())
    val nombres = usuarios.associate { it.id to it.nombre }

    // Administracion GLOBAL (compilacion 11): tickets y pagos
    // de todas las cajas bajan por sincronizacion (70 dias);
    // aqui se desglosa por caja y vendedor. Lo de arriba
    // (resumen/cierre) sigue siendo solo de ESTA caja.
    val desde30 = remember {
        LocalDate.now().minusDays(30).toString()
    }
    val ticketsGlobales by db.ticketDao().desdeDiaTodos(desde30)
        .collectAsState(initial = emptyList())
    val pagosGlobales by db.pagoTicketDao().desdeDia(desde30)
        .collectAsState(initial = emptyList())
    var diasGlobal by remember { mutableStateOf(1) }
    val desdeGlobal = LocalDate.now()
        .minusDays((diasGlobal - 1).toLong()).toString()
    val pagosPeriodo = pagosGlobales
        .filter { it.fechaDia >= desdeGlobal }
    val ticketsPeriodo = ticketsGlobales
        .filter { it.fechaDia >= desdeGlobal }
    fun claveCaja(cajaUuid: String, origen: String): String =
        cajaUuid.ifBlank { "nombre:" + origen.ifBlank {
            "Caja sin nombre"
        } }
    val nombrePorCaja = (pagosPeriodo.map {
        claveCaja(it.cajaUuid, it.origenTablet) to it.origenTablet
    } + ticketsPeriodo.map {
        claveCaja(it.cajaUuid, it.origenTablet) to it.origenTablet
    }).filter { it.second.isNotBlank() }.toMap()
    val cajasGlobales = pagosPeriodo
        .groupBy { claveCaja(it.cajaUuid, it.origenTablet) }
        .map { (clave, pagos) ->
            Triple(
                nombrePorCaja[clave] ?: "Caja sin nombre",
                pagos,
                ticketsPeriodo.filter {
                    claveCaja(it.cajaUuid, it.origenTablet) == clave
                }
            )
        }.sortedByDescending { it.second.sumOf { p -> p.montoCentavos } }
    val vendedoresGlobales = pagosPeriodo
        .groupBy { it.usuarioId }
        .map { (id, pagos) ->
            Triple(
                nombres[id] ?: "Usuario",
                pagos.map { it.ticketId }.distinct().size,
                pagos.sumOf { it.montoCentavos }
            )
        }.sortedByDescending { it.third }

    fun recargar() {
        alcance.launch {
            resumen = resumenDelDia(db, hoyFechaDia())
            val (desde, hasta) = rangoDelDia(hoyFechaDia())
            ventasPorUsuario = db.pagoTicketDao().pagosPorUsuarioEntre(desde, hasta)
        }
    }
    LaunchedEffect(Unit) { recargar() }
    LaunchedEffect(porCobrar, cierreHoy) { recargar() }

    val diaCerrado = cierreHoy?.estaCerrado == true

    // Jefa (compilacion 13): solo numeros generales de hoy,
    // sin cierre, abonos ni desglose por caja/vendedor.
    if (usuario.rol == Rol.JEFA) {
        val pagosHoy = pagosGlobales.filter {
            it.fechaDia == hoyFechaDia()
        }
        Column(modifier = Modifier.fillMaxSize()) {
            EncabezadoGarza(
                titulo = "Números de hoy", onVolver = onVolver
            )
            Column(
                modifier = Modifier.fillMaxSize().padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    "Hoy · " + hoyFechaDia(), fontSize = 22.sp,
                    fontWeight = FontWeight.Bold, color = CafeGarza
                )
                TarjetaResumen(
                    titulo = "Cobrado hoy (" + pagosHoy.map {
                        it.ticketId
                    }.distinct().size + " tickets)",
                    valor = pesos(pagosHoy.sumOf { it.montoCentavos }),
                    modifier = Modifier.fillMaxWidth()
                )
                TarjetaResumen(
                    titulo = "En efectivo",
                    valor = pesos(pagosHoy.filter {
                        it.formaPago == FormaPago.EFECTIVO
                    }.sumOf { it.montoCentavos }),
                    modifier = Modifier.fillMaxWidth()
                )
                TarjetaResumen(
                    titulo = "Tarjeta y transferencia",
                    valor = pesos(pagosHoy.filter {
                        it.formaPago != FormaPago.EFECTIVO
                    }.sumOf { it.montoCentavos }),
                    modifier = Modifier.fillMaxWidth()
                )
                TarjetaResumen(
                    titulo = "Por cobrar (" + porCobrar.size + ")",
                    valor = pesos(porCobrar.sumOf {
                        it.saldoCentavos()
                    }),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Para asignar tareas entra a Actividades.",
                    fontSize = 16.sp, color = CafeClaro
                )
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        EncabezadoGarza(titulo = "Administración", onVolver = onVolver)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                "Hoy — esta caja · ${hoyFechaDia()}",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
            if (diaCerrado && cierreHoy != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "Día cerrado a las " +
                        fechaHoraTexto(cierreHoy!!.fechaHoraCierre) +
                        " por ${nombres[cierreHoy!!.cerradoPorId] ?: "Admin"}",
                    color = RojoError,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    alcance.launch {
                        imprimirCorte(contexto, db, hoyFechaDia())
                    }
                }) { Text("Imprimir corte del día") }
            }
            Spacer(Modifier.height(12.dp))

            val r = resumen
            if (r == null) {
                Text("Cargando...", color = CafeClaro)
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val columnas = if (maxWidth > 600.dp) 3 else 2
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val tarjetas = listOf(
                            "Ventas cobradas hoy" to
                                pesos(r.ventasTotalesCentavos),
                            "En efectivo" to pesos(r.ventasEfectivoCentavos),
                            "Con tarjeta" to pesos(r.ventasTarjetaCentavos),
                            "Transferencia" to
                                pesos(r.ventasTransferenciaCentavos),
                            "Devoluciones" to pesos(r.devolucionesCentavos),
                            "Dinero en caja" to pesos(r.dineroEnCajaCentavos),
                            "POR_COBRAR (${r.porCobrarCantidad})" to
                                pesos(r.porCobrarCentavos)
                        )
                        tarjetas.chunked(columnas).forEach { fila ->
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(10.dp)
                            ) {
                                fila.forEach { (titulo, valor) ->
                                    TarjetaResumen(
                                        titulo = titulo,
                                        valor = valor,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(columnas - fila.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = SuperficieGarza
                    ),
                    elevation = CardDefaults.cardElevation(2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            "Desglose de caja",
                            fontWeight = FontWeight.Bold,
                            color = CafeGarza
                        )
                        Spacer(Modifier.height(6.dp))
                        FilaMonto("Fondo inicial", pesos(r.fondoCentavos))
                        FilaMonto(
                            "Cobrado en efectivo (con abonos)",
                            pesos(r.ventasEfectivoCentavos)
                        )
                        FilaMonto("Entradas", pesos(r.entradasCentavos))
                        FilaMonto("Retiros", "-" + pesos(r.retirosCentavos))
                        FilaMonto(
                            "Devoluciones en efectivo",
                            "-" + pesos(r.devolucionesEfectivoCentavos)
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                        FilaMonto(
                            "Dinero en caja",
                            pesos(r.dineroEnCajaCentavos),
                            negrita = true,
                            color = VerdeOscuro
                        )
                    }
                }
            }


            Spacer(Modifier.height(20.dp))
            Text(
                "Global — todas las cajas",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
            Spacer(Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(1 to "Hoy", 7 to "7 días", 30 to "30 días")
                    .forEach { (dias, etiqueta) ->
                        FilterChip(
                            selected = diasGlobal == dias,
                            onClick = { diasGlobal = dias },
                            label = { Text(etiqueta) }
                        )
                    }
            }
            Spacer(Modifier.height(8.dp))
            if (pagosPeriodo.isEmpty()) {
                Text(
                    "Sin pagos en el periodo. Si otra caja " +
                        "vendió, revisa que haya sincronizado.",
                    color = CafeClaro
                )
            } else {
                FilaMonto(
                    "Cobrado global (" +
                        pagosPeriodo.map { it.ticketId }
                            .distinct().size + " tickets)",
                    pesos(pagosPeriodo.sumOf { it.montoCentavos }),
                    negrita = true,
                    color = VerdeOscuro
                )
                cajasGlobales.forEach { (nombre, pagos, tickets) ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        nombre,
                        fontWeight = FontWeight.Bold,
                        color = CafeGarza
                    )
                    FilaMonto(
                        "Cobrado (" +
                            pagos.map { it.ticketId }
                                .distinct().size + " tickets)",
                        pesos(pagos.sumOf { it.montoCentavos })
                    )
                    FilaMonto(
                        "Efectivo",
                        pesos(pagos.filter {
                            it.formaPago == FormaPago.EFECTIVO
                        }.sumOf { it.montoCentavos })
                    )
                    FilaMonto(
                        "Tarjeta",
                        pesos(pagos.filter {
                            it.formaPago == FormaPago.TARJETA
                        }.sumOf { it.montoCentavos })
                    )
                    FilaMonto(
                        "Transferencia",
                        pesos(pagos.filter {
                            it.formaPago ==
                                FormaPago.TRANSFERENCIA
                        }.sumOf { it.montoCentavos })
                    )
                    FilaMonto(
                        "De eso, abonos",
                        pesos(pagos.filter { it.esAbono }
                            .sumOf { it.montoCentavos })
                    )
                    val porCobrarCaja = tickets.filter {
                        it.estado == EstadoTicket.POR_COBRAR
                    }
                    if (porCobrarCaja.isNotEmpty()) {
                        FilaMonto(
                            "Por cobrar (" +
                                porCobrarCaja.size + ")",
                            pesos(porCobrarCaja.sumOf {
                                it.saldoCentavos()
                            })
                        )
                    }
                    val devuelto = tickets.sumOf {
                        it.montoDevueltoCentavos
                    }
                    if (devuelto > 0) {
                        FilaMonto(
                            "Devuelto",
                            "-" + pesos(devuelto)
                        )
                    }
                    val eliminados = tickets.count {
                        it.estado == EstadoTicket.ELIMINADO
                    }
                    if (eliminados > 0) {
                        FilaMonto(
                            "Tickets eliminados",
                            eliminados.toString()
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Por vendedor (global)",
                    fontWeight = FontWeight.Bold,
                    color = CafeGarza
                )
                Spacer(Modifier.height(6.dp))
                vendedoresGlobales.forEach { (nombre, tickets, total) ->
                    FilaMonto(
                        "$nombre ($tickets tickets)",
                        pesos(total)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                "Ventas por usuario hoy (esta caja)",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
            Spacer(Modifier.height(6.dp))
            if (ventasPorUsuario.isEmpty()) {
                Text("Hoy todavía no hay ventas cobradas.", color = CafeClaro)
            } else {
                ventasPorUsuario.forEach { venta ->
                    FilaMonto(
                        "${nombres[venta.usuarioId] ?: "Usuario"} " +
                            "(${venta.tickets} tickets)",
                        pesos(venta.totalCentavos)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                "POR_COBRAR pendientes",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
            Spacer(Modifier.height(6.dp))
            if (porCobrar.isEmpty()) {
                Text("Sin pendientes. Todo cobrado.", color = CafeClaro)
            } else {
                porCobrar.forEach { ticket ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = SuperficieGarza
                        ),
                        elevation = CardDefaults.cardElevation(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "#${ticket.id} • ${ticket.cliente}",
                                    fontWeight = FontWeight.Bold,
                                    color = CafeGarza
                                )
                                Text(
                                    fechaHoraTexto(ticket.fechaHoraCreacion) +
                                        (if (ticket.origenTablet.isNotBlank())
                                            " • " + ticket.origenTablet
                                        else "") +
                                        if (ticket.montoAbonadoCentavos > 0)
                                            " • abonado " + pesos(
                                                ticket.montoAbonadoCentavos
                                            ) + " de " +
                                                pesos(ticket.totalCentavos)
                                        else "",
                                    fontSize = 13.sp,
                                    color = CafeClaro
                                )
                            }
                            Text(
                                pesos(ticket.saldoCentavos()),
                                fontWeight = FontWeight.Bold,
                                color = VerdeOscuro
                            )
                            // Con abono tambien, si es
                            // Admin (23), igual que Ventas.
                            if (ticket.montoAbonadoCentavos == 0L ||
                                usuario.rol == Rol.ADMIN
                            ) {
                                IconButton(onClick = {
                                    ticketAEliminar = ticket
                                }) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription =
                                            "Eliminar ticket guardado",
                                        tint = RojoError
                                    )
                                }
                            }
                            Spacer(Modifier.padding(horizontal = 6.dp))
                            OutlinedButton(
                                onClick = {
                                    ticketAbono = ticket
                                    abonoTexto = ""
                                    abonoError = null
                                },
                                enabled = !diaCerrado
                            ) { Text("Abonar") }
                            Spacer(Modifier.padding(horizontal = 3.dp))
                            BotonGrande(
                                texto = "Cobrar",
                                onClick = {
                                    alcance.launch {
                                        onCobrarPendiente(
                                            cargarBorrador(db, ticket)
                                        )
                                    }
                                },
                                habilitado = !diaCerrado
                            )
                        }
                    }
                }
                if (diaCerrado) {
                    Text(
                        "El día está cerrado: estos pendientes se cobran " +
                            "mañana y entran a la caja de mañana.",
                        fontSize = 14.sp,
                        color = CafeClaro
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            if (!diaCerrado) {
                BotonGrande(
                    texto = "Cierre del día",
                    onClick = { confirmarCierre = true },
                    modifier = Modifier.fillMaxWidth(),
                    color = CafeGarza,
                    habilitado = !procesando
                )
            } else {
                OutlinedButton(
                    onClick = { confirmarReapertura = true },
                    enabled = !procesando,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) { Text("Reabrir el día (solo Admin)") }
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    if (confirmarCierre && resumen != null) {
        val r = resumen!!
        AlertDialog(
            onDismissRequest = { confirmarCierre = false },
            title = { Text("Cerrar el día") },
            text = {
                Column {
                    FilaMonto(
                        "Ventas cobradas",
                        pesos(r.ventasTotalesCentavos)
                    )
                    FilaMonto("En efectivo", pesos(r.ventasEfectivoCentavos))
                    FilaMonto("Con tarjeta", pesos(r.ventasTarjetaCentavos))
                    FilaMonto(
                        "Por transferencia",
                        pesos(r.ventasTransferenciaCentavos)
                    )
                    if (r.abonosCentavos > 0) {
                        FilaMonto(
                            "De eso, abonos", pesos(r.abonosCentavos)
                        )
                    }
                    if (r.descuentosCentavos > 0) {
                        FilaMonto(
                            "Descuentos dados",
                            pesos(r.descuentosCentavos)
                        )
                    }
                    FilaMonto(
                        "Devoluciones",
                        "-" + pesos(r.devolucionesCentavos)
                    )
                    FilaMonto(
                        "Dinero en caja",
                        pesos(r.dineroEnCajaCentavos),
                        negrita = true
                    )
                    FilaMonto(
                        "POR_COBRAR que quedan",
                        pesos(r.porCobrarCentavos)
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = efectivoContado,
                        onValueChange = { efectivoContado = it },
                        label = {
                            Text("Efectivo contado en caja ($, opcional)")
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    val contadoCentavos = efectivoContado.trim()
                        .replace(",", ".").toDoubleOrNull()
                        ?.let { Math.round(it * 100) }
                    if (contadoCentavos != null) {
                        FilaMonto(
                            "Diferencia (contado - sistema)",
                            pesos(contadoCentavos - r.dineroEnCajaCentavos),
                            negrita = true
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Después del cierre ya no se registran ventas " +
                            "de hoy. Los POR_COBRAR se pueden cobrar mañana."
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmarCierre = false
                    if (procesando) return@TextButton
                    procesando = true
                    alcance.launch {
                        val cierre = CierreDia(
                            fechaDia = hoyFechaDia(),
                            fondoCentavos = r.fondoCentavos,
                            ventasEfectivoCentavos = r.ventasEfectivoCentavos,
                            ventasTarjetaCentavos = r.ventasTarjetaCentavos,
                            ventasTransferenciaCentavos =
                                r.ventasTransferenciaCentavos,
                            abonosCentavos = r.abonosCentavos,
                            descuentosCentavos = r.descuentosCentavos,
                            devolucionesEfectivoCentavos =
                                r.devolucionesEfectivoCentavos,
                            entradasCentavos = r.entradasCentavos,
                            retirosCentavos = r.retirosCentavos,
                            dineroEnCajaCentavos = r.dineroEnCajaCentavos,
                            efectivoRealCentavos = efectivoContado.trim()
                                .replace(",", ".").toDoubleOrNull()
                                ?.let { Math.round(it * 100) },
                            diferenciaCentavos = efectivoContado.trim()
                                .replace(",", ".").toDoubleOrNull()
                                ?.let {
                                    Math.round(it * 100) -
                                        r.dineroEnCajaCentavos
                                },
                            porCobrarPendientesCentavos = r.porCobrarCentavos,
                            cerradoPorId = usuario.id,
                            fechaHoraCierre = System.currentTimeMillis(),
                            reabiertoPorId = null,
                            fechaHoraReapertura = null,
                            // Fase 2a: si el día se reabrió y se
                            // vuelve a cerrar, conserva su uuid.
                            uuid = db.cierreDiaDao()
                                .porDia(hoyFechaDia())?.uuid
                                ?.takeIf { it.isNotBlank() }
                                ?: UUID.randomUUID().toString(),
                            actualizadoEn = System.currentTimeMillis(),
                            pendienteSubir = true,
                            origenTablet = db.cierreDiaDao()
                                .porDia(hoyFechaDia())?.origenTablet
                                ?: ""
                        )
                        // Si el día se reabrió antes, se actualiza el registro.
                        if (db.cierreDiaDao().porDia(hoyFechaDia()) == null) {
                            db.cierreDiaDao().insertar(cierre)
                        } else {
                            db.cierreDiaDao().actualizar(cierre)
                        }
                        programarSubidaVentas(db)
                        procesando = false
                        recargar()
                    }
                }) { Text("Sí, cerrar el día") }
            },
            dismissButton = {
                TextButton(onClick = { confirmarCierre = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (confirmarReapertura && cierreHoy != null) {
        AlertDialog(
            onDismissRequest = { confirmarReapertura = false },
            title = { Text("Reabrir el día") },
            text = {
                Text(
                    "Se podrá vender y cobrar otra vez hoy. " +
                        "Queda registrado que ${usuario.nombre} reabrió."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmarReapertura = false
                    if (procesando) return@TextButton
                    procesando = true
                    alcance.launch {
                        db.cierreDiaDao().actualizar(
                            cierreHoy!!.copy(
                                reabiertoPorId = usuario.id,
                                fechaHoraReapertura =
                                    System.currentTimeMillis(),
                                uuid = cierreHoy!!.uuid
                                    .takeIf { it.isNotBlank() }
                                    ?: UUID.randomUUID().toString(),
                                actualizadoEn =
                                    System.currentTimeMillis(),
                                pendienteSubir = true
                            )
                        )
                        programarSubidaVentas(db)
                        procesando = false
                        recargar()
                    }
                }) { Text("Sí, reabrir") }
            },
            dismissButton = {
                TextButton(onClick = { confirmarReapertura = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Registrar abono a un POR_COBRAR desde Administracion.
    val aEliminar = ticketAEliminar
    if (aEliminar != null) {
        AlertDialog(
            onDismissRequest = { ticketAEliminar = null },
            title = { Text("Eliminar ticket guardado") },
            text = {
                Text(
                    "¿Eliminar el ticket #${aEliminar.id} de " +
                        "${aEliminar.cliente} por " +
                        pesos(aEliminar.totalCentavos) + "?" +
                        (if (aEliminar.montoAbonadoCentavos > 0) {
                            " Tiene abono de " + pesos(
                                aEliminar.montoAbonadoCentavos
                            ) + ": ese dinero no se borra " +
                                "del corte; devuélvelo o " +
                                "regístralo aparte si aplica."
                        } else "") +
                        when {
                            aEliminar.pedidoUuid.isNotBlank() &&
                                porCobrar.count {
                                    it.pedidoUuid ==
                                        aEliminar.pedidoUuid
                                } > 1 ->
                                " Queda otro ticket de este " +
                                    "pedido: el pedido no " +
                                    "se cancela."
                            aEliminar.pedidoUuid.isNotBlank() ->
                                " También se cancela el " +
                                    "pedido ligado."
                            else -> ""
                        } +
                        " Desaparecerá en todas las tablets."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    ticketAEliminar = null
                    alcance.launch {
                        com.garza.tortilleriaerp.data
                            .eliminarTicketGuardado(
                                db, aEliminar.id,
                                esAdmin = usuario.rol == Rol.ADMIN
                            )
                        com.garza.tortilleriaerp.data
                            .sincronizarCatalogo(db)
                        recargar()
                    }
                }) { Text("Sí, eliminar", color = RojoError) }
            },
            dismissButton = {
                TextButton(onClick = { ticketAEliminar = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    val abonoTicket = ticketAbono
    if (abonoTicket != null) {
        AlertDialog(
            onDismissRequest = { ticketAbono = null },
            title = {
                Text("Abono a #${abonoTicket.id} • ${abonoTicket.cliente}")
            },
            text = {
                Column {
                    Text(
                        "Saldo: ${pesos(abonoTicket.saldoCentavos())} " +
                            "de ${pesos(abonoTicket.totalCentavos)}",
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
                    OutlinedButton(onClick = {
                        abonoTexto = String.format(
                            java.util.Locale.US, "%.2f",
                            abonoTicket.saldoCentavos() / 100.0
                        )
                    }) { Text("Todo el saldo") }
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
                    if (abonoError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(abonoError!!, color = RojoError)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val monto = textoAPesosCentavos(abonoTexto)
                    when {
                        monto == null || monto <= 0 ->
                            abonoError = "Pon un monto mayor que $0"
                        monto > abonoTicket.saldoCentavos() ->
                            abonoError = "El abono pasa del saldo (" +
                                pesos(abonoTicket.saldoCentavos()) + ")"
                        procesando -> Unit
                        else -> {
                            procesando = true
                            alcance.launch {
                                val saldo = registrarAbono(
                                    db, abonoTicket.id, monto,
                                    abonoForma, usuario.id
                                )
                                procesando = false
                                if (saldo == -2L) {
                                    abonoError = "Ese ticket tiene " +
                                        "productos por pesar: el " +
                                        "abono puede ser parcial, " +
                                        "pero para cerrarlo hay " +
                                        "que pesarlos y cobrarlo " +
                                        "en Cobrar."
                                } else if (saldo < 0) {
                                    abonoError =
                                        "No se pudo registrar el abono"
                                } else {
                                    ticketAbono = null
                                    recargar()
                                    folioImprimirAbono = abonoTicket.id
                                }
                            }
                        }
                    }
                }) { Text("Registrar abono") }
            },
            dismissButton = {
                TextButton(onClick = { ticketAbono = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Siempre se pregunta si se imprime (decisión de temotobi).
    val folioAbono = folioImprimirAbono
    if (folioAbono != null) {
        AlertDialog(
            onDismissRequest = { folioImprimirAbono = null },
            title = { Text("Abono registrado") },
            text = { Text("¿Imprimir el recibo de abono?") },
            confirmButton = {
                TextButton(onClick = {
                    folioImprimirAbono = null
                    alcance.launch {
                        imprimirAbono(contexto, db, folioAbono)
                    }
                }) { Text("Sí, imprimir") }
            },
            dismissButton = {
                TextButton(onClick = { folioImprimirAbono = null }) {
                    Text("No")
                }
            }
        )
    }
}
