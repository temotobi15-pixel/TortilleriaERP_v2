package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.Rol
import com.garza.tortilleriaerp.data.Seguridad
import com.garza.tortilleriaerp.data.marcarEnTurno
import com.garza.tortilleriaerp.data.programarSubidaUsuarios
import com.garza.tortilleriaerp.data.sincronizarUsuarios
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.util.hoyFechaDia
import com.garza.tortilleriaerp.util.pesos
import com.garza.tortilleriaerp.util.textoAPesosCentavos
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/*
 * Sección Usuarios (2026-12-18, pedida para probar con un usuario
 * diferente a Admin). Solo el Admin la ve (Inicio la oculta a los
 * demás roles y App.kt también la protege).
 *
 * Alta / edición / desactivar con rol ADMIN, MOSTRADOR,
 * REPARTIDOR o TORTILLERA. La contraseña se guarda con la
 * huella PBKDF2 del Login (Seguridad), nunca en texto plano.
 * pagoPorBola solo aparece y se guarda si el rol es TORTILLERA
 * (en los demás queda null, como marca la entidad). Nada se
 * borra: se desactiva con el interruptor Activo.
 *
 * Usuarios GLOBALES (2026-12-21): crear/editar/desactivar
 * aqui se refleja en las demas tablets y celulares via
 * Supabase (el cambio mas reciente gana por nombre de
 * usuario); sin internet queda pendiente y sube solo.
 * La contrasena viaja solo como huella PBKDF2 con sal.
 */

// Nombre visible de cada rol.
fun textoRol(rol: String): String = when (rol) {
    Rol.ADMIN -> "Admin"
    Rol.MOSTRADOR -> "Mostrador"
    Rol.REPARTIDOR -> "Repartidor"
    Rol.TORTILLERA -> "Tortillera"
    Rol.JEFA -> "Jefa"
    else -> rol
}

@Composable
fun UsuariosScreen(
    db: AppDatabase,
    usuarioActual: Usuario,
    onVolver: () -> Unit
) {
    val usuarios by db.usuarioDao().todos()
        .collectAsState(initial = emptyList())
    val alcance = rememberCoroutineScope()
    var editando by remember { mutableStateOf<Usuario?>(null) }
    var creandoNuevo by remember { mutableStateOf(false) }
    // Al abrir, traer usuarios creados en otros aparatos.
    LaunchedEffect(Unit) { sincronizarUsuarios(db) }

    Column(modifier = Modifier.fillMaxSize()) {
        EncabezadoGarza(titulo = "Usuarios", onVolver = onVolver)
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Text(
                    "Toca un usuario para editarlo o desactivarlo. " +
                        "Los usuarios son globales: lo que cambies " +
                        "aquí se refleja en las demás tablets y " +
                        "celulares al sincronizar.",
                    fontSize = 13.sp,
                    color = CafeClaro,
                    modifier = Modifier.padding(16.dp)
                )
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(usuarios, key = { it.id }) { usuario ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editando = usuario }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .background(
                                        if (usuario.activo) VerdeGarza
                                        else DivisorGarza,
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    usuario.nombre.take(1).uppercase(),
                                    color = if (usuario.activo)
                                        SobrePrincipalGarza
                                        else CafeGarza,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    usuario.nombre +
                                        if (usuario.id == usuarioActual.id)
                                            " (tú)" else "",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CafeGarza
                                )
                                val detalle = "@${usuario.usuario} • " +
                                    textoRol(usuario.rol) +
                                    if (usuario.rol == Rol.TORTILLERA &&
                                        usuario.pagoPorBolaCentavos != null
                                    ) " • " + pesos(
                                        usuario.pagoPorBolaCentavos
                                    ) + " por bola" else ""
                                Text(
                                    detalle +
                                        if (usuario.activo) ""
                                        else " • DESACTIVADO",
                                    fontSize = 13.sp,
                                    color = CafeClaro
                                )
                            }
                            if (usuario.activo &&
                                (usuario.rol == Rol.MOSTRADOR ||
                                    usuario.rol == Rol.REPARTIDOR)
                            ) {
                                Column(
                                    horizontalAlignment =
                                        Alignment.CenterHorizontally
                                ) {
                                    Switch(
                                        checked = usuario
                                            .enTurnoFecha ==
                                            hoyFechaDia(),
                                        onCheckedChange = { enTurno ->
                                            alcance.launch {
                                                marcarEnTurno(
                                                    db, usuario,
                                                    enTurno
                                                )
                                            }
                                        }
                                    )
                                    Text(
                                        "En turno hoy",
                                        fontSize = 11.sp,
                                        color = CafeClaro
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                            }
                            Text("Editar", color = VerdeOscuro)
                        }
                        HorizontalDivider(color = DivisorGarza)
                    }
                }
            }
            FloatingActionButton(
                onClick = { creandoNuevo = true },
                containerColor = VerdeGarza,
                contentColor = SobrePrincipalGarza,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            ) {
                Text("+", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (creandoNuevo) {
        FormularioUsuario(
            db = db,
            usuarioInicial = null,
            esElMismo = false,
            onCerrar = { creandoNuevo = false }
        )
    }
    val enEdicion = editando
    if (enEdicion != null) {
        FormularioUsuario(
            db = db,
            usuarioInicial = enEdicion,
            esElMismo = enEdicion.id == usuarioActual.id,
            onCerrar = { editando = null }
        )
    }
}

@Composable
private fun FormularioUsuario(
    db: AppDatabase,
    usuarioInicial: Usuario?,
    esElMismo: Boolean,
    onCerrar: () -> Unit
) {
    val alcance = rememberCoroutineScope()
    var nombre by remember { mutableStateOf(usuarioInicial?.nombre ?: "") }
    var usuarioTexto by remember {
        mutableStateOf(usuarioInicial?.usuario ?: "")
    }
    var contrasena by remember { mutableStateOf("") }
    var rol by remember { mutableStateOf(usuarioInicial?.rol ?: Rol.MOSTRADOR) }
    var pagoTexto by remember {
        mutableStateOf(
            usuarioInicial?.pagoPorBolaCentavos?.let {
                String.format(java.util.Locale.US, "%.2f", it / 100.0)
            } ?: ""
        )
    }
    var activo by remember { mutableStateOf(usuarioInicial?.activo ?: true) }
    var error by remember { mutableStateOf<String?>(null) }

    fun guardar() {
        val usuarioLimpio = usuarioTexto.trim().lowercase()
            .replace(" ", "")
        val pago = if (rol == Rol.TORTILLERA)
            textoAPesosCentavos(pagoTexto) else null
        when {
            nombre.isBlank() -> error = "Pon el nombre de la persona"
            usuarioLimpio.isBlank() ->
                error = "Pon el usuario con el que va a entrar"
            usuarioInicial == null && contrasena.length < 4 ->
                error = "La contraseña debe tener al menos 4 caracteres"
            contrasena.isNotEmpty() && contrasena.length < 4 ->
                error = "La contraseña debe tener al menos 4 caracteres"
            rol == Rol.TORTILLERA && (pago == null || pago <= 0) ->
                error = "Pon cuánto se le paga por bola"
            else -> alcance.launch {
                // Usuario único: no puede repetirse con otro.
                val existente = db.usuarioDao().porUsuario(usuarioLimpio)
                if (existente != null &&
                    existente.id != (usuarioInicial?.id ?: 0)
                ) {
                    error = "Ese usuario ya existe, elige otro"
                    return@launch
                }
                // Código QR solo para tortilleras (se usa el
                // próximo año en Producción): TORT-001, TORT-002…
                // Se genera el siguiente libre; la base además
                // tiene índice único en codigoQR.
                var codigoQR = usuarioInicial?.codigoQR
                if (rol == Rol.TORTILLERA && codigoQR.isNullOrBlank()) {
                    val usados = db.usuarioDao().todos().first()
                        .mapNotNull { it.codigoQR }.toSet()
                    var numero = 1
                    while ("TORT-" + numero.toString()
                            .padStart(3, '0') in usados
                    ) numero++
                    codigoQR = "TORT-" + numero.toString().padStart(3, '0')
                }
                val guardado = Usuario(
                    id = usuarioInicial?.id ?: 0,
                    nombre = nombre.trim(),
                    usuario = usuarioLimpio,
                    contrasenaHash = when {
                        contrasena.isNotEmpty() ->
                            Seguridad.nuevaHuella(contrasena)
                        else -> usuarioInicial?.contrasenaHash ?: ""
                    },
                    rol = rol,
                    pagoPorBolaCentavos = pago,
                    codigoQR = if (rol == Rol.TORTILLERA) codigoQR
                    else usuarioInicial?.codigoQR,
                    activo = activo,
                    cambiarContrasena =
                        usuarioInicial?.cambiarContrasena ?: false,
                    // Global: este cambio es el mas reciente
                    // y sube solo a los demas aparatos.
                    actualizadoEn = System.currentTimeMillis(),
                    pendienteSubir = true,
                    // Editar no borra el en-turno de hoy.
                    enTurnoFecha =
                        usuarioInicial?.enTurnoFecha ?: ""
                )
                if (usuarioInicial == null) {
                    db.usuarioDao().insertar(guardado)
                } else {
                    db.usuarioDao().actualizar(guardado)
                }
                programarSubidaUsuarios(db)
                onCerrar()
            }
        }
    }

    AlertDialog(
        onDismissRequest = onCerrar,
        title = {
            Text(
                if (usuarioInicial == null) "Nuevo usuario"
                else "Editar usuario"
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = nombre,
                    onValueChange = { nombre = it },
                    label = { Text("Nombre") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = usuarioTexto,
                    onValueChange = { usuarioTexto = it },
                    label = { Text("Usuario (para entrar)") },
                    singleLine = true,
                    // Al editar no se cambia: es la identidad
                    // global del usuario en todos los aparatos.
                    enabled = usuarioInicial == null,
                    modifier = Modifier.fillMaxWidth()
                )
                if (usuarioInicial != null) {
                    Text(
                        "El usuario no se cambia; si hace falta otro, " +
                            "desactiva este y crea uno nuevo.",
                        fontSize = 12.sp,
                        color = CafeClaro
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = contrasena,
                    onValueChange = { contrasena = it },
                    label = {
                        Text(
                            if (usuarioInicial == null) "Contraseña"
                            else "Contraseña nueva (vacía = no cambiar)"
                        )
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                if (esElMismo) {
                    Text(
                        "Rol: ${textoRol(rol)} (no puedes cambiar tu " +
                            "propio rol ni desactivarte)",
                        fontSize = 15.sp,
                        color = CafeGarza
                    )
                } else {
                    SelectorLista(
                        etiqueta = "Rol",
                        valor = textoRol(rol),
                        opciones = listOf(
                            "Mostrador", "Repartidor",
                            "Tortillera", "Jefa", "Admin"
                        ),
                        onElegir = {
                            rol = when (it) {
                                "Admin" -> Rol.ADMIN
                                "Repartidor" -> Rol.REPARTIDOR
                                "Tortillera" -> Rol.TORTILLERA
                                "Jefa" -> Rol.JEFA
                                else -> Rol.MOSTRADOR
                            }
                        }
                    )
                    Text(
                        "Jefa: números generales del día y " +
                            "asignar actividades, nada más. " +
                            "Admin ve todo.",
                        fontSize = 12.sp,
                        color = CafeClaro
                    )
                }
                if (rol == Rol.TORTILLERA) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = pagoTexto,
                        onValueChange = { pagoTexto = it },
                        label = { Text("Pago por bola ($)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Activo (puede entrar)", fontSize = 16.sp)
                    Switch(
                        checked = activo,
                        onCheckedChange = { activo = it },
                        enabled = !esElMismo
                    )
                }
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = RojoError)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { guardar() }) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(onClick = onCerrar) { Text("Cancelar") }
        }
    )
}
