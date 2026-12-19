package com.garza.tortilleriaerp.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.ProtocolException
import java.net.URL
import java.time.Instant
import java.util.UUID

/*
 * SINCRONIZACIÓN FASE 1 — catálogo compartido (Supabase).
 *
 * Regla que no se rompe: vender NUNCA depende de la red. Room
 * sigue siendo la base de cada tablet; esto solo sube/baja el
 * catálogo cuando hay internet. Si algo falla, se devuelve un
 * mensaje y la app sigue vendiendo con lo local.
 *
 * - Tablet Admin (esTabletAdmin): sube categorías y productos,
 *   luego baja para confirmar.
 * - Demás tablets: solo bajan; el catálogo de la nube manda
 *   (lo que no esté en la nube se desactiva local, no se borra).
 *
 * Se usa la API REST de Supabase con HttpURLConnection y
 * org.json, que ya vienen en Android: sin librerías nuevas.
 * La anon key se pega en la pantalla Sincronización; nunca
 * va escrita en el código.
 *
 * AUTOMÁTICA (mejora fase 1): ya no hay que tocar
 * "Sincronizar ahora" en cada cambio.
 * - Tablet Admin: al guardar producto/categoría se programa
 *   la subida sola en segundo plano (con espera corta para
 *   juntar cambios seguidos); si falla por red, queda
 *   pendiente y se reintenta sola con esperas crecientes y
 *   en cuanto vuelve la conexión.
 * - Despachadores: bajan al abrir Ventas, cada 45 s mientras
 *   Ventas esté abierta y al volver la conexión. La bajada
 *   solo actualiza el catálogo en Room; el ticket en curso
 *   no se toca (sus líneas ya traen precio capturado).
 * - "Sincronizar ahora" queda como respaldo manual.
 *
 * FASE 2a (paso S6): además del catálogo, cada tablet SUBE
 * sus ventas a Supabase (ticket, ticket_detalle, pago_ticket,
 * devolucion, movimiento_caja, cierre_dia) con upsert por
 * uuid: reintentar nunca duplica. Al guardar venta/abono/
 * devolución/movimiento/cierre se programa la subida sola;
 * sin red queda pendienteSubir y se reintenta con las mismas
 * esperas y al volver la conexión. La bajada a Administración
 * es el paso S7, todavía no.
 *
 * IMAGEN POR URL (2026-12-18): el catálogo también sube/baja
 * imagen_url (Producto.imagenUrl). La foto local fotoRuta NO
 * viaja: es de cada tablet y la bajada la conserva. OJO: hay
 * que correr antes supabase-imagenes.sql (agrega la columna
 * imagen_url); si la columna no existe, Supabase rechaza la
 * subida del catálogo completo.
 *
 * LO MÁS FRECUENTE (2026-12-19): el catálogo también sube/baja
 * frecuente y frecuente_orden (favoritos de Ventas). Hay que
 * correr supabase-frecuentes.sql en Supabase; si las columnas
 * aún no existen, la subida reintenta sin esos campos para
 * que el catálogo nunca se atore, y la bajada conserva lo
 * local. Eliminar una categoría viaja como activo=false y
 * sus productos ya van movidos a "Sin categoría".
 */

data class ResultadoSync(
    val ok: Boolean,
    val mensaje: String,
    val sinConfigurar: Boolean = false
)

// ---------- Estado visible (indicador discreto) ----------

enum class TipoEstadoSync {
    SIN_CONFIGURAR, SINCRONIZADO, SINCRONIZANDO,
    SIN_CONEXION, PENDIENTE
}

data class EstadoSincronizacion(
    val tipo: TipoEstadoSync = TipoEstadoSync.SIN_CONFIGURAR,
    val ultima: Long = 0,
    val mensaje: String = "",
    // Registros de venta/caja aún sin subir (fase 2a).
    val pendientesVentas: Int = 0
)

private val _estadoSync = MutableStateFlow(EstadoSincronizacion())
val estadoSincronizacion: StateFlow<EstadoSincronizacion> = _estadoSync

// Una sincronización a la vez: automática, periódica y manual
// se forman en la misma fila y nunca se pisan.
private val candadoSync = Mutex()

// Alcance propio de la app: la subida automática sigue aunque
// el Admin cierre el diálogo o cambie de pantalla.
private val alcanceSync = CoroutineScope(SupervisorJob() + Dispatchers.IO)
private var trabajoAuto: Job? = null
@Volatile private var generacionAuto = 0
@Volatile private var subidaPendiente = false
@Volatile private var vigilandoRed = false

/*
 * Llamar al guardar/crear/editar/desactivar producto o
 * categoría. Solo la tablet Admin sube; en despachadores no
 * hace nada (su catálogo manda desde la nube).
 */
fun programarSubidaAutomatica(db: AppDatabase) {
    alcanceSync.launch {
        val config = db.configuracionDao().obtener()
        if (config == null || !config.esTabletAdmin) return@launch
        subidaPendiente = true
        _estadoSync.value = _estadoSync.value.copy(
            tipo = TipoEstadoSync.PENDIENTE,
            mensaje = "Cambio guardado; subiendo solo…"
        )
        lanzarTrabajoAutomatico(db)
    }
}

/*
 * Sincronización automática general: al volver la conexión o
 * al guardar los datos en la pantalla Sincronización.
 * Admin sube y baja; despachador solo baja.
 */
fun programarSincronizacionAutomatica(db: AppDatabase) {
    lanzarTrabajoAutomatico(db)
}

/*
 * Llamar al guardar venta, abono, devolución, movimiento de
 * caja o cierre (fase 2a). Todas las tablets suben lo suyo,
 * no solo la Admin. Nunca bloquea: programa en segundo plano
 * y si no hay red queda pendiente y se reintenta solo.
 */
fun programarSubidaVentas(db: AppDatabase) {
    subidaPendiente = true
    _estadoSync.value = _estadoSync.value.copy(
        tipo = TipoEstadoSync.PENDIENTE,
        mensaje = "Venta guardada; subiendo sola…"
    )
    lanzarTrabajoAutomatico(db)
}

private fun lanzarTrabajoAutomatico(db: AppDatabase) {
    generacionAuto++
    if (trabajoAuto?.isActive == true) return
    trabajoAuto = alcanceSync.launch {
        var esperaReintento = 15_000L
        // Espera corta para juntar cambios seguidos en una
        // sola subida (p. ej. editar varios precios).
        delay(1_200)
        while (true) {
            val generacion = generacionAuto
            val r = sincronizarCatalogo(db)
            when {
                r.ok -> {
                    if (generacion == generacionAuto) {
                        subidaPendiente = false
                        break
                    }
                    // Llegó otro cambio mientras sincronizaba:
                    // una vuelta más y listo.
                    delay(800)
                }
                r.sinConfigurar -> break
                else -> {
                    // Sin red u otro fallo. Si hay subida del
                    // Admin pendiente, se reintenta solo hasta
                    // lograrlo. Si no, basta la revisión
                    // periódica de Ventas y la vigilancia de red.
                    if (!subidaPendiente) break
                    run {
                        _estadoSync.value = _estadoSync.value.copy(
                            tipo = TipoEstadoSync.PENDIENTE,
                            mensaje = "Sin conexión: lo pendiente " +
                                "se subirá solo al volver internet."
                        )
                    }
                    delay(esperaReintento)
                    esperaReintento =
                        (esperaReintento * 2).coerceAtMost(60_000L)
                }
            }
        }
    }
}

/*
 * Vigilancia de red: en cuanto vuelve internet, sincroniza
 * solo (sube lo pendiente en Admin, baja catálogo en las
 * demás). Se registra una sola vez por proceso.
 */
fun iniciarVigilanciaRed(contexto: Context, db: AppDatabase) {
    if (vigilandoRed) return
    vigilandoRed = true
    try {
        val cm = contexto.applicationContext
            .getSystemService(Context.CONNECTIVITY_SERVICE)
            as ConnectivityManager
        val peticionRed = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        cm.registerNetworkCallback(
            peticionRed,
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(red: Network) {
                    // Pequeña espera: la red recién llegada
                    // tarda un instante en dar salida real.
                    alcanceSync.launch {
                        delay(1_500)
                        programarSincronizacionAutomatica(db)
                    }
                }
            }
        )
    } catch (e: Exception) {
        // Sin vigilancia no pasa nada grave: quedan los
        // reintentos con espera y la revisión periódica.
        vigilandoRed = false
    }
}

suspend fun sincronizarCatalogo(db: AppDatabase): ResultadoSync =
    candadoSync.withLock {
        withContext(Dispatchers.IO) {
            try {
                val config = db.configuracionDao().obtener()
                    ?: return@withContext ResultadoSync(
                        false, "Falta la configuración de la app.",
                        sinConfigurar = true
                    )
                _estadoSync.value = _estadoSync.value.copy(
                    ultima = config.ultimaSincronizacion
                )
                val url = config.supabaseUrl.trim().trimEnd('/')
                val llave = config.supabaseAnonKey.trim()
                if (url.isBlank() || llave.isBlank()) {
                    _estadoSync.value = EstadoSincronizacion(
                        tipo = TipoEstadoSync.SIN_CONFIGURAR,
                        ultima = config.ultimaSincronizacion
                    )
                    return@withContext ResultadoSync(
                        false,
                        "Falta pegar la llave de Supabase en " +
                            "Inicio > Sincronización.",
                        sinConfigurar = true
                    )
                }

                _estadoSync.value = _estadoSync.value.copy(
                    tipo = TipoEstadoSync.SINCRONIZANDO,
                    mensaje = "Sincronizando…"
                )
                // Catálogo y ventas van por separado: si uno
                // falla (p. ej. catálogo aún vacío en la nube)
                // el otro igual se intenta.
                var bajados = 0
                var errorCatalogo: String? = null
                try {
                    if (config.esTabletAdmin) {
                        subirCatalogo(db, url, llave)
                    }
                    bajados = bajarCatalogo(
                        db, url, llave, config.esTabletAdmin
                    )
                } catch (e: Exception) {
                    errorCatalogo = e.message ?: "sin conexión"
                }
                var subidos = 0
                var errorVentas: String? = null
                try {
                    subidos = subirVentas(db, url, llave, config)
                } catch (e: Exception) {
                    errorVentas = e.message ?: "sin conexión"
                }
                val pendientes = contarPendientesVentas(db)

                if (errorCatalogo == null && errorVentas == null) {
                    val ahora = System.currentTimeMillis()
                    db.configuracionDao().actualizar(
                        config.copy(ultimaSincronizacion = ahora)
                    )
                    _estadoSync.value = EstadoSincronizacion(
                        tipo = TipoEstadoSync.SINCRONIZADO,
                        ultima = ahora,
                        mensaje = "Catálogo y ventas al día.",
                        pendientesVentas = pendientes
                    )
                    ResultadoSync(
                        true,
                        (if (config.esTabletAdmin)
                            "Catálogo subido y confirmado: " +
                                "$bajados productos en la nube."
                        else
                            "Catálogo actualizado: " +
                                "$bajados productos.") +
                            if (subidos > 0)
                                " Ventas subidas: $subidos registros."
                            else " Ventas al día."
                    )
                } else {
                    _estadoSync.value = _estadoSync.value.copy(
                        tipo = if (pendientes > 0 || subidaPendiente)
                            TipoEstadoSync.PENDIENTE
                        else TipoEstadoSync.SIN_CONEXION,
                        mensaje = "Sin conexión; se vende con lo " +
                            "local y se reintenta solo.",
                        pendientesVentas = pendientes
                    )
                    ResultadoSync(
                        false,
                        "No se pudo sincronizar todo (" +
                            listOfNotNull(
                                errorCatalogo?.let { "catálogo: $it" },
                                errorVentas?.let { "ventas: $it" }
                            ).joinToString("; ") +
                            "). La app sigue vendiendo con lo local."
                    )
                }
            } catch (e: Exception) {
                _estadoSync.value = _estadoSync.value.copy(
                    tipo = if (subidaPendiente)
                        TipoEstadoSync.PENDIENTE
                    else TipoEstadoSync.SIN_CONEXION,
                    mensaje = "Sin conexión; se vende con lo " +
                        "local y se reintenta solo."
                )
                ResultadoSync(
                    false,
                    "No se pudo sincronizar " +
                        "(${e.message ?: "sin conexión"}). " +
                        "La app sigue vendiendo con el catálogo local."
                )
            }
        }
    }

// ---------- Subida (solo tablet Admin) ----------

private suspend fun subirCatalogo(
    db: AppDatabase, url: String, llave: String
) {
    val ahora = System.currentTimeMillis()

    // Categorías: asignar uuid a las que no tengan.
    val categorias = db.categoriaDao().todasAhora().map { c ->
        if (c.uuid.isBlank()) {
            val conUuid = c.copy(
                uuid = UUID.randomUUID().toString(),
                actualizadoEn = ahora
            )
            db.categoriaDao().guardar(conUuid)
            conUuid
        } else c
    }
    if (categorias.isNotEmpty()) {
        val cuerpo = JSONArray()
        categorias.forEach { c ->
            cuerpo.put(JSONObject().apply {
                put("uuid", c.uuid)
                put("nombre", c.nombre)
                put("color", c.color)
                put("activo", c.activo)
            })
        }
        peticion(
            "$url/rest/v1/categorias?on_conflict=uuid",
            llave, "POST", cuerpo.toString(), upsert = true
        )
    }

    // Productos: todos, también los desactivados (activo=false
    // viaja como baja lógica; nunca se borra en la nube).
    val productos = db.productoDao().todosAhora().map { p ->
        if (p.uuid.isBlank()) {
            val conUuid = p.copy(
                uuid = UUID.randomUUID().toString(),
                actualizadoEn = ahora
            )
            db.productoDao().actualizar(conUuid)
            conUuid
        } else p
    }
    if (productos.isNotEmpty()) {
        fun cuerpoProductos(conFrecuentes: Boolean): String {
            val cuerpo = JSONArray()
            productos.forEach { p ->
                cuerpo.put(JSONObject().apply {
                    put("uuid", p.uuid)
                    put("nombre", p.nombre)
                    put("categoria", p.categoria)
                    put("variante", p.variante)
                    put("precio_centavos", p.precioCentavos)
                    put("unidad", p.unidad)
                    put("activo", p.activo)
                    put(
                        "imagen_url",
                        p.imagenUrl?.takeIf { it.isNotBlank() }
                            ?: JSONObject.NULL
                    )
                    if (conFrecuentes) {
                        put("frecuente", p.frecuente)
                        put("frecuente_orden", p.frecuenteOrden)
                    }
                })
            }
            return cuerpo.toString()
        }
        try {
            peticion(
                "$url/rest/v1/productos?on_conflict=uuid",
                llave, "POST", cuerpoProductos(true), upsert = true
            )
        } catch (e: Exception) {
            // Si supabase-frecuentes.sql aún no se corre, las
            // columnas no existen y Supabase rechaza todo: se
            // reintenta sin frecuentes para que precios y
            // productos sigan subiendo igual.
            peticion(
                "$url/rest/v1/productos?on_conflict=uuid",
                llave, "POST", cuerpoProductos(false), upsert = true
            )
        }
    }
}

// ---------- Bajada (todas las tablets) ----------

private suspend fun bajarCatalogo(
    db: AppDatabase, url: String, llave: String, esAdmin: Boolean
): Int {
    val catsRemotas = JSONArray(
        peticion("$url/rest/v1/categorias?select=*", llave, "GET", null)
    )
    val prodsRemotos = JSONArray(
        peticion("$url/rest/v1/productos?select=*", llave, "GET", null)
    )

    // Si la nube está vacía (Admin aún no sube), no tocar lo
    // local: sería apagar el catálogo de esta tablet.
    if (prodsRemotos.length() == 0) {
        throw Exception(
            "el catálogo en la nube está vacío; primero sincroniza " +
                "desde la tablet Admin"
        )
    }

    val uuidsCats = mutableSetOf<String>()
    for (i in 0 until catsRemotas.length()) {
        val o = catsRemotas.getJSONObject(i)
        val uuid = o.optString("uuid")
        uuidsCats.add(uuid)
        db.categoriaDao().guardar(
            CategoriaProducto(
                nombre = o.optString("nombre"),
                color = o.optString("color", ColorCategoria.GRIS),
                uuid = uuid,
                actualizadoEn = fechaMillis(o.optString("actualizado_en")),
                activo = o.optBoolean("activo", true)
            )
        )
    }
    // Categorías locales que ya no están en la nube: se apagan
    // (no se borran). SOLO en despachadores: en la tablet Admin
    // lo local manda, y apagar aquí borraba de Ventas lo recién
    // dado de alta que aún no subía. Las base Tortilla/Masa/
    // Fritura no viven en esta tabla y no se tocan.
    if (!esAdmin) {
        db.categoriaDao().todasAhora().forEach { local ->
            if (local.activo && local.uuid !in uuidsCats) {
                db.categoriaDao().guardar(local.copy(activo = false))
            }
        }
    }

    val uuidsProds = mutableSetOf<String>()
    for (i in 0 until prodsRemotos.length()) {
        val o = prodsRemotos.getJSONObject(i)
        val uuid = o.optString("uuid")
        uuidsProds.add(uuid)
        val existente = db.productoDao().porUuid(uuid)
        val remoto = Producto(
            id = existente?.id ?: 0,
            nombre = o.optString("nombre"),
            categoria = o.optString("categoria"),
            variante = o.optString("variante", "Normal"),
            precioCentavos = o.optLong("precio_centavos"),
            unidad = o.optString("unidad", Unidad.KG),
            fotoRuta = existente?.fotoRuta,
            activo = o.optBoolean("activo", true),
            uuid = uuid,
            actualizadoEn = fechaMillis(o.optString("actualizado_en")),
            // La URL manda desde la nube; null/vacío = sin
            // imagen. Si la columna aún no existe en Supabase,
            // optString devuelve "" y queda sin imagen.
            imagenUrl = if (o.isNull("imagen_url")) null
                else o.optString("imagen_url")
                    .trim().takeIf { it.isNotBlank() },
            // Favoritos: la nube manda; si la columna aún no
            // existe en Supabase se conserva lo local.
            frecuente = if (o.has("frecuente"))
                o.optBoolean("frecuente", false)
            else existente?.frecuente ?: false,
            frecuenteOrden = if (o.has("frecuente_orden"))
                o.optInt("frecuente_orden", 0)
            else existente?.frecuenteOrden ?: 0
        )
        if (existente == null) db.productoDao().insertar(remoto)
        else db.productoDao().actualizar(remoto)
    }
    // Productos locales fuera del catálogo de la nube: apagar.
    // SOLO en despachadores (la nube manda). En la tablet Admin
    // nunca: un producto recién agregado, aún sin subir, no está
    // en la nube y esta bajada lo apagaba, así que salía en
    // Productos pero no en Ventas.
    if (!esAdmin) {
        db.productoDao().todosAhora().forEach { local ->
            if (local.activo && local.uuid !in uuidsProds) {
                db.productoDao().actualizar(local.copy(activo = false))
            }
        }
    }
    return prodsRemotos.length()
}

// ---------- Subida de ventas (fase 2a, paso S6) ----------

/*
 * Sube lo pendiente de esta tablet: ticket, ticket_detalle,
 * pago_ticket, devolucion, movimiento_caja y cierre_dia.
 * Upsert por uuid (on_conflict=uuid): reintentar tras un
 * corte de red nunca duplica. Devuelve cuántos registros
 * subieron. Si algo falla lanza excepción y lo no marcado
 * sigue pendiente para el próximo intento.
 */
private suspend fun subirVentas(
    db: AppDatabase, url: String, llave: String,
    config: Configuracion
): Int {
    val ahora = System.currentTimeMillis()
    val origenDefecto = config.nombreCaja.trim().ifBlank {
        if (config.esTabletAdmin) "Admin" else "Caja sin nombre"
    }
    var subidos = 0

    // Nombre de usuario como foto (Usuario sube en fase 3).
    val nombresUsuario = mutableMapOf<Long, String>()
    suspend fun nombreUsuario(id: Long?): String {
        if (id == null) return ""
        return nombresUsuario.getOrPut(id) {
            db.usuarioDao().porId(id)?.nombre ?: ""
        }
    }

    // Uuid del ticket padre; lo fija si aún no tenía (p. ej.
    // historial anterior a la fase 2a).
    suspend fun uuidDeTicket(ticketId: Long): String? {
        val ticket = db.ticketDao().porId(ticketId) ?: return null
        if (ticket.uuid.isNotBlank()) return ticket.uuid
        val nuevo = UUID.randomUUID().toString()
        db.ticketDao().fijarUuid(
            ticketId, nuevo,
            ticket.origenTablet.ifBlank { origenDefecto }
        )
        return nuevo
    }

    // ----- Tickets -----
    val tickets = db.ticketDao().pendientesSubir()
    if (tickets.isNotEmpty()) {
        val cuerpo = JSONArray()
        val sellados = tickets.map { t ->
            val uuid = t.uuid.ifBlank { UUID.randomUUID().toString() }
            val origen = t.origenTablet.ifBlank { origenDefecto }
            val actualizado = if (t.actualizadoEn > 0)
                t.actualizadoEn else ahora
            cuerpo.put(JSONObject().apply {
                put("uuid", uuid)
                put("folio_local", t.id)
                put("origen_tablet", origen)
                put("fecha_hora_creacion", iso(t.fechaHoraCreacion))
                put("fecha_dia", t.fechaDia)
                put("cliente", t.cliente)
                put("creado_por_id_local", t.creadoPorId)
                put("creado_por_nombre", nombreUsuario(t.creadoPorId))
                put("estado", t.estado)
                put("forma_pago", t.formaPago ?: JSONObject.NULL)
                put("total_centavos", t.totalCentavos)
                put("descuento_centavos", t.descuentoCentavos)
                put("descuento_motivo", t.descuentoMotivo)
                put("monto_abonado_centavos", t.montoAbonadoCentavos)
                put(
                    "fecha_hora_cobro",
                    t.fechaHoraCobro?.let { iso(it) } ?: JSONObject.NULL
                )
                put(
                    "cobrado_por_id_local",
                    t.cobradoPorId ?: JSONObject.NULL
                )
                put("cobrado_por_nombre", nombreUsuario(t.cobradoPorId))
                put("monto_devuelto_centavos", t.montoDevueltoCentavos)
                put("actualizado_en", iso(actualizado))
            })
            Triple(t, uuid, origen) to actualizado
        }
        subirLote(url, llave, "ticket", cuerpo)
        sellados.forEach { (datos, actualizado) ->
            val (t, uuid, origen) = datos
            db.ticketDao().marcarSubido(
                t.id, uuid, origen, actualizado, t.actualizadoEn
            )
        }
        subidos += tickets.size
    }

    // ----- Líneas de ticket -----
    val lineas = db.ticketDetalleDao().pendientesSubir()
    if (lineas.isNotEmpty()) {
        val uuidProducto = db.productoDao().todosAhora()
            .associate { it.id to it.uuid }
        val cuerpo = JSONArray()
        val selladas = mutableListOf<
            Pair<TicketDetalle, Triple<String, String, Long>>>()
        for (l in lineas) {
            val ticketUuid = uuidDeTicket(l.ticketId) ?: continue
            val uuid = l.uuid.ifBlank { UUID.randomUUID().toString() }
            val origen = l.origenTablet.ifBlank { origenDefecto }
            val actualizado = if (l.actualizadoEn > 0)
                l.actualizadoEn else ahora
            cuerpo.put(JSONObject().apply {
                put("uuid", uuid)
                put("ticket_uuid", ticketUuid)
                put(
                    "producto_uuid",
                    uuidProducto[l.productoId]
                        ?.takeIf { it.isNotBlank() }
                        ?: JSONObject.NULL
                )
                put("producto_id_local", l.productoId)
                put("nombre_producto", l.nombreProducto)
                put("cantidad", l.cantidad)
                put("unidad", l.unidad)
                put("precio_unitario_centavos", l.precioUnitarioCentavos)
                put("subtotal_centavos", l.subtotalCentavos)
                put("activo", true)
                put("origen_tablet", origen)
                put("actualizado_en", iso(actualizado))
            })
            selladas.add(l to Triple(uuid, origen, actualizado))
        }
        if (selladas.isNotEmpty()) {
            subirLote(url, llave, "ticket_detalle", cuerpo)
            // Al editar un POR_COBRAR las líneas se recrean:
            // las líneas viejas en la nube se apagan (activo =
            // false), nunca se borran. Si el equipo no deja
            // PATCH, se sigue: quedan líneas viejas marcadas
            // para revisar en S7, pero la venta no se atora.
            val ticketsTocados = selladas.map { it.first.ticketId }
                .distinct()
            for (ticketId in ticketsTocados) {
                val actuales = db.ticketDetalleDao().deTicket(ticketId)
                if (actuales.any { it.uuid.isBlank() }) continue
                val ticketUuid = uuidDeTicket(ticketId) ?: continue
                val lista = actuales.joinToString(",") { it.uuid }
                try {
                    peticion(
                        "$url/rest/v1/ticket_detalle" +
                            "?ticket_uuid=eq.$ticketUuid" +
                            "&uuid=not.in.($lista)",
                        llave, "PATCH",
                        JSONObject().put("activo", false).toString(),
                        retornoMinimo = true
                    )
                } catch (e: ProtocolException) {
                    // Sin PATCH en este Android: no atorar la
                    // subida por el apagado de líneas viejas.
                }
            }
            selladas.forEach { (l, datos) ->
                db.ticketDetalleDao().marcarSubido(
                    l.id, datos.first, datos.second,
                    datos.third, l.actualizadoEn
                )
            }
            subidos += selladas.size
        }
    }

    // ----- Pagos y abonos -----
    val pagos = db.pagoTicketDao().pendientesSubir()
    if (pagos.isNotEmpty()) {
        val cuerpo = JSONArray()
        val sellados = mutableListOf<
            Pair<PagoTicket, Triple<String, String, Long>>>()
        for (pago in pagos) {
            val ticketUuid = uuidDeTicket(pago.ticketId) ?: continue
            val uuid = pago.uuid.ifBlank {
                UUID.randomUUID().toString()
            }
            val origen = pago.origenTablet.ifBlank { origenDefecto }
            val actualizado = if (pago.actualizadoEn > 0)
                pago.actualizadoEn else ahora
            cuerpo.put(JSONObject().apply {
                put("uuid", uuid)
                put("ticket_uuid", ticketUuid)
                put("monto_centavos", pago.montoCentavos)
                put("forma_pago", pago.formaPago)
                put("usuario_id_local", pago.usuarioId)
                put("usuario_nombre", nombreUsuario(pago.usuarioId))
                put("fecha_hora", iso(pago.fechaHora))
                put("fecha_dia", pago.fechaDia)
                put("es_abono", pago.esAbono)
                put("origen_tablet", origen)
                put("actualizado_en", iso(actualizado))
            })
            sellados.add(pago to Triple(uuid, origen, actualizado))
        }
        if (sellados.isNotEmpty()) {
            subirLote(url, llave, "pago_ticket", cuerpo)
            sellados.forEach { (pago, datos) ->
                db.pagoTicketDao().marcarSubido(
                    pago.id, datos.first, datos.second,
                    datos.third, pago.actualizadoEn
                )
            }
            subidos += sellados.size
        }
    }

    // ----- Devoluciones -----
    val devoluciones = db.devolucionDao().pendientesSubir()
    if (devoluciones.isNotEmpty()) {
        val cuerpo = JSONArray()
        val selladas = mutableListOf<
            Pair<Devolucion, Triple<String, String, Long>>>()
        for (d in devoluciones) {
            val ticketUuid = uuidDeTicket(d.ticketId) ?: continue
            val uuid = d.uuid.ifBlank { UUID.randomUUID().toString() }
            val origen = d.origenTablet.ifBlank { origenDefecto }
            val actualizado = if (d.actualizadoEn > 0)
                d.actualizadoEn else ahora
            cuerpo.put(JSONObject().apply {
                put("uuid", uuid)
                put("ticket_uuid", ticketUuid)
                put("tipo", d.tipo)
                put("monto_centavos", d.montoCentavos)
                put("motivo", d.motivo)
                put("usuario_id_local", d.usuarioId)
                put("usuario_nombre", nombreUsuario(d.usuarioId))
                put("fecha_hora", iso(d.fechaHora))
                put("detalle_lineas", d.detalleLineas)
                put("origen_tablet", origen)
                put("actualizado_en", iso(actualizado))
            })
            selladas.add(d to Triple(uuid, origen, actualizado))
        }
        if (selladas.isNotEmpty()) {
            subirLote(url, llave, "devolucion", cuerpo)
            selladas.forEach { (d, datos) ->
                db.devolucionDao().marcarSubido(
                    d.id, datos.first, datos.second,
                    datos.third, d.actualizadoEn
                )
            }
            subidos += selladas.size
        }
    }

    // ----- Movimientos de caja -----
    val movimientos = db.movimientoCajaDao().pendientesSubir()
    if (movimientos.isNotEmpty()) {
        val cuerpo = JSONArray()
        val sellados = movimientos.map { m ->
            val uuid = m.uuid.ifBlank { UUID.randomUUID().toString() }
            val origen = m.origenTablet.ifBlank { origenDefecto }
            val actualizado = if (m.actualizadoEn > 0)
                m.actualizadoEn else ahora
            cuerpo.put(JSONObject().apply {
                put("uuid", uuid)
                put("tipo", m.tipo)
                put("monto_centavos", m.montoCentavos)
                put("motivo", m.motivo)
                put("usuario_id_local", m.usuarioId)
                put("usuario_nombre", nombreUsuario(m.usuarioId))
                put("fecha_hora", iso(m.fechaHora))
                put("fecha_dia", m.fechaDia)
                put("origen_tablet", origen)
                put("actualizado_en", iso(actualizado))
            })
            Triple(m, uuid, origen) to actualizado
        }
        subirLote(url, llave, "movimiento_caja", cuerpo)
        sellados.forEach { (datos, actualizado) ->
            val (m, uuid, origen) = datos
            db.movimientoCajaDao().marcarSubido(
                m.id, uuid, origen, actualizado, m.actualizadoEn
            )
        }
        subidos += movimientos.size
    }

    // ----- Cierres de día -----
    val cierres = db.cierreDiaDao().pendientesSubir()
    if (cierres.isNotEmpty()) {
        val cuerpo = JSONArray()
        val sellados = cierres.map { c ->
            val uuid = c.uuid.ifBlank { UUID.randomUUID().toString() }
            val origen = c.origenTablet.ifBlank { origenDefecto }
            val actualizado = if (c.actualizadoEn > 0)
                c.actualizadoEn else ahora
            cuerpo.put(JSONObject().apply {
                put("uuid", uuid)
                put("fecha_dia", c.fechaDia)
                put("origen_tablet", origen)
                put("fondo_centavos", c.fondoCentavos)
                put("ventas_efectivo_centavos", c.ventasEfectivoCentavos)
                put("ventas_tarjeta_centavos", c.ventasTarjetaCentavos)
                put(
                    "ventas_transferencia_centavos",
                    c.ventasTransferenciaCentavos
                )
                put("abonos_centavos", c.abonosCentavos)
                put("descuentos_centavos", c.descuentosCentavos)
                put(
                    "devoluciones_efectivo_centavos",
                    c.devolucionesEfectivoCentavos
                )
                put("entradas_centavos", c.entradasCentavos)
                put("retiros_centavos", c.retirosCentavos)
                put("dinero_en_caja_centavos", c.dineroEnCajaCentavos)
                put(
                    "efectivo_real_centavos",
                    c.efectivoRealCentavos ?: JSONObject.NULL
                )
                put(
                    "diferencia_centavos",
                    c.diferenciaCentavos ?: JSONObject.NULL
                )
                put(
                    "por_cobrar_pendientes_centavos",
                    c.porCobrarPendientesCentavos
                )
                put("cerrado_por_id_local", c.cerradoPorId)
                put("cerrado_por_nombre", nombreUsuario(c.cerradoPorId))
                put("fecha_hora_cierre", iso(c.fechaHoraCierre))
                put(
                    "reabierto_por_id_local",
                    c.reabiertoPorId ?: JSONObject.NULL
                )
                put(
                    "reabierto_por_nombre",
                    nombreUsuario(c.reabiertoPorId)
                )
                put(
                    "fecha_hora_reapertura",
                    c.fechaHoraReapertura?.let { iso(it) }
                        ?: JSONObject.NULL
                )
                put("actualizado_en", iso(actualizado))
            })
            Triple(c, uuid, origen) to actualizado
        }
        subirLote(url, llave, "cierre_dia", cuerpo)
        sellados.forEach { (datos, actualizado) ->
            val (c, uuid, origen) = datos
            db.cierreDiaDao().marcarSubido(
                c.fechaDia, uuid, origen,
                actualizado, c.actualizadoEn
            )
        }
        subidos += cierres.size
    }

    return subidos
}

private suspend fun contarPendientesVentas(db: AppDatabase): Int =
    db.ticketDao().contarPendientesSubir() +
        db.ticketDetalleDao().contarPendientesSubir() +
        db.pagoTicketDao().contarPendientesSubir() +
        db.devolucionDao().contarPendientesSubir() +
        db.movimientoCajaDao().contarPendientesSubir() +
        db.cierreDiaDao().contarPendientesSubir()

private fun subirLote(
    url: String, llave: String, tabla: String, cuerpo: JSONArray
) {
    if (cuerpo.length() == 0) return
    peticion(
        "$url/rest/v1/$tabla?on_conflict=uuid",
        llave, "POST", cuerpo.toString(), upsert = true
    )
}

private fun iso(millis: Long): String =
    Instant.ofEpochMilli(millis).toString()

// ---------- HTTP ----------

private fun peticion(
    direccion: String,
    llave: String,
    metodo: String,
    cuerpo: String?,
    upsert: Boolean = false,
    retornoMinimo: Boolean = false
): String {
    val conexion = URL(direccion).openConnection() as HttpURLConnection
    try {
        conexion.requestMethod = metodo
        conexion.connectTimeout = 10_000
        conexion.readTimeout = 15_000
        conexion.setRequestProperty("apikey", llave)
        conexion.setRequestProperty("Authorization", "Bearer $llave")
        conexion.setRequestProperty("Content-Type", "application/json")
        if (upsert) {
            conexion.setRequestProperty(
                "Prefer", "resolution=merge-duplicates,return=minimal"
            )
        } else if (retornoMinimo) {
            conexion.setRequestProperty("Prefer", "return=minimal")
        }
        if (cuerpo != null) {
            conexion.doOutput = true
            conexion.outputStream.use {
                it.write(cuerpo.toByteArray(Charsets.UTF_8))
            }
        }
        val codigo = conexion.responseCode
        val texto = try {
            (if (codigo in 200..299) conexion.inputStream
            else conexion.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.readText() ?: ""
        } catch (e: Exception) {
            ""
        }
        if (codigo !in 200..299) {
            throw Exception("Supabase respondió $codigo: ${texto.take(160)}")
        }
        return texto
    } finally {
        conexion.disconnect()
    }
}

private fun fechaMillis(texto: String): Long =
    try {
        Instant.parse(texto).toEpochMilli()
    } catch (e: Exception) {
        0L
    }
