package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.Pedido
import com.garza.tortilleriaerp.data.Rol
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.TipoEstadoSync
import com.garza.tortilleriaerp.data.estadoSincronizacion
import com.garza.tortilleriaerp.data.programarSincronizacionAutomatica
import com.garza.tortilleriaerp.data.sincronizarCatalogo
import com.garza.tortilleriaerp.util.horaTexto
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * Sincronización (fase 1 + 2a): catálogo compartido y subida
 * de ventas entre tablets. Aquí se pega la anon key de
 * Supabase una vez por tablet y se pone el nombre de la caja.
 * Solo la tablet Admin sube productos/precios; las demás
 * bajan. Todas suben sus ventas. Vender nunca depende de
 * internet.
 *
 * AUTOMÁTICA: al guardar un producto/categoría en la tablet
 * Admin se sube solo; las demás bajan solas al abrir Ventas,
 * cada 45 s con Ventas abierta y al volver la conexión.
 * "Sincronizar ahora" queda solo como respaldo manual.
 */

/*
 * Indicador discreto de estado, para Ventas, Productos y
 * esta pantalla: punto de color + texto corto + última hora.
 */
@Composable
fun IndicadorSincronizacion(modifier: Modifier = Modifier) {
    val estado by estadoSincronizacion.collectAsState()
    val (color, texto) = when (estado.tipo) {
        TipoEstadoSync.SINCRONIZADO ->
            VerdeGarza to "Sincronizado"
        TipoEstadoSync.SINCRONIZANDO ->
            CafeClaro to "Sincronizando…"
        TipoEstadoSync.PENDIENTE ->
            RojoError to "Cambio pendiente de subir; " +
                "se reintenta solo"
        TipoEstadoSync.SIN_CONEXION ->
            RojoError to "Sin conexión; catálogo local"
        TipoEstadoSync.SIN_CONFIGURAR ->
            CafeClaro to "Sincronización sin configurar"
    }
    // Detalle simple (40): que cambio falta y por que,
    // en vez del generico "pendiente/sincronizando".
    val textoVisible = if (
        estado.detalle.isNotBlank() &&
        estado.tipo != TipoEstadoSync.SINCRONIZADO &&
        estado.tipo != TipoEstadoSync.SINCRONIZANDO
    ) {
        estado.detalle
    } else {
        texto +
            (if (estado.pendientesVentas > 0)
                " • Ventas pendientes: " +
                    "${estado.pendientesVentas}"
            else "")
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(color, CircleShape)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            textoVisible +
                (if (estado.ultima > 0)
                    " • ${horaTexto(estado.ultima)}" else ""),
            fontSize = 13.sp,
            color = CafeClaro
        )
    }
}
@Composable
fun SincronizacionScreen(
    db: AppDatabase,
    usuario: Usuario,
    onVolver: () -> Unit
) {
    val alcance = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var llave by remember { mutableStateOf("") }
    var esAdmin by remember { mutableStateOf(false) }
    var nombreCaja by remember { mutableStateOf("") }
    var ultima by remember { mutableStateOf(0L) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var sincronizando by remember { mutableStateOf(false) }
    // Pedidos sin subir con su motivo exacto (41): antes el
    // aviso solo contaba "1 pedido(s)" y no se sabia cual.
    var pedidosSinSubir by remember {
        mutableStateOf<List<Pedido>>(emptyList())
    }

    suspend fun cargarSinSubir() {
        pedidosSinSubir = try {
            db.pedidoDao().pendientesSubir()
        } catch (e: Exception) {
            emptyList()
        }
    }

    LaunchedEffect(Unit) {
        db.configuracionDao().obtener()?.let { c ->
            url = c.supabaseUrl
            llave = c.supabaseAnonKey
            esAdmin = c.esTabletAdmin
            nombreCaja = c.nombreCaja
            ultima = c.ultimaSincronizacion
        }
        cargarSinSubir()
    }

    fun guardar(alTerminar: (() -> Unit)? = null) {
        alcance.launch {
            db.configuracionDao().obtener()?.let { c ->
                db.configuracionDao().actualizar(
                    c.copy(
                        supabaseUrl = url.trim(),
                        supabaseAnonKey = llave.trim(),
                        esTabletAdmin = esAdmin,
                        nombreCaja = nombreCaja.trim()
                    )
                )
            }
            mensaje = "Datos guardados en esta tablet."
            // Con datos nuevos, sincronizar solo de una vez
            // (y subir lo que hubiera quedado pendiente).
            programarSincronizacionAutomatica(db)
            alTerminar?.invoke()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        EncabezadoGarza(titulo = "Sincronización", onVolver = onVolver)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            Text(
                "Catálogo compartido y ventas a la nube",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Todo es automático: al guardar un producto o " +
                    "categoría en la tablet Admin se sube solo, las " +
                    "demás tablets lo bajan solas, y cada venta, " +
                    "abono, devolución y movimiento de caja se sube " +
                    "solo desde la tablet donde se hizo. Sin " +
                    "internet se sigue vendiendo con lo local y se " +
                    "sincroniza al volver la conexión.",
                fontSize = 15.sp,
                color = CafeClaro
            )
            Spacer(Modifier.height(18.dp))

            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("Dirección de Supabase (URL)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = llave,
                onValueChange = { llave = it },
                label = { Text("Llave anon de Supabase") },
                singleLine = false,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "La llave se saca en Supabase > Project Settings > " +
                    "API Keys > anon public. Se pega una vez en cada " +
                    "tablet y no se comparte fuera del negocio.",
                fontSize = 13.sp,
                color = CafeClaro
            )
            Spacer(Modifier.height(18.dp))

            OutlinedTextField(
                value = nombreCaja,
                onValueChange = { nombreCaja = it },
                label = { Text("Nombre de esta caja") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "Ej.: Caja 1, Mostrador, Admin. Así se sabe de " +
                    "qué tablet salió cada venta en la nube. Pon " +
                    "un nombre distinto en cada tablet.",
                fontSize = 13.sp,
                color = CafeClaro
            )
            Spacer(Modifier.height(18.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Esta es la tablet Admin",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = CafeGarza
                    )
                    Text(
                        if (usuario.rol == Rol.ADMIN)
                            "Solo esta tablet sube el catálogo; " +
                                "las demás solo bajan."
                        else
                            "Solo un usuario Admin puede marcar esto.",
                        fontSize = 14.sp,
                        color = CafeClaro
                    )
                }
                Switch(
                    checked = esAdmin,
                    onCheckedChange = { esAdmin = it },
                    enabled = usuario.rol == Rol.ADMIN
                )
            }
            Spacer(Modifier.height(18.dp))

            BotonGrande(
                texto = "Guardar datos",
                onClick = { guardar() },
                modifier = Modifier.fillMaxWidth(),
                color = CafeClaro
            )
            Spacer(Modifier.height(12.dp))
            BotonGrande(
                texto = if (sincronizando) "Sincronizando..."
                else "Sincronizar ahora (respaldo manual)",
                onClick = {
                    if (!sincronizando) {
                        sincronizando = true
                        guardar {
                            alcance.launch {
                                val r = sincronizarCatalogo(db)
                                mensaje = r.mensaje
                                ultima = db.configuracionDao()
                                    .obtener()?.ultimaSincronizacion ?: ultima
                                cargarSinSubir()
                                sincronizando = false
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                habilitado = !sincronizando
            )
            Spacer(Modifier.height(14.dp))
            IndicadorSincronizacion()
            Spacer(Modifier.height(8.dp))

            if (ultima > 0) {
                val formato = SimpleDateFormat(
                    "dd/MM/yyyy HH:mm", Locale("es", "MX")
                )
                Text(
                    "Última sincronización: ${formato.format(Date(ultima))}",
                    fontSize = 15.sp,
                    color = CafeGarza
                )
                Spacer(Modifier.height(8.dp))
            }
            mensaje?.let {
                Text(it, fontSize = 16.sp, color = VerdeOscuro)
            }

            if (pedidosSinSubir.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text(
                    "Pedidos sin subir (${pedidosSinSubir.size})",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = RojoError
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Cada uno se reintenta solo y no bloquea " +
                        "a los demás ni a Ventas. El motivo es " +
                        "el exacto que devolvió Supabase.",
                    fontSize = 14.sp,
                    color = CafeClaro
                )
                for (pedido in pedidosSinSubir) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        pedido.cliente.ifBlank { "Sin nombre" } +
                            " · recoge " + pedido.fechaRecogida +
                            " " + pedido.horaRecogida +
                            " · " + pedido.estado,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = CafeGarza
                    )
                    Text(
                        pedido.errorSync.ifBlank {
                            "Esperando reintento de subida."
                        },
                        fontSize = 14.sp,
                        color = CafeClaro
                    )
                }
            }
        }
    }
}
