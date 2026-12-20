package com.garza.tortilleriaerp.data

import androidx.room.withTransaction
import com.garza.tortilleriaerp.util.fechaDiaDe
import com.garza.tortilleriaerp.util.fechaHoraTexto
import com.garza.tortilleriaerp.util.hoyFechaDia
import com.garza.tortilleriaerp.util.rangoDelDia
import com.garza.tortilleriaerp.util.subtotalCentavos
import java.util.UUID

// ---------- Ticket en curso (todavía no guardado) ----------

data class LineaBorrador(
    val productoId: Long,
    val nombre: String,
    val cantidad: Double,
    val unidad: String,
    val precioUnitarioCentavos: Long,
    // Por pesar: cantidad/unidad = lo pedido (ej. 10 piezas);
    // al cobrar se captura la medida real en unidadVenta.
    val porPesar: Boolean = false,
    val unidadVenta: String = "",
    val cantidadPedida: Double = 0.0,
    val unidadPedida: String = ""
) {
    val subtotalCentavos: Long
        get() = if (porPesar) 0
        else subtotalCentavos(cantidad, precioUnitarioCentavos)
}

data class TicketBorrador(
    val ticketId: Long? = null,   // si viene de Tickets guardados
    val cliente: String = "",
    val lineas: List<LineaBorrador> = emptyList(),
    // Descuento ocasional sobre el total (0 = sin descuento).
    val descuentoCentavos: Long = 0,
    val descuentoMotivo: String = "",
    // Abonos ya recibidos si el ticket viene de POR_COBRAR.
    val montoAbonadoCentavos: Long = 0,
    // Medicion de tiempos: cuando se agrego el primer
    // producto y cuando se entro a Cobrar (0 = aun no).
    val inicioVentaEn: Long = 0,
    val inicioCobroEn: Long = 0
) {
    val subtotalCentavos: Long get() = lineas.sumOf { it.subtotalCentavos }

    val tienePorPesar: Boolean get() = lineas.any { it.porPesar }

    // El descuento nunca pasa del subtotal.
    val descuentoAplicadoCentavos: Long
        get() = descuentoCentavos.coerceIn(0, subtotalCentavos)

    val totalCentavos: Long
        get() = subtotalCentavos - descuentoAplicadoCentavos

    // Lo que falta por cobrar de este ticket.
    val saldoCentavos: Long
        get() = (totalCentavos - montoAbonadoCentavos).coerceAtLeast(0)
}

/*
 * Guarda el ticket en curso (nuevo o uno reabierto de POR_COBRAR)
 * con sus líneas, en una sola transacción: o se guarda todo o nada.
 * Si se cobra, registra el PagoTicket por el saldo que faltaba
 * (total menos abonos previos) con la forma de pago elegida:
 * efectivo, tarjeta o transferencia. Devuelve el folio (id).
 */
suspend fun guardarTicket(
    db: AppDatabase,
    borrador: TicketBorrador,
    estado: String,
    formaPago: String?,
    usuarioId: Long,
    // Con cuánto pagaron (efectivo) y cambio dado (v9).
    recibidoCentavos: Long = 0,
    cambioCentavos: Long = 0
): Long {
    val ahora = System.currentTimeMillis()
    val folio = db.withTransaction {
        val existente = borrador.ticketId?.let { db.ticketDao().porId(it) }
        // Nombre de caja para la nube (fase 2a); si aún no se
        // pone en Sincronización, la subida lo sella después.
        val origen = existente?.origenTablet?.takeIf { it.isNotBlank() }
            ?: db.configuracionDao().obtener()?.nombreCaja?.trim()
                ?.takeIf { it.isNotBlank() } ?: ""
        val abonadoPrevio = existente?.montoAbonadoCentavos ?: 0
        val esCobrado = estado == EstadoTicket.COBRADO
        val pagosPrevios = existente?.let {
            db.pagoTicketDao().deTicket(it.id)
        } ?: emptyList()
        // Forma final: MIXTO si los abonos fueron con otra forma.
        val formaFinal = when {
            !esCobrado -> existente?.formaPago
            formaPago == null -> existente?.formaPago
            pagosPrevios.any { it.formaPago != formaPago } -> FormaPago.MIXTO
            else -> formaPago
        }
        val ticket = Ticket(
            id = existente?.id ?: 0,
            fechaHoraCreacion = existente?.fechaHoraCreacion ?: ahora,
            fechaDia = existente?.fechaDia ?: hoyFechaDia(),
            // Sin cliente al guardar: se identifica después con
            // folio + fecha/hora (abajo, ya con id asignado).
            cliente = borrador.cliente.trim().ifBlank {
                existente?.cliente ?: ""
            },
            creadoPorId = existente?.creadoPorId ?: usuarioId,
            estado = estado,
            formaPago = formaFinal,
            totalCentavos = borrador.totalCentavos,
            descuentoCentavos = borrador.descuentoAplicadoCentavos,
            descuentoMotivo = borrador.descuentoMotivo.trim(),
            montoAbonadoCentavos = if (esCobrado) borrador.totalCentavos
                else abonadoPrevio,
            fechaHoraCobro = if (esCobrado) ahora
                else existente?.fechaHoraCobro,
            cobradoPorId = if (esCobrado) usuarioId
                else existente?.cobradoPorId,
            montoDevueltoCentavos = existente?.montoDevueltoCentavos ?: 0,
            // Fase 2a: nace con uuid y pendiente de subir; al
            // editar/cobrar vuelve a pendiente para que el
            // cambio viaje (upsert por uuid, no duplica).
            uuid = existente?.uuid?.takeIf { it.isNotBlank() }
                ?: UUID.randomUUID().toString(),
            actualizadoEn = ahora,
            pendienteSubir = true,
            origenTablet = origen,
            remoto = existente?.remoto ?: false,
            recibidoCentavos = if (esCobrado) recibidoCentavos
                else existente?.recibidoCentavos ?: 0,
            cambioCentavos = if (esCobrado) cambioCentavos
                else existente?.cambioCentavos ?: 0,
            // Solo se mide la venta directa (ticket nuevo que
            // se cobra de una vez). Guardados/reabiertos no:
            // su tiempo incluye la espera del cliente. Tope
            // 30 min: mas que eso fue olvido, no lentitud.
            duracionVentaSeg = if (esCobrado && existente == null &&
                borrador.inicioVentaEn > 0
            ) {
                ((ahora - borrador.inicioVentaEn) / 1000).toInt()
                    .takeIf { it in 1..1800 } ?: 0
            } else existente?.duracionVentaSeg ?: 0,
            duracionCobroSeg = if (esCobrado && existente == null &&
                borrador.inicioCobroEn > 0
            ) {
                ((ahora - borrador.inicioCobroEn) / 1000).toInt()
                    .takeIf { it in 1..1800 } ?: 0
            } else existente?.duracionCobroSeg ?: 0,
            pedidoUuid = existente?.pedidoUuid ?: ""
        )
        val ticketId = if (existente == null) {
            db.ticketDao().insertar(ticket)
        } else {
            db.ticketDao().actualizar(ticket)
            db.ticketDetalleDao().borrarDeTicket(ticket.id)
            ticket.id
        }
        // Guardado sin cliente: queda identificado como
        // "Ticket #folio · dd/MM/yyyy HH:mm" en todas las
        // tablets (el nombre viaja en la sincronización).
        if (!esCobrado && ticket.cliente.isBlank()) {
            db.ticketDao().actualizar(
                ticket.copy(
                    id = ticketId,
                    cliente = "Ticket #$ticketId · " +
                        fechaHoraTexto(ticket.fechaHoraCreacion)
                )
            )
        }
        if (esCobrado && formaPago != null) {
            val montoPago = borrador.totalCentavos - abonadoPrevio
            if (montoPago > 0) {
                db.pagoTicketDao().insertar(
                    PagoTicket(
                        ticketId = ticketId,
                        montoCentavos = montoPago,
                        formaPago = formaPago,
                        usuarioId = usuarioId,
                        fechaHora = ahora,
                        fechaDia = hoyFechaDia(),
                        esAbono = abonadoPrevio > 0,
                        uuid = UUID.randomUUID().toString(),
                        actualizadoEn = ahora,
                        pendienteSubir = true,
                        origenTablet = origen
                    )
                )
            }
        }
        db.ticketDetalleDao().insertarTodas(
            borrador.lineas.map { linea ->
                TicketDetalle(
                    ticketId = ticketId,
                    productoId = linea.productoId,
                    nombreProducto = linea.nombre,
                    cantidad = linea.cantidad,
                    unidad = linea.unidad,
                    precioUnitarioCentavos = linea.precioUnitarioCentavos,
                    subtotalCentavos = linea.subtotalCentavos,
                    porPesar = linea.porPesar,
                    unidadVenta = linea.unidadVenta,
                    cantidadPedida = linea.cantidadPedida,
                    unidadPedida = linea.unidadPedida,
                    uuid = UUID.randomUUID().toString(),
                    actualizadoEn = ahora,
                    pendienteSubir = true,
                    origenTablet = origen
                )
            }
        )
        // Enlace pedido<->ticket: modificar el ticket guardado
        // actualiza el pedido; cobrarlo lo marca Entregado.
        val pedidoUuid = existente?.pedidoUuid ?: ""
        if (pedidoUuid.isNotBlank()) {
            val pedido = db.pedidoDao().porUuid(pedidoUuid)
            if (pedido != null) {
                if (esCobrado) {
                    // Entregado y con las lineas ya pesadas:
                    // el pedido queda con el total real cobrado.
                    db.pedidoDao().actualizar(
                        pedido.copy(
                            estado = EstadoPedido.ENTREGADO,
                            cliente = ticket.cliente,
                            totalCentavos = borrador.totalCentavos,
                            actualizadoEn = ahora,
                            pendienteSubir = true
                        )
                    )
                    db.pedidoDao().borrarLineasDe(pedido.id)
                    db.pedidoDao().insertarLineas(
                        borrador.lineas.map { linea ->
                            PedidoLinea(
                                pedidoId = pedido.id,
                                nombreProducto = linea.nombre,
                                productoId = linea.productoId,
                                cantidad = linea.cantidad,
                                unidad = linea.unidad,
                                precioUnitarioCentavos =
                                    linea.precioUnitarioCentavos,
                                subtotalCentavos =
                                    linea.subtotalCentavos,
                                porPesar = linea.porPesar,
                                unidadVenta = linea.unidadVenta,
                                cantidadPedida = linea.cantidadPedida,
                                unidadPedida = linea.unidadPedida,
                                uuid = UUID.randomUUID().toString(),
                                actualizadoEn = ahora,
                                pendienteSubir = true
                            )
                        }
                    )
                } else if (estado == EstadoTicket.POR_COBRAR) {
                    db.pedidoDao().actualizar(
                        pedido.copy(
                            cliente = ticket.cliente,
                            totalCentavos = borrador.totalCentavos,
                            actualizadoEn = ahora,
                            pendienteSubir = true
                        )
                    )
                    db.pedidoDao().borrarLineasDe(pedido.id)
                    db.pedidoDao().insertarLineas(
                        borrador.lineas.map { linea ->
                            PedidoLinea(
                                pedidoId = pedido.id,
                                nombreProducto = linea.nombre,
                                productoId = linea.productoId,
                                cantidad = linea.cantidad,
                                unidad = linea.unidad,
                                precioUnitarioCentavos =
                                    linea.precioUnitarioCentavos,
                                subtotalCentavos =
                                    linea.subtotalCentavos,
                                porPesar = linea.porPesar,
                                unidadVenta = linea.unidadVenta,
                                cantidadPedida = linea.cantidadPedida,
                                unidadPedida = linea.unidadPedida,
                                uuid = UUID.randomUUID().toString(),
                                actualizadoEn = ahora,
                                pendienteSubir = true
                            )
                        }
                    )
                }
            }
        }
        ticketId
    }
    // Subida automática en segundo plano (fase 2a): nunca
    // bloquea vender/cobrar; sin red queda pendiente.
    programarSubidaVentas(db)
    programarSubidaPedidos(db)
    return folio
}

/*
 * Elimina un ticket guardado (POR_COBRAR) que ya no se necesita:
 * baja lógica (estado ELIMINADO) que viaja a todas las tablets
 * y desaparece de Tickets guardados y Administración. No se
 * borra el registro. Solo si sigue POR_COBRAR y sin abonos: con
 * dinero recibido no se elimina, se cobra o se devuelve.
 * Devuelve true si se eliminó.
 */
suspend fun eliminarTicketGuardado(
    db: AppDatabase, ticketId: Long
): Boolean {
    val ahora = System.currentTimeMillis()
    val eliminado = db.withTransaction {
        val ticket = db.ticketDao().porId(ticketId)
            ?: return@withTransaction false
        if (ticket.estado != EstadoTicket.POR_COBRAR ||
            ticket.montoAbonadoCentavos > 0
        ) return@withTransaction false
        if (ticket.pedidoUuid.isNotBlank()) {
            db.pedidoDao().porUuid(ticket.pedidoUuid)?.let { pedido ->
                if (pedido.estado == EstadoPedido.PENDIENTE ||
                    pedido.estado == EstadoPedido.LISTO
                ) {
                    db.pedidoDao().actualizar(
                        pedido.copy(
                            estado = EstadoPedido.CANCELADO,
                            actualizadoEn = ahora,
                            pendienteSubir = true
                        )
                    )
                }
            }
        }
        db.ticketDao().actualizar(
            ticket.copy(
                estado = EstadoTicket.ELIMINADO,
                uuid = ticket.uuid.takeIf { it.isNotBlank() }
                    ?: UUID.randomUUID().toString(),
                actualizadoEn = ahora,
                pendienteSubir = true
            )
        )
        true
    }
    if (eliminado) {
        programarSubidaVentas(db)
        programarSubidaPedidos(db)
    }
    return eliminado
}

// Carga un ticket guardado como borrador para seguir editándolo o cobrarlo.
suspend fun cargarBorrador(db: AppDatabase, ticket: Ticket): TicketBorrador {
    val detalles = db.ticketDetalleDao().deTicket(ticket.id)
    return TicketBorrador(
        ticketId = ticket.id,
        cliente = ticket.cliente,
        descuentoCentavos = ticket.descuentoCentavos,
        descuentoMotivo = ticket.descuentoMotivo,
        montoAbonadoCentavos = ticket.montoAbonadoCentavos,
        lineas = detalles.map {
            LineaBorrador(
                productoId = it.productoId,
                nombre = it.nombreProducto,
                cantidad = it.cantidad,
                unidad = it.unidad,
                precioUnitarioCentavos = it.precioUnitarioCentavos,
                porPesar = it.porPesar,
                unidadVenta = it.unidadVenta,
                cantidadPedida = it.cantidadPedida,
                unidadPedida = it.unidadPedida
            )
        }
    )
}

/*
 * Registra un abono parcial a un ticket POR_COBRAR (monto, forma de
 * pago, quién lo recibió). El efectivo entra a la caja de hoy;
 * tarjeta y transferencia quedan registradas sin tocar caja.
 * Cuando el saldo llega a cero el ticket pasa a COBRADO.
 * Devuelve el saldo restante, o -1 si el abono no es válido.
 */
suspend fun registrarAbono(
    db: AppDatabase,
    ticketId: Long,
    montoCentavos: Long,
    formaPago: String,
    usuarioId: Long
): Long {
    if (montoCentavos <= 0) return -1
    val saldoFinal = db.withTransaction {
        val ticket = db.ticketDao().porId(ticketId)
            ?: return@withTransaction -1L
        if (ticket.estado != EstadoTicket.POR_COBRAR) {
            return@withTransaction -1L
        }
        val saldo = ticket.saldoCentavos()
        if (saldo <= 0) return@withTransaction -1L
        val monto = montoCentavos.coerceAtMost(saldo)
        val ahora = System.currentTimeMillis()
        val pagosPrevios = db.pagoTicketDao().deTicket(ticketId)
        db.pagoTicketDao().insertar(
            PagoTicket(
                ticketId = ticketId,
                montoCentavos = monto,
                formaPago = formaPago,
                usuarioId = usuarioId,
                fechaHora = ahora,
                fechaDia = hoyFechaDia(),
                esAbono = true,
                uuid = UUID.randomUUID().toString(),
                actualizadoEn = ahora,
                pendienteSubir = true,
                origenTablet = ticket.origenTablet
            )
        )
        val nuevoAbonado = ticket.montoAbonadoCentavos + monto
        val nuevoSaldo = ticket.totalCentavos - nuevoAbonado
        val quedaCobrado = nuevoSaldo <= 0
        db.ticketDao().actualizar(
            ticket.copy(
                estado = if (quedaCobrado) EstadoTicket.COBRADO
                    else EstadoTicket.POR_COBRAR,
                formaPago = if (quedaCobrado) {
                    if (pagosPrevios.any { it.formaPago != formaPago })
                        FormaPago.MIXTO else formaPago
                } else ticket.formaPago,
                montoAbonadoCentavos = nuevoAbonado,
                fechaHoraCobro = if (quedaCobrado) ahora
                    else ticket.fechaHoraCobro,
                cobradoPorId = if (quedaCobrado) usuarioId
                    else ticket.cobradoPorId,
                // El ticket cambió: vuelve a pendiente (2a).
                uuid = ticket.uuid.takeIf { it.isNotBlank() }
                    ?: UUID.randomUUID().toString(),
                actualizadoEn = ahora,
                pendienteSubir = true
            )
        )
        if (quedaCobrado && ticket.pedidoUuid.isNotBlank()) {
            db.pedidoDao().porUuid(ticket.pedidoUuid)?.let { pedido ->
                if (pedido.estado != EstadoPedido.ENTREGADO) {
                    db.pedidoDao().actualizar(
                        pedido.copy(
                            estado = EstadoPedido.ENTREGADO,
                            actualizadoEn = ahora,
                            pendienteSubir = true
                        )
                    )
                }
            }
        }
        nuevoSaldo.coerceAtLeast(0)
    }
    if (saldoFinal >= 0) {
        programarSubidaVentas(db)
        programarSubidaPedidos(db)
    }
    return saldoFinal
}

// ---------- Resumen del día (caja, turno, administración, cierre) ----------

data class ResumenDia(
    val fechaDia: String,
    val fondoCentavos: Long,
    val entradasCentavos: Long,
    val retirosCentavos: Long,
    // Cobrado hoy por forma de pago (pagos completos + abonos).
    val ventasEfectivoCentavos: Long,
    val ventasTarjetaCentavos: Long,
    val ventasTransferenciaCentavos: Long,
    val abonosCentavos: Long,
    val descuentosCentavos: Long,
    val devolucionesCentavos: Long,
    val devolucionesEfectivoCentavos: Long,
    val porCobrarCentavos: Long,
    val porCobrarCantidad: Int
) {
    val ventasTotalesCentavos: Long
        get() = ventasEfectivoCentavos + ventasTarjetaCentavos +
            ventasTransferenciaCentavos

    // Dinero que debe haber en caja (tarjeta y transferencia no
    // entran): fondo + cobrado en efectivo (con abonos) + entradas
    // - retiros - devoluciones en efectivo
    val dineroEnCajaCentavos: Long
        get() = fondoCentavos + ventasEfectivoCentavos + entradasCentavos -
            retirosCentavos - devolucionesEfectivoCentavos
}

suspend fun resumenDelDia(db: AppDatabase, fechaDia: String): ResumenDia {
    val (desde, hasta) = rangoDelDia(fechaDia)
    return ResumenDia(
        fechaDia = fechaDia,
        fondoCentavos = db.movimientoCajaDao()
            .sumaPorTipo(fechaDia, TipoMovimiento.FONDO),
        entradasCentavos = db.movimientoCajaDao()
            .sumaPorTipo(fechaDia, TipoMovimiento.ENTRADA),
        retirosCentavos = db.movimientoCajaDao()
            .sumaPorTipo(fechaDia, TipoMovimiento.RETIRO),
        ventasEfectivoCentavos = db.pagoTicketDao()
            .sumaEntre(desde, hasta, FormaPago.EFECTIVO),
        ventasTarjetaCentavos = db.pagoTicketDao()
            .sumaEntre(desde, hasta, FormaPago.TARJETA),
        ventasTransferenciaCentavos = db.pagoTicketDao()
            .sumaEntre(desde, hasta, FormaPago.TRANSFERENCIA),
        abonosCentavos = db.pagoTicketDao().sumaAbonosEntre(desde, hasta),
        descuentosCentavos = db.ticketDao()
            .sumaDescuentosEntre(desde, hasta),
        devolucionesCentavos = db.devolucionDao().sumaEntre(desde, hasta),
        devolucionesEfectivoCentavos = db.devolucionDao()
            .sumaEfectivoEntre(desde, hasta),
        porCobrarCentavos = db.ticketDao().sumaPorCobrar(),
        porCobrarCantidad = db.ticketDao().contarPorCobrar()
    )
}

// true si el día de hoy ya se cerró (no se puede vender ni cobrar hoy).
suspend fun diaDeHoyCerrado(db: AppDatabase): Boolean =
    db.cierreDiaDao().porDia(hoyFechaDia())?.estaCerrado == true

fun fechaDiaHoyTexto(): String = fechaDiaDe(System.currentTimeMillis())


// ---------- Pedido + su ticket guardado enlazado ----------

data class LineaPedidoEntrada(
    val productoId: Long,
    val nombre: String,
    val cantidad: Double,
    val unidad: String,
    val precioCentavos: Long,
    val porPesar: Boolean = false,
    val unidadVenta: String = "",
    val cantidadPedida: Double = 0.0,
    val unidadPedida: String = ""
) {
    val subtotalCentavos: Long
        get() = if (porPesar) 0
        else subtotalCentavos(cantidad, precioCentavos)
}

/*
 * Crea o edita un pedido y, en la misma transaccion, su
 * ticket guardado POR_COBRAR en Ventas (mismo cliente y
 * lineas), enlazados por uuid en ambos sentidos. Editar el
 * pedido actualiza el ticket; editar el ticket actualiza el
 * pedido (ver guardarTicket); cobrar el ticket marca el
 * pedido Entregado. Si el ticket ya se cobro, editar el
 * pedido no lo resucita.
 */
suspend fun guardarPedidoConTicket(
    db: AppDatabase,
    existente: Pedido?,
    cliente: String,
    telefono: String,
    fechaRecogida: String,
    horaRecogida: String,
    nota: String,
    lineas: List<LineaPedidoEntrada>,
    usuario: Usuario
): Long {
    val ahora = System.currentTimeMillis()
    val pedidoId = db.withTransaction {
        val pedidoUuid = existente?.uuid?.takeIf { it.isNotBlank() }
            ?: UUID.randomUUID().toString()
        val ticketPrevio = existente?.ticketUuid
            ?.takeIf { it.isNotBlank() }
            ?.let { db.ticketDao().porUuid(it) }
            ?: db.ticketDao().porPedidoUuid(pedidoUuid)
        val ticketCobrado = ticketPrevio != null &&
            ticketPrevio.estado == EstadoTicket.COBRADO
        val ticketUuid = if (ticketPrevio != null && !ticketCobrado &&
            ticketPrevio.estado != EstadoTicket.ELIMINADO
        ) {
            ticketPrevio.uuid
        } else if (ticketCobrado) {
            ticketPrevio.uuid
        } else {
            UUID.randomUUID().toString()
        }
        val total = lineas.sumOf { it.subtotalCentavos }
        val pedido = Pedido(
            id = existente?.id ?: 0,
            cliente = cliente,
            telefono = telefono,
            fechaRecogida = fechaRecogida,
            horaRecogida = horaRecogida,
            estado = existente?.estado ?: EstadoPedido.PENDIENTE,
            totalCentavos = total,
            nota = nota,
            creadoPorNombre = existente?.creadoPorNombre
                ?.takeIf { it.isNotBlank() } ?: usuario.nombre,
            creadoEn = existente?.creadoEn?.takeIf { it > 0 } ?: ahora,
            uuid = pedidoUuid,
            actualizadoEn = ahora,
            pendienteSubir = true,
            origenTablet = existente?.origenTablet ?: "",
            ticketUuid = ticketUuid
        )
        val id = if (existente == null) {
            db.pedidoDao().insertar(pedido)
        } else {
            db.pedidoDao().actualizar(pedido)
            pedido.id
        }
        db.pedidoDao().borrarLineasDe(id)
        db.pedidoDao().insertarLineas(
            lineas.map { linea ->
                PedidoLinea(
                    pedidoId = id,
                    nombreProducto = linea.nombre,
                    productoId = linea.productoId,
                    cantidad = linea.cantidad,
                    unidad = linea.unidad,
                    precioUnitarioCentavos = linea.precioCentavos,
                    subtotalCentavos = linea.subtotalCentavos,
                    porPesar = linea.porPesar,
                    unidadVenta = linea.unidadVenta,
                    cantidadPedida = linea.cantidadPedida,
                    unidadPedida = linea.unidadPedida,
                    uuid = UUID.randomUUID().toString(),
                    actualizadoEn = ahora,
                    pendienteSubir = true
                )
            }
        )
        if (!ticketCobrado) {
            val productos = db.productoDao().todosAhora()
            fun productoDe(linea: LineaPedidoEntrada): Long =
                productos.firstOrNull { it.id == linea.productoId }?.id
                    ?: productos.firstOrNull {
                        linea.nombre.equals(it.nombre, true) ||
                            linea.nombre.startsWith(
                                it.nombre + " ", true
                            )
                    }?.id
                    ?: productos.firstOrNull()?.id ?: 0L
            val ticket = Ticket(
                id = if (ticketPrevio != null &&
                    ticketPrevio.estado != EstadoTicket.ELIMINADO
                ) ticketPrevio.id else 0,
                fechaHoraCreacion = ticketPrevio?.fechaHoraCreacion
                    ?: ahora,
                fechaDia = ticketPrevio?.fechaDia ?: hoyFechaDia(),
                cliente = cliente,
                creadoPorId = ticketPrevio?.creadoPorId ?: usuario.id,
                estado = EstadoTicket.POR_COBRAR,
                formaPago = ticketPrevio?.formaPago,
                totalCentavos = total,
                descuentoCentavos =
                    ticketPrevio?.descuentoCentavos ?: 0,
                descuentoMotivo = ticketPrevio?.descuentoMotivo ?: "",
                montoAbonadoCentavos =
                    ticketPrevio?.montoAbonadoCentavos ?: 0,
                uuid = ticketUuid,
                actualizadoEn = ahora,
                pendienteSubir = true,
                origenTablet = ticketPrevio?.origenTablet ?: "",
                remoto = ticketPrevio?.remoto ?: false,
                pedidoUuid = pedidoUuid
            )
            val ticketId = if (ticket.id == 0L) {
                db.ticketDao().insertar(ticket)
            } else {
                db.ticketDao().actualizar(ticket)
                db.ticketDetalleDao().borrarDeTicket(ticket.id)
                ticket.id
            }
            db.ticketDetalleDao().insertarTodas(
                lineas.mapNotNull { linea ->
                    val productoId = productoDe(linea)
                    if (productoId == 0L) null else TicketDetalle(
                        ticketId = ticketId,
                        productoId = productoId,
                        nombreProducto = linea.nombre,
                        cantidad = linea.cantidad,
                        unidad = linea.unidad,
                        precioUnitarioCentavos = linea.precioCentavos,
                        subtotalCentavos = linea.subtotalCentavos,
                        porPesar = linea.porPesar,
                        unidadVenta = linea.unidadVenta,
                        cantidadPedida = linea.cantidadPedida,
                        unidadPedida = linea.unidadPedida,
                        uuid = UUID.randomUUID().toString(),
                        actualizadoEn = ahora,
                        pendienteSubir = true
                    )
                }
            )
        }
        id
    }
    programarSubidaPedidos(db)
    programarSubidaVentas(db)
    return pedidoId
}

/*
 * Cambia el estado de un pedido desde Pedidos y refleja el
 * ticket enlazado: Cancelado elimina el ticket guardado (si
 * no tiene abonos); Reabrir lo vuelve POR_COBRAR.
 */
suspend fun cambiarEstadoPedido(
    db: AppDatabase, pedido: Pedido, estado: String
) {
    val ahora = System.currentTimeMillis()
    db.withTransaction {
        db.pedidoDao().actualizar(
            pedido.copy(
                estado = estado,
                actualizadoEn = ahora,
                pendienteSubir = true
            )
        )
        val ticket = pedido.ticketUuid.takeIf { it.isNotBlank() }
            ?.let { db.ticketDao().porUuid(it) }
        if (ticket != null) {
            when {
                estado == EstadoPedido.CANCELADO &&
                    ticket.estado == EstadoTicket.POR_COBRAR &&
                    ticket.montoAbonadoCentavos == 0L ->
                    db.ticketDao().actualizar(
                        ticket.copy(
                            estado = EstadoTicket.ELIMINADO,
                            actualizadoEn = ahora,
                            pendienteSubir = true
                        )
                    )
                estado == EstadoPedido.PENDIENTE &&
                    ticket.estado == EstadoTicket.ELIMINADO ->
                    db.ticketDao().actualizar(
                        ticket.copy(
                            estado = EstadoTicket.POR_COBRAR,
                            actualizadoEn = ahora,
                            pendienteSubir = true
                        )
                    )
            }
        }
    }
    programarSubidaPedidos(db)
    programarSubidaVentas(db)
}
