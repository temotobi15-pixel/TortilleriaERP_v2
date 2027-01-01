package com.garza.tortilleriaerp.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.ColorCategoria
import com.garza.tortilleriaerp.data.TipoEventoMuse
import com.garza.tortilleriaerp.data.registrarEventoMuse
import com.garza.tortilleriaerp.data.Producto
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Imagen de producto por URL (2026-12-18).
 *
 * El CSV de Loyverse no trae imágenes, así que cada producto
 * puede guardar una URL pública (imagenUrl, sincronizada por
 * Supabase). Aquí se descarga con HttpURLConnection, sin
 * librerías nuevas, y se guarda en dos cachés:
 *  - memoria (LruCache): lo ya visto no se vuelve a decodificar
 *    al desplazar la cuadrícula de Ventas;
 *  - disco (cacheDir/imagenes-productos): sin internet se sigue
 *    viendo la última imagen descargada en esa tablet.
 * Si no hay URL, la descarga falla o no hay red ni caché, se
 * muestra el cuadro de siempre: inicial del producto sobre el
 * color de su categoría. Vender nunca espera a la red: la
 * imagen llega cuando llega y el botón ya funciona.
 *
 * Orden de preferencia: imagenUrl (compartida entre tablets) y
 * si esa falla, la foto local fotoRuta de esta tablet.
 */

// Tope de descarga: una foto de producto no necesita más; si el
// servidor manda algo enorme se descarta y queda el placeholder.
private const val MAX_BYTES_IMAGEN = 5 * 1024 * 1024

// Lado máximo al decodificar: en pantalla se ve a 48-72 dp, con
// 512 px sobra y no se llena la memoria con fotos gigantes.
private const val MAX_LADO_PX = 384

// Si una URL falla (sin red, 404, no es imagen) no se reintenta
// en cada desplazamiento de la lista; se vuelve a intentar a
// los 5 minutos o al reabrir la app.
private const val ESPERA_REINTENTO_MS = 5 * 60 * 1000L

private val cacheMemoria: LruCache<String, Bitmap> = run {
    val octavaParteKb = (Runtime.getRuntime().maxMemory() / 1024 / 8)
        .toInt().coerceAtLeast(4 * 1024)
    object : LruCache<String, Bitmap>(octavaParteKb) {
        override fun sizeOf(clave: String, bitmap: Bitmap): Int =
            bitmap.byteCount / 1024
    }
}

private val fallosRecientes = ConcurrentHashMap<String, Long>()

// Descargas en curso, para no bajar la misma URL varias veces
// si el producto aparece en dos pantallas a la vez.
private val alcanceImagenes =
    CoroutineScope(SupervisorJob() + Dispatchers.IO)
private val enCurso = mutableMapOf<String, Deferred<Bitmap?>>()

/*
 * Foto del producto: imagen por URL si tiene, foto local si no,
 * o cuadro con la inicial sobre el color de su categoría.
 * esperaMs lo usa el formulario de Productos para no descargar
 * en cada tecla mientras se pega/edita la URL.
 */
@Composable
private fun bitmapProducto(
    producto: Producto,
    esperaMs: Long = 0
): Bitmap? {
    val contexto = LocalContext.current
    val url = producto.imagenUrl?.trim()?.takeIf { it.isNotBlank() }
    val rutaLocal = producto.fotoRuta?.takeIf { it.isNotBlank() }
    val clave = (url ?: "") + "|" + (rutaLocal ?: "")
    // Cache en memoria tambien para foto local (38):
    // antes cada cambio de pantalla re-decodificaba.
    var bitmap by remember(clave) {
        mutableStateOf<Bitmap?>(
            cacheMemoria.get(clave)
                ?: url?.let { cacheMemoria.get(it) }
        )
    }
    LaunchedEffect(clave) {
        if (bitmap != null) return@LaunchedEffect
        if (esperaMs > 0) delay(esperaMs)
        val inicio = System.nanoTime()
        val cargado = withContext(Dispatchers.IO) {
            val deUrl = url?.let { cargarImagenUrl(contexto, it) }
            deUrl ?: rutaLocal?.let { ruta ->
                decodificarArchivo(File(ruta))?.also {
                    cacheMemoria.put(clave, it)
                }
            }
        }
        bitmap = cargado
        // I1 (38): ms de carga, agregado de 20 en 20
        // para no inundar eventos.
        registrarCargaImagen(
            contexto,
            (System.nanoTime() - inicio) / 1_000_000,
            cargado != null
        )
    }
    return bitmap
}

// Foto flexible (estilos de frecuentes): llena el espacio que
// le den (fondo de tarjeta, columna izquierda, etc.) con Crop;
// sin foto, inicial sobre el color de su categoría.
@Composable
fun FotoProductoFlexible(
    producto: Producto,
    modifier: Modifier = Modifier,
    colorCategoria: String = ColorCategoria.GRIS
) {
    val listo = bitmapProducto(producto)
    if (listo != null) {
        Image(
            bitmap = listo.asImageBitmap(),
            contentDescription = producto.nombre,
            modifier = modifier,
            contentScale = ContentScale.Crop
        )
    } else {
        Box(
            modifier = modifier.background(
                colorDeCategoria(colorCategoria).copy(alpha = 0.30f)
            ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                producto.nombre.trim().take(1).uppercase()
                    .ifBlank { "?" },
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
        }
    }
}

@Composable
fun FotoProducto(
    producto: Producto,
    tamano: Int,
    colorCategoria: String = ColorCategoria.GRIS,
    esperaMs: Long = 0
) {
    val listo = bitmapProducto(producto, esperaMs)
    if (listo != null) {
        Image(
            bitmap = listo.asImageBitmap(),
            contentDescription = producto.nombre,
            modifier = Modifier
                .size(tamano.dp)
                .clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop
        )
    } else {
        Box(
            modifier = Modifier
                .size(tamano.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    colorDeCategoria(colorCategoria)
                        .copy(alpha = 0.30f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                producto.nombre.trim().take(1).uppercase()
                    .ifBlank { "?" },
                fontSize = (tamano / 2).sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
        }
    }
}

// Caché en memoria -> caché en disco -> descarga. Corre en IO.
private suspend fun cargarImagenUrl(
    contexto: Context,
    url: String
): Bitmap? {
    cacheMemoria.get(url)?.let { return it }
    val trabajo = synchronized(enCurso) {
        enCurso.getOrPut(url) {
            alcanceImagenes.async {
                cargarImagenUrlSinCompartir(contexto, url)
            }
        }
    }
    return try {
        trabajo.await()
    } catch (e: Exception) {
        null
    } finally {
        synchronized(enCurso) {
            if (enCurso[url] === trabajo) enCurso.remove(url)
        }
    }
}

private fun cargarImagenUrlSinCompartir(
    contexto: Context,
    url: String
): Bitmap? {
    cacheMemoria.get(url)?.let { return it }
    val archivo = archivoCache(contexto, url)
    if (archivo.exists()) {
        decodificarArchivo(archivo)?.let { bitmap ->
            cacheMemoria.put(url, bitmap)
            return bitmap
        }
        // Caché corrupta: se borra y se intenta descargar.
        archivo.delete()
    }
    val ultimoFallo = fallosRecientes[url] ?: 0L
    if (System.currentTimeMillis() - ultimoFallo <
        ESPERA_REINTENTO_MS
    ) {
        return null
    }
    val bytes = descargar(url)
    val bitmap = bytes?.let { decodificarBytes(it) }
    if (bitmap == null) {
        fallosRecientes[url] = System.currentTimeMillis()
        return null
    }
    fallosRecientes.remove(url)
    // Guardar en disco para verla sin internet. Si falla el
    // guardado no pasa nada: la imagen ya está en memoria.
    try {
        archivo.parentFile?.mkdirs()
        val temporal = File(archivo.path + ".tmp")
        temporal.writeBytes(bytes)
        if (!temporal.renameTo(archivo)) {
            temporal.copyTo(archivo, overwrite = true)
            temporal.delete()
        }
    } catch (e: Exception) {
        // Sin caché en disco esta vez; se reintenta al descargar.
    }
    cacheMemoria.put(url, bitmap)
    return bitmap
}

private fun archivoCache(contexto: Context, url: String): File {
    val huella = MessageDigest.getInstance("SHA-256")
        .digest(url.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
    return File(
        File(contexto.cacheDir, "imagenes-productos"),
        "$huella.img"
    )
}

// Descarga siguiendo redirecciones (también http -> https, que
// HttpURLConnection no sigue solo). Devuelve null si algo falla.
private fun descargar(urlInicial: String): ByteArray? {
    var url = urlInicial
    repeat(4) {
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        var conexion: HttpURLConnection? = null
        try {
            conexion = URL(url).openConnection() as HttpURLConnection
            conexion.connectTimeout = 8000
            conexion.readTimeout = 10000
            conexion.instanceFollowRedirects = false
            conexion.setRequestProperty(
                "User-Agent", "GarzaERP/1.0 (Android)"
            )
            conexion.setRequestProperty("Accept", "image/*")
            when (conexion.responseCode) {
                in 200..299 -> {
                    val declarado = conexion.contentLengthLong
                    if (declarado > MAX_BYTES_IMAGEN) return null
                    return conexion.inputStream.use { entrada ->
                        val salida = java.io.ByteArrayOutputStream()
                        val bloque = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val leidos = entrada.read(bloque)
                            if (leidos < 0) break
                            total += leidos
                            if (total > MAX_BYTES_IMAGEN) {
                                return null
                            }
                            salida.write(bloque, 0, leidos)
                        }
                        salida.toByteArray()
                    }
                }
                301, 302, 303, 307, 308 -> {
                    val destino =
                        conexion.getHeaderField("Location")
                    if (destino.isNullOrBlank()) return null
                    url = URL(URL(url), destino).toString()
                }
                else -> return null
            }
        } catch (e: Exception) {
            return null
        } finally {
            conexion?.disconnect()
        }
    }
    return null
}

// Decodifica reduciendo la imagen a MAX_LADO_PX como máximo,
// para no gastar memoria con la foto original completa.
private fun decodificarBytes(bytes: ByteArray): Bitmap? = try {
    val limites = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
    }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, limites)
    if (limites.outWidth <= 0 || limites.outHeight <= 0) {
        null
    } else {
        val opciones = BitmapFactory.Options().apply {
            inSampleSize = muestraPara(
                limites.outWidth, limites.outHeight
            )
        }
        BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size, opciones
        )
    }
} catch (e: Exception) {
    null
}

private fun decodificarArchivo(archivo: File): Bitmap? = try {
    if (!archivo.exists()) {
        null
    } else {
        val limites = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(archivo.path, limites)
        if (limites.outWidth <= 0 || limites.outHeight <= 0) {
            null
        } else {
            val opciones = BitmapFactory.Options().apply {
                inSampleSize = muestraPara(
                    limites.outWidth, limites.outHeight
                )
            }
            BitmapFactory.decodeFile(archivo.path, opciones)
        }
    }
} catch (e: Exception) {
    null
}

private fun muestraPara(ancho: Int, alto: Int): Int {
    var muestra = 1
    var a = ancho
    var h = alto
    while (a / 2 >= MAX_LADO_PX || h / 2 >= MAX_LADO_PX) {
        a /= 2
        h /= 2
        muestra *= 2
    }
    return muestra
}


// I1 agregado: suma ms y muestras; cada 20 cargas se
// registra un solo evento Muse (cantidad = muestras).
private var i1SumaMs = 0L
private var i1Muestras = 0
private var i1Errores = 0

private fun registrarCargaImagen(
    contexto: Context, ms: Long, ok: Boolean
) {
    val lote: Triple<Long, Int, Int>? = synchronized(
        ImagenProductoBloqueo
    ) {
        i1SumaMs += ms.coerceAtLeast(0)
        i1Muestras++
        if (!ok) i1Errores++
        if (i1Muestras >= 20) {
            val r = Triple(i1SumaMs, i1Muestras, i1Errores)
            i1SumaMs = 0; i1Muestras = 0; i1Errores = 0
            r
        } else null
    }
    if (lote != null) {
        alcanceImagenes.launch {
            try {
                registrarEventoMuse(
                    AppDatabase.obtener(contexto),
                    TipoEventoMuse.CARGA_IMAGEN,
                    detalle = if (lote.third == 0) "OK"
                        else "ERROR",
                    valorCentavos = lote.first,
                    cantidad = lote.second
                )
            } catch (e: Exception) {
                // Medir nunca atora.
            }
        }
    }
}

private object ImagenProductoBloqueo

/* Precarga de miniaturas (38): al abrir Ventas se
 * calienta la cache en segundo plano con los productos
 * activos, para que cambiar de categoria/pantalla no
 * espere decodificacion. No bloquea vender. */
fun precargarImagenesProductos(
    contexto: Context, productos: List<Producto>
) {
    val claves = productos.mapNotNull { prod ->
        prod.imagenUrl?.trim()?.takeIf { it.isNotBlank() }
    }.distinct().filter { cacheMemoria.get(it) == null }
    if (claves.isEmpty()) return
    alcanceImagenes.launch {
        claves.forEach { url ->
            try {
                cargarImagenUrl(contexto, url)
            } catch (e: Exception) {
                // Precarga silenciosa.
            }
        }
    }
}
