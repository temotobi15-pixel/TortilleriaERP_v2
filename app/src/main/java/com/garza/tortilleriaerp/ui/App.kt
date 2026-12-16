package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.sembrarSiHaceFalta

/*
 * Navegación de la app (sin librería extra: una pantalla a la vez,
 * guardada en memoria). Sesión = usuario que entró.
 *
 * PASO 1: Login + Inicio + Productos. Ventas, Administración y
 * Diseño del ticket se activan en los pasos 2 y 5 reemplazando
 * este archivo.
 */
enum class Pantalla {
    LOGIN, INICIO, VENTAS, COBRAR, PRODUCTOS,
    RECIBOS, CAJA, TURNO, ADMINISTRACION, DISENO_TICKET
}

@Composable
fun GarzaApp(db: AppDatabase) {
    var listo by remember { mutableStateOf(false) }
    var sesion by remember { mutableStateOf<Usuario?>(null) }
    var pantalla by remember { mutableStateOf(Pantalla.LOGIN) }
    var avisoPaso by remember { mutableStateOf<String?>(null) }

    // Primer arranque: crea Admin, configuración y productos semilla.
    LaunchedEffect(Unit) {
        sembrarSiHaceFalta(db)
        listo = true
    }

    if (!listo) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = VerdeGarza)
        }
        return
    }

    val usuario = sesion
    when {
        usuario == null || pantalla == Pantalla.LOGIN -> {
            LoginScreen(db = db, onEntrar = {
                sesion = it
                pantalla = Pantalla.INICIO
            })
        }
        pantalla == Pantalla.PRODUCTOS -> {
            ProductosScreen(db = db, onVolver = { pantalla = Pantalla.INICIO })
        }
        avisoPaso != null -> {
            Column(modifier = Modifier.fillMaxSize()) {
                EncabezadoGarza(
                    titulo = avisoPaso!!,
                    onVolver = { avisoPaso = null }
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Esta pantalla se activa en el siguiente paso " +
                            "del paquete Ventas v1.",
                        fontSize = 18.sp,
                        color = CafeGarza
                    )
                }
            }
        }
        else -> {
            InicioScreen(
                usuario = usuario,
                onVentas = { avisoPaso = "Ventas" },
                onProductos = { pantalla = Pantalla.PRODUCTOS },
                onAdministracion = { avisoPaso = "Administración" },
                onDisenoTicket = { avisoPaso = "Diseño del ticket" },
                onCerrarSesion = {
                    sesion = null
                    pantalla = Pantalla.LOGIN
                }
            )
        }
    }
}
