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
    val mensaje: String = ""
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
                            mensaje = "Sin conexión: el cambio se " +
                                "subirá solo al volver internet."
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
                    mensaje = "Sincronizando catálogo…"
                )
                if (config.esTabletAdmin) subirCatalogo(db, url, llave)
                val bajados = bajarCatalogo(db, url, llave, config.esTabletAdmin)

                val ahora = System.currentTimeMillis()
                db.configuracionDao().actualizar(
                    config.copy(ultimaSincronizacion = ahora)
                )
                _estadoSync.value = EstadoSincronizacion(
                    tipo = TipoEstadoSync.SINCRONIZADO,
                    ultima = ahora,
                    mensaje = "Catálogo al día."
                )
                ResultadoSync(
                    true,
                    if (config.esTabletAdmin)
                        "Catálogo subido y confirmado: " +
                            "$bajados productos en la nube."
                    else
                        "Catálogo actualizado: $bajados productos."
                )
            } catch (e: Exception) {
                _estadoSync.value = _estadoSync.value.copy(
                    tipo = if (subidaPendiente)
                        TipoEstadoSync.PENDIENTE
                    else TipoEstadoSync.SIN_CONEXION,
                    mensaje = "Sin conexión; se vende con el " +
                        "catálogo local y se reintenta solo."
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
            })
        }
        peticion(
            "$url/rest/v1/productos?on_conflict=uuid",
            llave, "POST", cuerpo.toString(), upsert = true
        )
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
            actualizadoEn = fechaMillis(o.optString("actualizado_en"))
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

// ---------- HTTP ----------

private fun peticion(
    direccion: String,
    llave: String,
    metodo: String,
    cuerpo: String?,
    upsert: Boolean = false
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
