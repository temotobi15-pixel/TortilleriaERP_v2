package com.garza.tortilleriaerp.data

import kotlinx.coroutines.Dispatchers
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
 */

data class ResultadoSync(val ok: Boolean, val mensaje: String)

suspend fun sincronizarCatalogo(db: AppDatabase): ResultadoSync =
    withContext(Dispatchers.IO) {
        try {
            val config = db.configuracionDao().obtener()
                ?: return@withContext ResultadoSync(
                    false, "Falta la configuración de la app."
                )
            val url = config.supabaseUrl.trim().trimEnd('/')
            val llave = config.supabaseAnonKey.trim()
            if (url.isBlank() || llave.isBlank()) {
                return@withContext ResultadoSync(
                    false,
                    "Falta pegar la llave de Supabase en " +
                        "Inicio > Sincronización."
                )
            }

            if (config.esTabletAdmin) subirCatalogo(db, url, llave)
            val bajados = bajarCatalogo(db, url, llave)

            db.configuracionDao().actualizar(
                config.copy(
                    ultimaSincronizacion = System.currentTimeMillis()
                )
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
            ResultadoSync(
                false,
                "No se pudo sincronizar (${e.message ?: "sin conexión"}). " +
                    "La app sigue vendiendo con el catálogo local."
            )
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
    db: AppDatabase, url: String, llave: String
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
    // (no se borran). Las base Tortilla/Masa/Fritura no viven
    // en esta tabla y no se tocan.
    db.categoriaDao().todasAhora().forEach { local ->
        if (local.activo && local.uuid !in uuidsCats) {
            db.categoriaDao().guardar(local.copy(activo = false))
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
    db.productoDao().todosAhora().forEach { local ->
        if (local.activo && local.uuid !in uuidsProds) {
            db.productoDao().actualizar(local.copy(activo = false))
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
