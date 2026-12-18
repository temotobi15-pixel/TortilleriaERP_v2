package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.Configuracion
import kotlinx.coroutines.launch

/*
 * Apariencia (2026-12-18, solo Admin): 10 combinaciones de
 * colores elegidas por Muse. Tocar una la aplica al instante en
 * toda la app y la guarda en Configuracion.colorPrincipal, así
 * al cerrar y abrir sigue igual. Es por tablet, como los
 * usuarios por ahora; las categorías conservan su color propio.
 */
@Composable
fun AparienciaScreen(
    db: AppDatabase,
    onVolver: () -> Unit
) {
    val alcance = rememberCoroutineScope()
    val temaActual = EstadoTema.tema

    Column(modifier = Modifier.fillMaxSize()) {
        EncabezadoGarza(titulo = "Apariencia", onVolver = onVolver)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp)
        ) {
            Text(
                "Elige los colores de la aplicación",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
            Text(
                "Diez combinaciones que elegí para Garza 💜 " +
                    "Toca una y se aplica al instante en toda la app.",
                fontSize = 15.sp,
                color = CafeClaro
            )
            Spacer(Modifier.height(16.dp))

            BoxWithConstraints(modifier = Modifier.weight(1f)) {
                val columnas = if (maxWidth > 600.dp) 3 else 2
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columnas),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(TEMAS_GARZA) { tema ->
                        TarjetaTema(
                            tema = tema,
                            elegido = tema.id == temaActual.id,
                            onClick = {
                                // Se pinta ya y se guarda; si la
                                // configuración aún no existe, se
                                // crea con los valores de siempre.
                                EstadoTema.aplicar(tema.id)
                                alcance.launch {
                                    val config = db.configuracionDao()
                                        .obtener() ?: Configuracion()
                                    db.configuracionDao().actualizar(
                                        config.copy(colorPrincipal = tema.id)
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

// Vista previa: barra de encabezado, fondo, botón de cobrar y
// acento, para ver cómo se verá la app antes de elegir.
@Composable
private fun TarjetaTema(
    tema: TemaColores,
    elegido: Boolean,
    onClick: () -> Unit
) {
    val borde = if (elegido) tema.principal else Color(0xFFD8D2CC)
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .border(
                width = if (elegido) 3.dp else 1.dp,
                color = borde,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable { onClick() }
            .padding(12.dp)
    ) {
        // Mini app: encabezado + fondo + botón Cobrar.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(tema.fondo)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tema.encabezado)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    "GARZA",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    "Tortillas Taco  $47.00",
                    color = tema.encabezado,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(tema.principal)
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Cobrar",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                tema.nombre,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza,
                modifier = Modifier.weight(1f)
            )
            if (elegido) {
                Text(
                    "✓ En uso",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = tema.principal
                )
            }
        }
        Text(
            tema.descripcion,
            fontSize = 13.sp,
            color = CafeClaro
        )
        Spacer(Modifier.height(8.dp))
        Row {
            listOf(
                tema.principal, tema.encabezado,
                tema.acento, tema.fondo
            ).forEach { color ->
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(1.dp, Color(0xFFD8D2CC), CircleShape)
                )
                Spacer(Modifier.width(6.dp))
            }
        }
    }
}
