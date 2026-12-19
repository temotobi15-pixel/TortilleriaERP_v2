package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.MovimientoCaja
import com.garza.tortilleriaerp.data.ResumenDia
import com.garza.tortilleriaerp.data.TipoMovimiento
import com.garza.tortilleriaerp.data.programarSubidaVentas
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.VentaPorUsuario
import com.garza.tortilleriaerp.data.resumenDelDia
import com.garza.tortilleriaerp.util.horaTexto
import com.garza.tortilleriaerp.util.hoyFechaDia
import com.garza.tortilleriaerp.util.pesos
import com.garza.tortilleriaerp.util.rangoDelDia
import com.garza.tortilleriaerp.util.textoAPesosCentavos
import kotlinx.coroutines.launch
import java.util.UUID

/*
 * Menú de Ventas 5c — Entrada / Retiro de caja y Terminar turno
 * (ficha en 18-fichas-pantallas-pendientes.txt).
 * Fondo inicial = primera entrada del día para dar cambio.
 * Un retiro no puede dejar la caja en negativo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CajaScreen(
    db: AppDatabase,
    usuario: Usuario,
    onVolver: () -> Unit
) {
    val alcance = rememberCoroutineScope()
    var tipo by remember { mutableStateOf(TipoMovimiento.ENTRADA) }
    var montoTexto by remember { mutableStateOf("") }
    var motivo by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var resumen by remember { mutableStateOf<ResumenDia?>(null) }
    var guardando by remember { mutableStateOf(false) }

    val movimientos by db.movimientoCajaDao().deDia(hoyFechaDia())
        .collectAsState(initial = emptyList())

    fun recargarResumen() {
        alcance.launch { resumen = resumenDelDia(db, hoyFechaDia()) }
    }
    LaunchedEffect(Unit) { recargarResumen() }
    LaunchedEffect(movimientos) { recargarResumen() }

    Column(modifier = Modifier.fillMaxSize()) {
        EncabezadoGarza(
            titulo = "Entrada / Retiro de caja",
            onVolver = onVolver
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = SuperficieGarza),
                elevation = CardDefaults.cardElevation(2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Dinero en caja hoy", color = CafeClaro)
                    Text(
                        pesos(resumen?.dineroEnCajaCentavos ?: 0),
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = VerdeOscuro
                    )
                    val r = resumen
                    if (r != null) {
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
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = tipo == TipoMovimiento.FONDO,
                    onClick = { tipo = TipoMovimiento.FONDO },
                    label = { Text("Fondo inicial") }
                )
                FilterChip(
                    selected = tipo == TipoMovimiento.ENTRADA,
                    onClick = { tipo = TipoMovimiento.ENTRADA },
                    label = { Text("Entrada") }
                )
                FilterChip(
                    selected = tipo == TipoMovimiento.RETIRO,
                    onClick = { tipo = TipoMovimiento.RETIRO },
                    label = { Text("Retiro") }
                )
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = montoTexto,
                onValueChange = { montoTexto = it },
                label = { Text("Monto ($)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal
                ),
                modifier = Modifier.fillMaxWidth()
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
            if (mensaje != null) {
                Spacer(Modifier.height(8.dp))
                Text(mensaje!!, color = VerdeOscuro)
            }
            Spacer(Modifier.height(14.dp))
            BotonGrande(
                texto = "Registrar",
                onClick = {
                    val monto = textoAPesosCentavos(montoTexto)
                    val caja = resumen?.dineroEnCajaCentavos ?: 0
                    when {
                        monto == null || monto <= 0 ->
                            error = "Pon un monto mayor que $0"
                        motivo.isBlank() ->
                            error = "Pon el motivo"
                        tipo == TipoMovimiento.RETIRO && monto > caja ->
                            error = "No hay tanto dinero en caja " +
                                "(${pesos(caja)})"
                        guardando -> Unit
                        else -> {
                            guardando = true
                            error = null
                            alcance.launch {
                                db.movimientoCajaDao().insertar(
                                    MovimientoCaja(
                                        tipo = tipo,
                                        montoCentavos = monto,
                                        motivo = motivo.trim(),
                                        usuarioId = usuario.id,
                                        fechaHora = System.currentTimeMillis(),
                                        fechaDia = hoyFechaDia(),
                                        uuid = UUID.randomUUID().toString(),
                                        actualizadoEn =
                                            System.currentTimeMillis(),
                                        pendienteSubir = true
                                    )
                                )
                                // Subida automática (2a).
                                programarSubidaVentas(db)
                                guardando = false
                                mensaje = "Registrado: " +
                                    when (tipo) {
                                        TipoMovimiento.FONDO -> "Fondo inicial"
                                        TipoMovimiento.RETIRO -> "Retiro"
                                        else -> "Entrada"
                                    } + " de ${pesos(monto)}"
                                montoTexto = ""
                                motivo = ""
                                recargarResumen()
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                habilitado = !guardando
            )

            Spacer(Modifier.height(20.dp))
            Text(
                "Movimientos de hoy",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
            Spacer(Modifier.height(8.dp))
            if (movimientos.isEmpty()) {
                Text("Sin movimientos hoy.", color = CafeClaro)
            } else {
                // Lista corta: va dentro del scroll de la pantalla.
                movimientos.forEach { movimiento ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                when (movimiento.tipo) {
                                    TipoMovimiento.FONDO -> "Fondo inicial"
                                    TipoMovimiento.RETIRO -> "Retiro"
                                    else -> "Entrada"
                                } + " • " + horaTexto(movimiento.fechaHora),
                                fontWeight = FontWeight.Bold,
                                color = CafeGarza
                            )
                            Text(
                                movimiento.motivo,
                                fontSize = 14.sp,
                                color = CafeClaro
                            )
                        }
                        Text(
                            (if (movimiento.tipo == TipoMovimiento.RETIRO)
                                "-" else "+") + pesos(movimiento.montoCentavos),
                            fontWeight = FontWeight.Bold,
                            color = if (movimiento.tipo == TipoMovimiento.RETIRO)
                                RojoError else VerdeOscuro
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

/*
 * Terminar turno: resumen del día (ventas por usuario, caja,
 * POR_COBRAR pendientes) y confirmación. No cierra el día:
 * el cierre de todo el día es en Administración.
 */
@Composable
fun TurnoScreen(
    db: AppDatabase,
    usuario: Usuario,
    onVolver: () -> Unit,
    onTerminar: () -> Unit
) {
    val alcance = rememberCoroutineScope()
    var resumen by remember { mutableStateOf<ResumenDia?>(null) }
    var ventasPorUsuario by remember {
        mutableStateOf<List<VentaPorUsuario>>(emptyList())
    }
    var nombres by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    var confirmar by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        resumen = resumenDelDia(db, hoyFechaDia())
        val (desde, hasta) = rangoDelDia(hoyFechaDia())
        ventasPorUsuario = db.pagoTicketDao().pagosPorUsuarioEntre(desde, hasta)
    }
    val usuarios by db.usuarioDao().todos().collectAsState(initial = emptyList())
    LaunchedEffect(usuarios) {
        nombres = usuarios.associate { it.id to it.nombre }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        EncabezadoGarza(titulo = "Terminar turno", onVolver = onVolver)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                "Resumen de hoy — ${usuario.nombre}",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
            Spacer(Modifier.height(14.dp))

            val r = resumen
            if (r == null) {
                Text("Cargando...", color = CafeClaro)
            } else {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = SuperficieGarza
                    ),
                    elevation = CardDefaults.cardElevation(2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        FilaMonto(
                            "Ventas cobradas hoy",
                            pesos(r.ventasTotalesCentavos),
                            negrita = true
                        )
                        FilaMonto(
                            "En efectivo",
                            pesos(r.ventasEfectivoCentavos)
                        )
                        FilaMonto("Con tarjeta", pesos(r.ventasTarjetaCentavos))
                        FilaMonto(
                            "Por transferencia",
                            pesos(r.ventasTransferenciaCentavos)
                        )
                        if (r.abonosCentavos > 0) {
                            FilaMonto(
                                "De eso, abonos a POR_COBRAR",
                                pesos(r.abonosCentavos)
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
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                        FilaMonto("Fondo inicial", pesos(r.fondoCentavos))
                        FilaMonto("Entradas", pesos(r.entradasCentavos))
                        FilaMonto("Retiros", "-" + pesos(r.retirosCentavos))
                        FilaMonto(
                            "Dinero en caja",
                            pesos(r.dineroEnCajaCentavos),
                            negrita = true,
                            color = VerdeOscuro
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                        FilaMonto(
                            "POR_COBRAR pendientes " +
                                "(${r.porCobrarCantidad} tickets)",
                            pesos(r.porCobrarCentavos)
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                "Ventas por usuario (quién cobró)",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
            Spacer(Modifier.height(8.dp))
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

            Spacer(Modifier.height(24.dp))
            BotonGrande(
                texto = "Terminar mi turno",
                onClick = { confirmar = true },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Esto no cierra el día ni bloquea a los demás. " +
                    "El cierre del día se hace en Administración.",
                fontSize = 14.sp,
                color = CafeClaro
            )
        }
    }

    if (confirmar) {
        AlertDialog(
            onDismissRequest = { confirmar = false },
            title = { Text("¿Terminar tu turno?") },
            text = {
                Text(
                    "Dinero en caja: " +
                        pesos(resumen?.dineroEnCajaCentavos ?: 0) +
                        "\nPOR_COBRAR pendientes: " +
                        pesos(resumen?.porCobrarCentavos ?: 0)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmar = false
                    onTerminar()
                }) { Text("Sí, terminar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmar = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}
