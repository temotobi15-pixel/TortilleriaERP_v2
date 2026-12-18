package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.garza.tortilleriaerp.data.Rol
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.sincronizarCatalogo
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * Sincronización (fase 1): catálogo compartido entre tablets.
 * Aquí se pega la anon key de Supabase una vez por tablet.
 * Solo la tablet Admin sube productos/precios; las demás bajan.
 * Vender nunca depende de internet.
 */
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
    var ultima by remember { mutableStateOf(0L) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var sincronizando by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        db.configuracionDao().obtener()?.let { c ->
            url = c.supabaseUrl
            llave = c.supabaseAnonKey
            esAdmin = c.esTabletAdmin
            ultima = c.ultimaSincronizacion
        }
    }

    fun guardar(alTerminar: (() -> Unit)? = null) {
        alcance.launch {
            db.configuracionDao().obtener()?.let { c ->
                db.configuracionDao().actualizar(
                    c.copy(
                        supabaseUrl = url.trim(),
                        supabaseAnonKey = llave.trim(),
                        esTabletAdmin = esAdmin
                    )
                )
            }
            mensaje = "Datos guardados en esta tablet."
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
                "Catálogo compartido entre tablets",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "La tablet Admin sube productos, categorías y precios; " +
                    "las demás los bajan al abrir Ventas. Sin internet " +
                    "se sigue vendiendo con el catálogo local.",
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
                else "Sincronizar ahora",
                onClick = {
                    if (!sincronizando) {
                        sincronizando = true
                        guardar {
                            alcance.launch {
                                val r = sincronizarCatalogo(db)
                                mensaje = r.mensaje
                                ultima = db.configuracionDao()
                                    .obtener()?.ultimaSincronizacion ?: ultima
                                sincronizando = false
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                habilitado = !sincronizando
            )
            Spacer(Modifier.height(14.dp))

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
        }
    }
}
