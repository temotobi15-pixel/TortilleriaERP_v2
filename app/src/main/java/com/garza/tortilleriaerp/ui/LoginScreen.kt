package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.Seguridad
import com.garza.tortilleriaerp.data.programarSubidaUsuarios
import com.garza.tortilleriaerp.data.sincronizarUsuarios
import com.garza.tortilleriaerp.data.Usuario
import kotlinx.coroutines.launch

/*
 * Pantalla 1 — Login (aprobada).
 * Usuario y contraseña. Si la contraseña es la temporal del Admin
 * semilla, pide cambiarla antes de entrar.
 */
@Composable
fun LoginScreen(
    db: AppDatabase,
    onEntrar: (Usuario) -> Unit
) {
    val alcance = rememberCoroutineScope()
    var usuarioTexto by remember { mutableStateOf("") }
    var contrasena by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var entrando by remember { mutableStateOf(false) }
    var usuarioPorCambiar by remember { mutableStateOf<Usuario?>(null) }
    // Compilacion 32: tocar el usuario registrado y teclear
    // PIN en teclado numerico propio, sin desplegar teclado.
    val usuariosRegistrados by db.usuarioDao().todos()
        .collectAsState(initial = emptyList())
    var mostrarLetras by remember { mutableStateOf(false) }

    fun intentarEntrar() {
        if (entrando) return
        entrando = true
        error = null
        alcance.launch {
            // Primero la copia local: sin internet se entra
            // igual con la ultima sincronizada. Solo si no
            // entra se sincronizan usuarios globales y se
            // reintenta (usuario recien creado en otra
            // tablet o contrasena cambiada alla).
            val inicial = db.usuarioDao()
                .porUsuario(usuarioTexto.trim().lowercase())
            val encontrado = if (inicial == null ||
                !Seguridad.coincide(inicial, contrasena) ||
                !inicial.activo
            ) {
                sincronizarUsuarios(db)
                db.usuarioDao()
                    .porUsuario(usuarioTexto.trim().lowercase())
            } else {
                inicial
            }
            entrando = false
            when {
                encontrado == null ||
                    !Seguridad.coincide(encontrado, contrasena) ->
                    error = "Usuario o contraseña incorrectos"
                !encontrado.activo ->
                    error = "Este usuario está desactivado. Pide ayuda al Admin."
                encontrado.cambiarContrasena ->
                    usuarioPorCambiar = encontrado
                else -> {
                    // Huella vieja SHA-256: se migra a PBKDF2
                    // ahora que la contrasena ya se verifico.
                    // No cambia actualizadoEn (no es un cambio
                    // de contrasena); la mejora sube sola.
                    var sesion = encontrado
                    if (Seguridad.esLegado(encontrado.contrasenaHash)) {
                        sesion = encontrado.copy(
                            contrasenaHash =
                                Seguridad.nuevaHuella(contrasena),
                            pendienteSubir = true
                        )
                        db.usuarioDao().actualizar(sesion)
                        programarSubidaUsuarios(db)
                    }
                    onEntrar(sesion)
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        EncabezadoGarza(titulo = "Iniciar sesión")
        // Compilacion 33: dos columnas en tablet horizontal
        // (usuarios | PIN), compactas y con scroll por
        // columna: el teclado completo (fila del 0) y el
        // boton Entrar caben sin desplazar; si hay muchos
        // usuarios solo se desplaza la columna izquierda.
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    "¿Quién eres?",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = CafeGarza
                )
                Spacer(Modifier.height(6.dp))
                val activos = usuariosRegistrados.filter { it.activo }
                if (activos.isEmpty()) {
                    Text(
                        "Cargando usuarios…",
                        color = CafeClaro, fontSize = 15.sp
                    )
                } else {
                    activos.chunked(2).forEach { fila ->
                        Row(
                            horizontalArrangement =
                                Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            fila.forEach { registrado ->
                                FilterChip(
                                    selected = usuarioTexto ==
                                        registrado.usuario,
                                    onClick = {
                                        usuarioTexto =
                                            registrado.usuario
                                        contrasena = ""
                                        error = null
                                    },
                                    label = {
                                        Text(
                                            registrado.nombre
                                                .ifBlank {
                                                    registrado.usuario
                                                },
                                            fontSize = 15.sp
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(2 - fila.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
            ) {
                val activos = usuariosRegistrados.filter { it.activo }
                if (usuarioTexto.isBlank()) {
                    Text(
                        "Toca tu nombre para poner tu PIN.",
                        color = CafeClaro, fontSize = 16.sp
                    )
                } else {
                    Text(
                        "PIN de " + (activos.firstOrNull {
                            it.usuario == usuarioTexto
                        }?.nombre ?: usuarioTexto) + ": " +
                            "●".repeat(contrasena.length),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = CafeGarza
                    )
                    Spacer(Modifier.height(6.dp))
                    TecladoNumericoGarza(
                        onDigito = { digito ->
                            if (contrasena.length < 12) {
                                contrasena += digito
                                error = null
                            }
                        },
                        onBorrar = {
                            contrasena = contrasena.dropLast(1)
                        },
                        onLimpiar = { contrasena = "" }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement =
                        Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    BotonGrande(
                        texto = if (entrando) "Entrando..."
                        else "Entrar",
                        onClick = { intentarEntrar() },
                        modifier = Modifier.weight(1f),
                        habilitado = !entrando &&
                            usuarioTexto.isNotBlank() &&
                            contrasena.isNotEmpty()
                    )
                    TextButton(
                        onClick = {
                            mostrarLetras = !mostrarLetras
                        }
                    ) {
                        Text("Mi clave tiene letras", maxLines = 1)
                    }
                }
                if (error != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(error!!, color = RojoError, fontSize = 15.sp)
                }
                if (mostrarLetras) {
                    OutlinedTextField(
                        value = contrasena,
                        onValueChange = { contrasena = it },
                        label = { Text("Contraseña") },
                        singleLine = true,
                        visualTransformation =
                            PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    // Cambio obligatorio de la contraseña temporal (Admin semilla).
    val porCambiar = usuarioPorCambiar
    if (porCambiar != null) {
        var nueva by remember { mutableStateOf("") }
        var repetir by remember { mutableStateOf("") }
        var errorCambio by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Cambia tu contraseña") },
            text = {
                Column {
                    Text(
                        "Estás entrando con la contraseña temporal. " +
                            "Pon un PIN numérico nuevo y repítelo."
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (repetir.isEmpty() && nueva.length < 4)
                            "PIN nuevo: " + "●".repeat(nueva.length)
                        else "Repite el PIN: " +
                            "●".repeat(repetir.length),
                        fontWeight = FontWeight.Bold,
                        color = CafeGarza, fontSize = 18.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    TecladoNumericoGarza(
                        onDigito = { digito ->
                            if (nueva.length < 4) nueva += digito
                            else if (repetir.length < 12) {
                                repetir += digito
                            }
                            errorCambio = null
                        },
                        onBorrar = {
                            if (repetir.isNotEmpty()) {
                                repetir = repetir.dropLast(1)
                            } else {
                                nueva = nueva.dropLast(1)
                            }
                        },
                        onLimpiar = {
                            nueva = ""; repetir = ""
                        }
                    )
                    if (errorCambio != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(errorCambio!!, color = RojoError)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when {
                        nueva.length < 4 ->
                            errorCambio = "El PIN debe tener al menos 4 números"
                        nueva != repetir ->
                            errorCambio = "Los PIN no coinciden"
                        else -> alcance.launch {
                            // Aparato nuevo: si ya hay Admin
                            // global en la nube, bajarlo antes
                            // de cambiar la temporal para no
                            // pisarlo. Si bajo, se entra con
                            // la contrasena global de siempre.
                            sincronizarUsuarios(db)
                            val fresco = db.usuarioDao()
                                .porUsuario(porCambiar.usuario)
                            if (fresco != null &&
                                fresco.actualizadoEn > 0 &&
                                !fresco.cambiarContrasena
                            ) {
                                usuarioPorCambiar = null
                                error = "Ya bajó el Admin global: " +
                                    "entra con tu contraseña " +
                                    "de siempre."
                                return@launch
                            }
                            val actualizado = porCambiar.copy(
                                contrasenaHash =
                                    Seguridad.nuevaHuella(nueva),
                                cambiarContrasena = false,
                                actualizadoEn =
                                    System.currentTimeMillis(),
                                pendienteSubir = true
                            )
                            db.usuarioDao().actualizar(actualizado)
                            programarSubidaUsuarios(db)
                            usuarioPorCambiar = null
                            onEntrar(actualizado)
                        }
                    }
                }) { Text("Guardar y entrar") }
            }
        )
    }
}

@Composable
private fun TecladoNumericoGarza(
    onDigito: (String) -> Unit,
    onBorrar: () -> Unit,
    onLimpiar: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("C", "0", "⌫")
        ).forEach { fila ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                fila.forEach { tecla ->
                    OutlinedButton(
                        onClick = {
                            when (tecla) {
                                "C" -> onLimpiar()
                                "⌫" -> onBorrar()
                                else -> onDigito(tecla)
                            }
                        },
                        modifier = Modifier.weight(1f).height(40.dp)
                    ) {
                        Text(tecla, fontSize = 18.sp)
                    }
                }
            }
        }
    }
}
