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
import com.garza.tortilleriaerp.data.Usuario

/*
 * Pantalla 2 — Inicio (aprobada, recortada a Ventas v1).
 * Empleados y Producción se agregan el próximo año; por ahora
 * solo módulos de ventas. Botones grandes, 2 o 3 por fila según
 * el ancho (tablet horizontal primero, vertical también funciona).
 */
@Composable
fun InicioScreen(
    usuario: Usuario,
    onVentas: () -> Unit,
    onProductos: () -> Unit,
    onAdministracion: () -> Unit,
    onDisenoTicket: () -> Unit,
    onSincronizacion: () -> Unit,
    onCerrarSesion: () -> Unit
) {
    val modulos = listOf(
        "Ventas" to onVentas,
        "Productos" to onProductos,
        "Administración" to onAdministracion,
        "Diseño del ticket" to onDisenoTicket,
        "Sincronización" to onSincronizacion
    )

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
            Spacer(Modifier.height(16.dp))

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

            BotonGrande(
                texto = "Cerrar sesión",
                onClick = onCerrarSesion,
                modifier = Modifier.fillMaxWidth(),
                color = CafeClaro
            )
        }
    }
}
