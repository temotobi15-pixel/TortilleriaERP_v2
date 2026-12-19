package com.garza.tortilleriaerp.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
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
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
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

private data class VersionNueva(val numero: Int, val urlApk: String)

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
            for (i in 0 until activos.length()) {
                val activo = activos.getJSONObject(i)
                if (activo.optString("name").endsWith(".apk")) {
                    urlApk = activo.optString("browser_download_url")
                    break
                }
            }
            val url = urlApk?.takeIf { it.isNotBlank() }
                ?: return@withContext null
            VersionNueva(numero, url)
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
    onProgreso: (Int) -> Unit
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
            val destino = File(carpeta, "garza-erp.apk")
            val conexion = URL(version.urlApk)
                .openConnection() as HttpURLConnection
            conexion.connectTimeout = 15000
            conexion.readTimeout = 30000
            conexion.setRequestProperty("User-Agent", "GarzaERP")
            conexion.instanceFollowRedirects = true
            val total = conexion.contentLengthLong
            conexion.inputStream.use { entrada ->
                destino.outputStream().use { salida ->
                    val buffer = ByteArray(64 * 1024)
                    var bajado = 0L
                    while (true) {
                        val leidos = entrada.read(buffer)
                        if (leidos < 0) break
                        salida.write(buffer, 0, leidos)
                        bajado += leidos
                        if (total > 0) {
                            val porcentaje =
                                (bajado * 100 / total).toInt()
                            withContext(Dispatchers.Main) {
                                onProgreso(porcentaje)
                            }
                        }
                    }
                }
            }
            destino
        }
    } catch (e: Exception) {
        return "No se pudo descargar la actualización. Revisa el " +
            "internet de la tablet e inténtalo otra vez."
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
    var progreso by remember { mutableStateOf(0) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var buscando by remember { mutableStateOf(false) }
    val instalada = remember { versionInstalada(context) }

    fun actualizar(version: VersionNueva) {
        descargando = true
        progreso = 0
        mensaje = null
        alcance.launch {
            val error = descargarEInstalar(context, version) {
                progreso = it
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
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Descargando actualización") },
            text = {
                Column {
                    Text("Descargando… $progreso%")
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { progreso / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = { }
        )
    }
}
