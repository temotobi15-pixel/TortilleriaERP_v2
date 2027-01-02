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
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID
import com.garza.tortilleriaerp.util.normalizarFechaPedido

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
 *
 * TICKETS GUARDADOS COMPARTIDOS (2026-12-19): además de subir
 * ventas, cada tablet BAJA los tickets POR_COBRAR de la nube
 * (con líneas y abonos), así un ticket guardado sin cobrar en
 * una tablet se ve y se puede cobrar/abonar en cualquiera.
 * Al cobrarlo en una, las demás lo ven COBRADO y deja de
 * aparecer como pendiente en la siguiente sincronización
 * (al abrir Ventas, cada 45 s, al abrir Tickets guardados y
 * al volver internet). Empareja por uuid: nunca duplica. Un
 * cambio local aún sin subir y más nuevo que el de la nube
 * NO se pisa. Los pagos que bajan van marcados remoto: se
 * ven en el historial pero no entran a la caja de esta
 * tablet. Requiere las tablas de supabase-fase2.sql; el
 * script supabase-tickets-compartidos.sql las crea si faltan
 * (si no existen, la subida queda pendiente y se reintenta
 * sola, pero nunca sube: ese era el "Ventas pendientes"
 * atorado de la prueba real).
 *
 * PEDIDOS COMPARTIDOS (2026-12-20): los pedidos para recoger
 * en mostrador tambien suben/bajan entre tablets (pedido y
 * pedido_linea, upsert por uuid, estado mas reciente gana).
 * Es el paso previo al tablero Android TV, que leera de las
 * mismas tablas con la llave publicable. Requiere correr
 * supabase-pedidos.sql; si las tablas no existen, la subida
 * queda pendiente y se reintenta sola, sin afectar ventas.
 *
 * ADMINISTRACION GLOBAL + MUSE (compilacion 11, v20): la
 * bajada ya no es solo POR_COBRAR: bajan los tickets de los
 * ultimos 70 dias de TODAS las cajas (con lineas y pagos,
 * remoto=true lo ajeno) para que Administracion desglose
 * por caja/vendedor y Muse mida el negocio completo. La
 * caja local no se contamina: sus sumas filtran remoto=0.
 * Cada pago lleva caja_uuid (identidad estable) + nombre
 * editable; los eventos Muse suben/bajan igual, upsert por
 * uuid, sin datos personales. Requiere
 * supabase-compilacion11.sql; sin correrlo, la subida
 * reintenta sin caja_uuid y los eventos quedan pendientes.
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
    val pendientesVentas: Int = 0,
    // Pedidos aun sin subir a la nube (la TV lee de ahi).
    val pendientesPedidos: Int = 0,
    // Que falta, en lenguaje simple (40): p. ej.
    // "1 cambio no subió: frecuentes (falta SQL 35)".
    // Antes el aviso solo decia "pendiente/sincronizando"
    // y nadie sabia que registro era ni por que.
    val detalle: String = "",
    // Cambios globales (frecuentes/categorias/Garzita)
    // aun sin subir.
    val pendientesConfig: Int = 0
)

// Razon simple de un error de sync, para el aviso visible.
// Si Supabase respondio con codigo, se muestra el codigo y
// el motivo exacto que mando (41): antes todo caia en
// "no se pudo subir" y no habia forma de saber que corregir
// sin adivinar (columna faltante, uuid invalido, RLS...).
private fun razonSimpleSync(error: String?): String {
    val m = (error ?: "").lowercase()
    return when {
        m.isBlank() -> "sin conexión"
        "fecha inválida" in m || "fecha invalida" in m ->
            (error ?: "").trim().take(220)
        "supabase respondió" in m ->
            (error ?: "").trim().take(220)
        "404" in m || "pgrst205" in m ||
            "does not exist" in m ||
            "could not find the table" in m ->
            "falta una tabla en Supabase (SQL sin correr)"
        "401" in m || "403" in m || "rls" in m ||
            "permission" in m || "policy" in m ->
            "Supabase rechazó el permiso (llave o política)"
        "unknownhost" in m || "timeout" in m ||
            "timed out" in m || "unable to resolve" in m ||
            "failed to connect" in m || "sin conexión" in m ||
            "sin conexion" in m -> "sin conexión"
        else -> {
            val codigo = Regex("respondió (\\d+)")
                .find(error ?: "")?.groupValues?.get(1)
            if (codigo != null) "Supabase respondió $codigo"
            else "no se pudo subir"
        }
    }
}

// Error que no se arregla solo reintentando seguido
// (tabla/permiso/dato rechazado): reintento espaciado.
private fun esErrorPermanenteSync(error: String?): Boolean {
    val m = (error ?: "").lowercase()
    return listOf(
        "400", "401", "403", "404", "409", "422",
        "pgrst", "does not exist", "could not find",
        "rls", "permission", "policy", "invalid",
        "violates", "fecha inválida", "fecha invalida"
    ).any { it in m }
}

@Volatile private var ultimoErrorPermanente = false

/*
 * Que pedido es el que no sube (41): cliente, recogida,
 * estado y motivo exacto guardado en su errorSync. Sin
 * esto el aviso decia "1 pedido(s) sin subir" y nadie
 * sabia cual era ni por que, desde las 10:56.
 */
private fun descripcionPedidoPendiente(p: Pedido): String {
    val cliente = p.cliente.ifBlank { "sin nombre" }
    val recogida = listOf(p.fechaRecogida, p.horaRecogida)
        .filter { it.isNotBlank() }.joinToString(" ")
    val motivo = p.errorSync.ifBlank {
        "esperando reintento de subida"
    }
    return "Pedido sin subir: $cliente" +
        (if (recogida.isNotBlank()) " · recoge $recogida" else "") +
        " · ${p.estado} — $motivo"
}

/* Nombres simples de los cambios globales sin subir
 * (frecuentes, orden de categorías, Garzita), desde las
 * preferencias locales. Vacio si todo subio. */
private fun pendientesConfigLocal(): List<String> {
    val contexto = contextoApp ?: return emptyList()
    val prefs = prefsGarzita(contexto)
    val nombres = mutableListOf<String>()
    for (linea in prefs.getStringSet("frases_meta", emptySet())
        ?: emptySet()) {
        val p = linea.split(SEP_GARZITA)
        if (p.size != 4 || p[3] != "1") continue
        val nombre = when {
            p[0] == "config:frecuentes" -> "frecuentes"
            p[0] == "config:orden_categorias" ->
                "orden de categorías"
            p[0].startsWith("config:") ->
                p[0].removePrefix("config:")
            else -> "Garzita"
        }
        if (nombre !in nombres) nombres.add(nombre)
    }
    return nombres
}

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
// Contexto de la app para las preferencias de Garzita
// (lo aprendido vive en SharedPreferences, compilacion 35).
@Volatile private var contextoApp: Context? = null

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

/*
 * Llamar al crear un pedido o cambiar su estado. Todas las
 * tablets suben lo suyo; sin red queda pendiente y se
 * reintenta solo con las mismas esperas.
 */
fun programarSubidaPedidos(db: AppDatabase) {
    subidaPendiente = true
    _estadoSync.value = _estadoSync.value.copy(
        tipo = TipoEstadoSync.PENDIENTE,
        mensaje = "Pedido guardado; subiendo solo…"
    )
    lanzarTrabajoAutomatico(db)
}

/*
 * Llamar al crear/editar/desactivar un usuario o cambiar un
 * permiso de rol (usuarios globales, 2026-12-21). Todas las
 * tablets/celulares suben lo suyo; sin red queda pendiente
 * y se reintenta solo. El login offline sigue funcionando
 * con la ultima copia sincronizada en Room.
 */
/*
 * Llamar al ensenarle algo a Garzita o al preguntarle un
 * tema (35): lo aprendido es global entre aparatos, sube
 * solo y sin red queda pendiente en preferencias.
 */
fun programarSubidaGarzita(db: AppDatabase) {
    subidaPendiente = true
    lanzarTrabajoAutomatico(db)
}

/*
 * Config global (frecuentes/categorias, 38): sube desde
 * CUALQUIER tablet, no solo la Admin. Antes mover una
 * categoria o quitar un frecuente llamaba a la subida de
 * catalogo, que en despachadores no hace nada, y el cambio
 * esperaba a la vuelta periodica sin aviso claro (40).
 */
fun programarSubidaConfig(db: AppDatabase) {
    subidaPendiente = true
    _estadoSync.value = _estadoSync.value.copy(
        tipo = TipoEstadoSync.PENDIENTE,
        detalle = "Cambio guardado; subiendo solo…"
    )
    lanzarTrabajoAutomatico(db)
}

fun programarSubidaActividades(db: AppDatabase) {
    subidaPendiente = true
    _estadoSync.value = _estadoSync.value.copy(
        tipo = TipoEstadoSync.PENDIENTE,
        mensaje = "Actividad guardada; subiendo sola…"
    )
    lanzarTrabajoAutomatico(db)
}

fun programarSubidaUsuarios(db: AppDatabase) {
    subidaPendiente = true
    _estadoSync.value = _estadoSync.value.copy(
        tipo = TipoEstadoSync.PENDIENTE,
        mensaje = "Usuario guardado; subiendo solo…"
    )
    lanzarTrabajoAutomatico(db)
}

/*
 * Sincroniza SOLO usuarios y permisos, rapido. Lo usa el
 * login cuando el usuario no existe local o la contrasena
 * no coincide (p. ej. recien creado en otra tablet), y la
 * pantalla Usuarios al abrir. Si no hay red o falta correr
 * supabase-usuarios.sql devuelve false y no atora nada: se
 * entra con la copia local.
 */
suspend fun sincronizarUsuarios(db: AppDatabase): Boolean =
    candadoSync.withLock {
        withContext(Dispatchers.IO) {
            try {
                val config = db.configuracionDao().obtener()
                    ?: return@withContext false
                val url = config.supabaseUrl.trim().trimEnd('/')
                val llave = config.supabaseAnonKey.trim()
                if (url.isBlank() || llave.isBlank()) {
                    return@withContext false
                }
                sincronizarUsuariosInterno(db, url, llave, config)
                true
            } catch (e: Exception) {
                false
            }
        }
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
            // La verdad esta en la base, no en la bandera: si
            // aun queda algo pendiente (pedido/venta) o llego
            // otro cambio mientras sincronizaba, se da otra
            // vuelta. Antes un cambio que llegaba justo al
            // terminar se perdia y el pedido no subia hasta
            // la siguiente sincronizacion periodica.
            val pendientes = try {
                db.pedidoDao().contarPendientesSubir() +
                    contarPendientesVentas(db) +
                    pendientesConfigLocal().size
            } catch (e: Exception) {
                0
            }
            when {
                r.sinConfigurar -> break
                r.ok && pendientes == 0 &&
                    generacion == generacionAuto -> {
                    subidaPendiente = false
                    break
                }
                r.ok && generacion != generacionAuto ->
                    delay(800)
                r.ok -> {
                    // Quedan pendientes que esta vuelta no
                    // pudo subir: reintentar con espera
                    // creciente, no acaparando el candado.
                    delay(esperaReintento)
                    esperaReintento = (esperaReintento * 2)
                        .coerceAtMost(
                            if (ultimoErrorPermanente) 300_000L
                            else 60_000L
                        )
                }
                else -> {
                    if (!subidaPendiente && pendientes == 0) break
                    // No pisar el detalle que ya dejo la
                    // vuelta (que falta y por que, 40).
                    if (_estadoSync.value.detalle.isBlank()) {
                        _estadoSync.value =
                            _estadoSync.value.copy(
                                tipo = TipoEstadoSync.PENDIENTE,
                                detalle = "Sin conexión: lo " +
                                    "pendiente se subirá solo " +
                                    "al volver internet."
                            )
                    }
                    delay(esperaReintento)
                    esperaReintento = (esperaReintento * 2)
                        .coerceAtMost(
                            if (ultimoErrorPermanente) 300_000L
                            else 60_000L
                        )
                }
            }
        }
        // Si llego un cambio justo al salir, relanzar.
        trabajoAuto = null
        if (subidaPendiente) lanzarTrabajoAutomatico(db)
    }
}

/*
 * Vigilancia de red: en cuanto vuelve internet, sincroniza
 * solo (sube lo pendiente en Admin, baja catálogo en las
 * demás). Se registra una sola vez por proceso.
 */
fun iniciarVigilanciaRed(contexto: Context, db: AppDatabase) {
    contextoApp = contexto.applicationContext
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
                // Reconciliacion local primero, aunque no haya
                // Supabase configurado: pedidos activos viejos
                // (anteriores al enlace) obtienen su ticket
                // guardado al abrir Pedidos/Ventas, que es
                // cuando esto se llama. Lo creado sube abajo.
                try {
                    asegurarTicketsPedidosActivos(db)
                } catch (e: Exception) {
                    // No atorar la sincronizacion por esto.
                }
                // Avisos locales: reprogramar con lo que
                // ya se conoce, haya o no Supabase.
                NotificacionesPedidos.reprogramar(db)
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
                // Pedidos PRIMERO: la TV y las demas tablets
                // leen de la nube; un catalogo/venta lento o
                // fallando no debe atrasar un pedido nuevo.
                // Va aparte: si las tablas aun no existen,
                // ventas y catalogo no se atoran.
                var pedidosAlDia = 0
                var errorPedidos: String? = null
                // Subir y bajar van por separado: si UN pedido
                // pendiente falla al subir (dato raro, red a
                // medias), la bajada igual corre y esta tablet
                // sí ve los pedidos de hoy de las demás. Antes
                // iban en el mismo try y ese único pedido
                // dejaba la pantalla vacía aunque hubiera
                // internet (visto 2026-12-21, compilación 91).
                try {
                    pedidosAlDia = subirPedidos(db, url, llave, config)
                } catch (e: Exception) {
                    errorPedidos = e.message ?: "sin conexión"
                }
                try {
                    pedidosAlDia += bajarPedidos(db, url, llave)
                } catch (e: Exception) {
                    if (errorPedidos == null) {
                        errorPedidos = e.message ?: "sin conexión"
                    }
                }
                // Duplicados nacidos en dos aparatos (32):
                // mas de 3 campos iguales = un solo pedido.
                try {
                    fusionarPedidosDuplicados(db)
                } catch (e: Exception) {
                    // No atorar la sincronizacion por esto.
                }
                // Usuarios y permisos globales: bajar primero
                // (el cambio mas reciente gana por nombre de
                // usuario) y subir lo local mas nuevo. Va
                // aparte y suave: si aun no se corre
                // supabase-usuarios.sql, los usuarios siguen
                // locales y nada mas se atora.
                var usuariosAlDia = 0
                var avisoUsuarios: String? = null
                try {
                    usuariosAlDia = sincronizarUsuariosInterno(
                        db, url, llave, config
                    )
                } catch (e: Exception) {
                    val m = e.message ?: ""
                    if (m.contains("404") ||
                        m.contains("PGRST205") ||
                        m.contains("does not exist") ||
                        m.contains("Could not find the table")
                    ) {
                        avisoUsuarios = " Usuarios aun locales: " +
                            "corre supabase-usuarios.sql " +
                            "en Supabase."
                    }
                }
                // Catálogo y ventas van por separado: si uno
                // falla (p. ej. catálogo aún vacío en la nube)
                // el otro igual se intenta.
                var bajados = 0
                var errorCatalogo: String? = null
                try {
                    // Bajar ANTES de subir: correcciones hechas
                    // en la nube (p. ej. imágenes por SQL) no se
                    // pisan con lo viejo de esta tablet; lo local
                    // más nuevo se conserva en la bajada y sube
                    // enseguida.
                    bajados = bajarCatalogo(
                        db, url, llave, config.esTabletAdmin
                    )
                    if (config.esTabletAdmin) {
                        subirCatalogo(db, url, llave)
                    }
                } catch (e: Exception) {
                    errorCatalogo = e.message ?: "sin conexión"
                }
                var subidos = 0
                var errorVentas: String? = null
                var fallosVentas = emptyList<String>()
                try {
                    val rVentas =
                        subirVentas(db, url, llave, config)
                    subidos = rVentas.subidos
                    fallosVentas = rVentas.fallos
                    if (fallosVentas.isNotEmpty()) {
                        errorVentas = fallosVentas.first()
                    }
                } catch (e: Exception) {
                    errorVentas = e.message ?: "sin conexión"
                }
                // Tickets guardados compartidos: bajar los
                // POR_COBRAR de las demás tablets (y el nuevo
                // estado de los propios ya cobrados fuera).
                // Va aparte: si la subida falló, igual se baja.
                var compartidos = 0
                var errorTickets: String? = null
                try {
                    compartidos = bajarTicketsCompartidos(
                        db, url, llave
                    )
                } catch (e: Exception) {
                    errorTickets = e.message ?: "sin conexión"
                }
                // Eventos Muse: medicion agregada entre
                // aparatos. Aparte y suave: sin la tabla aun,
                // quedan pendientes y nada mas se atora.
                try {
                    sincronizarEventosMuse(db, url, llave, config)
                } catch (e: Exception) {
                    // Quedan pendientes; suben solos despues.
                }
                // Actividades + encuesta: aparte y suave,
                // igual que eventos. Sin SQL aun quedan
                // pendientes; vender nunca se atora.
                try {
                    sincronizarActividades(db, url, llave, config)
                } catch (e: Exception) {
                    // Quedan pendientes; suben solos despues.
                }
                // Garzita global (35) + config frecuentes/
                // categorias (38): aparte y suave, no atora
                // ventas ni pedidos; pero su error ya no se
                // traga en silencio (40): el aviso dice que
                // cambio no subio y si falta el SQL 35.
                var errorGarzita: String? = null
                try {
                    sincronizarGarzita(url, llave, config)
                } catch (e: Exception) {
                    errorGarzita = e.message ?: "sin conexión"
                }
                var pendientes = contarPendientesVentas(db)
                var pendientesPedidos =
                    db.pedidoDao().contarPendientesSubir()
                // Ticket de pedido cobrado en otra tablet:
                // el pedido se marca Entregado aqui tambien.
                try {
                    reconciliarPedidosConTickets(db)
                } catch (e: Exception) {
                    // No atorar la sincronizacion por esto.
                }
                // Pedidos que bajaron sin ticket (viejos o de
                // otra tablet aun sin reconciliar): crearles su
                // ticket guardado y subir enlace + ticket en
                // esta misma vuelta.
                try {
                    if (asegurarTicketsPedidosActivos(db) > 0) {
                        try {
                            subirPedidos(db, url, llave, config)
                        } catch (e: Exception) {
                            // Queda pendiente; sube solo despues.
                        }
                        try {
                            val r2 = subirVentas(
                                db, url, llave, config
                            )
                            subidos += r2.subidos
                            if (r2.fallos.isNotEmpty() &&
                                errorVentas == null
                            ) {
                                fallosVentas = r2.fallos
                                errorVentas = r2.fallos.first()
                            }
                        } catch (e: Exception) {
                            if (errorVentas == null) {
                                errorVentas = e.message
                                    ?: "sin conexión"
                            }
                        }
                        pendientes = contarPendientesVentas(db)
                        pendientesPedidos =
                            db.pedidoDao().contarPendientesSubir()
                    }
                } catch (e: Exception) {
                    // No atorar la sincronizacion por esto.
                }

                // Pedidos/tickets recien bajados: avisos
                // al momento si me asignaron algo proximo.
                NotificacionesPedidos.reprogramar(db)
                // Si esta vuelta (de pantalla, cada 45 s)
                // dejo pendientes y no hay trabajo automatico
                // corriendo, se programa el reintento en
                // segundo plano: cerrar la pantalla ya no
                // deja pedidos sin subir hasta volver a
                // abrirla (28).
                val pendientesConfig = pendientesConfigLocal()
                if ((pendientes > 0 ||
                        pendientesPedidos > 0 ||
                        pendientesConfig.isNotEmpty()) &&
                    trabajoAuto?.isActive != true
                ) {
                    subidaPendiente = true
                    lanzarTrabajoAutomatico(db)
                }
                val erroresSeccion = listOfNotNull(
                    errorCatalogo?.let {
                        "catálogo (" + razonSimpleSync(it) + ")"
                    },
                    errorVentas?.let {
                        "ventas (" + razonSimpleSync(it) + ")"
                    },
                    errorTickets?.let {
                        "tickets guardados (" +
                            razonSimpleSync(it) + ")"
                    },
                    errorPedidos?.let {
                        "pedidos (" + razonSimpleSync(it) + ")"
                    }
                )
                val todoAlDia = erroresSeccion.isEmpty() &&
                    pendientes == 0 && pendientesPedidos == 0 &&
                    pendientesConfig.isEmpty()
                ultimoErrorPermanente = listOfNotNull(
                    errorCatalogo, errorVentas, errorTickets,
                    errorPedidos, errorGarzita
                ).any { esErrorPermanenteSync(it) }
                if (todoAlDia) {
                    val ahora = System.currentTimeMillis()
                    db.configuracionDao().actualizar(
                        config.copy(ultimaSincronizacion = ahora)
                    )
                    _estadoSync.value = EstadoSincronizacion(
                        tipo = TipoEstadoSync.SINCRONIZADO,
                        ultima = ahora,
                        mensaje = "Catálogo y ventas al día.",
                        pendientesVentas = 0,
                        pendientesPedidos = 0,
                        detalle = "",
                        pendientesConfig = 0
                    )
                    ResultadoSync(
                        true,
                        (if (config.esTabletAdmin)
                            "Catálogo subido y confirmado: " +
                                "$bajados productos en la nube."
                        else
                            "Catálogo actualizado: " +
                                "$bajados productos.") +
                            (if (subidos > 0)
                                " Ventas subidas: $subidos registros."
                            else " Ventas al día.") +
                            (if (compartidos > 0)
                                " Tickets guardados compartidos " +
                                    "al día: $compartidos."
                            else "") +
                            (if (pedidosAlDia > 0)
                                " Pedidos al día: $pedidosAlDia."
                            else "") +
                            (avisoUsuarios ?: if (usuariosAlDia > 0)
                                " Usuarios al día: $usuariosAlDia."
                            else "")
                    )
                } else {
                    // Que falta, en simple (40): seccion y
                    // razon, sin decir solo "sincronizando".
                    val partes = mutableListOf<String>()
                    if (pendientesConfig.isNotEmpty()) {
                        val faltaSql35 = errorGarzita != null &&
                            razonSimpleSync(errorGarzita)
                                .contains("tabla")
                        partes.add(
                            pendientesConfig.size.toString() +
                                " cambio(s) no subió: " +
                                pendientesConfig
                                    .joinToString(", ") +
                                if (faltaSql35)
                                    " (falta correr " +
                                        "supabase-compilacion35.sql" +
                                        " en Supabase)"
                                else if (errorGarzita != null)
                                    " (" +
                                        razonSimpleSync(
                                            errorGarzita
                                        ) + ")"
                                else ""
                        )
                    }
                    if (pendientes > 0) {
                        partes.add(
                            "$pendientes registro(s) de " +
                                "venta sin subir"
                        )
                    }
                    if (pendientesPedidos > 0) {
                        // Cual pedido y por que (41), no solo
                        // el conteo: el primero con su motivo
                        // exacto; los demas quedan en la
                        // pantalla Sincronizacion.
                        val sinSubir = try {
                            db.pedidoDao().pendientesSubir()
                        } catch (e: Exception) {
                            emptyList()
                        }
                        val primero = sinSubir.firstOrNull()
                        partes.add(
                            if (primero != null) {
                                descripcionPedidoPendiente(primero) +
                                    if (pendientesPedidos > 1)
                                        " (y ${pendientesPedidos - 1} más)"
                                    else ""
                            } else {
                                "$pendientesPedidos pedido(s) " +
                                    "sin subir"
                            }
                        )
                    }
                    // La seccion pedidos ya va descrita arriba
                    // con nombre y motivo; no duplicarla como
                    // "pedidos (no se pudo subir)".
                    partes.addAll(
                        if (pendientesPedidos > 0) {
                            erroresSeccion.filterNot {
                                it.startsWith("pedidos (")
                            }
                        } else {
                            erroresSeccion
                        }
                    )
                    if (fallosVentas.size > 1) {
                        partes.add(
                            "fallos de venta: " +
                                fallosVentas.joinToString("; ")
                        )
                    }
                    val detalle = if (partes.isEmpty()) {
                        "Cambio pendiente de subir; " +
                            "se reintenta solo"
                    } else {
                        partes.distinct()
                            .joinToString(" · ") +
                            ". Se reintenta solo; vender " +
                            "y pedidos no se bloquean."
                    }
                    // Si lo unico pendiente es config/Garzita,
                    // ventas y pedidos si sincronizaron: la
                    // hora se actualiza y el aviso queda claro.
                    val soloConfig = erroresSeccion.isEmpty() &&
                        pendientes == 0 &&
                        pendientesPedidos == 0
                    val ultimaOk = if (soloConfig) {
                        val ahora = System.currentTimeMillis()
                        db.configuracionDao().actualizar(
                            config.copy(
                                ultimaSincronizacion = ahora
                            )
                        )
                        ahora
                    } else {
                        config.ultimaSincronizacion
                    }
                    // Medicion Muse: error de sync, maximo
                    // uno cada 30 min por aparato.
                    try {
                        val ultimoError = db.eventoMuseDao()
                            .ultimoLocal(TipoEventoMuse.ERROR_SYNC)
                        if (ultimoError == null ||
                            System.currentTimeMillis() -
                                ultimoError > 30 * 60 * 1000L
                        ) {
                            registrarEventoMuse(
                                db, TipoEventoMuse.ERROR_SYNC,
                                detalle = detalle.take(60)
                            )
                        }
                    } catch (e: Exception) {
                        // La medicion nunca atora la sync.
                    }
                    _estadoSync.value = _estadoSync.value.copy(
                        tipo = TipoEstadoSync.PENDIENTE,
                        ultima = ultimaOk,
                        mensaje = detalle,
                        detalle = detalle,
                        pendientesVentas = pendientes,
                        pendientesPedidos = pendientesPedidos,
                        pendientesConfig =
                            pendientesConfig.size
                    )
                    ResultadoSync(
                        false,
                        detalle + " Detalle: " +
                            listOfNotNull(
                                errorCatalogo?.let {
                                    "catálogo: $it"
                                },
                                errorVentas?.let {
                                    "ventas: $it"
                                },
                                errorTickets?.let {
                                    "tickets: $it"
                                },
                                errorPedidos?.let {
                                    "pedidos: $it"
                                },
                                errorGarzita?.let {
                                    "Garzita/config: $it"
                                }
                            ).joinToString("; ")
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

// ---------- Usuarios y permisos globales (2026-12-21) ----------

/*
 * Usuarios globales entre tablets y celulares (tablas
 * usuarios_app y permisos_rol en Supabase, ver
 * supabase-usuarios.sql). La identidad global es el nombre
 * de usuario en minusculas (la pantalla Usuarios ya no lo
 * deja cambiar al editar): si dos aparatos tienen el mismo
 * usuario, es LA MISMA persona y gana el cambio mas
 * reciente (actualizadoEn). Asi el Admin semilla de cada
 * aparato nuevo no se duplica ni pisa al Admin global: nace
 * con actualizadoEn 0 y pendienteSubir=false, y al
 * sincronizar baja el de la nube.
 *
 * Orden seguro: primero se BAJA y se compara; solo sube lo
 * local estrictamente mas nuevo que lo de la nube (o que no
 * existe en la nube). Lo local anterior a v17
 * (actualizadoEn 0, pendiente) sube solo si la nube no
 * tiene ese usuario; si ya lo tiene, manda la nube (el
 * primer aparato que sincronizo). Desactivar viaja como
 * activo=false; nunca se borra un usuario.
 *
 * Contrasenas: solo viaja contrasenaHash (PBKDF2 con sal,
 * ver Seguridad.kt), nunca texto plano. Si la huella local
 * ya se migro a PBKDF2 al entrar y la de la nube aun es la
 * vieja SHA-256 con la misma fecha, sube la mejora.
 *
 * Sin red o sin correr el SQL, esto lanza excepcion y quien
 * llama lo trata suave: el login offline usa la ultima
 * copia en Room.
 */
private suspend fun sincronizarUsuariosInterno(
    db: AppDatabase, url: String, llave: String,
    config: Configuracion
): Int {
    val ahora = System.currentTimeMillis()
    val origen = config.nombreCaja.trim().ifBlank {
        if (config.esTabletAdmin) "Admin" else "Caja sin nombre"
    }
    var alDia = 0

    // ----- Usuarios -----
    val remotos = JSONArray(
        peticion("$url/rest/v1/usuarios_app?select=*", llave, "GET", null)
    )
    val locales = db.usuarioDao().todosAhora()
    val localPorUsuario = locales.associateBy { it.usuario.lowercase() }
    val usuariosEnNube = mutableSetOf<String>()
    // Locales que deben subir, con la fecha que llevaran.
    val porSubir = mutableListOf<Pair<Usuario, Long>>()

    fun jsonUsuario(u: Usuario, fecha: Long): JSONObject =
        JSONObject().apply {
            put("usuario", u.usuario.lowercase())
            put("nombre", u.nombre)
            put("contrasena_hash", u.contrasenaHash)
            put("rol", u.rol)
            if (u.pagoPorBolaCentavos != null) {
                put("pago_por_bola_centavos", u.pagoPorBolaCentavos)
            } else {
                put("pago_por_bola_centavos", JSONObject.NULL)
            }
            if (u.codigoQR.isNullOrBlank()) {
                put("codigo_qr", JSONObject.NULL)
            } else {
                put("codigo_qr", u.codigoQR)
            }
            put("activo", u.activo)
            put("cambiar_contrasena", u.cambiarContrasena)
            put("en_turno_fecha", u.enTurnoFecha)
            put("actualizado_en", iso(fecha))
            put("origen_tablet", origen)
        }

    for (i in 0 until remotos.length()) {
        val o = remotos.getJSONObject(i)
        val usuarioRemoto = o.optString("usuario").trim().lowercase()
        if (usuarioRemoto.isBlank()) continue
        usuariosEnNube.add(usuarioRemoto)
        val fechaRemota = fechaMillis(o.optString("actualizado_en"))
        val hashRemoto = o.optString("contrasena_hash")
        val local = localPorUsuario[usuarioRemoto]
        val remoto = Usuario(
            id = local?.id ?: 0,
            nombre = o.optString("nombre", usuarioRemoto),
            usuario = usuarioRemoto,
            contrasenaHash = hashRemoto,
            rol = o.optString("rol", Rol.MOSTRADOR),
            pagoPorBolaCentavos = if (o.isNull("pago_por_bola_centavos")) {
                null
            } else {
                o.optLong("pago_por_bola_centavos")
            },
            codigoQR = if (o.isNull("codigo_qr")) null
            else o.optString("codigo_qr").takeIf { it.isNotBlank() },
            activo = o.optBoolean("activo", true),
            cambiarContrasena = o.optBoolean("cambiar_contrasena", false),
            enTurnoFecha = o.optString("en_turno_fecha")
                .ifBlank {
                    if (local?.pendienteSubir == true)
                        local.enTurnoFecha else ""
                },
            actualizadoEn = fechaRemota,
            pendienteSubir = false
        )
        when {
            local == null -> {
                // Usuario nuevo de otro aparato: entra local
                // tal cual, listo para iniciar sesion aqui.
                try {
                    db.usuarioDao().insertar(remoto)
                } catch (e: Exception) {
                    // Codigo QR repetido con otro usuario
                    // local (indice unico): entra sin QR.
                    db.usuarioDao().insertar(remoto.copy(codigoQR = null))
                }
                alDia++
            }
            fechaRemota > local.actualizadoEn -> {
                // La nube trae el cambio mas reciente: manda.
                try {
                    db.usuarioDao().actualizar(remoto)
                } catch (e: Exception) {
                    db.usuarioDao().actualizar(
                        remoto.copy(codigoQR = local.codigoQR)
                    )
                }
                alDia++
            }
            local.pendienteSubir &&
                local.actualizadoEn > fechaRemota -> {
                porSubir.add(local to local.actualizadoEn)
            }
            local.pendienteSubir &&
                fechaRemota == local.actualizadoEn -> {
                val mismaPersona =
                    local.nombre == remoto.nombre &&
                        local.rol == remoto.rol &&
                        local.activo == remoto.activo &&
                        local.cambiarContrasena ==
                        remoto.cambiarContrasena &&
                        local.enTurnoFecha ==
                        remoto.enTurnoFecha &&
                        local.pagoPorBolaCentavos ==
                        remoto.pagoPorBolaCentavos
                if (mismaPersona &&
                    !Seguridad.esLegado(local.contrasenaHash) &&
                    Seguridad.esLegado(hashRemoto)
                ) {
                    // Solo mejoro el formato de la huella al
                    // entrar (misma contrasena): sube PBKDF2.
                    porSubir.add(local to local.actualizadoEn)
                } else if (mismaPersona &&
                    local.contrasenaHash == hashRemoto
                ) {
                    // Ya estaba en la nube tal cual.
                    db.usuarioDao().actualizar(
                        local.copy(pendienteSubir = false)
                    )
                    alDia++
                } else {
                    // Misma fecha, datos distintos: manda la
                    // nube para que todos converjan igual.
                    try {
                        db.usuarioDao().actualizar(remoto)
                    } catch (e: Exception) {
                        db.usuarioDao().actualizar(
                            remoto.copy(codigoQR = local.codigoQR)
                        )
                    }
                    alDia++
                }
            }
            else -> alDia++
        }
    }
    // Locales que la nube aun no conoce: suben si estan
    // pendientes. El Admin semilla sin tocar no esta
    // pendiente y nunca sube solo.
    locales.forEach { local ->
        if (local.usuario.lowercase() !in usuariosEnNube &&
            local.pendienteSubir
        ) {
            val fecha = if (local.actualizadoEn > 0) {
                local.actualizadoEn
            } else {
                ahora
            }
            porSubir.add(local to fecha)
        }
    }
    if (porSubir.isNotEmpty()) {
        val cuerpo = JSONArray()
        porSubir.forEach { (u, fecha) -> cuerpo.put(jsonUsuario(u, fecha)) }
        var sinColumnaTurno = false
        try {
            peticion(
                "$url/rest/v1/usuarios_app?on_conflict=usuario",
                llave, "POST", cuerpo.toString(), upsert = true
            )
        } catch (e: Exception) {
            // supabase-reparto.sql aun sin correr: reintentar
            // sin en_turno_fecha para que el usuario igual
            // suba; el turno sube solo en cuanto corra el SQL.
            sinColumnaTurno = true
            for (i in 0 until cuerpo.length()) {
                cuerpo.getJSONObject(i).remove("en_turno_fecha")
            }
            peticion(
                "$url/rest/v1/usuarios_app?on_conflict=usuario",
                llave, "POST", cuerpo.toString(), upsert = true
            )
        }
        porSubir.forEach { (u, fecha) ->
            // Si se quito un en-turno no vacio, queda
            // pendiente para que suba tras correr el SQL.
            val siguePendiente = sinColumnaTurno &&
                u.enTurnoFecha.isNotBlank()
            db.usuarioDao().actualizar(
                u.copy(
                    actualizadoEn = fecha,
                    pendienteSubir = siguePendiente
                )
            )
            alDia++
        }
    }

    // ----- Permisos por rol -----
    val permisosRemotos = JSONArray(
        peticion("$url/rest/v1/permisos_rol?select=*", llave, "GET", null)
    )
    val permisosLocales = db.permisoRolDao().todosAhora()
    val localPorClave = permisosLocales.associateBy {
        it.rol + "|" + it.seccion
    }
    val clavesEnNube = mutableSetOf<String>()
    val permisosPorSubir = mutableListOf<Pair<PermisoRol, Long>>()
    for (i in 0 until permisosRemotos.length()) {
        val o = permisosRemotos.getJSONObject(i)
        val rol = o.optString("rol")
        val seccion = o.optString("seccion")
        if (rol.isBlank() || seccion.isBlank()) continue
        val clave = rol + "|" + seccion
        clavesEnNube.add(clave)
        val fechaRemota = fechaMillis(o.optString("actualizado_en"))
        val remoto = PermisoRol(
            rol = rol,
            seccion = seccion,
            permitido = o.optBoolean("permitido", false),
            actualizadoEn = fechaRemota,
            pendienteSubir = false
        )
        val local = localPorClave[clave]
        when {
            local == null -> db.permisoRolDao().guardar(remoto)
            fechaRemota > local.actualizadoEn ->
                db.permisoRolDao().guardar(remoto)
            local.pendienteSubir &&
                local.actualizadoEn > fechaRemota ->
                permisosPorSubir.add(local to local.actualizadoEn)
            local.pendienteSubir &&
                fechaRemota == local.actualizadoEn -> {
                if (local.permitido == remoto.permitido) {
                    db.permisoRolDao().guardar(
                        local.copy(pendienteSubir = false)
                    )
                } else {
                    db.permisoRolDao().guardar(remoto)
                }
            }
        }
    }
    permisosLocales.forEach { local ->
        val clave = local.rol + "|" + local.seccion
        if (clave !in clavesEnNube && local.pendienteSubir) {
            val fecha = if (local.actualizadoEn > 0) {
                local.actualizadoEn
            } else {
                ahora
            }
            permisosPorSubir.add(local to fecha)
        }
    }
    if (permisosPorSubir.isNotEmpty()) {
        val cuerpo = JSONArray()
        permisosPorSubir.forEach { (permiso, fecha) ->
            cuerpo.put(JSONObject().apply {
                put("rol", permiso.rol)
                put("seccion", permiso.seccion)
                put("permitido", permiso.permitido)
                put("actualizado_en", iso(fecha))
                put("origen_tablet", origen)
            })
        }
        peticion(
            "$url/rest/v1/permisos_rol?on_conflict=rol,seccion",
            llave, "POST", cuerpo.toString(), upsert = true
        )
        permisosPorSubir.forEach { (permiso, fecha) ->
            db.permisoRolDao().guardar(
                permiso.copy(
                    actualizadoEn = fecha, pendienteSubir = false
                )
            )
        }
    }
    return alDia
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
        // Borrada aquí y aún sin subir (local más nuevo que la
        // nube): no resucitarla con la bajada.
        val localCat = db.categoriaDao().todasAhora()
            .firstOrNull { it.uuid == uuid }
        if (localCat != null && localCat.actualizadoEn >
            fechaMillis(o.optString("actualizado_en"))
        ) continue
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
        uuidsProds.add(
            prodsRemotos.getJSONObject(i).optString("uuid")
        )
    }
    // Clave de identidad sin uuid: nombre + variante +
    // categoria (salvo singular/plural: Fritura/Frituras).
    fun claveProducto(
        nombre: String, variante: String, categoria: String
    ): String = nombre.trim().lowercase() + "|" +
        variante.trim().lowercase() + "|" +
        categoria.trim().lowercase().removeSuffix("s")
    for (i in 0 until prodsRemotos.length()) {
        val o = prodsRemotos.getJSONObject(i)
        val uuid = o.optString("uuid")
        // Duplicados (compilacion 10): si el uuid no esta
        // local pero ya existe el mismo producto (semilla o
        // alta en otra tablet, sin uuid o con uuid que ya
        // no esta en la nube), se adopta esa fila y se le
        // pone el uuid de la nube, en vez de insertar una
        // copia repetida. Su historial local se conserva.
        val existente = db.productoDao().porUuid(uuid)
            ?: db.productoDao().todosAhora().firstOrNull {
                claveProducto(it.nombre, it.variante, it.categoria) ==
                    claveProducto(
                        o.optString("nombre"),
                        o.optString("variante", "Normal"),
                        o.optString("categoria")
                    ) && it.uuid !in uuidsProds
            }
        if (existente != null && existente.actualizadoEn >
            fechaMillis(o.optString("actualizado_en")) &&
            existente.actualizadoEn > 0
        ) continue
        val remoto = Producto(
            id = existente?.id ?: 0,
            nombre = o.optString("nombre"),
            categoria = o.optString("categoria"),
            variante = o.optString("variante", "Normal"),
            precioCentavos = o.optLong("precio_centavos"),
            // Sope normal se vende por pieza ($3): el
            // catalogo viejo lo traia por kg y un pedido de
            // 150 piezas caia en por pesar con total $0.
            unidad = if (
                o.optString("nombre").trim()
                    .equals("Sope normal", true)
            ) Unidad.PIEZA
            else o.optString("unidad", Unidad.KG),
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
private data class ResultadoSubida(
    val subidos: Int,
    val fallos: List<String>
)

/*
 * Sube un lote aislando por registro (40): lote completo,
 * si falla sin las columnas nuevas, y si aun falla uno por
 * uno. Devuelve indices que si subieron y el primer error.
 * Antes lineas/pagos/devoluciones/movimientos/cierres iban
 * en lote cerrado: un solo registro rechazado dejaba todo
 * pendiente y el aviso pegado sin decir cual era.
 */
private fun subirAislado(
    url: String, llave: String, tabla: String,
    cuerpo: JSONArray, quitarColumnas: List<String>
): Pair<Set<Int>, String?> {
    if (cuerpo.length() == 0) return emptySet<Int>() to null
    try {
        subirLote(url, llave, tabla, cuerpo)
        return (0 until cuerpo.length()).toSet() to null
    } catch (e: Exception) {
        if (quitarColumnas.isNotEmpty()) {
            for (i in 0 until cuerpo.length()) {
                quitarColumnas.forEach {
                    cuerpo.getJSONObject(i).remove(it)
                }
            }
            try {
                subirLote(url, llave, tabla, cuerpo)
                return (0 until cuerpo.length()).toSet() to null
            } catch (e2: Exception) {
                // Sigue al aislamiento por registro.
            }
        }
        val ok = mutableSetOf<Int>()
        var primerError: String? = null
        for (i in 0 until cuerpo.length()) {
            try {
                subirLote(
                    url, llave, tabla,
                    JSONArray().put(cuerpo.getJSONObject(i))
                )
                ok.add(i)
            } catch (e3: Exception) {
                if (primerError == null) {
                    primerError = e3.message ?: "sin conexión"
                }
            }
        }
        return ok to primerError
    }
}

private suspend fun subirVentas(
    db: AppDatabase, url: String, llave: String,
    config: Configuracion
): ResultadoSubida {
    val fallos = mutableListOf<String>()
    val ahora = System.currentTimeMillis()
    val origenDefecto = config.nombreCaja.trim().ifBlank {
        if (config.esTabletAdmin) "Admin" else "Caja sin nombre"
    }
    var subidos = 0

    // Nombre de usuario como foto en ventas/pedidos
    // (los usuarios ya son globales, ver arriba).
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
    // Tumba en la nube (26): si este POR_COBRAR pendiente
    // ya fue ELIMINADO en la nube con marca mas nueva (lo
    // borraron en otra tablet), no re-subirlo: eso
    // resucitaba el ticket borrado en todas. Se aplica la
    // baja aqui mismo. Si la baja de la nube es mas vieja
    // que lo local (se revivio de verdad despues), lo
    // local manda y sube normal.
    var tickets = db.ticketDao().pendientesSubir()
    try {
        val porCobrarUuid = tickets.filter {
            it.estado == EstadoTicket.POR_COBRAR &&
                it.uuid.isNotBlank()
        }.map { it.uuid }
        val tumbas = mutableMapOf<String, Long>()
        for (lote in porCobrarUuid.chunked(50)) {
            val lista = lote.joinToString(",")
            val respuesta = JSONArray(
                peticion(
                    "$url/rest/v1/ticket" +
                        "?select=uuid,estado,actualizado_en" +
                        "&uuid=in.($lista)",
                    llave, "GET", null
                )
            )
            for (i in 0 until respuesta.length()) {
                val o = respuesta.getJSONObject(i)
                if (o.optString("estado") ==
                    EstadoTicket.ELIMINADO
                ) {
                    tumbas[o.optString("uuid")] = fechaMillis(
                        o.optString("actualizado_en")
                    )
                }
            }
        }
        if (tumbas.isNotEmpty()) {
            tickets = tickets.filter { t ->
                val tumba = tumbas[t.uuid]
                if (tumba != null &&
                    tumba >= t.actualizadoEn
                ) {
                    db.ticketDao().actualizar(
                        t.copy(
                            estado = EstadoTicket.ELIMINADO,
                            actualizadoEn = tumba,
                            pendienteSubir = false
                        )
                    )
                    false
                } else true
            }
        }
    } catch (e: Exception) {
        // Sin poder preguntar, se sube como antes; la
        // tumba local de la bajada igual protege.
    }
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
                put("recibido_centavos", t.recibidoCentavos)
                put("cambio_centavos", t.cambioCentavos)
                put("duracion_venta_seg", t.duracionVentaSeg)
                put("duracion_cobro_seg", t.duracionCobroSeg)
                put("pedido_uuid", t.pedidoUuid)
                put("caja_uuid", t.cajaUuid)
                put("actualizado_en", iso(actualizado))
            })
            Triple(t, uuid, origen) to actualizado
        }
        val subidosOk = mutableSetOf<Long>()
        try {
            subirLote(url, llave, "ticket", cuerpo)
            subidosOk.addAll(tickets.map { it.id })
        } catch (e: Exception) {
            // Si el SQL de fin de día aún no se corre, las
            // columnas recibido/cambio no existen: reintentar
            // sin ellas para que las ventas sigan subiendo.
            for (i in 0 until cuerpo.length()) {
                cuerpo.getJSONObject(i).remove("recibido_centavos")
                cuerpo.getJSONObject(i).remove("cambio_centavos")
                cuerpo.getJSONObject(i).remove("duracion_venta_seg")
                cuerpo.getJSONObject(i).remove("duracion_cobro_seg")
                cuerpo.getJSONObject(i).remove("pedido_uuid")
                cuerpo.getJSONObject(i).remove("caja_uuid")
            }
            try {
                subirLote(url, llave, "ticket", cuerpo)
                subidosOk.addAll(tickets.map { it.id })
            } catch (e2: Exception) {
                // Aislado por ticket (26): un ticket raro en
                // el lote ya no bloquea a los demas; en
                // especial la baja ELIMINADO sube aunque
                // otro ticket falle (antes quedaba pendiente
                // y la nube vieja lo resucitaba al bajar).
                for (i in 0 until cuerpo.length()) {
                    try {
                        subirLote(
                            url, llave, "ticket",
                            JSONArray().put(
                                cuerpo.getJSONObject(i)
                            )
                        )
                        subidosOk.add(tickets[i].id)
                    } catch (e3: Exception) {
                        // Ese queda pendiente; los demas si.
                    }
                }
                if (subidosOk.isEmpty()) {
                    fallos.add(
                        "tickets: " +
                            (e2.message ?: "sin conexión")
                    )
                } else if (subidosOk.size < tickets.size) {
                    fallos.add(
                        (tickets.size - subidosOk.size)
                            .toString() +
                            " ticket(s) no subió"
                    )
                }
            }
        }
        sellados.forEach { (datos, actualizado) ->
            val (t, uuid, origen) = datos
            if (t.id in subidosOk) {
                db.ticketDao().marcarSubido(
                    t.id, uuid, origen, actualizado,
                    t.actualizadoEn
                )
            }
        }
        subidos += subidosOk.size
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
                put("por_pesar", l.porPesar)
                put("unidad_venta", l.unidadVenta)
                put("cantidad_pedida", l.cantidadPedida)
                put("unidad_pedida", l.unidadPedida)
                put("activo", true)
                put("origen_tablet", origen)
                put("actualizado_en", iso(actualizado))
            })
            selladas.add(l to Triple(uuid, origen, actualizado))
        }
        if (selladas.isNotEmpty()) {
            val (okLineas, errorLineas) = subirAislado(
                url, llave, "ticket_detalle", cuerpo,
                listOf(
                    "por_pesar", "unidad_venta",
                    "cantidad_pedida", "unidad_pedida"
                )
            )
            if (okLineas.size < selladas.size) {
                fallos.add(
                    (selladas.size - okLineas.size).toString() +
                        " línea(s) de ticket no subió: " +
                        (errorLineas ?: "sin conexión")
                )
            }
            val selladasOk = selladas.filterIndexed { i, _ ->
                i in okLineas
            }
            // Al editar un POR_COBRAR las líneas se recrean:
            // las líneas viejas en la nube se apagan (activo =
            // false), nunca se borran. Si el equipo no deja
            // PATCH, se sigue: quedan líneas viejas marcadas
            // para revisar en S7, pero la venta no se atora.
            val ticketsTocados = selladasOk
                .map { it.first.ticketId }.distinct()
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
                } catch (e: Exception) {
                    // Sin PATCH en este Android u otro fallo:
                    // no atorar la subida por el apagado de
                    // líneas viejas (antes esto dejaba las
                    // ventas pendientes para siempre, porque
                    // nunca se marcaban como subidas).
                }
            }
            selladasOk.forEach { (l, datos) ->
                db.ticketDetalleDao().marcarSubido(
                    l.id, datos.first, datos.second,
                    datos.third, l.actualizadoEn
                )
            }
            subidos += selladasOk.size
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
                put("caja_uuid", pago.cajaUuid)
                put("origen_tablet", origen)
                put("actualizado_en", iso(actualizado))
            })
            sellados.add(pago to Triple(uuid, origen, actualizado))
        }
        if (sellados.isNotEmpty()) {
            val (okPagos, errorPagos) = subirAislado(
                url, llave, "pago_ticket", cuerpo,
                listOf("caja_uuid")
            )
            if (okPagos.size < sellados.size) {
                fallos.add(
                    (sellados.size - okPagos.size).toString() +
                        " pago(s) no subió: " +
                        (errorPagos ?: "sin conexión")
                )
            }
            val selladosOk = sellados.filterIndexed { i, _ ->
                i in okPagos
            }
            selladosOk.forEach { (pago, datos) ->
                db.pagoTicketDao().marcarSubido(
                    pago.id, datos.first, datos.second,
                    datos.third, pago.actualizadoEn
                )
            }
            subidos += selladosOk.size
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
            val (okDev, errorDev) = subirAislado(
                url, llave, "devolucion", cuerpo, emptyList()
            )
            if (okDev.size < selladas.size) {
                fallos.add(
                    (selladas.size - okDev.size).toString() +
                        " devolución(es) no subió: " +
                        (errorDev ?: "sin conexión")
                )
            }
            val selladasOk = selladas.filterIndexed { i, _ ->
                i in okDev
            }
            selladasOk.forEach { (d, datos) ->
                db.devolucionDao().marcarSubido(
                    d.id, datos.first, datos.second,
                    datos.third, d.actualizadoEn
                )
            }
            subidos += selladasOk.size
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
        val (okMov, errorMov) = subirAislado(
            url, llave, "movimiento_caja", cuerpo, emptyList()
        )
        if (okMov.size < sellados.size) {
            fallos.add(
                (sellados.size - okMov.size).toString() +
                    " movimiento(s) de caja no subió: " +
                    (errorMov ?: "sin conexión")
            )
        }
        sellados.filterIndexed { i, _ -> i in okMov }
            .forEach { (datos, actualizado) ->
                val (m, uuid, origen) = datos
                db.movimientoCajaDao().marcarSubido(
                    m.id, uuid, origen, actualizado,
                    m.actualizadoEn
                )
            }
        subidos += okMov.size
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
        val (okCierres, errorCierres) = subirAislado(
            url, llave, "cierre_dia", cuerpo, emptyList()
        )
        if (okCierres.size < sellados.size) {
            fallos.add(
                (sellados.size - okCierres.size).toString() +
                    " cierre(s) no subió: " +
                    (errorCierres ?: "sin conexión")
            )
        }
        sellados.filterIndexed { i, _ -> i in okCierres }
            .forEach { (datos, actualizado) ->
                val (c, uuid, origen) = datos
                db.cierreDiaDao().marcarSubido(
                    c.fechaDia, uuid, origen,
                    actualizado, c.actualizadoEn
                )
            }
        subidos += okCierres.size
    }

    return ResultadoSubida(subidos, fallos)
}

// ---------- Bajada de tickets guardados compartidos ----------

/*
 * Baja de la nube los tickets POR_COBRAR (de cualquier
 * tablet) con sus líneas y abonos, y el estado nuevo de los
 * POR_COBRAR locales que ya se cobraron en otra tablet.
 * Empareja por uuid: reintentar nunca duplica. Reglas:
 * - Cambio local sin subir y más nuevo que el de la nube:
 *   no se pisa (la subida lo manda en cuanto haya red).
 * - Líneas: se reemplazan solo si el conjunto de uuids
 *   cambió y ninguna línea local está pendiente de subir.
 * - Pagos que bajan: remoto = true, no entran a esta caja.
 * - Usuario/producto de otra tablet se empareja por nombre
 *   o uuid; los id locales no coinciden entre tablets.
 * Devuelve cuántos tickets compartidos quedaron al día.
 */
private suspend fun bajarTicketsCompartidos(
    db: AppDatabase, url: String, llave: String
): Int {
    val remotos = mutableListOf<JSONObject>()
    val vistos = mutableSetOf<String>()
    fun agregar(remoto: JSONObject) {
        val u = remoto.optString("uuid")
        if (u.isNotBlank() && vistos.add(u)) remotos.add(remoto)
    }
    // Global (compilacion 11): ultimos 70 dias, todos los
    // estados y todas las cajas, para Administracion y Muse.
    val desde70 = LocalDate.now().minusDays(70).toString()
    val recientes = JSONArray(
        peticion(
            "$url/rest/v1/ticket?select=*" +
                "&fecha_dia=gte.$desde70" +
                "&order=actualizado_en.desc&limit=5000",
            llave, "GET", null
        )
    )
    for (i in 0 until recientes.length()) {
        agregar(recientes.getJSONObject(i))
    }
    // POR_COBRAR viejos fuera de la ventana: siguen vivos.
    val porCobrarNube = JSONArray(
        peticion(
            "$url/rest/v1/ticket?select=*&estado=eq.POR_COBRAR" +
                "&order=actualizado_en.desc&limit=500",
            llave, "GET", null
        )
    )
    for (i in 0 until porCobrarNube.length()) {
        agregar(porCobrarNube.getJSONObject(i))
    }
    val uuidsNube = remotos.map { it.optString("uuid") }.toSet()

    // POR_COBRAR locales que ya no están pendientes en la
    // nube: preguntar su estado (cobrado/abonado fuera).
    val faltantes = db.ticketDao().porCobrarAhora()
        .map { it.uuid }
        .filter { it.isNotBlank() && it !in uuidsNube }
    for (lote in faltantes.chunked(50)) {
        val lista = lote.joinToString(",")
        val respuesta = JSONArray(
            peticion(
                "$url/rest/v1/ticket?select=*&uuid=in.($lista)",
                llave, "GET", null
            )
        )
        for (i in 0 until respuesta.length()) {
            agregar(respuesta.getJSONObject(i))
        }
    }
    if (remotos.isEmpty()) return 0

    val uuids = remotos.map { it.optString("uuid") }
        .filter { it.isNotBlank() }
    if (uuids.isEmpty()) return 0

    // Líneas activas y pagos de esos tickets, en lotes.
    val lineasPorTicket = mutableMapOf<String, List<JSONObject>>()
    val pagosPorTicket = mutableMapOf<String, List<JSONObject>>()
    for (lote in uuids.chunked(50)) {
      try {
        val lista = lote.joinToString(",")
        val lineas = JSONArray(
            peticion(
                "$url/rest/v1/ticket_detalle?select=*" +
                    "&activo=eq.true&ticket_uuid=in.($lista)",
                llave, "GET", null
            )
        )
        val agrupadas = mutableMapOf<String, MutableList<JSONObject>>()
        for (i in 0 until lineas.length()) {
            val o = lineas.getJSONObject(i)
            agrupadas.getOrPut(o.optString("ticket_uuid")) {
                mutableListOf()
            }.add(o)
        }
        lineasPorTicket.putAll(agrupadas)
        val pagos = JSONArray(
            peticion(
                "$url/rest/v1/pago_ticket?select=*" +
                    "&ticket_uuid=in.($lista)",
                llave, "GET", null
            )
        )
        val agrupados = mutableMapOf<String, MutableList<JSONObject>>()
        for (i in 0 until pagos.length()) {
            val o = pagos.getJSONObject(i)
            agrupados.getOrPut(o.optString("ticket_uuid")) {
                mutableListOf()
            }.add(o)
        }
        pagosPorTicket.putAll(agrupados)
      } catch (e: Exception) {
        // Sin lineas/pagos de este lote: los tickets igual bajan.
      }
    }

    val usuarios = db.usuarioDao().todosAhora()
    fun usuarioLocal(nombre: String, idLocalRemoto: Long): Long {
        usuarios.firstOrNull {
            it.nombre.equals(nombre.trim(), ignoreCase = true)
        }?.let { return it.id }
        usuarios.firstOrNull { it.id == idLocalRemoto }
            ?.let { return it.id }
        return usuarios.firstOrNull { it.rol == Rol.ADMIN }?.id
            ?: usuarios.firstOrNull()?.id ?: 1L
    }
    val productos = db.productoDao().todosAhora()
    val productoPorUuid = productos
        .filter { it.uuid.isNotBlank() }
        .associate { it.uuid to it.id }
    fun productoLocal(o: JSONObject): Long? {
        if (!o.isNull("producto_uuid")) {
            productoPorUuid[o.optString("producto_uuid")]
                ?.let { return it }
        }
        val nombre = o.optString("nombre_producto")
        productos.firstOrNull {
            nombre.equals(it.nombre, ignoreCase = true) ||
                nombre.startsWith(
                    it.nombre + " ", ignoreCase = true
                )
        }?.let { return it.id }
        return productos.firstOrNull()?.id
    }

    var alDia = 0
    for (o in remotos) {
        val uuid = o.optString("uuid")
        if (uuid.isBlank()) continue
        val existente = db.ticketDao().porUuid(uuid)
        val actualizadoRemoto =
            fechaMillis(o.optString("actualizado_en"))
        // Lo local sin subir y más nuevo manda: no pisarlo.
        // >= (26): con igual marca la copia de la nube
        // pisaba la baja local y el ticket reaparecia.
        if (existente != null && existente.pendienteSubir &&
            existente.actualizadoEn >= actualizadoRemoto
        ) continue
        // Tumba (26): un ELIMINADO local nunca lo revive un
        // POR_COBRAR de la nube (otra tablet re-subio su
        // copia vieja despues de la baja). La baja se
        // re-sella mas nueva y pendiente para volver a
        // ganar en la nube. Si en la nube se COBRO, eso si
        // manda: el dinero ya entro en otra caja.
        val estadoRemoto = o.optString(
            "estado", EstadoTicket.POR_COBRAR
        )
        if (existente != null &&
            existente.estado == EstadoTicket.ELIMINADO &&
            estadoRemoto == EstadoTicket.POR_COBRAR
        ) {
            db.ticketDao().actualizar(
                existente.copy(
                    actualizadoEn = maxOf(
                        System.currentTimeMillis(),
                        actualizadoRemoto + 1
                    ),
                    pendienteSubir = true
                )
            )
            continue
        }
        val ahora = System.currentTimeMillis()
        val creadoRemoto =
            fechaMillis(o.optString("fecha_hora_creacion"))
        val ticket = Ticket(
            id = existente?.id ?: 0,
            fechaHoraCreacion = if (creadoRemoto > 0) creadoRemoto
                else existente?.fechaHoraCreacion ?: ahora,
            fechaDia = o.optString("fecha_dia")
                .ifBlank { existente?.fechaDia ?: "" },
            cliente = o.optString("cliente"),
            creadoPorId = existente?.creadoPorId ?: usuarioLocal(
                o.optString("creado_por_nombre"),
                o.optLong("creado_por_id_local")
            ),
            estado = o.optString(
                "estado", EstadoTicket.POR_COBRAR
            ),
            formaPago = if (o.isNull("forma_pago")) null
                else o.optString("forma_pago")
                    .takeIf { it.isNotBlank() },
            totalCentavos = o.optLong("total_centavos"),
            descuentoCentavos = o.optLong("descuento_centavos"),
            descuentoMotivo = o.optString("descuento_motivo"),
            montoAbonadoCentavos =
                o.optLong("monto_abonado_centavos"),
            fechaHoraCobro = if (o.isNull("fecha_hora_cobro")) null
                else fechaMillis(o.optString("fecha_hora_cobro"))
                    .takeIf { it > 0 },
            cobradoPorId = if (o.isNull("cobrado_por_id_local"))
                existente?.cobradoPorId
            else existente?.cobradoPorId ?: usuarioLocal(
                o.optString("cobrado_por_nombre"),
                o.optLong("cobrado_por_id_local")
            ),
            montoDevueltoCentavos =
                o.optLong("monto_devuelto_centavos"),
            uuid = uuid,
            actualizadoEn = if (actualizadoRemoto > 0)
                actualizadoRemoto else ahora,
            pendienteSubir = false,
            origenTablet = o.optString("origen_tablet"),
            remoto = existente?.remoto ?: true,
            recibidoCentavos = if (o.has("recibido_centavos"))
                o.optLong("recibido_centavos")
            else existente?.recibidoCentavos ?: 0,
            cambioCentavos = if (o.has("cambio_centavos"))
                o.optLong("cambio_centavos")
            else existente?.cambioCentavos ?: 0,
            pedidoUuid = o.optString("pedido_uuid")
                .ifBlank { existente?.pedidoUuid ?: "" },
            duracionVentaSeg = if (o.has("duracion_venta_seg"))
                o.optInt("duracion_venta_seg")
            else existente?.duracionVentaSeg ?: 0,
            duracionCobroSeg = if (o.has("duracion_cobro_seg"))
                o.optInt("duracion_cobro_seg")
            else existente?.duracionCobroSeg ?: 0,
            cajaUuid = o.optString("caja_uuid")
                .ifBlank { existente?.cajaUuid ?: "" }
        )
        val ticketId = if (existente == null) {
            db.ticketDao().insertar(ticket)
        } else {
            db.ticketDao().actualizar(ticket)
            ticket.id
        }

        // Líneas: reemplazar solo si cambiaron en la nube y
        // ninguna local espera subir (edición en curso aquí).
        val lineasRemotas = lineasPorTicket[uuid].orEmpty()
        if (lineasRemotas.isNotEmpty()) {
            val lineasLocales =
                db.ticketDetalleDao().deTicket(ticketId)
            val uuidsLocales = lineasLocales.map { it.uuid }.toSet()
            val uuidsRemotos = lineasRemotas
                .map { it.optString("uuid") }.toSet()
            if (uuidsLocales != uuidsRemotos &&
                lineasLocales.none { it.pendienteSubir }
            ) {
                val nuevas = lineasRemotas.mapNotNull { l ->
                    val productoId = productoLocal(l)
                        ?: return@mapNotNull null
                    TicketDetalle(
                        ticketId = ticketId,
                        productoId = productoId,
                        nombreProducto =
                            l.optString("nombre_producto"),
                        cantidad = l.optDouble("cantidad"),
                        unidad = l.optString("unidad", Unidad.KG),
                        precioUnitarioCentavos =
                            l.optLong("precio_unitario_centavos"),
                        subtotalCentavos =
                            l.optLong("subtotal_centavos"),
                        porPesar = l.optBoolean("por_pesar", false),
                        unidadVenta = l.optString("unidad_venta"),
                        cantidadPedida =
                            l.optDouble("cantidad_pedida", 0.0),
                        unidadPedida = l.optString("unidad_pedida"),
                        uuid = l.optString("uuid"),
                        actualizadoEn = fechaMillis(
                            l.optString("actualizado_en")
                        ),
                        pendienteSubir = false,
                        origenTablet =
                            l.optString("origen_tablet")
                    )
                }
                if (nuevas.isNotEmpty()) {
                    db.ticketDetalleDao().borrarDeTicket(ticketId)
                    db.ticketDetalleDao().insertarTodas(nuevas)
                }
            }
        }

        // Abonos/pagos de otras tablets: historial visible,
        // fuera de la caja de esta tablet (remoto = true).
        for (pago in pagosPorTicket[uuid].orEmpty()) {
            val pagoUuid = pago.optString("uuid")
            if (pagoUuid.isBlank()) continue
            if (db.pagoTicketDao().porUuid(pagoUuid) != null) {
                continue
            }
            val fechaPago = fechaMillis(pago.optString("fecha_hora"))
            db.pagoTicketDao().insertar(
                PagoTicket(
                    ticketId = ticketId,
                    montoCentavos = pago.optLong("monto_centavos"),
                    formaPago = pago.optString(
                        "forma_pago", FormaPago.EFECTIVO
                    ),
                    usuarioId = usuarioLocal(
                        pago.optString("usuario_nombre"),
                        pago.optLong("usuario_id_local")
                    ),
                    fechaHora = if (fechaPago > 0) fechaPago
                        else ahora,
                    fechaDia = pago.optString("fecha_dia"),
                    esAbono = pago.optBoolean("es_abono", false),
                    uuid = pagoUuid,
                    actualizadoEn = fechaMillis(
                        pago.optString("actualizado_en")
                    ),
                    pendienteSubir = false,
                    origenTablet = pago.optString("origen_tablet"),
                    remoto = true,
                    cajaUuid = pago.optString("caja_uuid")
                )
            )
        }
        // Recalcular lo abonado desde los pagos: si dos
        // tablets abonaron sin red, la foto
        // monto_abonado_centavos del ticket es del ultimo
        // que subio y el saldo se veria mayor (cobro de
        // mas). La suma de PagoTicket manda.
        try {
            val pagosLocales = db.pagoTicketDao()
                .deTicket(ticketId)
            if (pagosLocales.isNotEmpty()) {
                val suma = pagosLocales
                    .sumOf { it.montoCentavos }
                val actual = db.ticketDao().porId(ticketId)
                if (actual != null &&
                    suma != actual.montoAbonadoCentavos
                ) {
                    val hayPorPesar = db.ticketDetalleDao()
                        .deTicket(ticketId).any { it.porPesar }
                    val cierra = actual.estado ==
                        EstadoTicket.POR_COBRAR &&
                        !hayPorPesar && actual.totalCentavos > 0 &&
                        suma >= actual.totalCentavos
                    db.ticketDao().actualizar(
                        actual.copy(
                            montoAbonadoCentavos = suma,
                            estado = if (cierra)
                                EstadoTicket.COBRADO
                                else actual.estado,
                            formaPago = if (cierra) {
                                val formas = pagosLocales
                                    .map { it.formaPago }.toSet()
                                if (formas.size > 1)
                                    FormaPago.MIXTO
                                else formas.first()
                            } else actual.formaPago,
                            fechaHoraCobro = if (cierra)
                                pagosLocales.maxOf { it.fechaHora }
                                else actual.fechaHoraCobro
                        )
                    )
                }
            }
        } catch (e: Exception) {
            // No atorar la bajada por el recalculo.
        }
        alDia++
    }
    return alDia
}


/*
 * PEDIDOS: subida. Upsert por uuid, nunca duplica. Si las
 * tablas aun no existen (SQL sin correr), la excepcion deja
 * pendienteSubir en 1 y se reintenta solo; ventas no se
 * afectan porque esto va en su propio try.
 */
// Estado monotono (31): PENDIENTE < LISTO < CANCELADO <
// ENTREGADO. La fusion entre aparatos usa este rango, nunca
// el reloj: una tablet adelantada (foto 24 dic: reloj 10:37,
// sync 10:56) ya no puede regresar un LISTO a PENDIENTE.
private fun rangoEstadoPedido(estado: String): Int = when (estado) {
    EstadoPedido.LISTO -> 1
    EstadoPedido.CANCELADO -> 2
    EstadoPedido.ENTREGADO -> 3
    else -> 0
}

private suspend fun subirPedidos(
    db: AppDatabase, url: String, llave: String,
    config: Configuracion
): Int {
    val ahora = System.currentTimeMillis()
    val origenDefecto = config.nombreCaja.trim().ifBlank {
        if (config.esTabletAdmin) "Admin" else "Caja sin nombre"
    }
    var subidos = 0
    var primerError: Exception? = null

    // Auto-reparacion (28): un pedido activo que quedo con
    // pendienteSubir=0 pero sin uuid o con error de subida
    // nunca iba a reintentarse solo (nadie lo volvia a
    // marcar) y en los demas aparatos no existia. Se vuelve
    // a marcar pendiente aqui y sube en esta misma vuelta;
    // igual sus lineas sin uuid. Lo ya subido bien (uuid y
    // sin error) no se toca: no se re-sube nada de mas.
    try {
        for (activo in db.pedidoDao().activosAhora()) {
            if (!activo.pendienteSubir &&
                (activo.uuid.isBlank() ||
                    activo.errorSync.isNotBlank())
            ) {
                db.pedidoDao().actualizar(
                    activo.copy(pendienteSubir = true)
                )
                for (linea in db.pedidoDao()
                    .lineasDePedido(activo.id)) {
                    if (!linea.pendienteSubir &&
                        linea.uuid.isBlank()
                    ) {
                        db.pedidoDao()
                            .marcarLineaPendiente(linea.id)
                    }
                }
            }
        }
    } catch (e: Exception) {
        // La reparacion nunca atora la subida normal.
    }

    // Un pedido a la vez: si uno falla (dato raro, red a
    // medias), los demas igual suben y ese queda pendiente
    // con indicador visible. Antes subian en lote: un solo
    // error dejaba TODOS los pedidos nuevos sin llegar a la
    // nube, y la TV nunca los veia.
    // Estado en la nube manda sobre copias viejas (30):
    // un aparato que toco el pedido (reparto, enlace de
    // ticket, edicion) lo deja pendiente con marca nueva
    // aunque su estado sea viejo; al subir pisaba el
    // LISTO/CANCELADO de la nube y el pedido se
    // desmarcaba o resucitaba. Antes de subir se pregunta
    // el estado en la nube y nunca se regresa un estado:
    // LISTO no vuelve a PENDIENTE (la app no tiene ese
    // boton) y CANCELADO no resucita salvo reapertura
    // real, que revive su ticket con marca posterior a
    // la cancelacion.
    var pedidosPendientes = db.pedidoDao().pendientesSubir()
    try {
        val conUuid = pedidosPendientes.filter {
            it.uuid.isNotBlank()
        }.map { it.uuid }
        val nubePedido = mutableMapOf<String, Pair<String, Long>>()
        for (lote in conUuid.chunked(50)) {
            val lista = lote.joinToString(",")
            val respuesta = JSONArray(
                peticion(
                    "$url/rest/v1/pedido" +
                        "?select=uuid,estado,actualizado_en" +
                        "&uuid=in.($lista)",
                    llave, "GET", null
                )
            )
            for (i in 0 until respuesta.length()) {
                val o = respuesta.getJSONObject(i)
                nubePedido[o.optString("uuid")] =
                    o.optString("estado") to fechaMillis(
                        o.optString("actualizado_en")
                    )
            }
        }
        if (nubePedido.isNotEmpty()) {
            pedidosPendientes = pedidosPendientes.mapNotNull { ped ->
                val nube = nubePedido[ped.uuid]
                    ?: return@mapNotNull ped
                val (estadoNube, marcaNube) = nube
                val rangoNube = rangoEstadoPedido(estadoNube)
                val rangoLocal = rangoEstadoPedido(ped.estado)
                when {
                    rangoNube > rangoLocal -> {
                        // La nube va mas adelante: se adopta su
                        // estado y se suben las ediciones locales
                        // con ese estado, nunca el menor. Sin
                        // comparar relojes.
                        val corregido = ped.copy(
                            estado = estadoNube,
                            actualizadoEn = maxOf(
                                ped.actualizadoEn, marcaNube
                            ),
                            pendienteSubir = true
                        )
                        db.pedidoDao().actualizar(corregido)
                        corregido
                    }
                    else -> ped
                }
            }
        }
    } catch (e: Exception) {
        // Fail-closed (31): si no se pudo preguntar el estado
        // en la nube, un pedido ya existente NO se sube a
        // ciegas (podria pisar un LISTO/CANCELADO con una
        // copia PENDIENTE). Queda pendiente y reintenta solo;
        // los nuevos sin uuid si suben. El motivo exacto se
        // guarda en cada pedido (41): antes este fallo era
        // el "pedidos (no se pudo subir)" sin nombre ni causa.
        for (retenido in pedidosPendientes.filter {
            it.uuid.isNotBlank()
        }) {
            try {
                db.pedidoDao().marcarErrorSync(
                    retenido.id,
                    "No se pudo consultar su estado en la " +
                        "nube antes de subir: " +
                        (e.message ?: "sin conexión").take(180)
                )
            } catch (e2: Exception) {
                // El aviso general igual lleva el error.
            }
        }
        pedidosPendientes = pedidosPendientes.filter {
            it.uuid.isBlank()
        }
        if (primerError == null) primerError = e
    }
    for (pedidoCrudo in pedidosPendientes) {
        // Fecha canonica antes de subir. Si se puede corregir
        // sin adivinar se corrige aqui mismo y sube; si no
        // (ej. "2026-24-20": no se sabe el mes) este pedido
        // queda pendiente con el error en su tarjeta y los
        // demas suben y bajan igual. Nunca se pierde ni se
        // mueve de dia a ciegas.
        val fechaCanonica = normalizarFechaPedido(
            pedidoCrudo.fechaRecogida
        )
        if (fechaCanonica == null) {
            db.pedidoDao().marcarErrorSync(
                pedidoCrudo.id,
                "Fecha inválida \"" + pedidoCrudo.fechaRecogida +
                    "\": toca Editar pedido y elige la fecha " +
                    "en el calendario. No se ha perdido."
            )
            if (primerError == null) primerError = Exception(
                "1 pedido con fecha inválida (" +
                    pedidoCrudo.cliente + "): corrígela en " +
                    "Pedidos > Próximos. Los demás sí " +
                    "sincronizaron."
            )
            continue
        }
        val pedido = if (fechaCanonica != pedidoCrudo.fechaRecogida) {
            val corregido = pedidoCrudo.copy(
                fechaRecogida = fechaCanonica, errorSync = ""
            )
            db.pedidoDao().actualizar(corregido)
            corregido
        } else pedidoCrudo
        try {
            val uuid = pedido.uuid.ifBlank {
                UUID.randomUUID().toString()
            }
            val origen = pedido.origenTablet.ifBlank { origenDefecto }
            val actualizado = if (pedido.actualizadoEn > 0)
                pedido.actualizadoEn else ahora
            val cuerpo = JSONArray().put(JSONObject().apply {
                put("uuid", uuid)
                put("cliente", pedido.cliente)
                put("telefono", pedido.telefono)
                put("fecha_recogida", fechaCanonica)
                put("hora_recogida", pedido.horaRecogida)
                put("estado", pedido.estado)
                put("total_centavos", pedido.totalCentavos)
                put("nota", pedido.nota)
                put("creado_por_nombre", pedido.creadoPorNombre)
                put(
                    "creado_en",
                    iso(if (pedido.creadoEn > 0) pedido.creadoEn else ahora)
                )
                put("origen_tablet", origen)
                put("actualizado_en", iso(actualizado))
                put("ticket_uuid", pedido.ticketUuid)
                put("asignado_usuario", pedido.asignadoUsuario)
                put("asignado_nombre", pedido.asignadoNombre)
            })
            // Columnas de enlace/reparto (41): se quitan de
            // una en una, no todas juntas. Antes, si faltaba
            // solo ticket_uuid, tambien se caia la asignacion
            // y el pedido quedaba pendiente para siempre sin
            // decir por que. Lo que se quite y traiga dato
            // deja el pedido pendiente CON motivo accionable
            // (que SQL falta), nunca en silencio.
            var columnasQuitadas = emptyList<String>()
            var errorColumnas: Exception? = null
            val intentosColumnas = listOf(
                emptyList(),
                listOf("ticket_uuid"),
                listOf("asignado_usuario", "asignado_nombre"),
                listOf(
                    "ticket_uuid", "asignado_usuario",
                    "asignado_nombre"
                )
            )
            var subioPedido = false
            for (quitar in intentosColumnas) {
                val copia = JSONArray(cuerpo.toString())
                for (columna in quitar) {
                    copia.getJSONObject(0).remove(columna)
                }
                try {
                    subirLote(url, llave, "pedido", copia)
                    columnasQuitadas = quitar
                    subioPedido = true
                    break
                } catch (e: Exception) {
                    if (errorColumnas == null) errorColumnas = e
                    // Solo se sigue quitando columnas si el
                    // rechazo huele a columna faltante; otro
                    // error (red, permiso, dato) se reporta
                    // tal cual, sin disfrazarlo.
                    val m = (e.message ?: "").lowercase()
                    val esColumna = "pgrst204" in m ||
                        "could not find" in m ||
                        "column" in m
                    if (!esColumna) throw e
                }
            }
            if (!subioPedido) {
                throw errorColumnas
                    ?: Exception("no se pudo subir el pedido")
            }
            val faltaEnlace =
                "ticket_uuid" in columnasQuitadas &&
                    pedido.ticketUuid.isNotBlank()
            val faltaReparto =
                "asignado_usuario" in columnasQuitadas &&
                    pedido.asignadoUsuario.isNotBlank()
            if (faltaEnlace || faltaReparto) {
                // El pedido ya esta en la nube, pero su
                // enlace/responsable aun no: queda pendiente
                // para que suba solo en cuanto corran el SQL,
                // con el motivo escrito en su tarjeta/aviso.
                db.pedidoDao().fijarUuid(pedido.id, uuid, origen)
                db.pedidoDao().marcarErrorSync(
                    pedido.id,
                    "Pedido en la nube, pero falta correr " +
                        listOfNotNull(
                            if (faltaEnlace)
                                "supabase-pedidos-enlace.sql"
                            else null,
                            if (faltaReparto)
                                "supabase-reparto.sql"
                            else null
                        ).joinToString(" y ") +
                        " en Supabase para que suba " +
                        listOfNotNull(
                            if (faltaEnlace) "su ticket" else null,
                            if (faltaReparto)
                                "su responsable" else null
                        ).joinToString(" y ") + ". " +
                        (errorColumnas?.message ?: "").take(140)
                )
                if (primerError == null) {
                    primerError = Exception(
                        descripcionPedidoPendiente(
                            pedido.copy(
                                errorSync = "falta SQL de " +
                                    "enlace/reparto en Supabase"
                            )
                        )
                    )
                }
            } else {
                db.pedidoDao().marcarSubido(
                    pedido.id, uuid, origen, actualizado,
                    pedido.actualizadoEn
                )
            }
            subidos++
        } catch (e: Exception) {
            db.pedidoDao().marcarErrorSync(
                pedido.id,
                "No subió: " + (e.message ?: "sin conexión")
                    .take(180)
            )
            if (primerError == null) {
                primerError = Exception(
                    descripcionPedidoPendiente(
                        pedido.copy(
                            errorSync = (e.message
                                ?: "sin conexión").take(180)
                        )
                    )
                )
            }
        }
    }

    // Lineas, tambien una por una y solo de pedidos que ya
    // tienen uuid en la nube.
    val pedidosTocados = mutableSetOf<Long>()
    for (linea in db.pedidoDao().lineasPendientesSubir()) {
        try {
            val padre = db.pedidoDao().porId(linea.pedidoId) ?: continue
            if (normalizarFechaPedido(padre.fechaRecogida) == null) {
                continue
            }
            var pedidoUuid = padre.uuid
            if (pedidoUuid.isBlank()) {
                // El pedido no subio todavia: su linea espera
                // a la siguiente vuelta, no se inventa uuid
                // distinto al que subira el pedido.
                continue
            }
            val uuid = linea.uuid.ifBlank { UUID.randomUUID().toString() }
            val actualizado = if (linea.actualizadoEn > 0)
                linea.actualizadoEn else ahora
            val cuerpo = JSONArray().put(JSONObject().apply {
                put("uuid", uuid)
                put("pedido_uuid", pedidoUuid)
                put("nombre_producto", linea.nombreProducto)
                put("cantidad", linea.cantidad)
                put("unidad", linea.unidad)
                put(
                    "precio_unitario_centavos",
                    linea.precioUnitarioCentavos
                )
                put("subtotal_centavos", linea.subtotalCentavos)
                put("por_pesar", linea.porPesar)
                put("unidad_venta", linea.unidadVenta)
                put("cantidad_pedida", linea.cantidadPedida)
                put("unidad_pedida", linea.unidadPedida)
                put("actualizado_en", iso(actualizado))
            })
            try {
                subirLote(url, llave, "pedido_linea", cuerpo)
            } catch (e: Exception) {
                cuerpo.getJSONObject(0).remove("por_pesar")
                cuerpo.getJSONObject(0).remove("unidad_venta")
                cuerpo.getJSONObject(0).remove("cantidad_pedida")
                cuerpo.getJSONObject(0).remove("unidad_pedida")
                subirLote(url, llave, "pedido_linea", cuerpo)
            }
            db.pedidoDao().marcarLineaSubida(
                linea.id, uuid, actualizado, linea.actualizadoEn
            )
            pedidosTocados.add(padre.id)
            subidos++
        } catch (e: Exception) {
            // Linea rechazada (41): el pedido se marca
            // pendiente con el motivo exacto para que el
            // aviso lo nombre; los demas pedidos/líneas
            // igual subieron en esta vuelta.
            try {
                val padre = db.pedidoDao().porId(linea.pedidoId)
                if (padre != null) {
                    db.pedidoDao().actualizar(
                        padre.copy(
                            pendienteSubir = true,
                            errorSync = "Una línea (" +
                                linea.nombreProducto +
                                ") no subió: " +
                                (e.message ?: "sin conexión")
                                    .take(160)
                        )
                    )
                    if (primerError == null) {
                        primerError = Exception(
                            descripcionPedidoPendiente(
                                padre.copy(
                                    errorSync = "línea " +
                                        linea.nombreProducto +
                                        ": " +
                                        (e.message ?: "")
                                            .take(160)
                                )
                            )
                        )
                    }
                }
            } catch (e2: Exception) {
                if (primerError == null) primerError = e
            }
            if (primerError == null) primerError = e
        }
    }
    // Lineas viejas de pedidos editados: borrarlas de la nube
    // para que la TV no muestre productos que ya no van.
    // Requiere la politica de borrado del SQL de enlace; si
    // aun no se corre, se sigue sin atorar la subida.
    for (pedidoId in pedidosTocados) {
        try {
            val padre = db.pedidoDao().porId(pedidoId) ?: continue
            if (padre.uuid.isBlank()) continue
            val actuales = db.pedidoDao().lineasDePedido(pedidoId)
            if (actuales.isEmpty() ||
                actuales.any { it.uuid.isBlank() }
            ) continue
            val lista = actuales.joinToString(",") { it.uuid }
            peticion(
                "$url/rest/v1/pedido_linea" +
                    "?pedido_uuid=eq.${padre.uuid}" +
                    "&uuid=not.in.($lista)",
                llave, "DELETE", null, retornoMinimo = true
            )
        } catch (e: Exception) {
            // Sin politica de borrado todavia: no atorar.
        }
    }
    if (primerError != null) throw primerError
    return subidos
}

/*
 * Si el ticket enlazado a un pedido ya se cobro (aqui o en
 * otra tablet y bajo el estado), el pedido se marca
 * Entregado y sube ese cambio.
 */
private suspend fun reconciliarPedidosConTickets(db: AppDatabase) {
    val ahora = System.currentTimeMillis()
    val hoy = java.time.LocalDate.now().toString()
    // Rescate (29): un pedido de hoy/manana pagado completo
    // AL CAPTURARLO (cobro casi al mismo tiempo que su
    // creacion, p. ej. Karla/Raquel el 24 dic) se marco
    // ENTREGADO solo por ser de hoy y desaparecio de Hoy
    // sin entregarse. Vuelve a PENDIENTE ("Pagado · falta
    // entregar") y sube; entregarlo de verdad sigue siendo
    // Marcar listo -> Entregar, o cobrar en Ventas.
    for (pedido in db.pedidoDao().desdeFechaAhora(hoy)) {
        if (pedido.estado != EstadoPedido.ENTREGADO) continue
        val ticket = pedido.ticketUuid.takeIf { it.isNotBlank() }
            ?.let { db.ticketDao().porUuid(it) }
            ?: pedido.uuid.takeIf { it.isNotBlank() }
                ?.let { db.ticketDao().porPedidoUuid(it) }
            ?: continue
        val cobro = ticket.fechaHoraCobro ?: continue
        if (ticket.estado == EstadoTicket.COBRADO &&
            pedido.creadoEn > 0 &&
            cobro <= pedido.creadoEn + 5 * 60_000L &&
            // Solo el auto-entregado AL CAPTURAR (31): si el
            // paso a ENTREGADO fue mucho despues (marcar listo
            // y entregar de verdad), no se rescata. Sin esto,
            // un pagado por adelantado rebotaba en ciclo:
            // LISTO -> ENTREGADO -> rescate -> PENDIENTE.
            pedido.actualizadoEn <=
                maxOf(pedido.creadoEn, cobro) + 5 * 60_000L
        ) {
            db.pedidoDao().actualizar(
                pedido.copy(
                    estado = EstadoPedido.PENDIENTE,
                    ticketUuid = ticket.uuid,
                    actualizadoEn = ahora,
                    pendienteSubir = true
                )
            )
        }
    }
    // Activos de cualquier fecha: solo un pedido LISTO cuyo
    // ticket se cobro pasa a Entregado aqui. Pagado por
    // adelantado y aun PENDIENTE NO es entregado, aunque
    // la recogida sea hoy (29: desaparecia de la lista).
    for (pedido in db.pedidoDao().activosAhora()) {
        if (pedido.estado == EstadoPedido.ENTREGADO ||
            pedido.estado == EstadoPedido.CANCELADO
        ) continue
        val ticket = pedido.ticketUuid.takeIf { it.isNotBlank() }
            ?.let { db.ticketDao().porUuid(it) }
            ?: pedido.uuid.takeIf { it.isNotBlank() }
                ?.let { db.ticketDao().porPedidoUuid(it) }
            ?: continue
        val cobroTicket = ticket.fechaHoraCobro
        if (ticket.estado == EstadoTicket.COBRADO &&
            pedido.estado == EstadoPedido.LISTO &&
            // Solo entrega si se cobro DESPUES de marcar
            // listo (cobrar en Ventas). Pagado por adelantado
            // + Marcar listo = queda LISTO esperando entrega,
            // no ENTREGADO automatico (31, ciclo Viviana).
            (cobroTicket == null ||
                cobroTicket > pedido.actualizadoEn)
        ) {
            db.pedidoDao().actualizar(
                pedido.copy(
                    estado = EstadoPedido.ENTREGADO,
                    ticketUuid = ticket.uuid,
                    actualizadoEn = ahora,
                    pendienteSubir = true
                )
            )
        } else if (pedido.ticketUuid.isBlank() &&
            ticket.uuid.isNotBlank()
        ) {
            // Cobrado por adelantado (recogida futura y
            // aun no Listo): sigue activo como "Pagado ·
            // falta entregar", solo se cierra el enlace.
            db.pedidoDao().actualizar(
                pedido.copy(
                    ticketUuid = ticket.uuid,
                    actualizadoEn = ahora,
                    pendienteSubir = true
                )
            )
        } else if (pedido.ticketUuid.isBlank() &&
            ticket.uuid.isNotBlank()
        ) {
            db.pedidoDao().actualizar(
                pedido.copy(
                    ticketUuid = ticket.uuid,
                    actualizadoEn = ahora,
                    pendienteSubir = true
                )
            )
        }
    }
}

/*
 * PEDIDOS: bajada. Trae pedidos de ayer en adelante (los de
 * hoy/manana que muestra la pantalla y los que vera la TV),
 * con sus lineas. Empareja por uuid: nunca duplica. Lo local
 * sin subir y mas nuevo manda: no se pisa.
 */
private suspend fun bajarPedidos(
    db: AppDatabase, url: String, llave: String
): Int {
    val desde = LocalDate.now().minusDays(1).toString()
    val remotos = JSONArray(
        peticion(
            "$url/rest/v1/pedido?select=*" +
                "&fecha_recogida=gte.$desde" +
                "&order=fecha_recogida.asc,hora_recogida.asc&limit=500",
            llave, "GET", null
        )
    )
    // Un pedido activo de hace mas de un dia (anotado en
    // otra tablet) tambien baja: si no, en esta tablet no
    // existe y nadie lo produce. Va aparte y si esta
    // segunda consulta falla, la bajada normal sigue.
    try {
        val viejosActivos = JSONArray(
            peticion(
                "$url/rest/v1/pedido?select=*" +
                    "&fecha_recogida=lt.$desde" +
                    "&estado=in.(PENDIENTE,LISTO)" +
                    "&order=fecha_recogida.asc,hora_recogida.asc" +
                    "&limit=500",
                llave, "GET", null
            )
        )
        for (i in 0 until viejosActivos.length()) {
            remotos.put(viejosActivos.getJSONObject(i))
        }
    } catch (e: Exception) {
        // Queda como antes: solo desde ayer en adelante.
    }
    if (remotos.length() == 0) return 0
    val uuids = (0 until remotos.length())
        .map { remotos.getJSONObject(it).optString("uuid") }
        .filter { it.isNotBlank() }
    if (uuids.isEmpty()) return 0

    val lineasPorPedido = mutableMapOf<String, List<JSONObject>>()
    for (lote in uuids.chunked(50)) {
      try {
        val lista = lote.joinToString(",")
        val lineas = JSONArray(
            peticion(
                "$url/rest/v1/pedido_linea?select=*" +
                    "&pedido_uuid=in.($lista)",
                llave, "GET", null
            )
        )
        val agrupadas = mutableMapOf<String, MutableList<JSONObject>>()
        for (i in 0 until lineas.length()) {
            val o = lineas.getJSONObject(i)
            agrupadas.getOrPut(o.optString("pedido_uuid")) {
                mutableListOf()
            }.add(o)
        }
        lineasPorPedido.putAll(agrupadas)
      } catch (e: Exception) {
        // Sin lineas de este lote: los pedidos igual bajan.
      }
    }

    var alDia = 0
    for (i in 0 until remotos.length()) {
      try {
        val o = remotos.getJSONObject(i)
        val uuid = o.optString("uuid")
        if (uuid.isBlank()) continue
        val existente = db.pedidoDao().porUuid(uuid)
        val actualizadoRemoto = fechaMillis(o.optString("actualizado_en"))
        val estadoRemotoPrevio = o.optString(
            "estado", EstadoPedido.PENDIENTE
        )
        if (existente != null &&
            rangoEstadoPedido(existente.estado) >
                rangoEstadoPedido(estadoRemotoPrevio)
        ) {
            // Local va mas adelante (31): el remoto menor no
            // lo regresa aunque traiga marca de reloj mayor.
            // Se re-sella pendiente para que la nube converja.
            if (!existente.pendienteSubir) {
                db.pedidoDao().actualizar(
                    existente.copy(pendienteSubir = true)
                )
            }
            continue
        }
        if (existente != null &&
            rangoEstadoPedido(estadoRemotoPrevio) >
                rangoEstadoPedido(existente.estado) &&
            existente.pendienteSubir
        ) {
            // Remoto va mas adelante pero hay ediciones
            // locales sin subir: se adopta solo el estado
            // mayor y las ediciones suben con el, sin pisar
            // campos ni depender del reloj.
            db.pedidoDao().actualizar(
                existente.copy(
                    estado = estadoRemotoPrevio,
                    actualizadoEn = maxOf(
                        existente.actualizadoEn, actualizadoRemoto
                    ),
                    pendienteSubir = true
                )
            )
            continue
        }
        if (existente != null && existente.pendienteSubir &&
            existente.actualizadoEn >= actualizadoRemoto
        ) continue
        // Tumba (26): un CANCELADO local no lo revive un
        // activo de la nube (copia vieja re-subida por otra
        // tablet); se re-sella y vuelve a subir. Igual si
        // el ticket ligado ya esta ELIMINADO aqui y la baja
        // es mas nueva que el pedido remoto: el pedido
        // baja cancelado y pendiente, no activo (si no, la
        // reconciliacion le recreaba ticket cobrable).
        val estadoRemotoPedido = o.optString(
            "estado", EstadoPedido.PENDIENTE
        )
        val remotoActivo =
            estadoRemotoPedido == EstadoPedido.PENDIENTE ||
                estadoRemotoPedido == EstadoPedido.LISTO
        if (existente != null &&
            existente.estado == EstadoPedido.LISTO &&
            estadoRemotoPedido == EstadoPedido.PENDIENTE
        ) {
            // LISTO no se desmarca por una copia vieja
            // re-subida con marca nueva (30): se re-sella
            // y vuelve a ganar en la nube.
            db.pedidoDao().actualizar(
                existente.copy(
                    actualizadoEn = maxOf(
                        System.currentTimeMillis(),
                        actualizadoRemoto + 1
                    ),
                    pendienteSubir = true
                )
            )
            continue
        }
        if (remotoActivo && existente != null &&
            existente.estado == EstadoPedido.CANCELADO
        ) {
            db.pedidoDao().actualizar(
                existente.copy(
                    actualizadoEn = maxOf(
                        System.currentTimeMillis(),
                        actualizadoRemoto + 1
                    ),
                    pendienteSubir = true
                )
            )
            continue
        }
        val ticketLigado = db.ticketDao().porPedidoUuid(uuid)
        val bajaManda = remotoActivo &&
            ticketLigado != null &&
            ticketLigado.estado == EstadoTicket.ELIMINADO &&
            ticketLigado.actualizadoEn >= actualizadoRemoto
        val ahora = System.currentTimeMillis()
        val creadoRemoto = fechaMillis(o.optString("creado_en"))
        val pedido = Pedido(
            id = existente?.id ?: 0,
            cliente = o.optString("cliente"),
            telefono = o.optString("telefono"),
            fechaRecogida = o.optString("fecha_recogida"),
            horaRecogida = o.optString("hora_recogida"),
            estado = if (bajaManda) EstadoPedido.CANCELADO
                else o.optString("estado", EstadoPedido.PENDIENTE),
            totalCentavos = o.optLong("total_centavos"),
            nota = o.optString("nota"),
            creadoPorNombre = o.optString("creado_por_nombre"),
            creadoEn = if (creadoRemoto > 0) creadoRemoto
                else existente?.creadoEn ?: ahora,
            uuid = uuid,
            actualizadoEn = if (bajaManda) maxOf(
                System.currentTimeMillis(),
                actualizadoRemoto + 1
            ) else if (actualizadoRemoto > 0)
                actualizadoRemoto else ahora,
            pendienteSubir = bajaManda,
            origenTablet = o.optString("origen_tablet"),
            ticketUuid = o.optString("ticket_uuid")
                .ifBlank { existente?.ticketUuid ?: "" },
            asignadoUsuario = o.optString("asignado_usuario")
                .ifBlank {
                    if (existente?.pendienteSubir == true)
                        existente.asignadoUsuario else ""
                },
            asignadoNombre = o.optString("asignado_nombre")
                .ifBlank {
                    if (existente?.pendienteSubir == true)
                        existente.asignadoNombre else ""
                }
        )
        val pedidoId = if (existente == null) {
            db.pedidoDao().insertar(pedido)
        } else {
            db.pedidoDao().actualizar(pedido)
            pedido.id
        }
        val lineasRemotas = lineasPorPedido[uuid].orEmpty()
        if (lineasRemotas.isNotEmpty()) {
            val lineasLocales = db.pedidoDao().lineasDePedido(pedidoId)
            val uuidsLocales = lineasLocales.map { it.uuid }.toSet()
            val uuidsRemotos = lineasRemotas
                .map { it.optString("uuid") }.toSet()
            if (uuidsLocales != uuidsRemotos &&
                lineasLocales.none { it.pendienteSubir }
            ) {
                db.pedidoDao().borrarLineasDe(pedidoId)
                db.pedidoDao().insertarLineas(
                    lineasRemotas.map { l ->
                        PedidoLinea(
                            pedidoId = pedidoId,
                            nombreProducto = l.optString("nombre_producto"),
                            cantidad = l.optDouble("cantidad"),
                            unidad = l.optString("unidad", Unidad.KG),
                            precioUnitarioCentavos =
                                l.optLong("precio_unitario_centavos"),
                            subtotalCentavos = l.optLong("subtotal_centavos"),
                            porPesar =
                                l.optBoolean("por_pesar", false),
                            unidadVenta = l.optString("unidad_venta"),
                            cantidadPedida =
                                l.optDouble("cantidad_pedida", 0.0),
                            unidadPedida =
                                l.optString("unidad_pedida"),
                            uuid = l.optString("uuid"),
                            actualizadoEn = fechaMillis(
                                l.optString("actualizado_en")
                            ),
                            pendienteSubir = false
                        )
                    }
                )
            }
        }
        alDia++
      } catch (e: Exception) {
        // Un registro remoto raro no esconde los demas.
      }
    }
    return alDia
}

// ---------- Eventos Muse (compilacion 11) ----------

/*
 * Sube los eventos locales y baja los de las demas cajas
 * (70 dias), upsert/empareje por uuid: nunca duplica. Sin
 * datos personales. Si la tabla aun no existe (SQL sin
 * correr) lanza y quien llama lo trata suave.
 */
private suspend fun sincronizarEventosMuse(
    db: AppDatabase, url: String, llave: String,
    config: Configuracion
): Int {
    val ahora = System.currentTimeMillis()
    val origenDefecto = config.nombreCaja.trim().ifBlank {
        if (config.esTabletAdmin) "Admin" else "Caja sin nombre"
    }
    var alDia = 0
    val pendientes = db.eventoMuseDao().pendientesSubir()
    if (pendientes.isNotEmpty()) {
        val cuerpo = JSONArray()
        val sellados = pendientes.map { e ->
            val uuid = e.uuid.ifBlank {
                UUID.randomUUID().toString()
            }
            val origen = e.origenTablet.ifBlank { origenDefecto }
            val actualizado = if (e.actualizadoEn > 0)
                e.actualizadoEn else ahora
            cuerpo.put(JSONObject().apply {
                put("uuid", uuid)
                put("tipo", e.tipo)
                put("fecha_hora", iso(e.fechaHora))
                put("fecha_dia", e.fechaDia)
                put("detalle", e.detalle)
                put("valor_centavos", e.valorCentavos)
                put("cantidad", e.cantidad)
                put("usuario_nombre", e.usuarioNombre)
                put("origen_tablet", origen)
                put("caja_uuid", e.cajaUuid)
                put("actualizado_en", iso(actualizado))
            })
            Triple(e, uuid, origen) to actualizado
        }
        subirLote(url, llave, "evento_muse", cuerpo)
        sellados.forEach { (datos, actualizado) ->
            val (e, uuid, origen) = datos
            db.eventoMuseDao().marcarSubido(
                e.id, uuid, origen, actualizado, e.actualizadoEn
            )
        }
        alDia += pendientes.size
    }
    val desde70 = LocalDate.now().minusDays(70).toString()
    val remotos = JSONArray(
        peticion(
            "$url/rest/v1/evento_muse?select=*" +
                "&fecha_dia=gte.$desde70" +
                "&order=fecha_hora.asc&limit=5000",
            llave, "GET", null
        )
    )
    for (i in 0 until remotos.length()) {
        val o = remotos.getJSONObject(i)
        val uuid = o.optString("uuid")
        if (uuid.isBlank()) continue
        if (db.eventoMuseDao().porUuid(uuid) != null) continue
        val fecha = fechaMillis(o.optString("fecha_hora"))
        db.eventoMuseDao().insertar(
            EventoMuse(
                tipo = o.optString("tipo"),
                fechaHora = if (fecha > 0) fecha else ahora,
                fechaDia = o.optString("fecha_dia"),
                detalle = o.optString("detalle"),
                valorCentavos = o.optLong("valor_centavos"),
                cantidad = o.optInt("cantidad", 1),
                usuarioNombre = o.optString("usuario_nombre"),
                uuid = uuid,
                actualizadoEn = fechaMillis(
                    o.optString("actualizado_en")
                ),
                pendienteSubir = false,
                origenTablet = o.optString("origen_tablet"),
                cajaUuid = o.optString("caja_uuid"),
                remoto = true
            )
        )
        alDia++
    }
    return alDia
}

// ---------- Actividades y encuesta (compilacion 12) ----------

/*
 * Tareas del checklist y encuesta de aptitudes entre
 * aparatos: upsert/empareje por uuid, el cambio mas
 * reciente gana y lo local pendiente mas nuevo no se pisa.
 * Requiere supabase-compilacion12.sql; sin correrlo lanza
 * y quien llama lo trata suave (queda pendiente, offline
 * el checklist funciona igual con lo local).
 */
private suspend fun sincronizarActividades(
    db: AppDatabase, url: String, llave: String,
    config: Configuracion
): Int {
    val ahora = System.currentTimeMillis()
    val origenDefecto = config.nombreCaja.trim().ifBlank {
        if (config.esTabletAdmin) "Admin" else "Caja sin nombre"
    }
    var alDia = 0
    // --- Subir tareas pendientes ---
    val tareas = db.tareaActividadDao().pendientesSubir()
    if (tareas.isNotEmpty()) {
        val cuerpo = JSONArray()
        val selladas = tareas.map { tarea ->
            val uuid = tarea.uuid.ifBlank {
                UUID.randomUUID().toString()
            }
            val origen = tarea.origenTablet.ifBlank { origenDefecto }
            val actualizado = if (tarea.actualizadoEn > 0)
                tarea.actualizadoEn else ahora
            cuerpo.put(JSONObject().apply {
                put("uuid", uuid)
                put("titulo", tarea.titulo)
                put("detalle", tarea.detalle)
                put("fecha_dia", tarea.fechaDia)
                put("hora_bloque", tarea.horaBloque)
                put("momento", tarea.momento)
                put("asignado_usuario", tarea.asignadoUsuario)
                put("asignado_nombre", tarea.asignadoNombre)
                put("creado_por_nombre", tarea.creadoPorNombre)
                put("estado", tarea.estado)
                put(
                    "marcada_en",
                    if (tarea.marcadaEn > 0) iso(tarea.marcadaEn)
                    else JSONObject.NULL
                )
                put("serie_uuid", tarea.serieUuid)
                put("activo", tarea.activo)
                put("origen_tablet", origen)
                put("actualizado_en", iso(actualizado))
            })
            Triple(tarea, uuid, origen) to actualizado
        }
        try {
            subirLote(url, llave, "tarea_actividad", cuerpo)
        } catch (e: Exception) {
            // Sin supabase-compilacion14.sql la columna
            // momento no existe: reintentar sin ella para
            // que las tareas sigan subiendo igual.
            for (i in 0 until cuerpo.length()) {
                cuerpo.getJSONObject(i).remove("momento")
            }
            subirLote(url, llave, "tarea_actividad", cuerpo)
        }
        selladas.forEach { (datos, actualizado) ->
            val (tarea, uuid, origen) = datos
            db.tareaActividadDao().marcarSubida(
                tarea.id, uuid, origen, actualizado,
                tarea.actualizadoEn
            )
        }
        alDia += tareas.size
    }
    // --- Bajar tareas (ayer en adelante, 30 dias) ---
    val desde = LocalDate.now().minusDays(1).toString()
    val remotas = JSONArray(
        peticion(
            "$url/rest/v1/tarea_actividad?select=*" +
                "&fecha_dia=gte.$desde" +
                "&order=fecha_dia.asc,hora_bloque.asc&limit=5000",
            llave, "GET", null
        )
    )
    for (i in 0 until remotas.length()) {
        try {
            val o = remotas.getJSONObject(i)
            val uuid = o.optString("uuid")
            if (uuid.isBlank()) continue
            val actualizadoRemoto = fechaMillis(
                o.optString("actualizado_en")
            )
            val local = db.tareaActividadDao().porUuid(uuid)
            if (local != null &&
                (local.actualizadoEn >= actualizadoRemoto ||
                    (local.pendienteSubir &&
                        local.actualizadoEn > actualizadoRemoto))
            ) continue
            val remota = TareaActividad(
                id = local?.id ?: 0,
                titulo = o.optString("titulo"),
                detalle = o.optString("detalle"),
                fechaDia = o.optString("fecha_dia"),
                horaBloque = o.optString("hora_bloque"),
                momento = o.optString("momento")
                    .ifBlank { MomentoTarea.HORA },
                asignadoUsuario = o.optString("asignado_usuario"),
                asignadoNombre = o.optString("asignado_nombre"),
                creadoPorNombre = o.optString("creado_por_nombre"),
                estado = o.optString("estado")
                    .ifBlank { EstadoTarea.PENDIENTE },
                marcadaEn = fechaMillis(o.optString("marcada_en")),
                serieUuid = o.optString("serie_uuid"),
                activo = o.optBoolean("activo", true),
                uuid = uuid,
                actualizadoEn = actualizadoRemoto,
                pendienteSubir = false,
                origenTablet = o.optString("origen_tablet")
            )
            if (local == null) {
                db.tareaActividadDao().insertar(remota)
            } else {
                db.tareaActividadDao().actualizar(remota)
            }
            alDia++
        } catch (e: Exception) {
            // Una tarea remota rara no esconde las demas.
        }
    }
    // --- Subir encuestas pendientes ---
    val encuestas = db.encuestaAptitudDao().pendientesSubir()
    if (encuestas.isNotEmpty()) {
        val cuerpo = JSONArray()
        val selladas = encuestas.map { enc ->
            val uuid = enc.uuid.ifBlank {
                UUID.randomUUID().toString()
            }
            val origen = enc.origenTablet.ifBlank { origenDefecto }
            val actualizado = if (enc.actualizadoEn > 0)
                enc.actualizadoEn else ahora
            cuerpo.put(JSONObject().apply {
                put("uuid", uuid)
                put("usuario", enc.usuario)
                put("nombre", enc.nombre)
                put("atender", enc.atender)
                put("cobrar", enc.cobrar)
                put("pedidos", enc.pedidos)
                put("entregar", enc.entregar)
                put("despachar", enc.despachar)
                put("presion", enc.presion)
                put("limpieza", enc.limpieza)
                put("pozole", enc.pozole)
                put("nota", enc.nota)
                put(
                    "respondida_en",
                    if (enc.respondidaEn > 0) iso(enc.respondidaEn)
                    else JSONObject.NULL
                )
                put("origen_tablet", origen)
                put("actualizado_en", iso(actualizado))
            })
            Triple(enc, uuid, origen) to actualizado
        }
        subirLote(url, llave, "encuesta_aptitud", cuerpo)
        selladas.forEach { (datos, actualizado) ->
            val (enc, uuid, origen) = datos
            db.encuestaAptitudDao().marcarSubida(
                enc.id, uuid, origen, actualizado,
                enc.actualizadoEn
            )
        }
        alDia += encuestas.size
    }
    // --- Bajar encuestas (una por usuario, la mas nueva) ---
    val remotasEnc = JSONArray(
        peticion(
            "$url/rest/v1/encuesta_aptitud?select=*" +
                "&order=actualizado_en.asc&limit=1000",
            llave, "GET", null
        )
    )
    for (i in 0 until remotasEnc.length()) {
        try {
            val o = remotasEnc.getJSONObject(i)
            val uuid = o.optString("uuid")
            val usuario = o.optString("usuario")
            if (uuid.isBlank() || usuario.isBlank()) continue
            val actualizadoRemoto = fechaMillis(
                o.optString("actualizado_en")
            )
            val local = db.encuestaAptitudDao().porUuid(uuid)
                ?: db.encuestaAptitudDao().porUsuario(usuario)
            if (local != null &&
                local.actualizadoEn >= actualizadoRemoto
            ) continue
            val remota = EncuestaAptitud(
                id = local?.id ?: 0,
                usuario = usuario,
                nombre = o.optString("nombre"),
                atender = o.optInt("atender", 3).coerceIn(1, 5),
                cobrar = o.optInt("cobrar", 3).coerceIn(1, 5),
                pedidos = o.optInt("pedidos", 3).coerceIn(1, 5),
                entregar = o.optInt("entregar", 3).coerceIn(1, 5),
                despachar = o.optInt("despachar", 3).coerceIn(1, 5),
                presion = o.optInt("presion", 3).coerceIn(1, 5),
                limpieza = o.optInt("limpieza", 3).coerceIn(1, 5),
                pozole = o.optInt("pozole", 3).coerceIn(1, 5),
                nota = o.optString("nota"),
                respondidaEn = fechaMillis(
                    o.optString("respondida_en")
                ),
                uuid = local?.uuid?.ifBlank { uuid } ?: uuid,
                actualizadoEn = actualizadoRemoto,
                pendienteSubir = false,
                origenTablet = o.optString("origen_tablet")
            )
            if (local == null) {
                db.encuestaAptitudDao().insertar(remota)
            } else {
                db.encuestaAptitudDao().actualizar(remota)
            }
            alDia++
        } catch (e: Exception) {
            // Una encuesta remota rara no esconde las demas.
        }
    }
    return alDia
}

// ---------- Garzita global (compilacion 35) ----------

/*
 * Lo que Garzita aprende (frases, alias y temas mas
 * preguntados) es GLOBAL: una sola Garzita para todos los
 * aparatos, no una copia por tablet. Vive en
 * SharedPreferences ("garzita") como cache local y se
 * sincroniza con la tabla garzita_aprendido de Supabase
 * (supabase-compilacion35.sql); sin correr el SQL o sin
 * red, sigue respondiendo con lo local y lo pendiente
 * sube solo despues.
 *
 * Identidad = clave normalizada (la pregunta, o
 * "alias:<apodo>"). Si dos aparatos ensenan la misma
 * clave, gana el cambio mas reciente (actualizado_en);
 * empate exacto se resuelve igual en todos comparando la
 * respuesta. "olvida: pregunta" viaja como activo=false
 * (tumba): nunca resucita por una copia vieja.
 * Los temas se cuentan por aparato
 * (clave "tema:<dispositivo>:<tema>") y se suman al
 * ordenar sugerencias: re-sincronizar nunca duplica.
 */

private const val SEP_GARZITA = "\u001F"

private fun prefsGarzita(contexto: Context) =
    contexto.getSharedPreferences("garzita", Context.MODE_PRIVATE)

private fun dispositivoGarzita(contexto: Context): String {
    val prefs = prefsGarzita(contexto)
    var id = prefs.getString("dispositivo_id", "") ?: ""
    if (id.isBlank()) {
        id = UUID.randomUUID().toString()
        prefs.edit().putString("dispositivo_id", id).apply()
    }
    return id
}

/* Ensenar (activo=true) u olvidar (activo=false) una
 * frase/alias: queda local al instante y pendiente de
 * subir; quien llama programa la sincronizacion. */

/* Configuracion GLOBAL entre tablets (38): frecuentes y
 * orden de categorias. Viaja por el mismo canal ya
 * aceptado de garzita_aprendido (clave "config:<nombre>"),
 * sin SQL nuevo y sin datos de clientes/ventas: solo
 * nombres de categoria y uuids de producto. Gana el
 * cambio mas reciente; una lista nueva reemplaza entera
 * a la vieja, asi un frecuente quitado no resucita. */
fun guardarConfigGlobal(
    contexto: Context, nombre: String, valor: String
) {
    garzitaGuardarFrase(contexto, "config:" + nombre, valor, true)
}

/* Valor y marca de tiempo de una config global ya
 * bajada (o puesta en esta tablet), o null si no hay. */
fun leerConfigGlobal(
    contexto: Context, nombre: String
): Pair<String, Long>? {
    val prefs = prefsGarzita(contexto)
    val clave = "config:" + nombre
    val valor = (prefs.getStringSet("frases", emptySet())
        ?: emptySet()).firstOrNull {
        it.substringBefore(SEP_GARZITA) == clave
    }?.substringAfter(SEP_GARZITA) ?: return null
    val ts = (prefs.getStringSet("frases_meta", emptySet())
        ?: emptySet()).firstOrNull {
        it.substringBefore(SEP_GARZITA) == clave
    }?.split(SEP_GARZITA)?.getOrNull(1)?.toLongOrNull() ?: 0L
    return valor to ts
}

fun garzitaGuardarFrase(
    contexto: Context, clave: String, respuesta: String,
    activo: Boolean = true
) {
    val prefs = prefsGarzita(contexto)
    val frases = (prefs.getStringSet("frases", emptySet())
        ?: emptySet()).toMutableSet()
    frases.removeAll { it.substringBefore(SEP_GARZITA) == clave }
    if (activo) frases.add(clave + SEP_GARZITA + respuesta)
    val meta = (prefs.getStringSet("frases_meta", emptySet())
        ?: emptySet()).toMutableSet()
    meta.removeAll { it.substringBefore(SEP_GARZITA) == clave }
    meta.add(
        clave + SEP_GARZITA + System.currentTimeMillis() +
            SEP_GARZITA + (if (activo) "1" else "0") +
            SEP_GARZITA + "1"
    )
    prefs.edit()
        .putStringSet("frases", frases)
        .putStringSet("frases_meta", meta)
        .apply()
}

/* Conteo global de un tema: lo de este aparato mas lo
 * que bajaron los demas. */
fun garzitaConteoTema(contexto: Context, tema: String): Int {
    val prefs = prefsGarzita(contexto)
    val propio = dispositivoGarzita(contexto)
    var total = prefs.getInt("tema_" + tema, 0)
    for (linea in prefs.getStringSet("temas_remotos", emptySet())
        ?: emptySet()) {
        val p = linea.split(SEP_GARZITA)
        if (p.size == 3 && p[0] != propio && p[1] == tema) {
            total += p[2].toIntOrNull() ?: 0
        }
    }
    return total
}

private data class MetaGarzita(
    val actualizadoEn: Long, val activo: Boolean,
    val pendiente: Boolean
)


/* Guarda el resultado de la sync reaplicando lo que gano
 * la nube sobre las preferencias FRESCAS: si alguien le
 * enseno algo a Garzita mientras sincronizaba, no se
 * pierde. subidas = claves que subieron con su marca. */
private fun guardarGarzitaTrasSync(
    contexto: Context,
    cambiosRemotos: List<Triple<String, String, Boolean>>,
    metaRemota: Map<String, MetaGarzita>,
    subidas: Map<String, Long>,
    temasRemotos: Set<String>
) {
    val prefs = prefsGarzita(contexto)
    val frases = (prefs.getStringSet("frases", emptySet())
        ?: emptySet()).toMutableSet()
    val meta = mutableMapOf<String, MetaGarzita>()
    for (linea in prefs.getStringSet("frases_meta", emptySet())
        ?: emptySet()) {
        val p = linea.split(SEP_GARZITA)
        if (p.size == 4) {
            meta[p[0]] = MetaGarzita(
                p[1].toLongOrNull() ?: 0L, p[2] == "1", p[3] == "1"
            )
        }
    }
    for ((clave, respuesta, activo) in cambiosRemotos) {
        val fresca = meta[clave]
        val remota = metaRemota[clave] ?: continue
        if (fresca != null &&
            fresca.actualizadoEn > remota.actualizadoEn
        ) continue
        frases.removeAll { it.substringBefore(SEP_GARZITA) == clave }
        if (activo) frases.add(clave + SEP_GARZITA + respuesta)
        meta[clave] = remota
    }
    for ((clave, ts) in subidas) {
        val m = meta[clave]
        when {
            m == null -> meta[clave] = MetaGarzita(ts, true, false)
            m.actualizadoEn == ts ->
                meta[clave] = m.copy(pendiente = false)
            // Marca distinta: ensenaron otra cosa encima,
            // queda pendiente para la siguiente vuelta.
        }
    }
    prefs.edit()
        .putStringSet("frases", frases)
        .putStringSet(
            "frases_meta",
            meta.map { (clave, m) ->
                clave + SEP_GARZITA + m.actualizadoEn +
                    SEP_GARZITA + (if (m.activo) "1" else "0") +
                    SEP_GARZITA + (if (m.pendiente) "1" else "0")
            }.toSet()
        )
        .putStringSet("temas_remotos", temasRemotos)
        .apply()
}

private fun sincronizarGarzita(
    url: String, llave: String, config: Configuracion
) {
    val contexto = contextoApp ?: return
    val prefs = prefsGarzita(contexto)
    val dispositivo = dispositivoGarzita(contexto)
    val origen = config.nombreCaja.trim().ifBlank {
        if (config.esTabletAdmin) "Admin" else "Caja sin nombre"
    }
    // --- Bajar primero: lo mas reciente manda ---
    val remotos = JSONArray(
        peticion(
            "$url/rest/v1/garzita_aprendido?select=*" +
                "&order=actualizado_en.asc&limit=5000",
            llave, "GET", null
        )
    )
    val frases = (prefs.getStringSet("frases", emptySet())
        ?: emptySet()).toMutableSet()
    val meta = mutableMapOf<String, MetaGarzita>()
    for (linea in prefs.getStringSet("frases_meta", emptySet())
        ?: emptySet()) {
        val p = linea.split(SEP_GARZITA)
        if (p.size == 4) {
            meta[p[0]] = MetaGarzita(
                p[1].toLongOrNull() ?: 0L, p[2] == "1", p[3] == "1"
            )
        }
    }
    // Frases de la 34 sin meta: nacieron locales, marca 0.
    // Si la nube ya tiene esa clave, la nube gana; si no,
    // suben en esta vuelta con marca de ahora.
    for (linea in frases) {
        val clave = linea.substringBefore(SEP_GARZITA)
        if (clave !in meta) {
            meta[clave] = MetaGarzita(0L, true, true)
        }
    }
    val temasRemotos = mutableSetOf<String>()
    // Cambios que gano la nube, para reaplicarlos sobre la
    // copia fresca al guardar (ensenar durante la sync no
    // se pierde pisado por la foto vieja).
    val cambiosRemotos = mutableListOf<Triple<String, String, Boolean>>()
    val metaRemota = mutableMapOf<String, MetaGarzita>()
    val remotoPorClave = mutableMapOf<String, JSONObject>()
    for (i in 0 until remotos.length()) {
        val o = remotos.getJSONObject(i)
        val clave = o.optString("clave")
        if (clave.isBlank()) continue
        remotoPorClave[clave] = o
        if (o.optString("tipo") == "tema") {
            val disp = o.optString("dispositivo")
            val tema = clave.substringAfterLast(":")
            if (disp.isNotBlank() && disp != dispositivo) {
                temasRemotos.add(
                    disp + SEP_GARZITA + tema + SEP_GARZITA +
                        o.optInt("conteo", 0)
                )
            }
            continue
        }
        val tsRemoto = fechaMillis(o.optString("actualizado_en"))
        val local = meta[clave]
        val respuestaRemota = o.optString("respuesta")
        val respuestaLocal = frases.firstOrNull {
            it.substringBefore(SEP_GARZITA) == clave
        }?.substringAfter(SEP_GARZITA, "") ?: ""
        val ganaRemoto = local == null ||
            tsRemoto > local.actualizadoEn ||
            (tsRemoto == local.actualizadoEn &&
                respuestaRemota >= respuestaLocal)
        if (ganaRemoto) {
            val activo = o.optBoolean("activo", true)
            frases.removeAll {
                it.substringBefore(SEP_GARZITA) == clave
            }
            if (activo) {
                frases.add(clave + SEP_GARZITA + respuestaRemota)
            }
            meta[clave] = MetaGarzita(tsRemoto, activo, false)
            cambiosRemotos.add(Triple(clave, respuestaRemota, activo))
            metaRemota[clave] = MetaGarzita(tsRemoto, activo, false)
        }
    }
    // --- Subir lo pendiente que gana + temas propios ---
    val ahora = System.currentTimeMillis()
    val cuerpo = JSONArray()
    val subidas = mutableMapOf<String, Long>()
    for ((clave, m) in meta) {
        if (!m.pendiente) continue
        val ts = if (m.actualizadoEn > 0) m.actualizadoEn else ahora
        val respuesta = frases.firstOrNull {
            it.substringBefore(SEP_GARZITA) == clave
        }?.substringAfter(SEP_GARZITA, "") ?: ""
        cuerpo.put(JSONObject().apply {
            put("clave", clave)
            put(
                "tipo",
                if (clave.startsWith("alias:")) "alias" else "frase"
            )
            put("respuesta", respuesta)
            put("conteo", 0)
            put("dispositivo", dispositivo)
            put("origen_tablet", origen)
            put("activo", m.activo)
            put("actualizado_en", iso(ts))
        })
        subidas[clave] = ts
    }
    for (tema in listOf("precios", "pedidos", "porcobrar")) {
        val conteo = prefs.getInt("tema_" + tema, 0)
        if (conteo <= 0) continue
        cuerpo.put(JSONObject().apply {
            put("clave", "tema:$dispositivo:$tema")
            put("tipo", "tema")
            put("respuesta", "")
            put("conteo", conteo)
            put("dispositivo", dispositivo)
            put("origen_tablet", origen)
            put("activo", true)
            put("actualizado_en", iso(ahora))
        })
    }
    if (cuerpo.length() > 0) {
        peticion(
            "$url/rest/v1/garzita_aprendido?on_conflict=clave",
            llave, "POST", cuerpo.toString(), upsert = true
        )
        guardarGarzitaTrasSync(
            contexto, cambiosRemotos, metaRemota,
            subidas, temasRemotos
        )
    } else {
        guardarGarzitaTrasSync(
            contexto, cambiosRemotos, metaRemota,
            emptyMap(), temasRemotos
        )
    }
}

private suspend fun contarPendientesVentas(db: AppDatabase): Int =
    db.ticketDao().contarPendientesSubir() +
        db.ticketDetalleDao().contarPendientesSubir() +
        db.pagoTicketDao().contarPendientesSubir() +
        db.devolucionDao().contarPendientesSubir() +
        db.movimientoCajaDao().contarPendientesSubir() +
        db.cierreDiaDao().contarPendientesSubir() +
        db.eventoMuseDao().contarPendientesSubir()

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
        // Supabase devuelve timestamptz como
        // "2026-12-24T13:00:00+00:00", que Instant.parse NO
        // acepta: devolvia 0 y toda comparacion de marcas
        // (bajada, tumbas, lo local mas nuevo manda) quedaba
        // ciega. OffsetDateTime si lo lee (28).
        try {
            OffsetDateTime.parse(texto).toInstant()
                .toEpochMilli()
        } catch (e2: Exception) {
            0L
        }
    }
