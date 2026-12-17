package com.garza.tortilleriaerp.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Paleta "Café Garza" de las pantallas aprobadas.
val VerdeGarza = Color(0xFF2E7D32)
val VerdeOscuro = Color(0xFF1B5E20)
val CafeGarza = Color(0xFF4E342E)
val CafeClaro = Color(0xFF8D6E63)
val CremaFondo = Color(0xFFFFF8E1)
val RojoError = Color(0xFFC62828)

private val EsquemaGarza = lightColorScheme(
    primary = VerdeGarza,
    onPrimary = Color.White,
    secondary = CafeGarza,
    onSecondary = Color.White,
    background = CremaFondo,
    onBackground = CafeGarza,
    surface = Color.White,
    onSurface = CafeGarza,
    error = RojoError
)

// Color de categoría estilo Loyverse (arreglo 8): el nombre
// guardado en la base se convierte al color para pintar.
fun colorDeCategoria(nombreColor: String): Color = when (nombreColor) {
    "ROJO" -> Color(0xFFE53935)
    "ROSA" -> Color(0xFFEC407A)
    "NARANJA" -> Color(0xFFFB8C00)
    "AMARILLO" -> Color(0xFFFDD835)
    "VERDE" -> Color(0xFF43A047)
    "AZUL" -> Color(0xFF1E88E5)
    "MORADO" -> Color(0xFF8E24AA)
    else -> Color(0xFF9E9E9E) // GRIS y cualquier otro
}

@Composable
fun TemaGarza(contenido: @Composable () -> Unit) {
    MaterialTheme(colorScheme = EsquemaGarza, content = contenido)
}
