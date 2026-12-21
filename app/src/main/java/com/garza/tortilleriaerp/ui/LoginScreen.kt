package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    "Bienvenido",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = CafeGarza
                )
                Spacer(Modifier.height(20.dp))
                OutlinedTextField(
                    value = usuarioTexto,
                    onValueChange = { usuarioTexto = it },
                    label = { Text("Usuario") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = contrasena,
                    onValueChange = { contrasena = it },
                    label = { Text("Contraseña") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(error!!, color = RojoError, fontSize = 15.sp)
                }
                Spacer(Modifier.height(20.dp))
                BotonGrande(
                    texto = if (entrando) "Entrando..." else "Entrar",
                    onClick = { intentarEntrar() },
                    modifier = Modifier.fillMaxWidth(),
                    habilitado = !entrando &&
                        usuarioTexto.isNotBlank() && contrasena.isNotEmpty()
                )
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
                            "Pon una nueva para continuar."
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = nueva,
                        onValueChange = { nueva = it },
                        label = { Text("Contraseña nueva") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = repetir,
                        onValueChange = { repetir = it },
                        label = { Text("Repetir contraseña") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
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
                            errorCambio = "La contraseña debe tener al menos 4 caracteres"
                        nueva != repetir ->
                            errorCambio = "Las contraseñas no coinciden"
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
