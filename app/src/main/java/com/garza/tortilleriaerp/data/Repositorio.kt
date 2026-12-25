package com.garza.tortilleriaerp.data

import androidx.room.withTransaction
import com.garza.tortilleriaerp.util.fechaDiaDe
import com.garza.tortilleriaerp.util.fechaHoraTexto
import com.garza.tortilleriaerp.util.hoyFechaDia
import com.garza.tortilleriaerp.util.rangoDelDia
import com.garza.tortilleriaerp.util.subtotalCentavos
import java.util.UUID
import com.garza.tortilleriaerp.util.normalizarFechaPedido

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

// Un pago de un cobro dividido (compilacion 6): forma +
// monto. La suma de la lista debe ser exactamente el saldo.
data class PagoEntrada(
    val formaPago: String,
    val montoCentavos: Long
)

// ---------- Identidad de caja + eventos Muse (v20) ----------

// Identidad estable de este aparato: uuid que nace una vez y
// no cambia + nombre editable de la caja. Si aun no hay
// nombre, se muestra "Admin" en la tablet Admin y "Caja sin
// nombre" en las demas (mismo criterio que la subida).
suspend fun identidadCaja(db: AppDatabase): Pair<String, String> {
    val config = db.configuracionDao().obtener()
        ?: return "" to "Caja sin nombre"
    var uuid = config.cajaUuid
    if (uuid.isBlank()) {
        uuid = UUID.randomUUID().toString()
        db.configuracionDao().actualizar(
            config.copy(cajaUuid = uuid)
        )
    }
    val nombre = config.nombreCaja.trim().ifBlank {
        if (config.esTabletAdmin) "Admin" else "Caja sin nombre"
    }
    return uuid to nombre
}

// Registra un evento de medicion Muse (sin datos personales:
// detalle = producto/metodo, nunca cliente). Nunca bloquea
// ni rompe la venta: si algo falla, se pierde el evento.
suspend fun registrarEventoMuse(
    db: AppDatabase,
    tipo: String,
    detalle: String = "",
    valorCentavos: Long = 0,
    cantidad: Int = 1,
    usuarioNombre: String = ""
) {
    try {
        val (cajaUuid, nombreCaja) = identidadCaja(db)
        val ahora = System.currentTimeMillis()
        db.eventoMuseDao().insertar(
            EventoMuse(
                tipo = tipo,
                fechaHora = ahora,
                fechaDia = hoyFechaDia(),
                detalle = detalle.take(80),
                valorCentavos = valorCentavos,
                cantidad = cantidad,
                usuarioNombre = usuarioNombre,
                uuid = UUID.randomUUID().toString(),
                actualizadoEn = ahora,
                pendienteSubir = true,
                origenTablet = nombreCaja,
                cajaUuid = cajaUuid,
                remoto = false
            )
        )
        programarSubidaVentas(db)
    } catch (e: Exception) {
        // La medicion nunca atora el negocio.
    }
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
    // En cobro dividido guardan solo la parte en efectivo.
    recibidoCentavos: Long = 0,
    cambioCentavos: Long = 0,
    // Cobro dividido (compilacion 6): lista de pagos que
    // suma el saldo (ej. resto en efectivo + tarjeta, o
    // mas de dos pagos). Vacia = cobro normal de un solo
    // metodo con formaPago, identico a antes.
    // Devuelve -1 si la lista no suma el saldo o si lo ya
    // abonado pasa del total (sobra): no se guarda nada.
    pagos: List<PagoEntrada> = emptyList()
): Long {
    val ahora = System.currentTimeMillis()
    // Caja de ESTE aparato (v20): el ticket conserva la caja
    // que lo creo; cada pago lleva la caja que recibio el
    // dinero, que puede ser otra (cobro de un guardado ajeno).
    val (cajaUuidActual, nombreCajaActual) = identidadCaja(db)
    val folio = db.withTransaction {
        val existente = borrador.ticketId?.let { db.ticketDao().porId(it) }
        val origen = existente?.origenTablet?.takeIf { it.isNotBlank() }
            ?: nombreCajaActual
        val abonadoPrevio = existente?.montoAbonadoCentavos ?: 0
        val esCobrado = estado == EstadoTicket.COBRADO
        // Sobra lo abonado (p. ej. lo por pesar peso menos):
        // no confirmar en silencio, la pantalla lo explica.
        if (esCobrado && abonadoPrevio > borrador.totalCentavos) {
            return@withTransaction -1L
        }
        val saldoACobrar = borrador.totalCentavos - abonadoPrevio
        if (esCobrado && pagos.isNotEmpty() &&
            (pagos.any {
                it.montoCentavos <= 0 ||
                    it.formaPago !in FormaPago.TODAS
            } || pagos.sumOf { it.montoCentavos } != saldoACobrar)
        ) {
            return@withTransaction -1L
        }
        val pagosPrevios = existente?.let {
            db.pagoTicketDao().deTicket(it.id)
        } ?: emptyList()
        // Forma final: MIXTO si entre abonos previos y los
        // pagos de este cobro hay mas de una forma.
        val formasDeEsteCobro = if (pagos.isNotEmpty()) {
            pagos.map { it.formaPago }.toSet()
        } else {
            setOfNotNull(formaPago)
        }
        val formaFinal = when {
            !esCobrado -> existente?.formaPago
            formasDeEsteCobro.isEmpty() -> existente?.formaPago
            (pagosPrevios.map { it.formaPago }.toSet() +
                formasDeEsteCobro).size > 1 -> FormaPago.MIXTO
            else -> formasDeEsteCobro.first()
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
            pedidoUuid = existente?.pedidoUuid ?: "",
            cajaUuid = existente?.cajaUuid
                ?.takeIf { it.isNotBlank() } ?: cajaUuidActual
        )
        val ticketId = if (existente == null) {
            db.ticketDao().insertar(ticket)
        } else {
            db.ticketDao().actualizar(ticket)
            db.ticketDetalleDao().borrarDeTicket(ticket.id)
            ticket.id
        }
        // Guardado sin cobrar y sin cliente (detalle 21 dic):
        // NO se pregunta el cliente; queda identificado con
        // la estampa "dd/MM/yyyy h:mm AM · Ticket #folio"
        // (fecha y hora de creacion + folio real ya asignado)
        // en todas las tablets: el nombre viaja en la
        // sincronizacion como cualquier cliente escrito. Si
        // escribio cliente se respeta tal cual, y un ticket
        // reabierto conserva su nombre/estampa anterior.
        var clienteGuardado = ticket.cliente
        if (!esCobrado && ticket.cliente.isBlank()) {
            clienteGuardado =
                fechaHoraTexto(ticket.fechaHoraCreacion) +
                    " · Ticket #$ticketId"
            db.ticketDao().actualizar(
                ticket.copy(
                    id = ticketId,
                    cliente = clienteGuardado
                )
            )
        }
        if (esCobrado && pagos.isNotEmpty()) {
            // Cobro dividido: un PagoTicket por fila, todos
            // en esta misma transaccion (o entran todos o
            // ninguno). La caja/corte ya separan por forma
            // y fecha de pago, sin cambios.
            pagos.forEach { pago ->
                db.pagoTicketDao().insertar(
                    PagoTicket(
                        ticketId = ticketId,
                        montoCentavos = pago.montoCentavos,
                        formaPago = pago.formaPago,
                        usuarioId = usuarioId,
                        fechaHora = ahora,
                        fechaDia = hoyFechaDia(),
                        esAbono = abonadoPrevio > 0,
                        uuid = UUID.randomUUID().toString(),
                        actualizadoEn = ahora,
                        pendienteSubir = true,
                        origenTablet = nombreCajaActual,
                        cajaUuid = cajaUuidActual
                    )
                )
            }
        } else if (esCobrado && formaPago != null) {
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
                        origenTablet = nombreCajaActual,
                        cajaUuid = cajaUuidActual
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
                // Un pedido Cancelado no resucita a Entregado
                // si su ticket (con abonos) se cobra despues.
                if (esCobrado &&
                    pedido.estado != EstadoPedido.CANCELADO
                ) {
                    // Con las lineas ya pesadas el pedido
                    // queda con el total real cobrado. Solo
                    // pasa a Entregado si ya estaba Listo o
                    // su recogida es hoy/vencida: liquidar
                    // por adelantado no es entregar (queda
                    // "Pagado · falta entregar").
                    db.pedidoDao().actualizar(
                        pedido.copy(
                            estado = if (
                                pedido.puedeEntregarseSolo(
                                    hoyFechaDia()
                                )
                            ) EstadoPedido.ENTREGADO
                            else pedido.estado,
                            cliente = clienteGuardado,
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
                            cliente = clienteGuardado,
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
    if (folio > 0) {
        if (pagos.size > 1) {
            registrarEventoMuse(
                db, TipoEventoMuse.PAGO_DIVIDIDO,
                detalle = pagos.joinToString("+") { it.formaPago },
                valorCentavos = pagos.sumOf { it.montoCentavos },
                cantidad = pagos.size
            )
        }
        programarSubidaVentas(db)
        programarSubidaPedidos(db)
        NotificacionesPedidos.reprogramar(db)
    }
    return folio
}

/*
 * Elimina un ticket guardado (POR_COBRAR) que ya no se
 * necesita: baja logica (estado ELIMINADO) que viaja a
 * todas las tablets y desaparece de Tickets guardados y
 * Administracion. No se borra el registro ni sus pagos:
 * un abono ya recibido sigue en el corte.
 *
 * Con abono solo puede hacerlo Admin (compilacion 23:
 * los tickets de pedido con abono no traian basurita y
 * quedaban anidados sin poder quitarse). Si es el unico
 * ticket vivo de su pedido, el pedido se cancela en la
 * misma transaccion. Si queda otro ticket vivo del mismo
 * pedido (duplicado), el pedido NO se cancela y su enlace
 * se reapunta al ticket que queda.
 * Devuelve true si se elimino.
 */
suspend fun eliminarTicketGuardado(
    db: AppDatabase, ticketId: Long,
    esAdmin: Boolean = false
): Boolean {
    val ahora = System.currentTimeMillis()
    val eliminado = db.withTransaction {
        val ticket = db.ticketDao().porId(ticketId)
            ?: return@withTransaction false
        if (ticket.estado != EstadoTicket.POR_COBRAR) {
            return@withTransaction false
        }
        if (ticket.montoAbonadoCentavos > 0 && !esAdmin) {
            return@withTransaction false
        }
        if (ticket.pedidoUuid.isNotBlank()) {
            val pedido = db.pedidoDao()
                .porUuid(ticket.pedidoUuid)
            if (pedido != null) {
                val otrosVivos: List<Ticket> = db.ticketDao()
                    .todosPorPedidoUuid(ticket.pedidoUuid)
                    .filter {
                        it.id != ticket.id &&
                            (it.estado ==
                                EstadoTicket.POR_COBRAR ||
                                it.estado ==
                                EstadoTicket.COBRADO)
                    }
                if (otrosVivos.isNotEmpty()) {
                    // Duplicado: queda el ticket bueno y el
                    // pedido sigue vivo, enlazado a ese.
                    val canonico = otrosVivos.first()
                    if (pedido.ticketUuid == ticket.uuid ||
                        pedido.ticketUuid.isBlank()
                    ) {
                        db.pedidoDao().actualizar(
                            pedido.copy(
                                ticketUuid = canonico.uuid,
                                actualizadoEn = ahora,
                                pendienteSubir = true
                            )
                        )
                    }
                } else if (
                    pedido.estado == EstadoPedido.PENDIENTE ||
                    pedido.estado == EstadoPedido.LISTO
                ) {
                    // Unico ticket vivo: cancelar pedido y
                    // ticket juntos, nunca uno suelto.
                    db.pedidoDao().actualizar(
                        pedido.copy(
                            estado = EstadoPedido.CANCELADO,
                            ticketUuid = pedido.ticketUuid
                                .ifBlank { ticket.uuid },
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
        registrarEventoMuse(db, TipoEventoMuse.TICKET_ELIMINADO)
        programarSubidaVentas(db)
        programarSubidaPedidos(db)
        NotificacionesPedidos.reprogramar(db)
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
    val (cajaUuidActual, nombreCajaActual) = identidadCaja(db)
    val saldoFinal = db.withTransaction {
        val ticket = db.ticketDao().porId(ticketId)
            ?: return@withTransaction -1L
        if (ticket.estado != EstadoTicket.POR_COBRAR) {
            return@withTransaction -1L
        }
        val saldo = ticket.saldoCentavos()
        if (saldo <= 0) return@withTransaction -1L
        // Con lineas por pesar el saldo todavia no incluye
        // ese peso: un abono no puede cerrar el ticket (ni
        // marcar Entregado el pedido) sin pesar. Devuelve
        // -2 para que la pantalla lo explique; un abono
        // parcial si se puede registrar.
        val hayPorPesar = db.ticketDetalleDao()
            .deTicket(ticketId).any { it.porPesar }
        if (hayPorPesar && montoCentavos >= saldo) {
            return@withTransaction -2L
        }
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
                // El abono entra a ESTA caja, no a la que
                // creo el ticket (v20).
                origenTablet = nombreCajaActual,
                cajaUuid = cajaUuidActual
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
                // Liquidar con abono NO entrega (29): solo
                // si ya estaba Listo; si no, queda activo
                // "Pagado · falta entregar" aunque recoja hoy.
                if (pedido.estado == EstadoPedido.LISTO) {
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
        NotificacionesPedidos.reprogramar(db)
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

// ---------- Duplicados de pedido (compilacion 32) ----------
// Todos escriben y todos leen: el mismo pedido puede nacer
// en dos aparatos con UUID distinto. Se compara por campos:
// si mas de 3 coinciden (cliente fonetico, telefono, fecha,
// hora, productos, nota) es el mismo pedido y se fusiona:
// queda uno solo, con los datos que le faltaban al otro.

private fun foneticaGarza(texto: String): String {
    var t = java.text.Normalizer.normalize(
        texto.lowercase(), java.text.Normalizer.Form.NFD
    ).replace(Regex("\\p{Mn}+"), "")
    t = t.replace(Regex("[^a-z0-9 ]"), " ")
    t = t.replace("qu", "k").replace("ll", "y")
        .replace("ch", "c").replace("h", "")
        .replace("v", "b").replace("z", "s")
        .replace(Regex("c([ei])"), "s$1")
        .replace(Regex("g([ei])"), "j$1")
        .replace("c", "k").replace("q", "k")
    // Letras repetidas suenan una sola vez.
    t = t.replace(Regex("(.)\\1+"), "$1")
    return t.split(Regex("\\s+")).filter { it.isNotBlank() }
        .joinToString(" ")
}

private fun distanciaGarza(a: String, b: String): Int {
    if (a == b) return 0
    if (a.isEmpty()) return b.length
    if (b.isEmpty()) return a.length
    var anterior = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val actual = IntArray(b.length + 1)
        actual[0] = i
        for (j in 1..b.length) {
            actual[j] = minOf(
                anterior[j] + 1,
                actual[j - 1] + 1,
                anterior[j - 1] +
                    if (a[i - 1] == b[j - 1]) 0 else 1
            )
        }
        anterior = actual
    }
    return anterior[b.length]
}

private fun nombreSuenaIgual(a: String, b: String): Boolean {
    val fa = foneticaGarza(a)
    val fb = foneticaGarza(b)
    if (fa.isBlank() || fb.isBlank()) return false
    if (fa == fb) return true
    // Estrada/Entrada: una letra de diferencia en nombre
    // largo suena casi igual; en nombre corto, no.
    val largo = maxOf(fa.length, fb.length)
    return largo >= 8 && distanciaGarza(fa, fb) <= 2
}

private fun firmaLineasGarza(
    lineas: List<Triple<String, Double, String>>
): Set<String> = lineas.map {
    foneticaGarza(it.first) + "|" +
        String.format(java.util.Locale.US, "%.3f", it.second) +
        "|" + it.third
}.toSet()

private fun camposIgualesPedido(
    clienteA: String, telefonoA: String,
    fechaA: String, horaA: String, notaA: String,
    lineasA: List<Triple<String, Double, String>>,
    clienteB: String, telefonoB: String,
    fechaB: String, horaB: String, notaB: String,
    lineasB: List<Triple<String, Double, String>>
): Int {
    var puntos = 0
    if (nombreSuenaIgual(clienteA, clienteB)) puntos++
    val telA = telefonoA.filter { it.isDigit() }
    val telB = telefonoB.filter { it.isDigit() }
    if (telA.length >= 7 && telA == telB) puntos++
    if (fechaA == fechaB) puntos++
    if (horaA == horaB) puntos++
    val firmaA = firmaLineasGarza(lineasA)
    val firmaB = firmaLineasGarza(lineasB)
    if (firmaA.isNotEmpty() && firmaA == firmaB) puntos++
    if (notaA.isNotBlank() && notaB.isNotBlank() &&
        foneticaGarza(notaA) == foneticaGarza(notaB)
    ) puntos++
    return puntos
}

private suspend fun ticketCanonicoDePedido(
    db: AppDatabase, pedido: Pedido
): Ticket? {
    if (pedido.uuid.isBlank()) return null
    val ligados = db.ticketDao().todosPorPedidoUuid(pedido.uuid)
    return ligados.firstOrNull {
        it.uuid == pedido.ticketUuid &&
            it.estado != EstadoTicket.ELIMINADO
    } ?: ligados.firstOrNull {
        it.estado == EstadoTicket.COBRADO
    } ?: ligados.firstOrNull {
        it.estado == EstadoTicket.POR_COBRAR
    }
}

// Fusiona duplicados que ya bajaron de otros aparatos.
// Solo cuando no se pierde dinero ni productos: si los dos
// traen abono/cobro, o el perdedor trae productos que el
// ganador no, se dejan los dos para revision humana.
suspend fun fusionarPedidosDuplicados(db: AppDatabase): Int {
    var fusionados = 0
    val activos = db.pedidoDao().activosAhora()
    val cancelados = mutableSetOf<Long>()
    for (i in activos.indices) {
        val a = activos[i]
        if (a.id in cancelados) continue
        for (j in i + 1 until activos.size) {
            val b = activos[j]
            if (b.id in cancelados) continue
            if (a.fechaRecogida != b.fechaRecogida) continue
            val lineasA = db.pedidoDao().lineasDePedido(a.id)
            val lineasB = db.pedidoDao().lineasDePedido(b.id)
            val puntos = camposIgualesPedido(
                a.cliente, a.telefono, a.fechaRecogida,
                a.horaRecogida, a.nota,
                lineasA.map {
                    Triple(it.nombreProducto, it.cantidad, it.unidad)
                },
                b.cliente, b.telefono, b.fechaRecogida,
                b.horaRecogida, b.nota,
                lineasB.map {
                    Triple(it.nombreProducto, it.cantidad, it.unidad)
                }
            )
            if (puntos <= 3) continue
            val ticketA = ticketCanonicoDePedido(db, a)
            val ticketB = ticketCanonicoDePedido(db, b)
            val dineroA = (ticketA?.montoAbonadoCentavos ?: 0) > 0 ||
                ticketA?.estado == EstadoTicket.COBRADO
            val dineroB = (ticketB?.montoAbonadoCentavos ?: 0) > 0 ||
                ticketB?.estado == EstadoTicket.COBRADO
            if (dineroA && dineroB) continue
            fun rango(p: Pedido, t: Ticket?): Int =
                (if (t?.estado == EstadoTicket.COBRADO) 4 else 0) +
                (if ((t?.montoAbonadoCentavos ?: 0) > 0) 2 else 0) +
                (if (p.estado == EstadoPedido.LISTO) 1 else 0)
            val ganaA = rango(a, ticketA) > rango(b, ticketB) ||
                (rango(a, ticketA) == rango(b, ticketB) &&
                    a.creadoEn <= b.creadoEn)
            val ganador = if (ganaA) a else b
            val perdedor = if (ganaA) b else a
            val lineasGanador =
                if (ganaA) lineasA else lineasB
            val lineasPerdedor =
                if (ganaA) lineasB else lineasA
            val firmaGanador = firmaLineasGarza(
                lineasGanador.map {
                    Triple(it.nombreProducto, it.cantidad, it.unidad)
                }
            )
            val firmaPerdedor = firmaLineasGarza(
                lineasPerdedor.map {
                    Triple(it.nombreProducto, it.cantidad, it.unidad)
                }
            )
            if (!firmaGanador.containsAll(firmaPerdedor)) continue
            val ahora = System.currentTimeMillis()
            // Anexar al ganador lo que le faltaba.
            db.pedidoDao().actualizar(
                ganador.copy(
                    cliente = if (ganador.cliente.length >=
                        perdedor.cliente.length
                    ) ganador.cliente else perdedor.cliente,
                    telefono = ganador.telefono.ifBlank {
                        perdedor.telefono
                    },
                    nota = ganador.nota.ifBlank { perdedor.nota },
                    estado = if (ganador.estado ==
                        EstadoPedido.LISTO ||
                        perdedor.estado == EstadoPedido.LISTO
                    ) EstadoPedido.LISTO else ganador.estado,
                    actualizadoEn = maxOf(
                        ahora, ganador.actualizadoEn + 1
                    ),
                    pendienteSubir = true
                )
            )
            val ticketPerdedor =
                if (ganaA) ticketB else ticketA
            if (ticketPerdedor != null &&
                ticketPerdedor.estado == EstadoTicket.POR_COBRAR
            ) {
                // Cancela pedido + ticket del perdedor juntos.
                eliminarTicketGuardado(
                    db, ticketPerdedor.id, esAdmin = true
                )
            } else {
                db.pedidoDao().actualizar(
                    perdedor.copy(
                        estado = EstadoPedido.CANCELADO,
                        actualizadoEn = maxOf(
                            ahora, perdedor.actualizadoEn + 1
                        ),
                        pendienteSubir = true
                    )
                )
            }
            cancelados += perdedor.id
            fusionados++
            if (perdedor.id == a.id) break
        }
    }
    return fusionados
}

suspend fun guardarPedidoConTicket(
    db: AppDatabase,
    existente: Pedido?,
    cliente: String,
    telefono: String,
    fechaRecogida: String,
    horaRecogida: String,
    nota: String,
    lineas: List<LineaPedidoEntrada>,
    usuario: Usuario,
    // Abono al capturar (compilacion 6, opcional): se
    // registra en la misma transaccion sobre el ticket
    // enlazado. 0 = sin abono, cero toques extra.
    // Devuelve -1 sin guardar nada si el total nuevo queda
    // abajo de lo ya abonado, si el abono cerraria un
    // pedido por pesar sin pesar, o si el ticket ya esta
    // pagado completo y el total cambiaria.
    abonoCentavos: Long = 0,
    abonoFormaPago: String = FormaPago.EFECTIVO
): Long {
    // Fecha canonica o no se guarda nada (-2): una fecha
    // invalida guardada dejaba el pedido sin subir y, antes,
    // escondia los demas. El calendario ya da yyyy-MM-dd;
    // esto cierra la puerta a cualquier otra via.
    val fechaCanonica = normalizarFechaPedido(fechaRecogida)
        ?: return -2L
    // Alta duplicada en este aparato (32): si ya existe un
    // pedido activo con mas de 3 campos iguales, no nace
    // otro: se fusiona en el existente, anexando telefono,
    // nota y productos que le falten. El abono repetido del
    // mismo dinero no se suma dos veces.
    if (existente == null) {
        val candidatos = db.pedidoDao().activosAhora()
            .filter { it.fechaRecogida == fechaCanonica }
        for (candidato in candidatos) {
            val lineasCandidato = db.pedidoDao()
                .lineasDePedido(candidato.id)
            val puntos = camposIgualesPedido(
                cliente, telefono, fechaCanonica,
                horaRecogida, nota,
                lineas.map {
                    Triple(it.nombre, it.cantidad, it.unidad)
                },
                candidato.cliente, candidato.telefono,
                candidato.fechaRecogida,
                candidato.horaRecogida, candidato.nota,
                lineasCandidato.map {
                    Triple(
                        it.nombreProducto, it.cantidad, it.unidad
                    )
                }
            )
            if (puntos <= 3) continue
            val union = lineasCandidato.map {
                LineaPedidoEntrada(
                    productoId = it.productoId,
                    nombre = it.nombreProducto,
                    cantidad = it.cantidad,
                    unidad = it.unidad,
                    precioCentavos = it.precioUnitarioCentavos,
                    porPesar = it.porPesar,
                    unidadVenta = it.unidadVenta,
                    cantidadPedida = it.cantidadPedida,
                    unidadPedida = it.unidadPedida
                )
            }.toMutableList()
            for (nueva in lineas) {
                val indice = union.indexOfFirst {
                    foneticaGarza(it.nombre) ==
                        foneticaGarza(nueva.nombre) &&
                        it.unidad == nueva.unidad
                }
                if (indice < 0) {
                    union += nueva
                } else if (nueva.cantidad >
                    union[indice].cantidad
                ) {
                    union[indice] = nueva
                }
            }
            val ticketCandidato =
                ticketCanonicoDePedido(db, candidato)
            val abonadoPrevio =
                ticketCandidato?.montoAbonadoCentavos ?: 0
            val abonoFusion = when {
                abonoCentavos <= 0 -> 0L
                ticketCandidato?.estado ==
                    EstadoTicket.COBRADO -> 0L
                abonoCentavos > abonadoPrevio ->
                    abonoCentavos - abonadoPrevio
                else -> 0L
            }
            return guardarPedidoConTicket(
                db, candidato,
                if (cliente.length >= candidato.cliente.length)
                    cliente else candidato.cliente,
                telefono.ifBlank { candidato.telefono },
                fechaCanonica, horaRecogida,
                nota.ifBlank { candidato.nota },
                union, usuario,
                abonoCentavos = abonoFusion,
                abonoFormaPago = abonoFormaPago
            )
        }
    }
    val (cajaUuidActual, nombreCajaActual) = identidadCaja(db)
    val ahora = System.currentTimeMillis()
    val pedidoId = db.withTransaction {
        val pedidoUuid = existente?.uuid?.takeIf { it.isNotBlank() }
            ?: UUID.randomUUID().toString()
        // Ticket canonico: si el enlace apunta a un
        // duplicado ya eliminado pero queda otro vivo del
        // mismo pedido, se usa el vivo; nunca se crea un
        // tercero anidado.
        val ligados: List<Ticket> = db.ticketDao()
            .todosPorPedidoUuid(pedidoUuid)
        val ticketPrevio = ligados.firstOrNull {
            it.uuid == existente?.ticketUuid &&
                it.estado != EstadoTicket.ELIMINADO
        } ?: ligados.firstOrNull {
            it.estado == EstadoTicket.COBRADO
        } ?: ligados.firstOrNull {
            it.estado == EstadoTicket.POR_COBRAR
        } ?: existente?.ticketUuid
            ?.takeIf { it.isNotBlank() }
            ?.let { db.ticketDao().porUuid(it) }
            ?: ligados.firstOrNull()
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
        // Descuento ocasional ya puesto en Ventas (ticket
        // convertido a pedido con guardarBorradorComoPedido):
        // editar el pedido no lo pierde ni infla el total.
        // Pedido normal de Pedidos: descuento 0, igual que hoy.
        val subtotalLineas = lineas.sumOf { it.subtotalCentavos }
        val descuentoPrevio = (ticketPrevio?.descuentoCentavos ?: 0)
            .coerceIn(0, subtotalLineas)
        val total = subtotalLineas - descuentoPrevio
        val hayPorPesar = lineas.any { it.porPesar }
        val abonadoPrevio = ticketPrevio?.montoAbonadoCentavos ?: 0
        // Guardas de dinero: nunca dejar el ticket con
        // total menor que lo abonado ni resucitar/cambiar
        // un ticket ya pagado completo.
        if (ticketCobrado &&
            total != ticketPrevio?.totalCentavos) {
            return@withTransaction -1L
        }
        if (!ticketCobrado && !hayPorPesar &&
            total < abonadoPrevio
        ) {
            return@withTransaction -1L
        }
        if (abonoCentavos < 0 ||
            (abonoCentavos > 0 &&
                abonoFormaPago !in FormaPago.TODAS)
        ) {
            return@withTransaction -1L
        }
        val saldoAntesAbono = (total - abonadoPrevio)
            .coerceAtLeast(0)
        if (abonoCentavos > saldoAntesAbono) {
            return@withTransaction -1L
        }
        // Por pesar: el abono no puede cerrar el saldo
        // conocido sin pesar (igual que registrarAbono).
        if (hayPorPesar && abonoCentavos > 0 &&
            abonoCentavos >= saldoAntesAbono
        ) {
            return@withTransaction -1L
        }
        val abonoCierra = abonoCentavos > 0 && !hayPorPesar &&
            abonadoPrevio + abonoCentavos >= total && total > 0
        // Liquidar al capturar/editar NO entrega (29):
        // queda activo "Pagado · falta entregar" aunque
        // la recogida sea hoy. Entregado solo al cobrar
        // en Ventas o con el boton ya pagado.
        val estadoPedido = existente?.estado
            ?: EstadoPedido.PENDIENTE
        val pedido = Pedido(
            id = existente?.id ?: 0,
            cliente = cliente,
            telefono = telefono,
            fechaRecogida = fechaCanonica,
            horaRecogida = horaRecogida,
            estado = estadoPedido,
            totalCentavos = total,
            nota = nota,
            creadoPorNombre = existente?.creadoPorNombre
                ?.takeIf { it.isNotBlank() } ?: usuario.nombre,
            creadoEn = existente?.creadoEn?.takeIf { it > 0 } ?: ahora,
            uuid = pedidoUuid,
            actualizadoEn = ahora,
            pendienteSubir = true,
            origenTablet = existente?.origenTablet ?: "",
            ticketUuid = ticketUuid,
            // Editar no borra el responsable asignado.
            asignadoUsuario = existente?.asignadoUsuario ?: "",
            asignadoNombre = existente?.asignadoNombre ?: "",
            errorSync = ""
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
        if (!ticketCobrado &&
            existente?.estado != EstadoPedido.CANCELADO
        ) {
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
                estado = if (abonoCierra) EstadoTicket.COBRADO
                    else EstadoTicket.POR_COBRAR,
                formaPago = when {
                    !abonoCierra -> ticketPrevio?.formaPago
                    ticketPrevio != null &&
                        db.pagoTicketDao().deTicket(ticketPrevio.id)
                            .any { it.formaPago != abonoFormaPago } ->
                        FormaPago.MIXTO
                    else -> abonoFormaPago
                },
                totalCentavos = total,
                descuentoCentavos = descuentoPrevio,
                descuentoMotivo = ticketPrevio?.descuentoMotivo ?: "",
                montoAbonadoCentavos = abonadoPrevio + abonoCentavos,
                fechaHoraCobro = if (abonoCierra) ahora
                    else ticketPrevio?.fechaHoraCobro,
                cobradoPorId = if (abonoCierra) usuario.id
                    else ticketPrevio?.cobradoPorId,
                uuid = ticketUuid,
                actualizadoEn = ahora,
                pendienteSubir = true,
                origenTablet = ticketPrevio?.origenTablet
                    ?.takeIf { it.isNotBlank() } ?: nombreCajaActual,
                remoto = ticketPrevio?.remoto ?: false,
                pedidoUuid = pedidoUuid,
                cajaUuid = ticketPrevio?.cajaUuid
                    ?.takeIf { it.isNotBlank() } ?: cajaUuidActual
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
            if (abonoCentavos > 0) {
                db.pagoTicketDao().insertar(
                    PagoTicket(
                        ticketId = ticketId,
                        montoCentavos = abonoCentavos,
                        formaPago = abonoFormaPago,
                        usuarioId = usuario.id,
                        fechaHora = ahora,
                        fechaDia = hoyFechaDia(),
                        esAbono = true,
                        uuid = UUID.randomUUID().toString(),
                        actualizadoEn = ahora,
                        pendienteSubir = true,
                        origenTablet = nombreCajaActual,
                        cajaUuid = cajaUuidActual
                    )
                )
            }
        }
        id
    }
    if (pedidoId > 0) {
        programarSubidaPedidos(db)
        programarSubidaVentas(db)
        NotificacionesPedidos.reprogramar(db)
    }
    return pedidoId
}

/*
 * "Guardar como pedido" desde Ventas: el ticket en curso se
 * vuelve pedido PENDIENTE para recoger (nombre + fecha/hora)
 * con su ticket guardado POR_COBRAR enlazado en ambos
 * sentidos, en una sola transaccion (mismo enlace que crea
 * guardarPedidoConTicket, pero partiendo del borrador de
 * Ventas: conserva descuento y lineas por pesar tal cual).
 *
 * Si el borrador viene de un ticket guardado SIN pedido, se
 * enlaza ESE ticket (mismo folio, abonos y descuento): no
 * nace un segundo ticket cobrable ni se pierde el abono.
 * Devuelve el id del pedido, o:
 *  -1 datos invalidos (sin nombre/lineas, hora mala, total
 *     menor que lo ya abonado, ticket ya cobrado/eliminado)
 *  -2 fecha invalida (no se adivina, igual que en Pedidos)
 *  -3 ese ticket ya es de un pedido (editarlo en Pedidos)
 *  -4 ya hay un pedido activo igual (cliente, fecha, hora
 *     y productos: mas de 3 campos, criterio de la 32)
 * En cualquier error no se guarda nada y el borrador sigue.
 */
suspend fun guardarBorradorComoPedido(
    db: AppDatabase,
    borrador: TicketBorrador,
    cliente: String,
    fechaRecogida: String,
    horaRecogida: String,
    usuario: Usuario
): Long {
    val nombre = cliente.trim()
    if (nombre.isBlank() || borrador.lineas.isEmpty()) return -1L
    val fechaCanonica = normalizarFechaPedido(fechaRecogida)
        ?: return -2L
    if (!Regex("^([01]\\d|2[0-3]):[0-5]\\d$")
            .matches(horaRecogida.trim())
    ) return -1L
    val hora = horaRecogida.trim()
    val (cajaUuidActual, nombreCajaActual) = identidadCaja(db)
    val ahora = System.currentTimeMillis()
    val pedidoId = db.withTransaction {
        val existente = borrador.ticketId?.let {
            db.ticketDao().porId(it)
        }
        if (borrador.ticketId != null && existente == null) {
            return@withTransaction -1L
        }
        if (existente != null) {
            if (existente.pedidoUuid.isNotBlank()) {
                return@withTransaction -3L
            }
            if (existente.estado != EstadoTicket.POR_COBRAR) {
                return@withTransaction -1L
            }
            if (borrador.totalCentavos <
                existente.montoAbonadoCentavos
            ) return@withTransaction -1L
        }
        // Duplicado activo (32): mismo criterio que al crear
        // en Pedidos. Aqui no se fusiona en silencio porque
        // el borrador puede traer su propio ticket/abono: la
        // pantalla avisa y el vendedor revisa el que ya hay.
        val candidatos = db.pedidoDao().activosAhora()
            .filter { it.fechaRecogida == fechaCanonica }
        for (candidato in candidatos) {
            val lineasCandidato = db.pedidoDao()
                .lineasDePedido(candidato.id)
            val puntos = camposIgualesPedido(
                nombre, "", fechaCanonica, hora, "",
                borrador.lineas.map {
                    Triple(it.nombre, it.cantidad, it.unidad)
                },
                candidato.cliente, candidato.telefono,
                candidato.fechaRecogida,
                candidato.horaRecogida, candidato.nota,
                lineasCandidato.map {
                    Triple(
                        it.nombreProducto, it.cantidad, it.unidad
                    )
                }
            )
            if (puntos > 3) return@withTransaction -4L
        }
        val pedidoUuid = UUID.randomUUID().toString()
        val ticketUuid = existente?.uuid
            ?.takeIf { it.isNotBlank() }
            ?: UUID.randomUUID().toString()
        val id = db.pedidoDao().insertar(
            Pedido(
                cliente = nombre,
                telefono = "",
                fechaRecogida = fechaCanonica,
                horaRecogida = hora,
                estado = EstadoPedido.PENDIENTE,
                totalCentavos = borrador.totalCentavos,
                nota = "",
                creadoPorNombre = usuario.nombre,
                creadoEn = ahora,
                uuid = pedidoUuid,
                actualizadoEn = ahora,
                pendienteSubir = true,
                origenTablet = "",
                ticketUuid = ticketUuid,
                asignadoUsuario = "",
                asignadoNombre = "",
                errorSync = ""
            )
        )
        db.pedidoDao().insertarLineas(
            borrador.lineas.map { linea ->
                PedidoLinea(
                    pedidoId = id,
                    nombreProducto = linea.nombre,
                    productoId = linea.productoId,
                    cantidad = linea.cantidad,
                    unidad = linea.unidad,
                    precioUnitarioCentavos =
                        linea.precioUnitarioCentavos,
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
        val ticketId = if (existente != null) {
            db.ticketDao().actualizar(
                existente.copy(
                    cliente = nombre,
                    estado = EstadoTicket.POR_COBRAR,
                    totalCentavos = borrador.totalCentavos,
                    descuentoCentavos =
                        borrador.descuentoAplicadoCentavos,
                    descuentoMotivo =
                        borrador.descuentoMotivo.trim(),
                    // El abono ya recibido no se toca.
                    uuid = ticketUuid,
                    actualizadoEn = ahora,
                    pendienteSubir = true,
                    pedidoUuid = pedidoUuid
                )
            )
            db.ticketDetalleDao().borrarDeTicket(existente.id)
            existente.id
        } else {
            db.ticketDao().insertar(
                Ticket(
                    fechaHoraCreacion = ahora,
                    fechaDia = hoyFechaDia(),
                    cliente = nombre,
                    creadoPorId = usuario.id,
                    estado = EstadoTicket.POR_COBRAR,
                    totalCentavos = borrador.totalCentavos,
                    descuentoCentavos =
                        borrador.descuentoAplicadoCentavos,
                    descuentoMotivo =
                        borrador.descuentoMotivo.trim(),
                    montoAbonadoCentavos = 0,
                    uuid = ticketUuid,
                    actualizadoEn = ahora,
                    pendienteSubir = true,
                    origenTablet = nombreCajaActual,
                    pedidoUuid = pedidoUuid,
                    cajaUuid = cajaUuidActual
                )
            )
        }
        db.ticketDetalleDao().insertarTodas(
            borrador.lineas.map { linea ->
                TicketDetalle(
                    ticketId = ticketId,
                    productoId = linea.productoId,
                    nombreProducto = linea.nombre,
                    cantidad = linea.cantidad,
                    unidad = linea.unidad,
                    precioUnitarioCentavos =
                        linea.precioUnitarioCentavos,
                    subtotalCentavos = linea.subtotalCentavos,
                    porPesar = linea.porPesar,
                    unidadVenta = linea.unidadVenta,
                    cantidadPedida = linea.cantidadPedida,
                    unidadPedida = linea.unidadPedida,
                    uuid = UUID.randomUUID().toString(),
                    actualizadoEn = ahora,
                    pendienteSubir = true,
                    origenTablet = existente?.origenTablet
                        ?.takeIf { it.isNotBlank() }
                        ?: nombreCajaActual
                )
            }
        )
        id
    }
    if (pedidoId > 0) {
        programarSubidaPedidos(db)
        programarSubidaVentas(db)
        NotificacionesPedidos.reprogramar(db)
    }
    return pedidoId
}

/*
 * Reconciliacion: todo pedido activo (Pendiente/Listo) debe
 * tener su ticket guardado POR_COBRAR en Ventas. Los pedidos
 * creados antes de que existiera el enlace (o bajados de
 * Supabase sin ticket, o cuyo ticket se borro a mano) no lo
 * tenian y no se podian cobrar. Se crea aqui, enlazado en
 * ambos sentidos y pendiente de subir.
 *
 * Sin duplicados entre tablets: el uuid del ticket creado se
 * deriva del uuid del pedido (deterministico), asi si dos
 * tablets reconcilian el mismo pedido a la vez crean EL MISMO
 * ticket en la nube (upsert por uuid), no dos cobrables. Las
 * lineas igual: uuid derivado de la linea del pedido. Si el
 * ticket enlazado fue borrado (ELIMINADO) pero el pedido
 * sigue activo, se crea uno nuevo derivado del borrado: la
 * otra tablet deriva el mismo. Si ya se cobro, no se crea
 * nada (reconciliarPedidosConTickets marca Entregado).
 * Devuelve cuantos tickets se crearon.
 */
suspend fun asegurarTicketsPedidosActivos(db: AppDatabase): Int {
    var creados = 0
    for (resumen in db.pedidoDao().activosAhora()) {
        val creado = try {
            db.withTransaction {
                // Releer dentro de la transaccion: pudo cambiar
                // (cobrado/cancelado) desde la lista inicial.
                val pedido = db.pedidoDao().porId(resumen.id)
                    ?: return@withTransaction false
                if (pedido.estado != EstadoPedido.PENDIENTE &&
                    pedido.estado != EstadoPedido.LISTO
                ) return@withTransaction false
                val ahora = System.currentTimeMillis()
                val pedidoUuid = pedido.uuid.ifBlank {
                    UUID.randomUUID().toString()
                }
                val ligados: List<Ticket> = db.ticketDao()
                    .todosPorPedidoUuid(pedidoUuid)
                var ticket = ligados.firstOrNull {
                    it.uuid == pedido.ticketUuid &&
                        it.estado != EstadoTicket.ELIMINADO
                } ?: ligados.firstOrNull {
                    it.estado == EstadoTicket.COBRADO
                } ?: ligados.firstOrNull {
                    it.estado == EstadoTicket.POR_COBRAR
                } ?: pedido.ticketUuid
                    .takeIf { it.isNotBlank() }
                    ?.let { db.ticketDao().porUuid(it) }
                    ?: ligados.firstOrNull()
                if (ticket != null &&
                    ticket.pedidoUuid.isNotBlank() &&
                    ticket.pedidoUuid != pedidoUuid
                ) ticket = null // enlazado a otro pedido: no tocar
                if (ticket != null &&
                    ticket.estado == EstadoTicket.COBRADO
                ) {
                    if (pedido.ticketUuid != ticket.uuid ||
                        pedido.uuid.isBlank()
                    ) db.pedidoDao().actualizar(
                        pedido.copy(
                            uuid = pedidoUuid,
                            ticketUuid = ticket.uuid,
                            actualizadoEn = ahora,
                            pendienteSubir = true
                        )
                    )
                    return@withTransaction false
                }
                if (ticket != null &&
                    ticket.estado == EstadoTicket.POR_COBRAR
                ) {
                    // Ya existe: solo cerrar el enlace en ambos
                    // sentidos si faltaba de un lado.
                    if (pedido.ticketUuid != ticket.uuid ||
                        pedido.uuid.isBlank()
                    ) db.pedidoDao().actualizar(
                        pedido.copy(
                            uuid = pedidoUuid,
                            ticketUuid = ticket.uuid,
                            actualizadoEn = ahora,
                            pendienteSubir = true
                        )
                    )
                    if (ticket.pedidoUuid.isBlank()) {
                        db.ticketDao().actualizar(
                            ticket.copy(
                                pedidoUuid = pedidoUuid,
                                actualizadoEn = ahora,
                                pendienteSubir = true
                            )
                        )
                    }
                    return@withTransaction false
                }
                // Ticket eliminado (compilacion 26): la baja
                // manda SIEMPRE, aunque el pedido se haya
                // tocado despues (reparto, enlace, bajada de
                // otra tablet subia su actualizadoEn y la
                // reconciliacion recreaba el ticket: el
                // pedido de Ever #535 reaparecia al reabrir).
                // Reabrir/editar de verdad ya revive o crea
                // el ticket en cambiarEstadoPedido /
                // guardarPedidoConTicket, no aqui. Si queda
                // un duplicado vivo, arriba ya se eligio ese
                // como canonico.
                if (ticket != null &&
                    ticket.estado == EstadoTicket.ELIMINADO
                ) return@withTransaction false
                // Sin ticket valido (nunca tuvo o el pedido
                // se movio despues del borrado): crear el
                // guardado desde las lineas del pedido.
                val lineas = db.pedidoDao()
                    .lineasDePedido(pedido.id)
                if (lineas.isEmpty()) {
                    // Sin lineas todavia (bajada a medias): se
                    // reintenta en la siguiente sincronizacion.
                    return@withTransaction false
                }
                val productos = db.productoDao().todosAhora()
                if (productos.isEmpty()) {
                    return@withTransaction false
                }
                val usuarios = db.usuarioDao().todosAhora()
                val creadoPorId = usuarios.firstOrNull {
                    it.nombre.equals(pedido.creadoPorNombre, true)
                }?.id ?: usuarios.firstOrNull()?.id
                    ?: return@withTransaction false
                // Uuid deterministico; si ese ya existe borrado,
                // derivar el siguiente del borrado (misma cadena
                // en cualquier tablet).
                var semilla = "garza:pedido-ticket:$pedidoUuid" +
                    if (ticket != null) ":tras:${ticket.uuid}"
                    else ""
                var ticketUuid = UUID.nameUUIDFromBytes(
                    semilla.toByteArray(Charsets.UTF_8)
                ).toString()
                while (true) {
                    val previo = db.ticketDao().porUuid(ticketUuid)
                        ?: break
                    if (previo.estado ==
                        EstadoTicket.POR_COBRAR &&
                        (previo.pedidoUuid.isBlank() ||
                            previo.pedidoUuid == pedidoUuid)
                    ) {
                        // Otra tablet ya lo creo y bajo: enlazar.
                        db.pedidoDao().actualizar(
                            pedido.copy(
                                uuid = pedidoUuid,
                                ticketUuid = previo.uuid,
                                actualizadoEn = ahora,
                                pendienteSubir = true
                            )
                        )
                        if (previo.pedidoUuid.isBlank()) {
                            db.ticketDao().actualizar(
                                previo.copy(
                                    pedidoUuid = pedidoUuid,
                                    actualizadoEn = ahora,
                                    pendienteSubir = true
                                )
                            )
                        }
                        return@withTransaction false
                    }
                    if (previo.estado == EstadoTicket.COBRADO) {
                        return@withTransaction false
                    }
                    semilla = "garza:pedido-ticket:$pedidoUuid" +
                        ":tras:${previo.uuid}"
                    ticketUuid = UUID.nameUUIDFromBytes(
                        semilla.toByteArray(Charsets.UTF_8)
                    ).toString()
                }
                fun productoDe(linea: PedidoLinea): Long =
                    productos.firstOrNull {
                        it.id == linea.productoId
                    }?.id
                        ?: productos.firstOrNull {
                            linea.nombreProducto.equals(
                                it.nombre, true
                            ) || linea.nombreProducto.startsWith(
                                it.nombre + " ", true
                            )
                        }?.id
                        ?: productos.firstOrNull()?.id ?: 0L
                val total = lineas.sumOf { it.subtotalCentavos }
                val ticketId = db.ticketDao().insertar(
                    Ticket(
                        fechaHoraCreacion =
                            if (pedido.creadoEn > 0)
                                pedido.creadoEn else ahora,
                        fechaDia = hoyFechaDia(),
                        cliente = pedido.cliente,
                        creadoPorId = creadoPorId,
                        estado = EstadoTicket.POR_COBRAR,
                        totalCentavos = total,
                        uuid = ticketUuid,
                        actualizadoEn = ahora,
                        pendienteSubir = true,
                        pedidoUuid = pedidoUuid
                    )
                )
                db.ticketDetalleDao().insertarTodas(
                    lineas.mapIndexedNotNull { indice, linea ->
                        val productoId = productoDe(linea)
                        if (productoId == 0L) null
                        else TicketDetalle(
                            ticketId = ticketId,
                            productoId = productoId,
                            nombreProducto = linea.nombreProducto,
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
                            uuid = UUID.nameUUIDFromBytes(
                                ("garza:pedido-linea-ticket:" +
                                    ticketUuid + ":" +
                                    linea.uuid.ifBlank {
                                        "$indice:" +
                                            linea.nombreProducto
                                    }).toByteArray(Charsets.UTF_8)
                            ).toString(),
                            actualizadoEn = ahora,
                            pendienteSubir = true
                        )
                    }
                )
                db.pedidoDao().actualizar(
                    pedido.copy(
                        uuid = pedidoUuid,
                        ticketUuid = ticketUuid,
                        actualizadoEn = ahora,
                        pendienteSubir = true
                    )
                )
                true
            }
        } catch (e: Exception) {
            // Un pedido raro no atora a los demas; se
            // reintenta en la siguiente sincronizacion.
            false
        }
        if (creado) creados++
    }
    return creados
}

/*
 * Cambia el estado de un pedido desde Pedidos y refleja el
 * ticket enlazado: Cancelado elimina el ticket guardado (si
 * no tiene abonos); Reabrir lo vuelve POR_COBRAR.
 */
suspend fun cambiarEstadoPedido(
    db: AppDatabase, pedido: Pedido, estado: String
): Boolean {
    val hecho = db.withTransaction {
        // Fila fresca (30): la pantalla puede traer una
        // copia vieja; copiarla entera revertia estado,
        // asignado o enlace que otro aparato ya cambio.
        // La marca nueva siempre supera a la anterior,
        // aunque el reloj de otro aparato vaya adelantado.
        val fresco = db.pedidoDao().porId(pedido.id) ?: pedido
        val ahora = maxOf(
            System.currentTimeMillis(),
            fresco.actualizadoEn + 1
        )
        val ligados: List<Ticket> = if (fresco.uuid.isBlank()) {
            emptyList<Ticket>()
        } else {
            db.ticketDao().todosPorPedidoUuid(fresco.uuid)
        }
        val ticket = ligados.firstOrNull {
            it.uuid == fresco.ticketUuid &&
                it.estado != EstadoTicket.ELIMINADO
        } ?: ligados.firstOrNull {
            it.estado == EstadoTicket.COBRADO
        } ?: ligados.firstOrNull {
            it.estado == EstadoTicket.POR_COBRAR
        } ?: fresco.ticketUuid.takeIf { it.isNotBlank() }
            ?.let { db.ticketDao().porUuid(it) }
            ?: ligados.firstOrNull()
        // Cancelar con abonos dejaria el dinero en el
        // limbo: se bloquea (la pantalla lo explica).
        // Cuenta cualquier duplicado vivo con abono, no
        // solo el canonico. Para quitarlo con abono, el
        // Admin elimina el ticket en Ventas.
        if (estado == EstadoPedido.CANCELADO &&
            ligados.any {
                it.estado == EstadoTicket.POR_COBRAR &&
                    it.montoAbonadoCentavos > 0
            }
        ) {
            return@withTransaction false
        }
        // Entregado a mano SOLO con saldo 0 y sin por
        // pesar (pagado por adelantado): la caja ya se
        // cobro, no se brinca nada. Con saldo, Entregado
        // sigue siendo solo al cobrar en Ventas.
        if (estado == EstadoPedido.ENTREGADO) {
            val lineas = db.pedidoDao().lineasDePedido(fresco.id)
            val saldoCero = ticket != null &&
                ticket.estado == EstadoTicket.COBRADO &&
                ticket.saldoCentavos() == 0L &&
                lineas.none { it.porPesar }
            if (!saldoCero) return@withTransaction false
        }
        db.pedidoDao().actualizar(
            fresco.copy(
                estado = estado,
                actualizadoEn = ahora,
                pendienteSubir = true
            )
        )
        when {
            estado == EstadoPedido.CANCELADO ->
                // Todos los duplicados vivos sin abono se
                // apagan con el pedido; ninguno queda
                // cobrable suelto en Ventas.
                ligados.filter {
                    it.estado == EstadoTicket.POR_COBRAR &&
                        it.montoAbonadoCentavos == 0L
                }.forEach {
                    db.ticketDao().actualizar(
                        it.copy(
                            estado = EstadoTicket.ELIMINADO,
                            actualizadoEn = ahora,
                            pendienteSubir = true
                        )
                    )
                }
            estado == EstadoPedido.PENDIENTE &&
                ticket != null &&
                ticket.estado == EstadoTicket.ELIMINADO &&
                ligados.none {
                    it.estado == EstadoTicket.POR_COBRAR ||
                        it.estado == EstadoTicket.COBRADO
                } ->
                db.ticketDao().actualizar(
                    ticket.copy(
                        estado = EstadoTicket.POR_COBRAR,
                        actualizadoEn = ahora,
                        pendienteSubir = true
                    )
                )
        }
        true
    }
    if (hecho) {
        if (estado == EstadoPedido.CANCELADO) {
            registrarEventoMuse(
                db, TipoEventoMuse.PEDIDO_CANCELADO,
                valorCentavos = pedido.totalCentavos
            )
        }
        programarSubidaPedidos(db)
        programarSubidaVentas(db)
        NotificacionesPedidos.reprogramar(db)
    }
    return hecho
}

/*
 * Cierre Admin de un pedido que YA se entrego fuera del
 * programa (se lo llevaron y se arreglo por fuera) aunque
 * tenga abono y saldo: cambiarEstadoPedido lo bloquea por
 * los dos lados (CANCELADO con abonos deja el dinero en el
 * limbo y ENTREGADO a mano exige saldo $0), asi que quedaba
 * activo para siempre. Solo Admin (esAdmin), solo pedido
 * activo (Pendiente/Listo), en una transaccion:
 *
 * - Pedido -> ENTREGADO (rango maximo: no rebota en sync).
 * - Su(s) ticket(s) POR_COBRAR ligados -> ELIMINADO (baja
 *   logica, igual que eliminarTicketGuardado del Admin):
 *   el saldo deja de contar por cobrar y ningun ticket
 *   queda cobrable suelto en Ventas.
 * - Los PagoTicket NO se tocan: el abono ya recibido sigue
 *   en el corte de su caja/dia. No se registra ningun
 *   cobro nuevo (no se inventa dinero que no entro aqui).
 * - Un ticket ya COBRADO ligado se deja tal cual.
 *
 * La pantalla (Pedidos) debe pedir confirmacion al Admin
 * avisando el saldo que se deja de cobrar antes de llamar.
 * Devuelve true si se cerro.
 */
suspend fun cerrarPedidoEntregadoFueraAdmin(
    db: AppDatabase, pedido: Pedido, esAdmin: Boolean
): Boolean {
    if (!esAdmin) return false
    val hecho = db.withTransaction {
        // Fila fresca, igual que cambiarEstadoPedido (30).
        val fresco = db.pedidoDao().porId(pedido.id)
            ?: return@withTransaction false
        if (fresco.estado != EstadoPedido.PENDIENTE &&
            fresco.estado != EstadoPedido.LISTO
        ) return@withTransaction false
        val ligados: List<Ticket> = if (fresco.uuid.isBlank()) {
            emptyList<Ticket>()
        } else {
            db.ticketDao().todosPorPedidoUuid(fresco.uuid)
        }
        // Marca nueva siempre encima de la anterior, tambien
        // de los tickets, para que el cierre gane en sync.
        val ahora = maxOf(
            System.currentTimeMillis(),
            fresco.actualizadoEn + 1,
            (ligados.maxOfOrNull { it.actualizadoEn } ?: 0L) + 1
        )
        db.pedidoDao().actualizar(
            fresco.copy(
                estado = EstadoPedido.ENTREGADO,
                ticketUuid = fresco.ticketUuid.ifBlank {
                    ligados.firstOrNull {
                        it.uuid.isNotBlank()
                    }?.uuid ?: ""
                },
                actualizadoEn = ahora,
                pendienteSubir = true
            )
        )
        ligados.filter {
            it.estado == EstadoTicket.POR_COBRAR
        }.forEach {
            db.ticketDao().actualizar(
                it.copy(
                    estado = EstadoTicket.ELIMINADO,
                    uuid = it.uuid.takeIf { u -> u.isNotBlank() }
                        ?: UUID.randomUUID().toString(),
                    actualizadoEn = ahora,
                    pendienteSubir = true
                )
            )
        }
        true
    }
    if (hecho) {
        programarSubidaPedidos(db)
        programarSubidaVentas(db)
        NotificacionesPedidos.reprogramar(db)
    }
    return hecho
}

// ---------- Reparto equitativo entre despachadores (v18) ----------

/*
 * Despachador = MOSTRADOR o REPARTIDOR activo y en turno
 * hoy. El reparto es manual con vista previa (boton
 * Repartir en Pedidos): no automatico al crear, para no
 * asignar a un ausente si la lista de turno aun no esta
 * completa en la manana. Solo se reparten PENDIENTES de
 * hoy (incluye vencidos) sin responsable; los que ya
 * tienen responsable no se mueven y cuentan para la
 * carga de su dueno. LISTO/ENTREGADO/CANCELADO nunca se
 * (re)asignan.
 *
 * Peso de un pedido = 2 (conteo) + kgEstimados x factor
 * hora (1 si recoge en <=120 min, 0.5 si mas tarde) +
 * urgencia semaforo (3 rojo <60/vencido, 1.5 amarillo
 * 60-120, 0 si no). Voraz determinista: sin-responsable
 * ordenados por hora de recogida, luego kg descendente,
 * luego uuid; cada uno al de menor carga (desempate:
 * menos pedidos, luego usuario alfabetico). Los rojos se
 * reparten primero, uno a cada quien antes del segundo.
 * Determinista: dos tablets con los mismos datos calculan
 * lo mismo y convergen en vez de pelear.
 */
fun despachadoresEnTurno(
    usuarios: List<Usuario>, hoy: String
): List<Usuario> = usuarios.filter {
    it.activo && it.enTurnoFecha == hoy &&
        (it.rol == Rol.MOSTRADOR || it.rol == Rol.REPARTIDOR)
}.sortedBy { it.usuario.lowercase() }

private fun pesoPedidoReparto(
    pedido: Pedido,
    lineas: List<PedidoLinea>,
    ahora: java.time.LocalDateTime
): Double {
    val minutos = pedido.minutosParaRecogida(ahora)
    val kg = lineas.sumOf { it.kgEstimados() }
    val factorHora = if (minutos <= 120) 1.0 else 0.5
    val urgencia = when {
        minutos < 60 -> 3.0
        minutos <= 120 -> 1.5
        else -> 0.0
    }
    return 2.0 + kg * factorHora + urgencia
}

// Devuelve pedidoId -> despachador asignado (solo los
// sin responsable que se repartirian). Pura: la vista
// previa y la confirmacion usan el mismo calculo.
fun calcularReparto(
    pedidos: List<Pedido>,
    lineasPorPedido: Map<Long, List<PedidoLinea>>,
    elegibles: List<Usuario>,
    hoy: String,
    ahora: java.time.LocalDateTime =
        java.time.LocalDateTime.now()
): Map<Long, Usuario> {
    if (elegibles.isEmpty()) return emptyMap()
    val deHoy = pedidos.filter {
        it.estado == EstadoPedido.PENDIENTE &&
            it.fechaRecogida <= hoy
    }
    val carga = elegibles.associate {
        it.usuario.lowercase() to 0.0
    }.toMutableMap()
    val conteo = elegibles.associate {
        it.usuario.lowercase() to 0
    }.toMutableMap()
    // Carga ya asignada de cada despachador en turno.
    deHoy.filter { it.asignadoUsuario.isNotBlank() }
        .forEach { pedido ->
            val clave = pedido.asignadoUsuario.lowercase()
            if (clave in carga) {
                carga[clave] = carga.getValue(clave) +
                    pesoPedidoReparto(
                        pedido,
                        lineasPorPedido[pedido.id].orEmpty(),
                        ahora
                    )
                conteo[clave] = conteo.getValue(clave) + 1
            }
        }
    val sinResponsable = deHoy
        .filter { it.asignadoUsuario.isBlank() }
        .sortedWith(
            compareBy<Pedido> { it.minutosParaRecogida(ahora) }
                .thenByDescending { pedido ->
                    lineasPorPedido[pedido.id].orEmpty()
                        .sumOf { it.kgEstimados() }
                }
                .thenBy { it.uuid }
                .thenBy { it.id }
        )
    val resultado = mutableMapOf<Long, Usuario>()
    sinResponsable.forEach { pedido ->
        val elegido = elegibles.minWithOrNull(
            compareBy<Usuario> {
                carga.getValue(it.usuario.lowercase())
            }.thenBy {
                conteo.getValue(it.usuario.lowercase())
            }.thenBy { it.usuario.lowercase() }
        ) ?: return@forEach
        resultado[pedido.id] = elegido
        val clave = elegido.usuario.lowercase()
        carga[clave] = carga.getValue(clave) +
            pesoPedidoReparto(
                pedido,
                lineasPorPedido[pedido.id].orEmpty(),
                ahora
            )
        conteo[clave] = conteo.getValue(clave) + 1
    }
    return resultado
}

// Confirma el reparto recalculando contra Room en
// transaccion (no usa la foto vieja de la vista previa).
// Devuelve cuantos pedidos se asignaron.
suspend fun repartirPedidos(db: AppDatabase): Int {
    val hoy = hoyFechaDia()
    val asignados = db.withTransaction {
        val elegibles = despachadoresEnTurno(
            db.usuarioDao().todosAhora(), hoy
        )
        if (elegibles.isEmpty()) return@withTransaction 0
        val pedidos = db.pedidoDao().activosAhora()
        val lineasPorPedido = pedidos.associate { pedido ->
            pedido.id to db.pedidoDao()
                .lineasDePedido(pedido.id)
        }
        val reparto = calcularReparto(
            pedidos, lineasPorPedido, elegibles, hoy
        )
        val ahora = System.currentTimeMillis()
        var cuantos = 0
        reparto.forEach { (pedidoId, despachador) ->
            val pedido = pedidos.firstOrNull { it.id == pedidoId }
                ?: return@forEach
            // Releer: pudo asignarse/cambiar de estado.
            val fresco = db.pedidoDao().porId(pedidoId)
                ?: return@forEach
            if (fresco.estado != EstadoPedido.PENDIENTE ||
                fresco.asignadoUsuario.isNotBlank()
            ) return@forEach
            db.pedidoDao().actualizar(
                fresco.copy(
                    asignadoUsuario =
                        despachador.usuario.lowercase(),
                    asignadoNombre = despachador.nombre,
                    actualizadoEn = ahora,
                    pendienteSubir = true
                )
            )
            cuantos++
        }
        cuantos
    }
    if (asignados > 0) {
        programarSubidaPedidos(db)
        NotificacionesPedidos.reprogramar(db)
    }
    return asignados
}

// Reasignar a mano (o quitar responsable con null). Solo
// PENDIENTE: un Listo conserva el suyo, entregado y
// cancelado no se tocan.
suspend fun asignarResponsable(
    db: AppDatabase, pedido: Pedido, responsable: Usuario?
): Boolean {
    val ahora = System.currentTimeMillis()
    val hecho = db.withTransaction {
        val fresco = db.pedidoDao().porId(pedido.id)
            ?: return@withTransaction false
        if (fresco.estado != EstadoPedido.PENDIENTE) {
            return@withTransaction false
        }
        db.pedidoDao().actualizar(
            fresco.copy(
                asignadoUsuario =
                    responsable?.usuario?.lowercase() ?: "",
                asignadoNombre = responsable?.nombre ?: "",
                actualizadoEn = ahora,
                pendienteSubir = true
            )
        )
        true
    }
    if (hecho) {
        programarSubidaPedidos(db)
        NotificacionesPedidos.reprogramar(db)
    }
    return hecho
}

// Marcar/quitar "en turno hoy" (propio o desde Usuarios
// por Admin). Viaja con la sync de usuarios.
suspend fun marcarEnTurno(
    db: AppDatabase, usuario: Usuario, enTurno: Boolean
) {
    val fresco = db.usuarioDao().porId(usuario.id) ?: usuario
    db.usuarioDao().actualizar(
        fresco.copy(
            enTurnoFecha = if (enTurno) hoyFechaDia() else "",
            actualizadoEn = System.currentTimeMillis(),
            pendienteSubir = true
        )
    )
    programarSubidaUsuarios(db)
}
