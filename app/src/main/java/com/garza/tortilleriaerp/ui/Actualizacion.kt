package com.garza.tortilleriaerp.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.app.Activity
import android.os.Build
import android.os.StatFs
import android.view.WindowManager
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/*
 * Actualización automática (2026-12-18).
 *
 * Cada compilación verde de GitHub Actions se publica como Release
 * del repositorio público temotobi15-pixel/TortilleriaERP_v2 con el
 * APK adjunto (etiqueta v1.0-ventas-<número>). Al abrir Inicio — y
 * solo en Inicio, nunca en medio de una venta — la app consulta la
 * última Release; si el número es mayor que el instalado, avisa y
 * con un toque descarga el APK y abre el instalador de Android.
 * Como la firma es fija, se instala encima sin perder nada.
 * Android pide el permiso "Instalar apps desconocidas" una sola
 * vez por tablet.
 */

private data class VersionNueva(
    val numero: Int,
    val urlApk: String,
    val tamanoBytes: Long = 0
)

private fun textoMB(bytes: Long): String =
    String.format(
        java.util.Locale.US, "%.1f MB", bytes / 1048576.0
    )

private fun versionInstalada(context: Context): Int {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        info.longVersionCode.toInt()
    } else {
        @Suppress("DEPRECATION")
        info.versionCode
    }
}

/** Última Release de GitHub si es más nueva que lo instalado. */
private suspend fun buscarVersionNueva(context: Context): VersionNueva? =
    withContext(Dispatchers.IO) {
        try {
            val conexion = URL(
                "https://api.github.com/repos/" +
                    "temotobi15-pixel/TortilleriaERP_v2/releases/latest"
            ).openConnection() as HttpURLConnection
            conexion.connectTimeout = 8000
            conexion.readTimeout = 8000
            conexion.setRequestProperty("User-Agent", "GarzaERP")
            conexion.setRequestProperty("Accept", "application/vnd.github+json")
            if (conexion.responseCode != 200) return@withContext null
            val json = JSONObject(
                conexion.inputStream.bufferedReader().readText()
            )
            // Etiqueta tipo "v1.0-ventas-68": el número final manda.
            val numero = json.optString("tag_name")
                .substringAfterLast('-').toIntOrNull()
                ?: return@withContext null
            if (numero <= versionInstalada(context)) return@withContext null
            val activos = json.optJSONArray("assets")
                ?: return@withContext null
            var urlApk: String? = null
            var tamano = 0L
            for (i in 0 until activos.length()) {
                val activo = activos.getJSONObject(i)
                if (activo.optString("name").endsWith(".apk")) {
                    urlApk = activo.optString("browser_download_url")
                    tamano = activo.optLong("size")
                    break
                }
            }
            val url = urlApk?.takeIf { it.isNotBlank() }
                ?: return@withContext null
            VersionNueva(numero, url, tamano)
        } catch (e: Exception) {
            null // Sin internet no pasa nada: se vende igual.
        }
    }

/**
 * Descarga el APK y abre el instalador. Devuelve un mensaje de
 * error para mostrar, o null si el instalador ya se abrió (o si se
 * abrió el ajuste del permiso, que se da una sola vez).
 */
private suspend fun descargarEInstalar(
    context: Context,
    version: VersionNueva,
    onProgreso: (bajados: Long, total: Long) -> Unit
): String? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        !context.packageManager.canRequestPackageInstalls()
    ) {
        // Primera vez en esta tablet: Android pide permitir que
        // Garza ERP instale actualizaciones. Se da una sola vez.
        val ajuste = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(ajuste)
        return "Activa el permiso para que Garza ERP pueda " +
            "instalar actualizaciones, regresa y toca " +
            "\"Buscar actualización\" otra vez. Solo es una vez " +
            "por tablet."
    }
    val archivo = try {
        withContext(Dispatchers.IO) {
            val carpeta = File(context.cacheDir, "actualizaciones")
            carpeta.mkdirs()
            val destino = File(
                carpeta, "garza-erp-${version.numero}.apk"
            )
            // Ya bajado completo antes: instalar directo.
            if (version.tamanoBytes > 0 &&
                destino.exists() &&
                destino.length() == version.tamanoBytes
            ) {
                return@withContext destino
            }
            // Parcial por version: reanudar donde iba,
            // nunca empezar de cero si el servidor acepta
            // Range (GitHub lo acepta).
            val parcial = File(
                carpeta, "garza-erp-${version.numero}.apk.part"
            )
            if (version.tamanoBytes > 0 &&
                parcial.exists() &&
                parcial.length() > version.tamanoBytes
            ) {
                parcial.delete()
            }
            // Espacio libre antes de descargar.
            val faltan = (version.tamanoBytes -
                if (parcial.exists()) parcial.length() else 0L)
                .coerceAtLeast(0)
            if (faltan > 0) {
                val libre = try {
                    StatFs(carpeta.path).availableBytes
                } catch (e: Exception) {
                    Long.MAX_VALUE
                }
                if (libre < faltan + 5L * 1048576L) {
                    throw IOException(
                        "ESPACIO:No hay espacio suficiente: " +
                            "se necesitan " + textoMB(faltan) +
                            " y quedan " + textoMB(libre) +
                            " libres. Libera espacio y toca " +
                            "Actualizar otra vez; sigue donde iba."
                    )
                }
            }
            var ultimoError: Exception? = null
            var completo = false
            // Reintentos con espera creciente; cada intento
            // reanuda el parcial. Sin el timeout de 30 s que
            // cancelaba la descarga en la tablet lenta.
            for (intento in 1..5) {
                try {
                    val yaBajado = if (parcial.exists())
                        parcial.length() else 0L
                    if (version.tamanoBytes > 0 &&
                        yaBajado == version.tamanoBytes
                    ) {
                        completo = true
                        break
                    }
                    val conexion = URL(version.urlApk)
                        .openConnection() as HttpURLConnection
                    conexion.connectTimeout = 20_000
                    conexion.readTimeout = 120_000
                    conexion.setRequestProperty(
                        "User-Agent", "GarzaERP"
                    )
                    conexion.instanceFollowRedirects = true
                    if (yaBajado > 0) {
                        conexion.setRequestProperty(
                            "Range", "bytes=$yaBajado-"
                        )
                    }
                    val codigo = conexion.responseCode
                    val reanuda = codigo == 206 && yaBajado > 0
                    if (codigo == 416) {
                        // El parcial ya es todo el archivo.
                        if (version.tamanoBytes > 0 &&
                            yaBajado == version.tamanoBytes
                        ) {
                            completo = true
                            break
                        }
                        parcial.delete()
                        throw IOException("parcial invalido")
                    }
                    if (codigo !in 200..299) {
                        throw IOException(
                            "SERVIDOR:El servidor respondió " +
                                "$codigo. Inténtalo otra vez " +
                                "en un rato; sigue donde iba."
                        )
                    }
                    val totalEsperado = when {
                        version.tamanoBytes > 0 ->
                            version.tamanoBytes
                        reanuda &&
                            conexion.contentLengthLong > 0 ->
                            yaBajado +
                                conexion.contentLengthLong
                        conexion.contentLengthLong > 0 ->
                            conexion.contentLengthLong
                        else -> 0L
                    }
                    var bajado = if (reanuda) yaBajado else 0L
                    conexion.inputStream.use { entrada ->
                        FileOutputStream(parcial, reanuda)
                            .use { salida ->
                                val buffer = ByteArray(64 * 1024)
                                var ultimoAviso = 0L
                                while (true) {
                                    val leidos =
                                        entrada.read(buffer)
                                    if (leidos < 0) break
                                    salida.write(
                                        buffer, 0, leidos
                                    )
                                    bajado += leidos
                                    if (bajado - ultimoAviso >=
                                        256 * 1024 ||
                                        bajado == totalEsperado
                                    ) {
                                        ultimoAviso = bajado
                                        val b = bajado
                                        val t = totalEsperado
                                        withContext(
                                            Dispatchers.Main
                                        ) { onProgreso(b, t) }
                                    }
                                }
                            }
                    }
                    if (totalEsperado > 0 &&
                        parcial.length() < totalEsperado
                    ) {
                        throw IOException(
                            "descarga incompleta: " +
                                "${parcial.length()} de " +
                                "$totalEsperado"
                        )
                    }
                    completo = true
                    break
                } catch (e: Exception) {
                    ultimoError = e
                    val mensaje = e.message.orEmpty()
                    if (mensaje.startsWith("ESPACIO:") ||
                        mensaje.startsWith("SERVIDOR:")
                    ) {
                        throw e
                    }
                    if (intento < 5) {
                        delay(
                            when (intento) {
                                1 -> 2_000L
                                2 -> 5_000L
                                3 -> 10_000L
                                else -> 20_000L
                            }
                        )
                    }
                }
            }
            if (!completo) {
                throw ultimoError
                    ?: IOException("sin conexión")
            }
            // Verificar tamano final antes de instalar.
            if (version.tamanoBytes > 0 &&
                parcial.length() != version.tamanoBytes
            ) {
                throw IOException(
                    "La descarga quedó incompleta (" +
                        textoMB(parcial.length()) + " de " +
                        textoMB(version.tamanoBytes) +
                        "). Toca Actualizar otra vez: " +
                        "sigue donde iba."
                )
            }
            if (destino.exists()) destino.delete()
            if (!parcial.renameTo(destino)) {
                parcial.copyTo(destino, overwrite = true)
                parcial.delete()
            }
            destino
        }
    } catch (e: Exception) {
        val mensaje = e.message.orEmpty()
        return when {
            mensaje.startsWith("ESPACIO:") ->
                mensaje.removePrefix("ESPACIO:")
            mensaje.startsWith("SERVIDOR:") ->
                mensaje.removePrefix("SERVIDOR:")
            mensaje.contains("incompleta") -> mensaje
            else -> "Se cortó la red al descargar. Revisa " +
                "el internet de la tablet y toca Actualizar " +
                "otra vez: la descarga sigue donde iba, " +
                "no empieza de cero."
        }
    }
    val uri = FileProvider.getUriForFile(
        context,
        "com.garza.tortilleriaerp.fileprovider",
        archivo
    )
    val instalar = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(instalar)
    return null
}

/**
 * Aviso de actualización para Inicio: revisa en silencio al abrir,
 * muestra el diálogo solo ahí (nunca interrumpe una venta) y deja
 * el botón manual "Buscar actualización" con la versión instalada.
 */
@Composable
fun AvisoActualizacion() {
    val context = LocalContext.current
    val alcance = rememberCoroutineScope()
    var nueva by remember { mutableStateOf<VersionNueva?>(null) }
    var descartada by remember { mutableStateOf(false) }
    var descargando by remember { mutableStateOf(false) }
    var bajadosBytes by remember { mutableStateOf(0L) }
    var totalBytes by remember { mutableStateOf(0L) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var buscando by remember { mutableStateOf(false) }
    val instalada = remember { versionInstalada(context) }

    fun actualizar(version: VersionNueva) {
        descargando = true
        bajadosBytes = 0L
        totalBytes = version.tamanoBytes
        mensaje = null
        alcance.launch {
            val error = descargarEInstalar(context, version) {
                    bajados, total ->
                bajadosBytes = bajados
                if (total > 0) totalBytes = total
            }
            descargando = false
            if (error != null) {
                mensaje = error
            } else {
                nueva = null
            }
        }
    }

    LaunchedEffect(Unit) {
        nueva = buscarVersionNueva(context)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        TextButton(
            onClick = {
                buscando = true
                mensaje = null
                alcance.launch {
                    val encontrada = buscarVersionNueva(context)
                    buscando = false
                    if (encontrada != null) {
                        nueva = encontrada
                        descartada = false
                    } else {
                        mensaje = "Ya tienes la versión más nueva " +
                            "(1.0-ventas-$instalada)."
                    }
                }
            },
            enabled = !buscando && !descargando
        ) {
            Text(
                if (buscando) "Buscando actualización…"
                else "Buscar actualización · Versión 1.0-ventas-$instalada",
                fontSize = 15.sp,
                color = CafeClaro
            )
        }
        if (mensaje != null) {
            Text(mensaje!!, fontSize = 15.sp, color = CafeClaro)
            Spacer(Modifier.height(8.dp))
        }
    }

    val version = nueva
    if (version != null && !descartada && !descargando) {
        AlertDialog(
            onDismissRequest = { descartada = true },
            title = { Text("Hay una versión nueva") },
            text = {
                Text(
                    "Garza ERP 1.0-ventas-${version.numero} ya está " +
                        "lista. Se instala encima y no se pierde " +
                        "nada: productos, ventas y usuarios quedan " +
                        "igual. ¿Actualizar ahora?"
                )
            },
            confirmButton = {
                TextButton(onClick = { actualizar(version) }) {
                    Text("Actualizar ahora")
                }
            },
            dismissButton = {
                TextButton(onClick = { descartada = true }) {
                    Text("Después")
                }
            }
        )
    }

    if (descargando) {
        // Pantalla encendida mientras baja.
        DisposableEffect(Unit) {
            val ventana = (context as? Activity)?.window
            ventana?.addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
            onDispose {
                ventana?.clearFlags(
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                )
            }
        }
        val porcentaje = if (totalBytes > 0)
            (bajadosBytes * 100 / totalBytes).toInt() else -1
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Descargando actualización") },
            text = {
                Column {
                    Text(
                        if (porcentaje >= 0)
                            "Descargando… " +
                                textoMB(bajadosBytes) +
                                " de " + textoMB(totalBytes) +
                                " ($porcentaje%)"
                        else "Descargando… " +
                            textoMB(bajadosBytes)
                    )
                    Spacer(Modifier.height(12.dp))
                    if (porcentaje >= 0) {
                        LinearProgressIndicator(
                            progress = { porcentaje / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Si se corta la red reintenta solo y " +
                            "sigue donde iba.",
                        fontSize = 13.sp, color = CafeClaro
                    )
                }
            },
            confirmButton = { }
        )
    }
}
