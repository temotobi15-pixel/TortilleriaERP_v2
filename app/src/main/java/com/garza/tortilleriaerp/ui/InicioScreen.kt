package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.Rol
import com.garza.tortilleriaerp.data.Seccion
import com.garza.tortilleriaerp.data.Usuario

/*
 * Pantalla 2 — Inicio (aprobada, recortada a Ventas v1).
 * Módulos según rol (2026-12-18): Admin ve todo, incluida la
 * secciones Usuarios y Apariencia; Mostrador y Repartidor solo Ventas;
 * Tortillera espera Producción (próximo año). Botones grandes,
 * 2 o 3 por fila según el ancho (tablet horizontal primero,
 * vertical también funciona).
 */
@Composable
fun InicioScreen(
    usuario: Usuario,
    onVentas: () -> Unit,
    onProductos: () -> Unit,
    onAdministracion: () -> Unit,
    onDisenoTicket: () -> Unit,
    onSincronizacion: () -> Unit,
    onUsuarios: () -> Unit,
    onApariencia: () -> Unit,
    onMuse: () -> Unit,
    onPedidos: () -> Unit,
    onMostrador: () -> Unit = {},
    onActividades: () -> Unit = {},
    onRoles: () -> Unit = {},
    onGarzita: () -> Unit = {},
    // Secciones permitidas a este rol (Admin: todas) y si
    // este aparato es celular (pantalla chica).
    permisos: Set<String> = Seccion.TODAS.toSet(),
    esCelular: Boolean = false,
    onCerrarSesion: () -> Unit
) {
    val todos = listOf(
        Seccion.VENTAS to ("Ventas" to onVentas),
        Seccion.PEDIDOS to ("Pedidos" to onPedidos),
        Seccion.MOSTRADOR to ("Mis pedidos" to onMostrador),
        Seccion.ACTIVIDADES to ("Actividades" to onActividades),
        Seccion.PRODUCTOS to ("Productos" to onProductos),
        Seccion.ADMINISTRACION to
            ("Administración" to onAdministracion),
        Seccion.USUARIOS to ("Usuarios" to onUsuarios),
        Seccion.ROLES to ("Roles y permisos" to onRoles),
        Seccion.DISENO_TICKET to
            ("Diseño del ticket" to onDisenoTicket),
        Seccion.SINCRONIZACION to
            ("Sincronización" to onSincronizacion),
        Seccion.APARIENCIA to ("Apariencia" to onApariencia),
        Seccion.MUSE to ("Muse" to onMuse),
        Seccion.GARZITA to ("Garzita" to onGarzita)
    )
    // En celular, quien no es Admin solo levanta pedidos:
    // el mismo usuario, sin crear otro para el celular.
    val modulos = todos.filter { (seccion, _) ->
        seccion in permisos &&
            (!esCelular || usuario.rol == Rol.ADMIN ||
                seccion == Seccion.PEDIDOS ||
                seccion == Seccion.MOSTRADOR ||
                seccion == Seccion.ACTIVIDADES ||
                seccion == Seccion.GARZITA ||
                (usuario.rol == Rol.JEFA &&
                    seccion == Seccion.ADMINISTRACION))
    }.map { it.second }

    Column(modifier = Modifier.fillMaxSize()) {
        EncabezadoGarza(titulo = "Inicio")
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp)
        ) {
            Text(
                "Hola, ${usuario.nombre}",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
            Text(
                textoRol(usuario.rol) +
                    if (esCelular) " · celular" else " · tablet",
                fontSize = 15.sp,
                color = CafeClaro
            )
            Spacer(Modifier.height(16.dp))
            if (modulos.isEmpty()) {
                Text(
                    "Sin secciones permitidas. Pide a " +
                        "Admin que te dé acceso en Roles y " +
                        "permisos.",
                    fontSize = 16.sp,
                    color = CafeClaro
                )
                Spacer(Modifier.height(16.dp))
            }

            BoxWithConstraints(modifier = Modifier.weight(1f)) {
                val columnas = if (maxWidth > 600.dp) 3 else 2
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columnas),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(modulos) { (nombre, accion) ->
                        BotonGrande(
                            texto = nombre,
                            onClick = accion,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(84.dp)
                        )
                    }
                }
            }

            // Actualización automática: solo avisa aquí en Inicio,
            // nunca en medio de una venta.
            AvisoActualizacion()

            BotonGrande(
                texto = "Cerrar sesión",
                onClick = onCerrarSesion,
                modifier = Modifier.fillMaxWidth(),
                color = CafeClaro
            )
        }
    }
}
