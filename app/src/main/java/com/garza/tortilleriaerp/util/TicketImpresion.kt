package com.garza.tortilleriaerp.util

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Context
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.Configuracion
import com.garza.tortilleriaerp.data.saldoCentavos
import com.garza.tortilleriaerp.data.textoFormaPago
import com.garza.tortilleriaerp.data.PagoTicket
import com.garza.tortilleriaerp.data.Ticket
import com.garza.tortilleriaerp.data.TicketDetalle
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Ticket impreso según el Diseño del ticket aprobado (pantalla 9).
 * Garza tiene impresora térmica de 58 mm: ese es el ancho por
 * defecto (32 caracteres por línea; 80 mm = 48, por si cambia).
 * La impresión real es ESC/POS por Bluetooth (la impresora de
 * Garza es térmica Bluetooth de 58 mm), configurada en Diseño
 * del ticket con su dirección MAC.
 * Si la impresión falla, la venta no se bloquea.
 */
object TicketTexto {

    fun generar(
        config: Configuracion,
        ticket: Ticket,
        detalles: List<TicketDetalle>,
        vendedor: String,
        pagos: List<PagoTicket> = emptyList()
    ): String {
        val ancho = if (config.anchoTicket == 58) 32 else 48
        val sb = StringBuilder()

        fun centrar(texto: String) {
            val limpio = texto.take(ancho)
            val espacios = ((ancho - limpio.length) / 2).coerceAtLeast(0)
            sb.append(" ".repeat(espacios)).append(limpio).append("\n")
        }
        fun separador() {
            sb.append("-".repeat(ancho)).append("\n")
        }
        fun fila(izquierda: String, derecha: String) {
            val espacio = ancho - izquierda.length - derecha.length
            if (espacio >= 1) {
                sb.append(izquierda).append(" ".repeat(espacio))
                    .append(derecha).append("\n")
            } else {
                sb.append(izquierda.take(ancho)).append("\n")
                sb.append(" ".repeat((ancho - derecha.length).coerceAtLeast(0)))
                    .append(derecha).append("\n")
            }
        }

        centrar(config.nombreEmpresa.uppercase())
        if (config.mostrarTelefono && config.telefono.isNotBlank()) {
            centrar("Tel. ${config.telefono}")
        }
        if (config.mostrarDireccion && config.direccion.isNotBlank()) {
            centrar(config.direccion)
        }
        separador()
        fila("Recibo #${ticket.id}", "")
        if (config.mostrarFecha) {
            fila(
                fechaHoraTexto(
                    ticket.fechaHoraCobro ?: ticket.fechaHoraCreacion
                ), ""
            )
        }
        if (config.mostrarCliente && ticket.cliente.isNotBlank()) {
            fila("Cliente: ${ticket.cliente}", "")
        }
        if (config.mostrarVendedor && vendedor.isNotBlank()) {
            fila("Vendedor: $vendedor", "")
        }
        separador()

        detalles.forEach { linea ->
            fila(linea.nombreProducto, pesos(linea.subtotalCentavos))
            if (config.mostrarCantidad || config.mostrarPrecioUnitario) {
                val partes = mutableListOf<String>()
                if (config.mostrarCantidad) {
                    partes.add(cantidadTexto(linea.cantidad, linea.unidad))
                }
                if (config.mostrarPrecioUnitario) {
                    partes.add("x ${pesos(linea.precioUnitarioCentavos)}")
                }
                sb.append("  ").append(partes.joinToString(" ")).append("\n")
            }
        }

        separador()
        if (ticket.descuentoCentavos > 0) {
            fila(
                "Subtotal",
                pesos(detalles.sumOf { it.subtotalCentavos })
            )
            fila(
                "Descuento" + if (ticket.descuentoMotivo.isNotBlank())
                    " (${ticket.descuentoMotivo})" else "",
                "-" + pesos(ticket.descuentoCentavos)
            )
        }
        if (config.totalGrande) {
            fila("TOTAL", pesos(ticket.totalCentavos))
        } else {
            fila("Total", pesos(ticket.totalCentavos))
        }
        // Desglose por metodo (pagos divididos/abonos):
        // una fila por forma con su suma, en vez de solo
        // "Mixto". Sin pagos cargados, como antes.
        if (pagos.isNotEmpty()) {
            pagos.groupBy { it.formaPago }
                .entries
                .sortedBy { it.key }
                .forEach { (forma, pagosForma) ->
                    fila(
                        textoFormaPago(forma),
                        pesos(pagosForma.sumOf {
                            it.montoCentavos
                        })
                    )
                }
        } else {
            fila("Forma de pago", textoFormaPago(ticket.formaPago))
        }
        if (ticket.recibidoCentavos > 0) {
            fila("Pagaron con", pesos(ticket.recibidoCentavos))
            fila("Cambio", pesos(ticket.cambioCentavos))
        }
        // Abonado solo si aun queda saldo (si ya se liquido
        // seria el total repetido).
        if (ticket.montoAbonadoCentavos > 0 &&
            ticket.saldoCentavos() > 0
        ) {
            fila("Abonado", pesos(ticket.montoAbonadoCentavos))
        }
        if (ticket.saldoCentavos() > 0) {
            fila("SALDO POR COBRAR", pesos(ticket.saldoCentavos()))
        }
        if (ticket.montoDevueltoCentavos > 0) {
            fila("Devuelto", "-" + pesos(ticket.montoDevueltoCentavos))
        }
        separador()
        if (config.mensajeFinal.isNotBlank()) {
            centrar(config.mensajeFinal)
        }
        sb.append("\n\n")
        return sb.toString()
    }
}

/*
 * Envío a impresora térmica Bluetooth (perfil SPP, el de casi todas
 * las impresoras de tickets). Devuelve null si se envió, o el texto
 * del error real si falló (para mostrarlo en pantalla y diagnosticar).
 * La impresora debe estar emparejada antes en Ajustes de Android.
 *
 * Arreglo 5 (2026-12-17): la P502A-6264 se elegía bien pero la
 * conexión SPP segura fallaba siempre. Ahora se intenta, en orden:
 * 1) socket seguro con UUID SPP, 2) socket inseguro con el mismo
 * UUID, 3) socket por canal 1 vía reflexión (muchas térmicas
 * chinas solo aceptan este). Se cancela el descubrimiento antes de
 * conectar y cada intento tiene tiempo límite.
 */
object ImpresoraBluetooth {
    private val UUID_SPP: UUID =
        UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private const val TIMEOUT_MS = 8000L

    @SuppressLint("MissingPermission")
    fun imprimir(mac: String, texto: String): String? {
        if (mac.isBlank()) return "No hay impresora elegida."
        val adaptador = BluetoothAdapter.getDefaultAdapter()
            ?: return "Esta tablet no tiene Bluetooth."
        if (!adaptador.isEnabled) return "El Bluetooth está apagado."
        val dispositivo: BluetoothDevice = try {
            adaptador.getRemoteDevice(mac.trim().uppercase())
        } catch (e: Exception) {
            return "Dirección no válida: ${e.javaClass.simpleName}: ${e.message}"
        }
        // Descubrir dispositivos al mismo tiempo tumba la conexión.
        try { adaptador.cancelDiscovery() } catch (e: Exception) { }

        val intentos: List<Pair<String, () -> android.bluetooth.BluetoothSocket>> =
            listOf(
                "seguro" to {
                    dispositivo.createRfcommSocketToServiceRecord(UUID_SPP)
                },
                "inseguro" to {
                    dispositivo.createInsecureRfcommSocketToServiceRecord(UUID_SPP)
                },
                "canal 1" to {
                    val metodo = dispositivo.javaClass.getMethod(
                        "createRfcommSocket", Int::class.javaPrimitiveType
                    )
                    metodo.invoke(dispositivo, 1)
                        as android.bluetooth.BluetoothSocket
                }
            )

        val errores = mutableListOf<String>()
        for ((nombre, crear) in intentos) {
            var socket: android.bluetooth.BluetoothSocket? = null
            try {
                socket = crear()
                conectarConTimeout(socket)
                val salida = socket.outputStream
                // ESC @ = inicializar impresora
                salida.write(byteArrayOf(0x1B, 0x40))
                salida.write(
                    sinAcentos(texto).toByteArray(Charsets.ISO_8859_1)
                )
                // Avanzar papel y corte parcial (si lo soporta)
                salida.write(byteArrayOf(0x1B, 0x64, 0x03))
                salida.write(byteArrayOf(0x1D, 0x56, 0x42, 0x00))
                salida.flush()
                Thread.sleep(300)
                return null
            } catch (e: Exception) {
                errores.add(
                    "$nombre: ${e.javaClass.simpleName}: ${e.message}"
                )
            } finally {
                try { socket?.close() } catch (e: Exception) { }
            }
            Thread.sleep(400)
        }
        return errores.joinToString("\n")
    }

    // connect() no tiene timeout propio: se conecta en otro hilo y
    // si tarda demasiado se cierra el socket para desbloquearlo.
    private fun conectarConTimeout(
        socket: android.bluetooth.BluetoothSocket
    ) {
        var fallo: Exception? = null
        val hilo = Thread {
            try { socket.connect() } catch (e: Exception) { fallo = e }
        }
        hilo.start()
        hilo.join(TIMEOUT_MS)
        if (hilo.isAlive) {
            try { socket.close() } catch (e: Exception) { }
            hilo.join(2000)
            throw java.io.IOException(
                "Tiempo de espera agotado al conectar"
            )
        }
        fallo?.let { throw it }
    }

    // Las térmicas comunes no traen acentos en su juego de caracteres.
    private fun sinAcentos(texto: String): String = texto
        .replace("á", "a").replace("é", "e").replace("í", "i")
        .replace("ó", "o").replace("ú", "u").replace("ñ", "n")
        .replace("Á", "A").replace("É", "E").replace("Í", "I")
        .replace("Ó", "O").replace("Ú", "U").replace("Ñ", "N")
        .replace("¡", "").replace("¿", "")
}

// Imprime un ticket ya guardado por Bluetooth.
// No bloquea la venta si falla.
suspend fun imprimirTicket(
    contexto: Context,
    db: AppDatabase,
    folio: Long
): Boolean {
    val config = db.configuracionDao().obtener() ?: return false
    if (config.impresoraMac.isBlank()) return false
    val ticket = db.ticketDao().porId(folio) ?: return false
    val detalles = db.ticketDetalleDao().deTicket(folio)
    val vendedor = ticket.cobradoPorId?.let { id ->
        db.usuarioDao().porId(id)?.nombre ?: ""
    } ?: ""
    val pagos = db.pagoTicketDao().deTicket(folio)
    val texto = TicketTexto.generar(
        config, ticket, detalles, vendedor, pagos
    )
    return withContext(Dispatchers.IO) {
        ImpresoraBluetooth.imprimir(config.impresoraMac, texto) == null
    }
}

// Imprime un texto de prueba desde Diseño del ticket.
suspend fun imprimirPrueba(contexto: Context, config: Configuracion): String? {
    val texto = buildString {
        append(config.nombreEmpresa.uppercase()).append("\n")
        append("Prueba de impresion\n")
        append("Papel de ${config.anchoTicket} mm\n")
        append("Si lees esto, la impresora\n")
        append("quedo bien configurada.\n\n\n")
    }
    return withContext(Dispatchers.IO) {
        ImpresoraBluetooth.imprimir(config.impresoraMac, texto)
    }
}

// Imprime el corte del día ya cerrado (como el informe de cierre
// de turno de Loyverse). No bloquea nada si falla.
suspend fun imprimirCorte(
    contexto: Context,
    db: AppDatabase,
    fechaDia: String
): Boolean {
    val config = db.configuracionDao().obtener() ?: return false
    if (config.impresoraMac.isBlank()) return false
    val c = db.cierreDiaDao().porDia(fechaDia) ?: return false
    val ancho = if (config.anchoTicket == 58) 32 else 48
    fun fila(izquierda: String, derecha: String): String {
        val espacio = ancho - izquierda.length - derecha.length
        return if (espacio >= 1) {
            izquierda + " ".repeat(espacio) + derecha + "\n"
        } else {
            izquierda.take(ancho) + "\n" +
                " ".repeat((ancho - derecha.length).coerceAtLeast(0)) +
                derecha + "\n"
        }
    }
    val texto = buildString {
        append(config.nombreEmpresa.uppercase()).append("\n")
        append("CORTE DEL DIA ").append(fechaDia).append("\n")
        append("-".repeat(ancho)).append("\n")
        append(fila("Fondo inicial", pesos(c.fondoCentavos)))
        append(fila("Cobrado efectivo", pesos(c.ventasEfectivoCentavos)))
        append(fila("Cobrado tarjeta", pesos(c.ventasTarjetaCentavos)))
        append(
            fila("Cobrado transferencia", pesos(c.ventasTransferenciaCentavos))
        )
        if (c.abonosCentavos > 0) {
            append(fila("De eso, abonos", pesos(c.abonosCentavos)))
        }
        if (c.descuentosCentavos > 0) {
            append(fila("Descuentos", pesos(c.descuentosCentavos)))
        }
        append(fila("Devoluciones", "-" + pesos(c.devolucionesEfectivoCentavos)))
        append(fila("Entradas", pesos(c.entradasCentavos)))
        append(fila("Retiros", "-" + pesos(c.retirosCentavos)))
        append("-".repeat(ancho)).append("\n")
        append(fila("Dinero en caja", pesos(c.dineroEnCajaCentavos)))
        if (c.efectivoRealCentavos != null) {
            append(fila("Efectivo contado", pesos(c.efectivoRealCentavos)))
            val dif = c.diferenciaCentavos ?: 0L
            append(fila("Diferencia", pesos(dif)))
        }
        append(fila("Por cobrar", pesos(c.porCobrarPendientesCentavos)))
        append("\n\n")
    }
    return withContext(Dispatchers.IO) {
        ImpresoraBluetooth.imprimir(config.impresoraMac, texto) == null
    }
}

/*
 * Recibo de abono en 58 mm: el último pago registrado del ticket,
 * el total, lo abonado y el saldo que queda. Se imprime solo si
 * temotobi acepta en el diálogo (siempre se pregunta).
 */
suspend fun imprimirAbono(
    contexto: Context,
    db: AppDatabase,
    folio: Long
): Boolean {
    val config = db.configuracionDao().obtener() ?: return false
    if (config.impresoraMac.isBlank()) return false
    val ticket = db.ticketDao().porId(folio) ?: return false
    val pagos = db.pagoTicketDao().deTicket(folio)
    val pago = pagos.lastOrNull() ?: return false
    val ancho = if (config.anchoTicket == 58) 32 else 48
    fun fila(izquierda: String, derecha: String): String {
        val espacio = ancho - izquierda.length - derecha.length
        return if (espacio >= 1) {
            izquierda + " ".repeat(espacio) + derecha + "\n"
        } else {
            izquierda.take(ancho) + "\n" +
                " ".repeat((ancho - derecha.length).coerceAtLeast(0)) +
                derecha + "\n"
        }
    }
    val texto = buildString {
        append(config.nombreEmpresa.uppercase()).append("\n")
        append("RECIBO DE ABONO #").append(ticket.id).append("\n")
        append(fechaHoraTexto(pago.fechaHora)).append("\n")
        if (ticket.cliente.isNotBlank()) {
            append("Cliente: ").append(ticket.cliente).append("\n")
        }
        append("-".repeat(ancho)).append("\n")
        append(fila("Abono", pesos(pago.montoCentavos)))
        append(fila("Forma de pago", textoFormaPago(pago.formaPago)))
        append(fila("Total del ticket", pesos(ticket.totalCentavos)))
        // Acumulado por metodo, no solo el ultimo pago.
        pagos.groupBy { it.formaPago }
            .entries.sortedBy { it.key }
            .forEach { (forma, pagosForma) ->
                append(fila(
                    "Abonado " + textoFormaPago(forma),
                    pesos(pagosForma.sumOf { it.montoCentavos })
                ))
            }
        append(fila("Abonado", pesos(ticket.montoAbonadoCentavos)))
        append(fila("SALDO POR COBRAR", pesos(ticket.saldoCentavos())))
        append("-".repeat(ancho)).append("\n")
        if (config.mensajeFinal.isNotBlank()) {
            append(config.mensajeFinal).append("\n")
        }
        append("\n\n")
    }
    return withContext(Dispatchers.IO) {
        ImpresoraBluetooth.imprimir(config.impresoraMac, texto) == null
    }
}
