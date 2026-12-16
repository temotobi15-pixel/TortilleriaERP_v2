package com.garza.tortilleriaerp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.TicketBorrador
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.sembrarSiHaceFalta
import com.garza.tortilleriaerp.util.hoyFechaDia

/*
 * Navegación de la app (sin librería extra: una pantalla a la vez).
 * El ticket en curso (borrador) vive aquí para no perderse al ir
 * a Cobrar y volver.
 *
 * PASO 3: se activa Cobrar. Recibos/Caja/Turno en el paso 4;
 * Administración y Diseño del ticket en el paso 5.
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
    var borrador by remember { mutableStateOf(TicketBorrador()) }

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

    val cierreHoy by db.cierreDiaDao().observar(hoyFechaDia())
        .collectAsState(initial = null)
    val diaCerrado = cierreHoy?.estaCerrado == true
    val configuracion by db.configuracionDao().observar()
        .collectAsState(initial = null)

    val usuario = sesion
    when {
        usuario == null || pantalla == Pantalla.LOGIN -> {
            LoginScreen(db = db, onEntrar = {
                sesion = it
                pantalla = Pantalla.INICIO
            })
        }
        avisoPaso != null -> {
            BackHandler { avisoPaso = null }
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
                        "Esta pantalla se activa en un paso siguiente " +
                            "del paquete Ventas v1.",
                        fontSize = 18.sp,
                        color = CafeGarza
                    )
                }
            }
        }
        pantalla == Pantalla.VENTAS -> {
            BackHandler { pantalla = Pantalla.INICIO }
            VentasScreen(
                db = db,
                usuario = usuario,
                borrador = borrador,
                onBorradorChange = { borrador = it },
                diaCerrado = diaCerrado,
                onVolver = { pantalla = Pantalla.INICIO },
                onCobrar = { pantalla = Pantalla.COBRAR },
                onRecibos = { avisoPaso = "Recibos (paso 4)" },
                onCaja = { avisoPaso = "Entrada / Retiro de caja (paso 4)" },
                onTurno = { avisoPaso = "Terminar turno (paso 4)" }
            )
        }
        pantalla == Pantalla.COBRAR -> {
            BackHandler { pantalla = Pantalla.VENTAS }
            CobrarScreen(
                db = db,
                usuario = usuario,
                borrador = borrador,
                diaCerrado = diaCerrado,
                configuracion = configuracion,
                onVolver = { pantalla = Pantalla.VENTAS },
                onCobrado = {
                    borrador = TicketBorrador()
                    pantalla = Pantalla.VENTAS
                }
                // onImprimir se conecta en el paso 5.
            )
        }
        pantalla == Pantalla.PRODUCTOS -> {
            BackHandler { pantalla = Pantalla.INICIO }
            ProductosScreen(db = db, onVolver = { pantalla = Pantalla.INICIO })
        }
        else -> {
            InicioScreen(
                usuario = usuario,
                onVentas = { pantalla = Pantalla.VENTAS },
                onProductos = { pantalla = Pantalla.PRODUCTOS },
                onAdministracion = { avisoPaso = "Administración (paso 5)" },
                onDisenoTicket = { avisoPaso = "Diseño del ticket (paso 5)" },
                onCerrarSesion = {
                    sesion = null
                    borrador = TicketBorrador()
                    pantalla = Pantalla.LOGIN
                }
            )
        }
    }
}
