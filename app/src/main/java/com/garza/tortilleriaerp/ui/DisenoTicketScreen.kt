package com.garza.tortilleriaerp.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.Configuracion
import com.garza.tortilleriaerp.data.EstadoTicket
import com.garza.tortilleriaerp.data.FormaPago
import com.garza.tortilleriaerp.data.Ticket
import com.garza.tortilleriaerp.data.TicketDetalle
import com.garza.tortilleriaerp.data.Unidad
import com.garza.tortilleriaerp.util.TicketTexto
import com.garza.tortilleriaerp.util.imprimirPrueba
import kotlinx.coroutines.launch

/*
 * Pantalla 9 — Diseño del ticket (APROBADA).
 * Izquierda: lo que se cambia. Derecha: vista previa del ticket
 * tal como saldría impreso en papel de 58 mm.
 * Aquí también se configura la impresora térmica Bluetooth
 * de Garza (dirección MAC), con botón de prueba.
 * Al cobrar, la app pregunta "¿Imprimir?".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DisenoTicketScreen(
    db: AppDatabase,
    onVolver: () -> Unit
) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    var config by remember { mutableStateOf<Configuracion?>(null) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var probando by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        config = db.configuracionDao().obtener() ?: Configuracion()
    }

    // Permiso Bluetooth en Android 12+ (se pide al probar imprimir).
    val permisoBluetooth = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { concedido ->
        if (!concedido) {
            mensaje = "Sin permiso de Bluetooth no se puede imprimir. " +
                "Actívalo en Ajustes > Aplicaciones > Garza ERP."
        }
    }

    val c = config
    Column(modifier = Modifier.fillMaxSize()) {
        EncabezadoGarza(titulo = "Diseño del ticket", onVolver = onVolver)
        if (c == null) {
            Text("Cargando...", modifier = Modifier.padding(16.dp))
            return@Column
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
        ) {
            val horizontal = maxWidth > maxHeight

            val opciones: @Composable (Modifier, Boolean) -> Unit =
                { modificador, conScroll ->
                Column(
                    modifier = modificador
                        .then(
                            if (conScroll)
                                Modifier.verticalScroll(rememberScrollState())
                            else Modifier
                        )
                        .padding(end = 8.dp)
                ) {
                    Text(
                        "Datos del negocio",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = CafeGarza
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = c.nombreEmpresa,
                        onValueChange = { config = c.copy(nombreEmpresa = it) },
                        label = { Text("Nombre del negocio") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = c.telefono,
                        onValueChange = { config = c.copy(telefono = it) },
                        label = { Text("Teléfono") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = c.direccion,
                        onValueChange = { config = c.copy(direccion = it) },
                        label = { Text("Dirección") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Qué se muestra en el ticket",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = CafeGarza
                    )
                    Interruptor("Teléfono", c.mostrarTelefono) {
                        config = c.copy(mostrarTelefono = it)
                    }
                    Interruptor("Dirección", c.mostrarDireccion) {
                        config = c.copy(mostrarDireccion = it)
                    }
                    Interruptor("Fecha y hora", c.mostrarFecha) {
                        config = c.copy(mostrarFecha = it)
                    }
                    Interruptor("Cliente", c.mostrarCliente) {
                        config = c.copy(mostrarCliente = it)
                    }
                    Interruptor("Vendedor", c.mostrarVendedor) {
                        config = c.copy(mostrarVendedor = it)
                    }
                    Interruptor("Cantidad (kg/piezas)", c.mostrarCantidad) {
                        config = c.copy(mostrarCantidad = it)
                    }
                    Interruptor("Precio unitario", c.mostrarPrecioUnitario) {
                        config = c.copy(mostrarPrecioUnitario = it)
                    }
                    Interruptor("Total en grande", c.totalGrande) {
                        config = c.copy(totalGrande = it)
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = c.mensajeFinal,
                        onValueChange = { config = c.copy(mensajeFinal = it) },
                        label = { Text("Mensaje final") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Impresora térmica",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = CafeGarza
                    )
                    Interruptor("Imprimir al cobrar (pregunta)", c.impresoraActiva) {
                        config = c.copy(impresoraActiva = it)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Ancho del papel", color = CafeClaro)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = c.anchoTicket == 58,
                            onClick = { config = c.copy(anchoTicket = 58) },
                            label = { Text("58 mm") }
                        )
                        FilterChip(
                            selected = c.anchoTicket == 80,
                            onClick = { config = c.copy(anchoTicket = 80) },
                            label = { Text("80 mm") }
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Impresora Bluetooth", color = CafeClaro)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = c.impresoraMac,
                        onValueChange = {
                            config = c.copy(impresoraMac = it)
                        },
                        label = {
                            Text("Dirección Bluetooth (ej. 00:11:22:33:44:55)")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "Empareja primero la impresora en Ajustes > " +
                            "Bluetooth de la tablet. La dirección se ve " +
                            "ahí, en los detalles del dispositivo.",
                        fontSize = 13.sp,
                        color = CafeClaro
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= 31) {
                                permisoBluetooth.launch(
                                    Manifest.permission.BLUETOOTH_CONNECT
                                )
                            }
                            probando = true
                            alcance.launch {
                                // Se guarda antes de probar, para probar
                                // con los datos que se ven en pantalla.
                                db.configuracionDao().actualizar(c)
                                val ok = imprimirPrueba(contexto, c)
                                probando = false
                                mensaje = if (ok)
                                    "Prueba enviada. Revisa la impresora."
                                else
                                    "No se pudo imprimir. Revisa que la " +
                                        "impresora esté encendida, con papel " +
                                        "y bien conectada."
                            }
                        },
                        enabled = !probando,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text(if (probando) "Imprimiendo..." else "Probar impresión")
                    }

                    if (mensaje != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(mensaje!!, color = VerdeOscuro)
                    }

                    Spacer(Modifier.height(18.dp))
                    BotonGrande(
                        texto = "Guardar diseño",
                        onClick = {
                            alcance.launch {
                                db.configuracionDao().actualizar(c)
                                mensaje = "Diseño guardado."
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            config = Configuracion(
                                id = 1,
                                nombreEmpresa = c.nombreEmpresa,
                                telefono = c.telefono,
                                direccion = c.direccion,
                                impresoraActiva = c.impresoraActiva,
                                impresoraMetodo = c.impresoraMetodo,
                                impresoraMac = c.impresoraMac
                            )
                            mensaje = "Diseño restaurado (falta Guardar)."
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) { Text("Restaurar diseño de fábrica") }
                    Spacer(Modifier.height(20.dp))
                }
            }

            val vistaPrevia: @Composable (Modifier) -> Unit = { modificador ->
                Column(modificador = modificador) {
                    Text(
                        "Vista previa — ticket impreso (${c.anchoTicket} mm)",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = CafeGarza
                    )
                    Spacer(Modifier.height(8.dp))
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = Color.White
                        ),
                        elevation = CardDefaults.cardElevation(2.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            textoEjemplo(c),
                            fontFamily = FontFamily.Monospace,
                            fontSize = if (c.anchoTicket == 58) 13.sp else 11.sp,
                            color = Color.Black,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            if (horizontal) {
                Row(modifier = Modifier.fillMaxSize()) {
                    opciones(
                        Modifier
                            .weight(1.2f)
                            .fillMaxHeight(),
                        true
                    )
                    Spacer(Modifier.width(14.dp))
                    vistaPrevia(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    opciones(Modifier.fillMaxWidth(), false)
                    Spacer(Modifier.height(16.dp))
                    vistaPrevia(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun Interruptor(
    etiqueta: String,
    valor: Boolean,
    onCambio: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(etiqueta, fontSize = 16.sp, color = CafeGarza)
        Switch(checked = valor, onCheckedChange = onCambio)
    }
}

// Ticket de ejemplo para la vista previa (ejemplo de las pantallas).
private fun textoEjemplo(config: Configuracion): String {
    val ahora = System.currentTimeMillis()
    val ticket = Ticket(
        id = 17147,
        fechaHoraCreacion = ahora,
        fechaDia = "2026-12-02",
        cliente = "Sra. Turi",
        creadoPorId = 1,
        estado = EstadoTicket.COBRADO,
        formaPago = FormaPago.EFECTIVO,
        totalCentavos = 21429,
        fechaHoraCobro = ahora,
        cobradoPorId = 1
    )
    val detalles = listOf(
        TicketDetalle(
            ticketId = 17147, productoId = 2,
            nombreProducto = "Gorditas", cantidad = 2.018,
            unidad = Unidad.KG, precioUnitarioCentavos = 5000,
            subtotalCentavos = 10090
        ),
        TicketDetalle(
            ticketId = 17147, productoId = 3,
            nombreProducto = "Largas", cantidad = 2.835,
            unidad = Unidad.KG, precioUnitarioCentavos = 4000,
            subtotalCentavos = 11339
        )
    )
    return TicketTexto.generar(config, ticket, detalles, "Administrador")
}
