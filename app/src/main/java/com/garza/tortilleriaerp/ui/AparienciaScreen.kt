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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AparienciaScreen(
    db: AppDatabase,
    onVolver: () -> Unit
) {
    val alcance = rememberCoroutineScope()
    val temaActual = EstadoTema.tema
    val flujoConfig = remember { db.configuracionDao().observar() }
    val configActual by flujoConfig.collectAsState(initial = null)
    val estiloActual = configActual?.estiloFrecuentes ?: "FONDO"
    val capacidadActual =
        configActual?.capacidadPedidosKgHora ?: 20.0

    Column(modifier = Modifier.fillMaxSize()) {
        EncabezadoGarza(titulo = "Apariencia", onVolver = onVolver)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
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

            BoxWithConstraints(modifier = Modifier.height(560.dp)) {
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

            Spacer(Modifier.height(24.dp))
            Text(
                "Tarjetas de Lo más frecuente",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
            Text(
                "Elige cómo se ven los favoritos en Ventas. " +
                    "Se guarda en esta tablet y se aplica al instante.",
                fontSize = 15.sp,
                color = CafeClaro
            )
            Spacer(Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                ESTILOS_FRECUENTES.forEach { estilo ->
                    TarjetaEstiloFrecuente(
                        estilo = estilo,
                        elegido = estilo.id == estiloActual,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            alcance.launch {
                                val config = db.configuracionDao()
                                    .obtener() ?: Configuracion()
                                db.configuracionDao().actualizar(
                                    config.copy(
                                        estiloFrecuentes = estilo.id
                                    )
                                )
                            }
                        }
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Text(
                "Capacidad de pedidos por hora",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
            Text(
                "Kilos que las tortilleras alcanzan a producir " +
                    "para una misma hora de recogida. Con 4 " +
                    "tortilleras (5 kg en 40-60 min cada una) " +
                    "lo conservador es 20 kg/hora. Si una hora " +
                    "pasa el límite, Pedidos avisa y sugiere " +
                    "otra hora, pero nunca bloquea guardar. " +
                    "Se guarda en esta tablet: pon el mismo " +
                    "valor en las demás.",
                fontSize = 15.sp,
                color = CafeClaro
            )
            Spacer(Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(15.0, 20.0, 25.0, 30.0).forEach { limite ->
                    FilterChip(
                        selected = capacidadActual == limite,
                        onClick = {
                            alcance.launch {
                                val config = db.configuracionDao()
                                    .obtener() ?: Configuracion()
                                db.configuracionDao().actualizar(
                                    config.copy(
                                        capacidadPedidosKgHora = limite
                                    )
                                )
                            }
                        },
                        label = {
                            Text(
                                "${limite.toInt()} kg/hora",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

private data class EstiloFrecuente(
    val id: String,
    val nombre: String,
    val descripcion: String
)

private val ESTILOS_FRECUENTES = listOf(
    EstiloFrecuente(
        "FONDO", "A. Foto de fondo",
        "La foto llena la tarjeta y abajo va nombre y precio."
    ),
    EstiloFrecuente(
        "IZQUIERDA", "B. Foto a la izquierda",
        "Foto alta a un lado, nombre y precio a la derecha."
    ),
    EstiloFrecuente(
        "ARRIBA", "C. Foto grande arriba",
        "Como las demás categorías, nombre en una línea."
    )
)

// Vista previa chiquita de cada estilo, con una tortilla de
// ejemplo, para elegir sin ir a Ventas a probar.
@Composable
private fun TarjetaEstiloFrecuente(
    estilo: EstiloFrecuente,
    elegido: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val borde = if (elegido) SeleccionGarza else DivisorGarza
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(SuperficieGarza)
            .border(
                width = if (elegido) 3.dp else 1.dp,
                color = borde,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable { onClick() }
            .padding(12.dp)
    ) {
        // Mini tarjeta de ejemplo.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(CremaFondo)
        ) {
            when (estilo.id) {
                "IZQUIERDA" -> Row(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .weight(0.85f)
                            .fillMaxSize()
                            .background(Color(0xFFFDD835))
                    ) {
                        Text(
                            "🌽",
                            fontSize = 34.sp,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1.15f)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            "Tortillas",
                            fontWeight = FontWeight.Bold,
                            color = CafeGarza,
                            fontSize = 14.sp
                        )
                        Text(
                            "4 var. · desde $34/kg",
                            color = VerdeOscuro,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
                "ARRIBA" -> Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFFDD835))
                    ) {
                        Text(
                            "🌽",
                            fontSize = 34.sp,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    Text(
                        "Tortillas",
                        fontWeight = FontWeight.Bold,
                        color = CafeGarza,
                        fontSize = 14.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                    Text(
                        "4 var. · desde $34/kg",
                        color = VerdeOscuro,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
                else -> Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFFFDD835))
                    ) {
                        Text(
                            "🌽",
                            fontSize = 44.sp,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(
                                SuperficieGarza.copy(alpha = 0.92f)
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            "Tortillas",
                            fontWeight = FontWeight.Bold,
                            color = CafeGarza,
                            fontSize = 14.sp
                        )
                        Text(
                            "4 var. · desde $34/kg",
                            color = VerdeOscuro,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                estilo.nombre,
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
                    color = VerdeOscuro
                )
            }
        }
        Text(
            estilo.descripcion,
            fontSize = 13.sp,
            color = CafeClaro
        )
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
    val borde = if (elegido) tema.principal else DivisorGarza
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(SuperficieGarza)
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
                    .background(
                        if (tema.esOscuro) Color.Black
                        else tema.encabezado
                    )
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
                        color = tema.sobrePrincipal,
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
                        .border(1.dp, DivisorGarza, CircleShape)
                )
                Spacer(Modifier.width(6.dp))
            }
        }
    }
}
