package com.garza.tortilleriaerp.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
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
 * de Garza: se elige de la lista de dispositivos vinculados
 * (sin copiar la dirección MAC a mano), con botón de prueba.
 * El campo manual de dirección queda solo como respaldo.
 * Al cobrar, la app pregunta "¿Imprimir?".
 */
@SuppressLint("MissingPermission")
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

    // Selector de impresora vinculada (arreglo 4): lista los
    // dispositivos ya emparejados en Android para elegir la
    // impresora sin copiar su dirección MAC a mano. Al elegir
    // se guarda la dirección en impresoraMac, como antes.
    var mostrarSelector by remember { mutableStateOf(false) }
    var dispositivos by remember {
        mutableStateOf<List<DispositivoVinculado>>(emptyList())
    }
    var avisoSelector by remember { mutableStateOf<String?>(null) }
    var nombreElegida by remember { mutableStateOf<String?>(null) }
    var esperandoPermisoSelector by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        config = db.configuracionDao().obtener() ?: Configuracion()
    }

    // Carga los dispositivos Bluetooth ya vinculados en Android.
    // Si no hay Bluetooth, está apagado o no hay vinculados, deja
    // un aviso claro en el selector en vez de una lista vacía.
    fun cargarVinculados() {
        val adaptador = (contexto.getSystemService(
            Context.BLUETOOTH_SERVICE
        ) as? BluetoothManager)?.adapter
        dispositivos = emptyList()
        avisoSelector = when {
            adaptador == null ->
                "Este equipo no tiene Bluetooth. La impresora " +
                    "térmica necesita Bluetooth para imprimir."
            !adaptador.isEnabled ->
                "El Bluetooth está apagado. Enciéndelo, empareja " +
                    "la impresora en Ajustes > Bluetooth y vuelve " +
                    "a tocar Elegir impresora vinculada."
            else -> null
        }
        if (adaptador != null && adaptador.isEnabled) {
            val vinculados = try {
                adaptador.bondedDevices
            } catch (e: SecurityException) {
                null
            }
            if (vinculados.isNullOrEmpty()) {
                avisoSelector = "No hay dispositivos vinculados " +
                    "todavía. Empareja primero la impresora en " +
                    "Ajustes > Bluetooth de la tablet y vuelve " +
                    "a tocar Elegir impresora vinculada."
            } else {
                dispositivos = vinculados.map { dispositivo ->
                    DispositivoVinculado(
                        nombre = dispositivo.name ?: "Sin nombre",
                        direccion = dispositivo.address
                    )
                }.sortedBy { it.nombre.lowercase() }
            }
        }
        mostrarSelector = true
    }

    fun tienePermisoBluetooth(): Boolean =
        Build.VERSION.SDK_INT < 31 ||
            contexto.checkSelfPermission(
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED

    // Permiso Bluetooth en Android 12+ (se pide al elegir la
    // impresora vinculada y al probar imprimir).
    val permisoBluetooth = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { concedido ->
        if (concedido) {
            if (esperandoPermisoSelector) {
                esperandoPermisoSelector = false
                cargarVinculados()
            }
        } else {
            esperandoPermisoSelector = false
            mensaje = "Sin permiso de Bluetooth no se puede elegir " +
                "la impresora ni imprimir. Actívalo en Ajustes > " +
                "Aplicaciones > Garza ERP."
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
                    Text(
                        "Toca el botón y elige tu impresora de la " +
                            "lista de vinculados. No necesitas copiar " +
                            "ninguna dirección.",
                        fontSize = 13.sp,
                        color = CafeClaro
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            if (tienePermisoBluetooth()) {
                                cargarVinculados()
                            } else {
                                esperandoPermisoSelector = true
                                permisoBluetooth.launch(
                                    Manifest.permission.BLUETOOTH_CONNECT
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) { Text("Elegir impresora vinculada") }
                    if (nombreElegida != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Elegida: $nombreElegida " +
                                "(${c.impresoraMac}). Toca Guardar " +
                                "diseño o Probar impresión.",
                            color = VerdeOscuro
                        )
                    } else if (c.impresoraMac.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Dirección guardada: ${c.impresoraMac}",
                            color = VerdeOscuro
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = c.impresoraMac,
                        onValueChange = {
                            nombreElegida = null
                            config = c.copy(impresoraMac = it)
                        },
                        label = {
                            Text(
                                "Dirección Bluetooth (respaldo manual, " +
                                    "ej. 00:11:22:33:44:55)"
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "El campo de arriba es solo respaldo por si " +
                            "algún día capturas la dirección a mano; " +
                            "normalmente no lo necesitas. La impresora " +
                            "debe estar emparejada primero en Ajustes > " +
                            "Bluetooth de la tablet.",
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
                                val error = imprimirPrueba(contexto, c)
                                probando = false
                                mensaje = if (error == null)
                                    "Prueba enviada. Revisa la impresora."
                                else
                                    "No se pudo imprimir. Error real:\n" +
                                        error + "\nRevisa que la " +
                                        "impresora esté encendida, con papel " +
                                        "y que ningún otro aparato la esté " +
                                        "usando. Si sigue, mándale este " +
                                        "error a Muse."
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
                                // Con impresora elegida, queda
                                // activa sola: al cobrar se
                                // preguntará si se imprime.
                                db.configuracionDao().actualizar(
                                    if (c.impresoraMac.isNotBlank())
                                        c.copy(impresoraActiva = true)
                                    else c
                                )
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
                                impresoraMac = c.impresoraMac,
                                // Restaurar diseño NO borra la
                                // sincronización (sync fase 1).
                                supabaseUrl = c.supabaseUrl,
                                supabaseAnonKey = c.supabaseAnonKey,
                                esTabletAdmin = c.esTabletAdmin,
                                ultimaSincronizacion =
                                    c.ultimaSincronizacion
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
                Column(modifier = modificador) {
                    Text(
                        "Vista previa — ticket impreso (${c.anchoTicket} mm)",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = CafeGarza
                    )
                    Spacer(Modifier.height(8.dp))
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = SuperficieGarza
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

        if (mostrarSelector) {
            AlertDialog(
                onDismissRequest = { mostrarSelector = false },
                title = { Text("Elige la impresora") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(
                            rememberScrollState()
                        )
                    ) {
                        if (avisoSelector != null) {
                            Text(avisoSelector!!, color = CafeGarza)
                        } else {
                            Text(
                                "Toca tu impresora para elegirla:",
                                color = CafeClaro
                            )
                            Spacer(Modifier.height(6.dp))
                            dispositivos.forEach { dispositivo ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            config = c.copy(
                                                impresoraMac =
                                                    dispositivo.direccion,
                                                impresoraActiva = true
                                            )
                                            nombreElegida =
                                                dispositivo.nombre
                                            mostrarSelector = false
                                            mensaje = "Impresora " +
                                                "elegida: " +
                                                dispositivo.nombre +
                                                ". Ahora toca Guardar " +
                                                "diseño o Probar " +
                                                "impresión."
                                        }
                                        .padding(vertical = 10.dp)
                                ) {
                                    Text(
                                        dispositivo.nombre,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CafeGarza
                                    )
                                    Text(
                                        dispositivo.direccion,
                                        fontSize = 13.sp,
                                        color = CafeClaro
                                    )
                                    if (dispositivo.direccion ==
                                        c.impresoraMac
                                    ) {
                                        Text(
                                            "Elegida actualmente",
                                            fontSize = 13.sp,
                                            color = VerdeOscuro
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = { mostrarSelector = false }
                    ) { Text("Cerrar") }
                }
            )
        }
    }
}

// Dispositivo Bluetooth ya vinculado en Android (nombre visible
// y dirección que se guarda en impresoraMac al elegirlo).
private data class DispositivoVinculado(
    val nombre: String,
    val direccion: String
)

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
