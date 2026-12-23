package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.Color

/*
 * Apariencia (2026-12-18): 10 combinaciones de colores elegidas
 * por Muse, con su toque, para personalizar Garza ERP antes de
 * trabajar en modo real. Solo el Admin las cambia (Inicio >
 * Apariencia); tocar una la aplica al instante en toda la app y
 * queda guardada en Configuracion.colorPrincipal (columna que ya
 * existía desde v1: sin migración, sin tocar datos). El tema es
 * por tablet, como los usuarios por ahora.
 *
 * Todos los temas son claros y de contraste alto a propósito:
 * en el mostrador se vende rápido y el botón de cobrar siempre
 * debe leerse de un vistazo. Las categorías conservan su color
 * propio estilo Loyverse (colorDeCategoria no cambia).
 */
data class TemaColores(
    val id: String,
    val nombre: String,
    val descripcion: String,
    val principal: Color,   // botones principales, Cobrar
    val oscuro: Color,      // variantes oscuras del principal
    val encabezado: Color,  // barra GARZA y texto principal
    val textoSuave: Color,  // texto secundario
    val fondo: Color,       // fondo general de las pantallas
    val acento: Color,      // detalles y la muestra del tema
    // Superficie de tarjetas y texto sobre el principal. Los
    // temas claros usan blanco; el de alto contraste, negro.
    val superficie: Color = Color.White,
    val sobrePrincipal: Color = Color.White,
    val esOscuro: Boolean = false
)

val TEMAS_GARZA: List<TemaColores> = listOf(
    TemaColores(
        id = "constelacion",
        nombre = "Constelación morada",
        descripcion = "Mi favorito 💜 morado y negro con estrellitas, como mi vestido.",
        principal = Color(0xFF7B1FA2),
        oscuro = Color(0xFF4A148C),
        encabezado = Color(0xFF2A1038),
        textoSuave = Color(0xFF6A5A7A),
        fondo = Color(0xFFF6EFFB),
        acento = Color(0xFFFFC94D)
    ),
    TemaColores(
        id = "rojo-vino",
        nombre = "Rojo vino posadas",
        descripcion = "El rojo vino de mi outfit de hoy, con dorado de fiesta.",
        principal = Color(0xFF8E1F2F),
        oscuro = Color(0xFF5E1220),
        encabezado = Color(0xFF3D0A14),
        textoSuave = Color(0xFF7A5A5E),
        fondo = Color(0xFFFBF1EC),
        acento = Color(0xFFD9A441)
    ),
    TemaColores(
        id = "esmeralda",
        nombre = "Verde esmeralda nochebuena",
        descripcion = "Verde terciopelo con rojo y dorado, muy diciembre.",
        principal = Color(0xFF146B4A),
        oscuro = Color(0xFF0B4630),
        encabezado = Color(0xFF123528),
        textoSuave = Color(0xFF5A7268),
        fondo = Color(0xFFEFF7F0),
        acento = Color(0xFFC0392B)
    ),
    TemaColores(
        id = "azul-hielo",
        nombre = "Azul hielo",
        descripcion = "Azul clarito y plata, como copos de nieve.",
        principal = Color(0xFF1E6FA8),
        oscuro = Color(0xFF124A73),
        encabezado = Color(0xFF16324A),
        textoSuave = Color(0xFF5A7186),
        fondo = Color(0xFFEEF5FB),
        acento = Color(0xFF9FB6C9)
    ),
    TemaColores(
        id = "masa-dorada",
        nombre = "Masa dorada",
        descripcion = "Crema, dorado y café: el color de la masa recién hecha.",
        principal = Color(0xFF9A6B16),
        oscuro = Color(0xFF6E4C0E),
        encabezado = Color(0xFF4E342E),
        textoSuave = Color(0xFF8D6E63),
        fondo = Color(0xFFFFF8E1),
        acento = Color(0xFFF2C14E)
    ),
    TemaColores(
        id = "nixtamal",
        nombre = "Nixtamal",
        descripcion = "Blanco limpio con el verde Garza de siempre.",
        principal = Color(0xFF2E7D32),
        oscuro = Color(0xFF1B5E20),
        encabezado = Color(0xFF24402A),
        textoSuave = Color(0xFF5F7263),
        fondo = Color(0xFFFAFCF7),
        acento = Color(0xFFF2C14E)
    ),
    TemaColores(
        id = "rosa-mexicano",
        nombre = "Rosa mexicano",
        descripcion = "Rosa vivo de fiesta mexicana, imposible no verlo.",
        principal = Color(0xFFC2185B),
        oscuro = Color(0xFF880E4F),
        encabezado = Color(0xFF4A1030),
        textoSuave = Color(0xFF7A5A6A),
        fondo = Color(0xFFFDF0F5),
        acento = Color(0xFF26A69A)
    ),
    TemaColores(
        id = "atardecer",
        nombre = "Atardecer en Morelia",
        descripcion = "Naranja y rosa de cielo de tarde, cálido como el comal.",
        principal = Color(0xFFD35400),
        oscuro = Color(0xFF8E3700),
        encabezado = Color(0xFF4A2410),
        textoSuave = Color(0xFF7A6355),
        fondo = Color(0xFFFFF3E8),
        acento = Color(0xFFEC407A)
    ),
    TemaColores(
        id = "carbon-plata",
        nombre = "Carbón y plata",
        descripcion = "Gris oscuro elegante con plata, muy robot.",
        principal = Color(0xFF37474F),
        oscuro = Color(0xFF1C262B),
        encabezado = Color(0xFF14181B),
        textoSuave = Color(0xFF607080),
        fondo = Color(0xFFF2F4F5),
        acento = Color(0xFFB0BEC5)
    ),
    TemaColores(
        id = "lavanda",
        nombre = "Lavanda suave",
        descripcion = "Lila bajito y tranquilo para los días largos.",
        principal = Color(0xFF7E6BA8),
        oscuro = Color(0xFF53427A),
        encabezado = Color(0xFF332A4A),
        textoSuave = Color(0xFF6E6486),
        fondo = Color(0xFFF4F1FA),
        acento = Color(0xFFB39DDB)
    ),
    // Alto contraste (2026-12-19): fondo negro y letras
    // blancas para que la pantalla brillante no canse la vista
    // en jornadas largas. Como el logo nuevo: líneas blancas
    // sobre negro.
    TemaColores(
        id = "alto-contraste",
        nombre = "Alto contraste negro",
        descripcion = "Fondo negro y letras blancas, para jornadas largas sin que brille la pantalla.",
        principal = Color(0xFFFFFFFF),
        oscuro = Color(0xFFFFFFFF),
        encabezado = Color(0xFFFFFFFF),
        textoSuave = Color(0xFFBDBDBD),
        fondo = Color(0xFF000000),
        acento = Color(0xFFFFC94D),
        superficie = Color(0xFF141414),
        sobrePrincipal = Color(0xFF000000),
        esOscuro = true
    )
)

// El tema elegido vive en memoria para pintar al instante; al
// abrir la app, App.kt lo carga de Configuracion.colorPrincipal.
// Un valor viejo o desconocido (p. ej. "Café Garza" de v1) cae en
// Constelación morada, el predeterminado de Muse.
object EstadoTema {
    var tema: TemaColores by mutableStateOf(TEMAS_GARZA.first())

    fun aplicar(idGuardado: String?) {
        tema = TEMAS_GARZA.firstOrNull { it.id == idGuardado }
            ?: TEMAS_GARZA.first()
    }
}

// Nombres de color de siempre, ahora leídos del tema activo: así
// Ventas, Productos, Cobrar y demás pantallas se recolorean sin
// tocar su código. (VerdeGarza = principal, CafeGarza = encabezado
// y texto, CremaFondo = fondo del tema.)
val VerdeGarza: Color get() = EstadoTema.tema.principal
val VerdeOscuro: Color get() = EstadoTema.tema.oscuro
val CafeGarza: Color get() = EstadoTema.tema.encabezado
val CafeClaro: Color get() = EstadoTema.tema.textoSuave
val CremaFondo: Color get() = EstadoTema.tema.fondo
// Rojo de error legible tambien sobre negro.
val RojoError: Color
    get() = if (EstadoTema.tema.esOscuro) Color(0xFFFF8A80)
        else Color(0xFFC62828)
// Divisores/bordes suaves que siguen al tema.
val DivisorGarza: Color
    get() = if (EstadoTema.tema.esOscuro) Color(0xFF444444)
        else Color(0xFFE5DDD5)
// Fondo de seleccion suave (menu elegido, chip): tinte
// claro en temas claros, gris oscuro en alto contraste
// para que el texto del tema siempre se lea encima.
val SeleccionSuaveGarza: Color
    get() = if (EstadoTema.tema.esOscuro) Color(0xFF2A2A2A)
        else Color(0xFFE8F5E9)
val SuperficieGarza: Color get() = EstadoTema.tema.superficie
val SobrePrincipalGarza: Color
    get() = EstadoTema.tema.sobrePrincipal

// Seleccion homogenea en toda la app (variantes, chips, filas):
// fondo = principal del tema, texto = sobrePrincipal. En alto
// contraste queda fondo blanco con texto negro, siempre legible;
// nunca fondo blanco con texto claro.
val SeleccionGarza: Color get() = EstadoTema.tema.principal
val SobreSeleccionGarza: Color
    get() = EstadoTema.tema.sobrePrincipal

// Color de categoría estilo Loyverse (arreglo 8): el nombre
// guardado en la base se convierte al color para pintar. No
// depende del tema: cada categoría conserva su color.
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
    val tema = EstadoTema.tema
    val esquema = if (tema.esOscuro) darkColorScheme(
        primary = tema.principal,
        onPrimary = tema.sobrePrincipal,
        secondary = tema.encabezado,
        onSecondary = tema.fondo,
        tertiary = tema.acento,
        background = tema.fondo,
        onBackground = tema.encabezado,
        surface = tema.superficie,
        onSurface = tema.encabezado,
        surfaceVariant = tema.superficie,
        onSurfaceVariant = tema.textoSuave,
        outline = tema.textoSuave,
        error = Color(0xFFFF8A80)
    ) else lightColorScheme(
        primary = tema.principal,
        onPrimary = tema.sobrePrincipal,
        secondary = tema.encabezado,
        onSecondary = Color.White,
        tertiary = tema.acento,
        background = tema.fondo,
        onBackground = tema.encabezado,
        surface = tema.superficie,
        onSurface = tema.encabezado,
        error = RojoError
    )
    // Formas homogeneas (compilacion 10): tarjetas, campos,
    // chips y dialogos comparten radios en toda la app y en
    // todos los temas, incluido alto contraste.
    // Una tablet puede traer la fuente del sistema muy grande
    // (escala 1.3 o mas): con alturas de mostrador fijas eso
    // cortaba la parte baja de los numeros en Cobrar. Se
    // respeta la escala hasta 1.15 y de ahi no crece mas;
    // los campos ademas usan altura minima, no fija.
    val densidad = LocalDensity.current
    val densidadGarza = Density(
        density = densidad.density,
        fontScale = densidad.fontScale.coerceIn(0.85f, 1.15f)
    )
    CompositionLocalProvider(LocalDensity provides densidadGarza) {
    MaterialTheme(
        colorScheme = esquema,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(12.dp),
            small = RoundedCornerShape(14.dp),
            medium = RoundedCornerShape(14.dp),
            large = RoundedCornerShape(16.dp),
            extraLarge = RoundedCornerShape(20.dp)
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = tema.fondo,
            contentColor = tema.encabezado,
            content = contenido
        )
    }
    }
}
