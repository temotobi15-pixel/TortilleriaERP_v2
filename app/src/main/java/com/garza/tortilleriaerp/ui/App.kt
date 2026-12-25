package com.garza.tortilleriaerp.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.Rol
import com.garza.tortilleriaerp.data.Seccion
import com.garza.tortilleriaerp.data.TicketBorrador
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.NotificacionesPedidos
import com.garza.tortilleriaerp.data.iniciarVigilanciaRed
import com.garza.tortilleriaerp.data.programarSincronizacionAutomatica
import com.garza.tortilleriaerp.data.sembrarSiHaceFalta
import com.garza.tortilleriaerp.util.compartirPedido
import com.garza.tortilleriaerp.util.compartirTicket
import com.garza.tortilleriaerp.util.hoyFechaDia
import com.garza.tortilleriaerp.util.imprimirAbono
import com.garza.tortilleriaerp.util.imprimirTicket
import kotlinx.coroutines.launch

/*
 * Navegación de la app (sin librería extra: una pantalla a la vez).
 * El ticket en curso (borrador) vive aquí para no perderse al
 * cambiar de pantalla.
 *
 * VENTAS v1 COMPLETA: Login, Inicio, Ventas, Cobrar, Productos,
 * Recibos, Caja, Turno, Administración y Diseño del ticket con
 * impresión térmica Bluetooth de 58 mm. Usuarios y Apariencia se agregaron el
 * 2026-12-18 (solo Admin). Desde 2026-12-21 los usuarios y
 * permisos son globales entre tablets y celulares.
 * Producción se
 * agrega el próximo año.
 */
enum class Pantalla {
    LOGIN, INICIO, VENTAS, COBRAR, PRODUCTOS,
    RECIBOS, CAJA, TURNO, ADMINISTRACION, DISENO_TICKET,
    SINCRONIZACION, USUARIOS, APARIENCIA, MUSE, PEDIDOS, ROLES,
    MOSTRADOR, ACTIVIDADES, GARZITA
}

@Composable
fun GarzaApp(db: AppDatabase) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    var listo by remember { mutableStateOf(false) }
    var sesion by remember { mutableStateOf<Usuario?>(null) }
    var pantalla by remember { mutableStateOf(Pantalla.LOGIN) }
    var borrador by remember { mutableStateOf(TicketBorrador()) }
    // A dónde volver desde Cobrar (Ventas o Administración).
    var origenCobro by remember { mutableStateOf(Pantalla.VENTAS) }

    LaunchedEffect(Unit) {
        sembrarSiHaceFalta(db)
        listo = true
        // Usuarios globales: sincronizar al abrir (antes del
        // login) y en cuanto vuelva internet. Sin red no
        // pasa nada: se entra con la copia local.
        iniciarVigilanciaRed(contexto, db)
        // Avisos locales de pedidos en este aparato.
        NotificacionesPedidos.iniciar(contexto)
        NotificacionesPedidos.reprogramar(db)
        programarSincronizacionAutomatica(db)
    }
    // Si en otro aparato cambian el rol o desactivan al
    // usuario en sesion, esta sesion se actualiza sola (y se
    // cierra si lo desactivaron).
    val usuariosDb by db.usuarioDao().todos()
        .collectAsState(initial = emptyList())
    LaunchedEffect(usuariosDb, sesion?.id) {
        val actual = sesion ?: return@LaunchedEffect
        val fresco = usuariosDb.firstOrNull { it.id == actual.id }
            ?: return@LaunchedEffect
        if (!fresco.activo) {
            sesion = null
            pantalla = Pantalla.LOGIN
        } else if (fresco != actual) {
            sesion = fresco
        }
    }

    val configuracion by db.configuracionDao().observar()
        .collectAsState(initial = null)
    val permisosGuardados by db.permisoRolDao().todos()
        .collectAsState(initial = emptyList())
    // Celular vs tablet por tamano de pantalla: el mismo
    // usuario sirve en ambos, sin crear otro.
    val esCelular =
        LocalConfiguration.current.smallestScreenWidthDp < 600
    // Apariencia: el tema guardado se aplica en toda la app.
    LaunchedEffect(configuracion?.colorPrincipal) {
        EstadoTema.aplicar(configuracion?.colorPrincipal)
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
    val usuario = sesion
    val permisos: Set<String> = if (usuario == null) emptySet()
    else Seccion.TODAS.filter { seccion ->
        usuario.rol == Rol.ADMIN ||
            (permisosGuardados.firstOrNull {
                it.rol == usuario.rol && it.seccion == seccion
            }?.permitido
                ?: Seccion.porDefecto(usuario.rol, seccion))
    }.toSet()
    fun puede(seccion: String): Boolean =
        usuario != null && seccion in permisos &&
            (!esCelular || usuario.rol == Rol.ADMIN ||
                seccion == Seccion.PEDIDOS ||
                seccion == Seccion.MOSTRADOR ||
                seccion == Seccion.ACTIVIDADES ||
                seccion == Seccion.GARZITA ||
                (usuario.rol == Rol.JEFA &&
                    seccion == Seccion.ADMINISTRACION))
    when {
        usuario == null || pantalla == Pantalla.LOGIN -> {
            LoginScreen(db = db, onEntrar = {
                sesion = it
                pantalla = Pantalla.INICIO
            })
        }
        pantalla == Pantalla.VENTAS && puede(Seccion.VENTAS) -> {
            BackHandler { pantalla = Pantalla.INICIO }
            VentasScreen(
                db = db,
                usuario = usuario,
                borrador = borrador,
                onBorradorChange = { borrador = it },
                diaCerrado = diaCerrado,
                onVolver = { pantalla = Pantalla.INICIO },
                onCobrar = { listo ->
                    borrador = listo
                    origenCobro = Pantalla.VENTAS
                    pantalla = Pantalla.COBRAR
                },
                onRecibos = { pantalla = Pantalla.RECIBOS },
                onCaja = { pantalla = Pantalla.CAJA },
                onTurno = { pantalla = Pantalla.TURNO },
                onImprimir = { folio ->
                    alcance.launch { imprimirTicket(contexto, db, folio) }
                },
                onCompartir = { folio ->
                    alcance.launch {
                        compartirTicket(contexto, db, folio)?.let {
                            Toast.makeText(
                                contexto, it, Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            )
        }
        pantalla == Pantalla.COBRAR -> {
            BackHandler { pantalla = origenCobro }
            CobrarScreen(
                db = db,
                usuario = usuario,
                borrador = borrador,
                diaCerrado = diaCerrado,
                configuracion = configuracion,
                onVolver = { pantalla = origenCobro },
                onCobrado = {
                    borrador = TicketBorrador()
                    pantalla = Pantalla.VENTAS
                },
                onImprimir = { folio ->
                    alcance.launch { imprimirTicket(contexto, db, folio) }
                },
                onCompartir = { folio ->
                    alcance.launch {
                        compartirTicket(contexto, db, folio)?.let {
                            Toast.makeText(
                                contexto, it, Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            )
        }
        pantalla == Pantalla.RECIBOS -> {
            BackHandler { pantalla = Pantalla.VENTAS }
            RecibosScreen(
                db = db,
                usuario = usuario,
                onVolver = { pantalla = Pantalla.VENTAS },
                onReimprimir = { folio ->
                    alcance.launch { imprimirTicket(contexto, db, folio) }
                },
                diaCerrado = diaCerrado,
                onImprimirAbono = { folio ->
                    alcance.launch { imprimirAbono(contexto, db, folio) }
                },
                onCompartir = { folio ->
                    alcance.launch {
                        compartirTicket(contexto, db, folio)?.let {
                            Toast.makeText(
                                contexto, it, Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            )
        }
        pantalla == Pantalla.CAJA -> {
            BackHandler { pantalla = Pantalla.VENTAS }
            CajaScreen(
                db = db,
                usuario = usuario,
                onVolver = { pantalla = Pantalla.VENTAS }
            )
        }
        pantalla == Pantalla.TURNO -> {
            BackHandler { pantalla = Pantalla.VENTAS }
            TurnoScreen(
                db = db,
                usuario = usuario,
                onVolver = { pantalla = Pantalla.VENTAS },
                onTerminar = { pantalla = Pantalla.INICIO }
            )
        }
        pantalla == Pantalla.PRODUCTOS && puede(Seccion.PRODUCTOS) -> {
            BackHandler { pantalla = Pantalla.INICIO }
            ProductosScreen(
                db = db,
                onVolver = { pantalla = Pantalla.INICIO },
                esAdmin = usuario.rol == Rol.ADMIN
            )
        }
        pantalla == Pantalla.ADMINISTRACION && puede(Seccion.ADMINISTRACION) -> {
            BackHandler { pantalla = Pantalla.INICIO }
            AdministracionScreen(
                db = db,
                usuario = usuario,
                onVolver = { pantalla = Pantalla.INICIO },
                onCobrarPendiente = { pendiente ->
                    borrador = pendiente
                    origenCobro = Pantalla.ADMINISTRACION
                    pantalla = Pantalla.COBRAR
                }
            )
        }
        pantalla == Pantalla.SINCRONIZACION && puede(Seccion.SINCRONIZACION) -> {
            BackHandler { pantalla = Pantalla.INICIO }
            SincronizacionScreen(
                db = db,
                usuario = usuario,
                onVolver = { pantalla = Pantalla.INICIO }
            )
        }
        pantalla == Pantalla.USUARIOS && puede(Seccion.USUARIOS) -> {
            BackHandler { pantalla = Pantalla.INICIO }
            UsuariosScreen(
                db = db,
                usuarioActual = usuario,
                onVolver = { pantalla = Pantalla.INICIO }
            )
        }
        pantalla == Pantalla.APARIENCIA && puede(Seccion.APARIENCIA) -> {
            BackHandler { pantalla = Pantalla.INICIO }
            AparienciaScreen(
                db = db,
                onVolver = { pantalla = Pantalla.INICIO }
            )
        }
        pantalla == Pantalla.MUSE && puede(Seccion.MUSE) -> {
            BackHandler { pantalla = Pantalla.INICIO }
            MuseScreen(
                db = db,
                usuario = usuario,
                onVolver = { pantalla = Pantalla.INICIO }
            )
        }
        pantalla == Pantalla.PEDIDOS && puede(Seccion.PEDIDOS) -> {
            BackHandler { pantalla = Pantalla.INICIO }
            PedidosScreen(
                db = db,
                usuario = usuario,
                onVolver = { pantalla = Pantalla.INICIO },
                onImprimirAbono = { folio ->
                    alcance.launch {
                        imprimirAbono(contexto, db, folio)
                    }
                },
                onCompartirPedido = { pedidoId ->
                    alcance.launch {
                        compartirPedido(
                            contexto, db, pedidoId
                        )?.let {
                            Toast.makeText(
                                contexto, it, Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            )
        }
        pantalla == Pantalla.MOSTRADOR &&
            puede(Seccion.MOSTRADOR) -> {
            BackHandler { pantalla = Pantalla.INICIO }
            MostradorScreen(
                db = db,
                usuario = usuario,
                onVolver = { pantalla = Pantalla.INICIO },
                onCompartirPedido = { pedidoId ->
                    alcance.launch {
                        compartirPedido(
                            contexto, db, pedidoId
                        )?.let {
                            Toast.makeText(
                                contexto, it, Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            )
        }
        pantalla == Pantalla.ACTIVIDADES &&
            puede(Seccion.ACTIVIDADES) -> {
            BackHandler { pantalla = Pantalla.INICIO }
            ActividadesScreen(
                db = db,
                usuario = usuario,
                onVolver = { pantalla = Pantalla.INICIO }
            )
        }
        pantalla == Pantalla.GARZITA &&
            puede(Seccion.GARZITA) -> {
            BackHandler { pantalla = Pantalla.INICIO }
            GarzitaScreen(
                db = db,
                usuario = usuario,
                onVolver = { pantalla = Pantalla.INICIO }
            )
        }
        pantalla == Pantalla.ROLES && usuario.rol == Rol.ADMIN -> {
            BackHandler { pantalla = Pantalla.INICIO }
            RolesScreen(
                db = db,
                onVolver = { pantalla = Pantalla.INICIO }
            )
        }
        pantalla == Pantalla.DISENO_TICKET && puede(Seccion.DISENO_TICKET) -> {
            BackHandler { pantalla = Pantalla.INICIO }
            DisenoTicketScreen(
                db = db,
                onVolver = { pantalla = Pantalla.INICIO }
            )
        }
        else -> {
            InicioScreen(
                usuario = usuario,
                onVentas = { pantalla = Pantalla.VENTAS },
                onProductos = { pantalla = Pantalla.PRODUCTOS },
                onAdministracion = { pantalla = Pantalla.ADMINISTRACION },
                onDisenoTicket = { pantalla = Pantalla.DISENO_TICKET },
                onSincronizacion = { pantalla = Pantalla.SINCRONIZACION },
                onUsuarios = { pantalla = Pantalla.USUARIOS },
                onApariencia = { pantalla = Pantalla.APARIENCIA },
                onMuse = { pantalla = Pantalla.MUSE },
                onPedidos = { pantalla = Pantalla.PEDIDOS },
                onMostrador = { pantalla = Pantalla.MOSTRADOR },
                onActividades = { pantalla = Pantalla.ACTIVIDADES },
                onRoles = { pantalla = Pantalla.ROLES },
                onGarzita = { pantalla = Pantalla.GARZITA },
                permisos = permisos,
                esCelular = esCelular,
                onCerrarSesion = {
                    sesion = null
                    borrador = TicketBorrador()
                    pantalla = Pantalla.LOGIN
                }
            )
        }
    }
}
