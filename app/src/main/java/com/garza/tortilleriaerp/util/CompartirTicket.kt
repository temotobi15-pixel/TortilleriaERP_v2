package com.garza.tortilleriaerp.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.Configuracion
import com.garza.tortilleriaerp.data.EstadoTicket
import com.garza.tortilleriaerp.data.Pedido
import com.garza.tortilleriaerp.data.PedidoLinea
import com.garza.tortilleriaerp.data.Ticket
import com.garza.tortilleriaerp.data.Unidad
import com.garza.tortilleriaerp.data.saldoCentavos
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Compartir ticket (compilacion 22): genera una imagen PNG del
 * mismo texto del ticket impreso y abre la hoja de compartir de
 * Android (WhatsApp, etc.) con imagen + texto. Asi temotobi se
 * lo manda a si mismo y lo reenvia manualmente al cliente.
 * No es SMS ni chatbot: nadie recibe nada sin que el usuario
 * elija la app y el chat en la hoja de compartir.
 * Si la imagen falla por algo, se comparte solo el texto.
 */

suspend fun compartirTicket(
    contexto: Context,
    db: AppDatabase,
    folio: Long
): String? {
    val ticket = db.ticketDao().porId(folio)
        ?: return "No se encontró el ticket #$folio."
    val texto = textoTicket(db, ticket)
    return compartirTextoComoImagen(
        contexto,
        titulo = "Compartir ticket #$folio",
        nombreArchivo = "ticket-garza-$folio-" +
            System.currentTimeMillis() + ".png",
        texto = texto
    )
}

suspend fun compartirPedido(
    contexto: Context,
    db: AppDatabase,
    pedidoId: Long
): String? {
    val pedido = db.pedidoDao().porId(pedidoId)
        ?: return "No se encontró el pedido."
    val lineas = db.pedidoDao().lineasDePedido(pedidoId)
    val ticket = pedido.ticketUuid
        .takeIf { it.isNotBlank() }
        ?.let { db.ticketDao().porUuid(it) }
        ?: pedido.uuid.takeIf { it.isNotBlank() }
            ?.let { db.ticketDao().porPedidoUuid(it) }
    val config = db.configuracionDao().obtener()
        ?: Configuracion()
    val texto = textoPedido(config, pedido, lineas, ticket)
    return compartirTextoComoImagen(
        contexto,
        titulo = "Compartir pedido de ${pedido.cliente}",
        nombreArchivo = "pedido-garza-${pedido.id}-" +
            System.currentTimeMillis() + ".png",
        texto = texto
    )
}

private suspend fun textoTicket(
    db: AppDatabase,
    ticket: Ticket
): String {
    val config = db.configuracionDao().obtener()
        ?: Configuracion()
    val detalles = db.ticketDetalleDao().deTicket(ticket.id)
    val vendedor = ticket.cobradoPorId?.let { id ->
        db.usuarioDao().porId(id)?.nombre ?: ""
    } ?: ""
    val pagos = db.pagoTicketDao().deTicket(ticket.id)
    // Mismo texto que sale en la impresora termica.
    return TicketTexto.generar(
        config, ticket, detalles, vendedor, pagos
    ).trimEnd()
}

private fun textoPedido(
    config: Configuracion,
    pedido: Pedido,
    lineas: List<PedidoLinea>,
    ticket: Ticket?
): String {
    val ancho = if (config.anchoTicket == 58) 32 else 48
    val sb = StringBuilder()
    fun centrar(texto: String) {
        val limpio = texto.take(ancho)
        val espacios =
            ((ancho - limpio.length) / 2).coerceAtLeast(0)
        sb.append(" ".repeat(espacios)).append(limpio)
            .append("\n")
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
            sb.append(
                " ".repeat(
                    (ancho - derecha.length).coerceAtLeast(0)
                )
            ).append(derecha).append("\n")
        }
    }
    fun cantidad(c: Double, unidad: String): String {
        val numero = if (c % 1.0 == 0.0) c.toLong().toString()
        else String.format(
            java.util.Locale.US, "%.3f", c
        ).trimEnd('0').trimEnd('.')
        return numero + " " + when (unidad) {
            Unidad.PIEZA -> if (c == 1.0) "pieza" else "piezas"
            Unidad.LITRO -> "litros"
            else -> "kg"
        }
    }

    centrar(config.nombreEmpresa.uppercase())
    if (config.mostrarTelefono && config.telefono.isNotBlank()) {
        centrar("Tel. ${config.telefono}")
    }
    separador()
    fila(
        if (ticket != null) "Pedido · Recibo #${ticket.id}"
        else "Pedido",
        ""
    )
    fila("Cliente: ${pedido.cliente}", "")
    val fechaRecoger = try {
        val p = pedido.fechaRecogida.split("-")
        if (p.size == 3) "${p[2]}/${p[1]}/${p[0]}"
        else pedido.fechaRecogida
    } catch (e: Exception) {
        pedido.fechaRecogida
    }
    fila(
        "Recoger: $fechaRecoger " +
            horaAmPm(pedido.horaRecogida),
        ""
    )
    fila("En mostrador", "")
    separador()
    lineas.forEach { linea ->
        fila(
            linea.nombreProducto,
            if (linea.porPesar) "por pesar"
            else pesos(linea.subtotalCentavos)
        )
        sb.append("  ")
            .append(cantidad(linea.cantidad, linea.unidad))
            .append(" x ")
            .append(pesos(linea.precioUnitarioCentavos))
            .append("\n")
    }
    separador()
    val hayPorPesar = lineas.any { it.porPesar }
    fila(
        "TOTAL",
        pesos(pedido.totalCentavos) +
            if (hayPorPesar) " + por pesar" else ""
    )
    val abonado = ticket?.montoAbonadoCentavos ?: 0L
    val saldo = ticket?.saldoCentavos()
        ?: pedido.totalCentavos
    if (ticket != null && ticket.estado == EstadoTicket.COBRADO &&
        saldo == 0L && !hayPorPesar
    ) {
        fila("Pagado", pesos(ticket.totalCentavos))
    } else {
        if (abonado > 0) fila("Abonado", pesos(abonado))
        fila(
            "SALDO POR COBRAR",
            pesos(saldo) + if (hayPorPesar) " + por pesar" else ""
        )
    }
    if (pedido.nota.isNotBlank()) {
        separador()
        fila("Nota: ${pedido.nota}", "")
    }
    separador()
    if (config.mensajeFinal.isNotBlank()) {
        centrar(config.mensajeFinal)
    }
    return sb.toString().trimEnd()
}

private suspend fun compartirTextoComoImagen(
    contexto: Context,
    titulo: String,
    nombreArchivo: String,
    texto: String
): String? {
    val archivo = try {
        withContext(Dispatchers.IO) {
            val carpeta = File(contexto.cacheDir, "tickets")
            if (!carpeta.exists()) carpeta.mkdirs()
            val destino = File(carpeta, nombreArchivo)
            val bitmap = dibujarTicket(texto)
            try {
                FileOutputStream(destino).use { salida ->
                    bitmap.compress(
                        Bitmap.CompressFormat.PNG, 100, salida
                    )
                }
            } finally {
                bitmap.recycle()
            }
            destino
        }
    } catch (e: Exception) {
        null
    }

    if (archivo != null) {
        try {
            val uri = FileProvider.getUriForFile(
                contexto,
                "com.garza.tortilleriaerp.fileprovider",
                archivo
            )
            val enviar = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, texto)
                putExtra(Intent.EXTRA_SUBJECT, titulo)
                clipData = ClipData.newRawUri(titulo, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val hoja = Intent.createChooser(enviar, titulo)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            contexto.startActivity(hoja)
            return null
        } catch (e: Exception) {
            // Sigue al texto solo: compartir nunca debe tronar
            // la venta ni el pedido.
        }
    }

    return try {
        val enviar = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, texto)
            putExtra(Intent.EXTRA_SUBJECT, titulo)
        }
        contexto.startActivity(
            Intent.createChooser(enviar, titulo)
        )
        null
    } catch (e: Exception) {
        "No se pudo abrir compartir: ${e.message}"
    }
}

private fun dibujarTicket(texto: String): Bitmap {
    val lineas = texto.lines().ifEmpty { listOf("") }
    val ancho = 720
    val margen = 40
    val pintura = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        typeface = Typeface.MONOSPACE
        textSize = 30f
    }
    val masLarga = lineas.maxOfOrNull {
        pintura.measureText(it)
    } ?: 0f
    val disponible = (ancho - margen * 2).toFloat()
    if (masLarga > disponible && masLarga > 0f) {
        pintura.textSize =
            (pintura.textSize * disponible / masLarga)
                .coerceAtLeast(16f)
    }
    val altoLinea = pintura.textSize * 1.38f
    val alto = (margen * 2 + altoLinea * lineas.size)
        .toInt().coerceAtLeast(240)
    val bitmap = Bitmap.createBitmap(
        ancho, alto, Bitmap.Config.ARGB_8888
    )
    val lienzo = Canvas(bitmap)
    lienzo.drawColor(Color.WHITE)
    var y = margen + pintura.textSize
    lineas.forEach { linea ->
        lienzo.drawText(linea, margen.toFloat(), y, pintura)
        y += altoLinea
    }
    return bitmap
}
