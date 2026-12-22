package com.garza.tortilleriaerp.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.Categoria
import com.garza.tortilleriaerp.data.CategoriaProducto
import com.garza.tortilleriaerp.data.ColorCategoria
import com.garza.tortilleriaerp.data.Producto
import com.garza.tortilleriaerp.data.Unidad
import com.garza.tortilleriaerp.data.iniciarVigilanciaRed
import com.garza.tortilleriaerp.data.programarSubidaAutomatica
import com.garza.tortilleriaerp.data.Variante
import com.garza.tortilleriaerp.util.pesos
import com.garza.tortilleriaerp.util.textoAPesosCentavos
import java.io.File
import java.util.UUID
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Pantalla 4 — Alta productos (ficha en 18-fichas-pantallas-pendientes.txt).
 * Lista + formulario: nombre, categoría, variante, precio, unidad
 * KG/PIEZA, foto opcional (local o por URL, ver ImagenProducto.kt),
 * activo. Nada se borra de la base: eliminar un producto (solo
 * Admin, detalle 21 dic) lo desactiva (activo=false, fuera de
 * frecuentes) y deja de aparecer en Ventas, buscadores y en
 * esta lista; queda en "desactivados" por si hay que
 * reactivarlo, y el historial conserva nombre y precio de
 * cada linea. El activo=false ya viaja por la sincronizacion
 * del catalogo (sube la tablet Admin, bajan las demas), sin
 * SQL nuevo.
 *
 * Acomodo estilo Loyverse (2026-12-18): en horizontal (tablet)
 * dos paneles — menú izquierdo (Artículos / Categorías y la lista
 * de categorías para filtrar) y lista derecha desplazable con los
 * productos y su precio, botón + verde para nuevo. Antes las
 * categorías iban arriba y en horizontal los productos quedaban
 * fuera de la pantalla. En vertical va apilado pero todo
 * desplazable: la lista de productos siempre se alcanza.
 */
@Composable
fun ProductosScreen(
    db: AppDatabase,
    onVolver: () -> Unit,
    // Solo el Admin elimina categorías (y en Inicio Productos
    // ya es solo para Admin; esto es el candado extra).
    esAdmin: Boolean = false
) {
    val productos by db.productoDao().todos()
        .collectAsState(initial = emptyList())
    val categoriasGuardadas by db.categoriaDao().todas()
        .collectAsState(initial = emptyList())
    // Color guardado por categoría (arreglo 8, estilo Loyverse).
    val coloresCategoria = categoriasGuardadas.associate {
        it.nombre.lowercase() to it.color
    }
    // Base + dadas de alta + las que ya usan los productos.
    // Una categoría eliminada (activo = false) ya no aparece,
    // salvo que todavía tenga productos (p. ej. las base
    // Tortilla/Masa/Fritura apagadas en la nube): esos no se
    // quedan sin pestaña hasta que el Admin la elimine aquí
    // y se muevan a "Sin categoría".
    val eliminadas = categoriasGuardadas.filter { !it.activo }
        .map { it.nombre.lowercase() }.toSet()
    val categorias = (Categoria.TODAS +
        categoriasGuardadas.filter { it.activo }.map { it.nombre } +
        productos.map { it.categoria })
        .distinctBy { it.lowercase() }
        .filterNot { nombreCat ->
            nombreCat.lowercase() in eliminadas &&
                productos.none {
                    it.categoria.equals(nombreCat, ignoreCase = true)
                }
        }
    var editando by remember { mutableStateOf<Producto?>(null) }
    var creandoNuevo by remember { mutableStateOf(false) }
    var creandoCategoria by remember { mutableStateOf(false) }
    var editandoCategoria by remember { mutableStateOf<String?>(null) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    // Sección del menú izquierdo: "Artículos" o "Categorías".
    var seccion by remember { mutableStateOf("Artículos") }
    // Categoría que filtra los artículos; null = todos.
    var categoriaFiltro by remember { mutableStateOf<String?>(null) }
    // Detalle 21 dic: lupa para buscar un producto por nombre
    // dentro de Articulos (respeta el filtro de categoria).
    var buscarProducto by remember { mutableStateOf("") }
    // Detalle 21 dic: los eliminados/desactivados no se ven en
    // la lista; este interruptor los muestra para reactivar.
    var verDesactivados by remember { mutableStateOf(false) }
    val cuantosDesactivados = productos.count { !it.activo }
    val contextoProductos = LocalContext.current
    LaunchedEffect(Unit) {
        iniciarVigilanciaRed(contextoProductos, db)
    }

    // Detalle 21 dic: orden alfabetico siempre (sin importar
    // acentos ni mayusculas; las variantes de un mismo nombre
    // quedan juntas y ordenadas por variante) y lupa tolerante
    // a acentos y singular/plural, como el buscador de
    // Pedidos. Solo presentacion/filtro: no cambia precios
    // ni datos.
    // Duplicados exactos (compilacion 10): en la lista de
    // activos se ve uno solo si nombre, variante, precio,
    // unidad y categoria (salvo singular/plural, Fritura/
    // Frituras) son identicos. Con "Ver desactivados" se
    // muestran todos, para poder reactivar o eliminar.
    val productosSinDuplicados = if (verDesactivados) productos
    else productos.distinctBy {
        claveAlfabeticaProductos(it.nombre) + "|" +
            claveAlfabeticaProductos(it.variante) + "|" +
            it.precioCentavos + "|" + it.unidad + "|" +
            claveAlfabeticaProductos(it.categoria)
                .removeSuffix("s")
    }
    val productosVisibles = productosSinDuplicados
        .filter { verDesactivados || it.activo }
        .filter {
            categoriaFiltro == null ||
                it.categoria.equals(
                    categoriaFiltro, ignoreCase = true
                )
        }
        .filter { producto ->
            if (buscarProducto.isBlank()) true
            else {
                val texto = raizBusquedaProductos(
                    producto.nombre + " " + producto.variante
                )
                raizBusquedaProductos(buscarProducto)
                    .split(" ")
                    .filter { it.isNotBlank() }
                    .all { texto.contains(it) }
            }
        }
        .sortedWith(
            compareBy(
                { claveAlfabeticaProductos(it.nombre) },
                { claveAlfabeticaProductos(it.variante) },
                { it.precioCentavos }
            )
        )

    // Lista derecha: artículos filtrados o categorías, siempre
    // desplazable ocupando todo el alto disponible, con el
    // botón + verde abajo a la derecha como en Loyverse.
    @Composable
    fun PanelLista(modifier: Modifier) {
        Box(modifier = modifier) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        if (seccion == "Categorías") "Categorías"
                        else categoriaFiltro ?: "Todos los artículos",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = CafeGarza
                    )
                    IndicadorSincronizacion()
                }
                if (mensaje != null) {
                    Text(
                        mensaje!!,
                        color = VerdeOscuro,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                }
                if (seccion != "Categorías") {
                    OutlinedTextField(
                        value = buscarProducto,
                        onValueChange = { buscarProducto = it },
                        label = { Text("Buscar producto") },
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = "Buscar"
                            )
                        },
                        trailingIcon = {
                            if (buscarProducto.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        buscarProducto = ""
                                    }
                                ) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription =
                                            "Limpiar búsqueda"
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = 12.dp, vertical = 4.dp
                            )
                    )
                    if (cuantosDesactivados > 0) {
                        TextButton(
                            onClick = {
                                verDesactivados = !verDesactivados
                            },
                            modifier = Modifier.padding(
                                horizontal = 4.dp
                            )
                        ) {
                            Text(
                                if (verDesactivados)
                                    "Ocultar desactivados " +
                                        "($cuantosDesactivados)"
                                else "Ver desactivados " +
                                    "($cuantosDesactivados)"
                            )
                        }
                    }
                }
                if (seccion == "Categorías") {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(categorias, key = { it.lowercase() }) { nombreCat ->
                            val cuantos = productos.count {
                                it.activo && it.categoria.equals(
                                    nombreCat, ignoreCase = true
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { editandoCategoria = nombreCat }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .background(
                                            colorDeCategoria(
                                                coloresCategoria[
                                                    nombreCat.lowercase()
                                                ] ?: ColorCategoria.GRIS
                                            ),
                                            CircleShape
                                        )
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        nombreCat,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CafeGarza
                                    )
                                    Text(
                                        if (cuantos == 1) "1 artículo"
                                        else "$cuantos artículos",
                                        fontSize = 13.sp,
                                        color = CafeClaro
                                    )
                                }
                                Text("Editar", color = VerdeOscuro)
                            }
                            HorizontalDivider(color = DivisorGarza)
                        }
                    }
                } else {
                    if (productosVisibles.isEmpty()) {
                        Text(
                            if (productos.isEmpty())
                                "Todavía no hay productos. Toca + para crear el primero."
                            else if (buscarProducto.isNotBlank())
                                "Sin resultados para «" +
                                    buscarProducto.trim() +
                                    "» en " +
                                    (categoriaFiltro
                                        ?: "todos los artículos") +
                                    ". Revisa el nombre o toca " +
                                    "la X para limpiar la " +
                                    "búsqueda."
                            else if (!verDesactivados &&
                                cuantosDesactivados > 0
                            )
                                "No hay artículos activos aquí. " +
                                    "Los eliminados/desactivados " +
                                    "están en «Ver desactivados»."
                            else "No hay artículos en esta categoría.",
                            color = CafeClaro,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(productosVisibles, key = { it.id }) { producto ->
                            FilaProducto(
                                producto,
                                coloresCategoria[
                                    producto.categoria.lowercase()
                                ] ?: ColorCategoria.GRIS
                            ) { editando = producto }
                            HorizontalDivider(color = DivisorGarza)
                        }
                    }
                }
            }
            FloatingActionButton(
                onClick = {
                    if (seccion == "Categorías") creandoCategoria = true
                    else creandoNuevo = true
                },
                containerColor = VerdeGarza,
                contentColor = SobrePrincipalGarza,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            ) {
                Text("+", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    // Opción del menú izquierdo (Artículos / Categorías).
    @Composable
    fun OpcionMenu(nombre: String) {
        val elegida = seccion == nombre
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (elegida) SeleccionSuaveGarza else Color.Transparent
                )
                .clickable { seccion = nombre }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                nombre,
                fontSize = 17.sp,
                fontWeight = if (elegida) FontWeight.Bold
                else FontWeight.Normal,
                color = if (elegida) VerdeOscuro else CafeGarza
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        EncabezadoGarza(titulo = "Productos", onVolver = onVolver)

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            if (maxWidth > maxHeight) {
                // HORIZONTAL (tablet): dos paneles como Loyverse.
                Row(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .width(260.dp)
                            .fillMaxHeight()
                            .background(SuperficieGarza)
                    ) {
                        OpcionMenu("Artículos")
                        OpcionMenu("Categorías")
                        HorizontalDivider(color = DivisorGarza)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Filtrar por categoría",
                            fontSize = 13.sp,
                            color = CafeClaro,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        Spacer(Modifier.height(4.dp))
                        // Categorías desplazables: tocar filtra
                        // los artículos; ✎ edita nombre y color.
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (categoriaFiltro == null)
                                                SeleccionSuaveGarza
                                            else Color.Transparent
                                        )
                                        .clickable {
                                            categoriaFiltro = null
                                            seccion = "Artículos"
                                        }
                                        .padding(
                                            horizontal = 16.dp, vertical = 10.dp
                                        ),
                                    verticalAlignment =
                                        Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Todos",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CafeGarza
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "${productos.count { it.activo }}",
                                        fontSize = 13.sp,
                                        color = CafeClaro
                                    )
                                }
                            }
                            items(
                                categorias,
                                key = { it.lowercase() }
                            ) { nombreCat ->
                                val cuantos = productos.count {
                                    it.categoria.equals(
                                        nombreCat, ignoreCase = true
                                    )
                                }
                                val elegida = categoriaFiltro?.equals(
                                    nombreCat, ignoreCase = true
                                ) == true
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (elegida) SeleccionSuaveGarza
                                            else Color.Transparent
                                        )
                                        .clickable {
                                            categoriaFiltro = nombreCat
                                            seccion = "Artículos"
                                        }
                                        .padding(
                                            horizontal = 16.dp, vertical = 8.dp
                                        ),
                                    verticalAlignment =
                                        Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .background(
                                                colorDeCategoria(
                                                    coloresCategoria[
                                                        nombreCat.lowercase()
                                                    ] ?: ColorCategoria.GRIS
                                                ),
                                                CircleShape
                                            )
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            nombreCat,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = CafeGarza
                                        )
                                        Text(
                                            if (cuantos == 1) "1 artículo"
                                            else "$cuantos artículos",
                                            fontSize = 12.sp,
                                            color = CafeClaro
                                        )
                                    }
                                    Text(
                                        "✎",
                                        fontSize = 18.sp,
                                        color = VerdeOscuro,
                                        modifier = Modifier
                                            .clickable {
                                                editandoCategoria = nombreCat
                                            }
                                            .padding(6.dp)
                                    )
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { creandoCategoria = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        ) {
                            Text("+ Nueva categoría")
                        }
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(DivisorGarza)
                    )
                    PanelLista(modifier = Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                // VERTICAL (celular): apilado, pero la lista de
                // productos siempre se alcanza y se desplaza.
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.weight(1f)) {
                            OpcionMenu("Artículos")
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            OpcionMenu("Categorías")
                        }
                    }
                    if (seccion == "Artículos") {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                ChipCategoria(
                                    nombre = "Todos",
                                    elegida = categoriaFiltro == null,
                                    color = ColorCategoria.GRIS
                                ) { categoriaFiltro = null }
                            }
                            items(
                                categorias,
                                key = { it.lowercase() }
                            ) { nombreCat ->
                                ChipCategoria(
                                    nombre = nombreCat,
                                    elegida = categoriaFiltro?.equals(
                                        nombreCat, ignoreCase = true
                                    ) == true,
                                    color = coloresCategoria[
                                        nombreCat.lowercase()
                                    ] ?: ColorCategoria.GRIS
                                ) { categoriaFiltro = nombreCat }
                            }
                        }
                    }
                    PanelLista(modifier = Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }

    if (creandoNuevo) {
        FormularioProducto(
            db = db,
            productoInicial = null,
            categorias = categorias,
            onCerrar = { creandoNuevo = false }
        )
    }
    val enEdicion = editando
    if (enEdicion != null) {
        FormularioProducto(
            db = db,
            productoInicial = enEdicion,
            categorias = categorias,
            onCerrar = { editando = null },
            esAdmin = esAdmin,
            onEliminado = { texto ->
                editando = null
                mensaje = texto
            }
        )
    }
    if (creandoCategoria) {
        DialogoCategoria(
            db = db,
            categoriasExistentes = categorias,
            nombreInicial = null,
            colorInicial = ColorCategoria.GRIS,
            onCerrar = { creandoCategoria = false },
            onGuardada = { nombre ->
                creandoCategoria = false
                mensaje = "Categoría \"$nombre\" creada. Ya aparece " +
                    "como pestaña en Ventas y al dar de alta productos."
            }
        )
    }
    val categoriaEnEdicion = editandoCategoria
    if (categoriaEnEdicion != null) {
        DialogoCategoria(
            db = db,
            categoriasExistentes = categorias,
            nombreInicial = categoriaEnEdicion,
            colorInicial = coloresCategoria[
                categoriaEnEdicion.lowercase()
            ] ?: ColorCategoria.GRIS,
            onCerrar = { editandoCategoria = null },
            onGuardada = { nombre ->
                editandoCategoria = null
                mensaje = "Categoría \"$nombre\" guardada."
            },
            esAdmin = esAdmin,
            cuantosProductos = productos.count {
                it.categoria.equals(
                    categoriaEnEdicion, ignoreCase = true
                )
            },
            onEliminada = { nombre ->
                editandoCategoria = null
                if (categoriaFiltro?.equals(
                        nombre, ignoreCase = true
                    ) == true
                ) categoriaFiltro = null
                mensaje = "Categoría \"$nombre\" eliminada. " +
                    "Sus productos quedaron en \"Sin categoría\" " +
                    "y el cambio se sincroniza a las demás tablets."
            }
        )
    }
}

// Fila de producto: foto, nombre, categoría • variante y
// precio a la derecha. Tocar edita.
@Composable
private fun FilaProducto(
    producto: Producto,
    colorCategoria: String,
    onEditar: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onEditar() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FotoProducto(producto, tamano = 48, colorCategoria)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                producto.nombre,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
            Text(
                "${producto.categoria} • ${producto.variante}" +
                    if (producto.activo) "" else " • DESACTIVADO",
                fontSize = 13.sp,
                color = CafeClaro
            )
        }
        Text(
            pesos(producto.precioCentavos) +
                if (producto.unidad == Unidad.KG) " /kg"
                else if (producto.unidad == Unidad.LITRO) " /litro"
                else " /pieza",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = VerdeOscuro
        )
    }
}

// Lista derecha

// Chip de categoría para la vista vertical.
@Composable
private fun ChipCategoria(
    nombre: String,
    elegida: Boolean,
    color: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .background(
                if (elegida) SeleccionSuaveGarza else SuperficieGarza,
                RoundedCornerShape(50)
            )
            .border(
                width = 1.dp,
                color = if (elegida) VerdeGarza else CafeClaro,
                shape = RoundedCornerShape(50)
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .background(colorDeCategoria(color), CircleShape)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            nombre,
            fontSize = 14.sp,
            fontWeight = if (elegida) FontWeight.Bold
            else FontWeight.Normal,
            color = CafeGarza
        )
    }
}

// Crear/editar categoría estilo Loyverse (arreglo 8): nombre +
// color de la paleta. Se guarda en CategoriaProducto y aparece
// como pestaña en Ventas con su color. Al renombrar, los
// productos de esa categoría se mueven al nombre nuevo.
@Composable
fun DialogoCategoria(
    db: AppDatabase,
    categoriasExistentes: List<String>,
    nombreInicial: String?,
    colorInicial: String,
    onCerrar: () -> Unit,
    onGuardada: (String) -> Unit,
    // Eliminar (solo Admin, solo al editar): los productos no
    // se borran, se mueven a "Sin categoría".
    esAdmin: Boolean = false,
    cuantosProductos: Int = 0,
    onEliminada: (String) -> Unit = {}
) {
    val alcance = rememberCoroutineScope()
    var nombre by remember { mutableStateOf(nombreInicial ?: "") }
    var color by remember { mutableStateOf(colorInicial) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmandoEliminar by remember { mutableStateOf(false) }
    val puedeEliminar = esAdmin && nombreInicial != null &&
        !nombreInicial.equals("Sin categoría", ignoreCase = true)
    AlertDialog(
        onDismissRequest = onCerrar,
        title = {
            Text(
                when {
                    confirmandoEliminar -> "Eliminar categoría"
                    nombreInicial == null -> "Crear categoría"
                    else -> "Editar categoría"
                }
            )
        },
        text = {
            if (confirmandoEliminar) {
                Text(
                    "¿Eliminar la categoría \"$nombreInicial\"?\n\n" +
                        if (cuantosProductos == 0)
                            "No tiene productos. Desaparece de " +
                                "Ventas y de Productos en todas " +
                                "las tablets."
                        else
                            "Tiene $cuantosProductos " +
                                (if (cuantosProductos == 1)
                                    "artículo" else "artículos") +
                                ": NO se borran, se mueven a " +
                                "\"Sin categoría\" para que los " +
                                "reacomodes cuando quieras. La " +
                                "categoría desaparece de Ventas " +
                                "y de Productos en todas las tablets."
                )
            } else Column {
                OutlinedTextField(
                    value = nombre,
                    onValueChange = { nombre = it },
                    label = { Text("El nombre de la categoría") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(14.dp))
                Text("Color de categoría", color = VerdeOscuro)
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ColorCategoria.TODOS.forEach { nombreColor ->
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(colorDeCategoria(nombreColor))
                                .border(
                                    width = if (color == nombreColor)
                                        3.dp else 0.dp,
                                    color = CafeGarza
                                )
                                .clickable { color = nombreColor },
                            contentAlignment = Alignment.Center
                        ) {
                            if (color == nombreColor) {
                                Text(
                                    "✓",
                                    color = if (
                                        nombreColor == "AMARILLO"
                                    ) Color.Black else Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = RojoError)
                }
                if (puedeEliminar) {
                    Spacer(Modifier.height(16.dp))
                    TextButton(
                        onClick = { confirmandoEliminar = true }
                    ) {
                        Text(
                            "Eliminar categoría",
                            color = RojoError,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (confirmandoEliminar) {
                TextButton(onClick = {
                    val aEliminar = nombreInicial ?: return@TextButton
                    alcance.launch {
                        val ahora = System.currentTimeMillis()
                        // "Sin categoría" debe existir y estar
                        // activa para recibir los productos.
                        val sinCategoria = db.categoriaDao()
                            .porNombre("Sin categoría")
                        if (sinCategoria == null || !sinCategoria.activo) {
                            db.categoriaDao().guardar(
                                CategoriaProducto(
                                    nombre = "Sin categoría",
                                    color = ColorCategoria.GRIS,
                                    uuid = sinCategoria?.uuid ?: "",
                                    actualizadoEn = ahora,
                                    activo = true
                                )
                            )
                        }
                        if (cuantosProductos > 0) {
                            db.categoriaDao()
                                .moverProductosDeCategoria(
                                    aEliminar, "Sin categoría"
                                )
                        }
                        // Baja lógica con el mismo uuid: viaja
                        // activo=false a la nube y a las demás
                        // tablets, y no resucita (la semilla ya
                        // no la vuelve a crear).
                        val anterior = db.categoriaDao()
                            .porNombre(aEliminar)
                        db.categoriaDao().guardar(
                            CategoriaProducto(
                                nombre = aEliminar,
                                color = anterior?.color ?: color,
                                uuid = anterior?.uuid ?: "",
                                actualizadoEn = ahora,
                                activo = false
                            )
                        )
                        programarSubidaAutomatica(db)
                        onEliminada(aEliminar)
                    }
                }) {
                    Text(
                        "Sí, eliminar",
                        color = RojoError,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else TextButton(onClick = {
                val limpio = nombre.trim()
                when {
                    limpio.isBlank() ->
                        error = "Pon el nombre de la categoría"
                    categoriasExistentes.any {
                        it.equals(limpio, ignoreCase = true) &&
                            !it.equals(nombreInicial, ignoreCase = true)
                    } -> error = "Esa categoría ya existe"
                    else -> alcance.launch {
                        // Conservar uuid al renombrar (sync fase 1):
                        // la categoría sigue siendo la misma en la nube.
                        val anterior = nombreInicial?.let {
                            db.categoriaDao().porNombre(it)
                        }
                        if (nombreInicial != null &&
                            !nombreInicial.equals(limpio, ignoreCase = true)
                        ) {
                            db.categoriaDao()
                                .renombrarEnProductos(nombreInicial, limpio)
                            db.categoriaDao().borrar(nombreInicial)
                        }
                        db.categoriaDao().guardar(
                            CategoriaProducto(
                                nombre = limpio,
                                color = color,
                                uuid = anterior?.uuid ?: "",
                                actualizadoEn = System.currentTimeMillis(),
                                activo = true
                            )
                        )
                        // Subida automática en segundo plano
                        // (solo tablet Admin; no bloquea).
                        programarSubidaAutomatica(db)
                        onGuardada(limpio)
                    }
                }
            }) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(onClick = {
                if (confirmandoEliminar) confirmandoEliminar = false
                else onCerrar()
            }) { Text("Cancelar") }
        }
    )
}

// FotoProducto vive en ImagenProducto.kt: imagen por URL con
// caché en memoria y disco, foto local de respaldo y
// placeholder con inicial + color de categoría.

@Composable
private fun FormularioProducto(
    db: AppDatabase,
    productoInicial: Producto?,
    categorias: List<String>,
    onCerrar: () -> Unit,
    // Eliminar (solo Admin, solo al editar un producto activo):
    // baja logica activo=false, como eliminar categoria.
    esAdmin: Boolean = false,
    onEliminado: (String) -> Unit = {}
) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()

    var nombre by remember { mutableStateOf(productoInicial?.nombre ?: "") }
    var categoria by remember {
        mutableStateOf(productoInicial?.categoria ?: Categoria.TORTILLA)
    }
    var variante by remember {
        mutableStateOf(productoInicial?.variante ?: "Normal")
    }
    var precioTexto by remember {
        mutableStateOf(
            productoInicial?.let {
                String.format(java.util.Locale.US, "%.2f", it.precioCentavos / 100.0)
            } ?: ""
        )
    }
    var unidad by remember { mutableStateOf(productoInicial?.unidad ?: Unidad.KG) }
    var activo by remember { mutableStateOf(productoInicial?.activo ?: true) }
    var fotoRuta by remember { mutableStateOf(productoInicial?.fotoRuta) }
    var imagenUrl by remember {
        mutableStateOf(productoInicial?.imagenUrl ?: "")
    }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmarPrecio by remember { mutableStateOf(false) }
    // Detalle 21 dic: eliminar producto duplicado.
    var confirmandoEliminar by remember { mutableStateOf(false) }
    var textoEliminar by remember { mutableStateOf("") }
    var eliminando by remember { mutableStateOf(false) }
    var creandoCategoria by remember { mutableStateOf(false) }
    var categoriasLocales by remember { mutableStateOf(categorias) }

    // Elegir foto: se copia al almacenamiento interno de la app para
    // que no se pierda si se borra de la galería.
    val selectorFoto = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            alcance.launch {
                val ruta = withContext(Dispatchers.IO) {
                    try {
                        val carpeta = File(contexto.filesDir, "fotos")
                        if (!carpeta.exists()) carpeta.mkdirs()
                        val destino = File(
                            carpeta, "producto_${System.currentTimeMillis()}.jpg"
                        )
                        contexto.contentResolver.openInputStream(uri)?.use { entrada ->
                            destino.outputStream().use { salida ->
                                entrada.copyTo(salida)
                            }
                        }
                        destino.absolutePath
                    } catch (e: Exception) {
                        null
                    }
                }
                if (ruta != null) fotoRuta = ruta
                else error = "No se pudo guardar la foto"
            }
        }
    }

    fun guardar() {
        val precio = textoAPesosCentavos(precioTexto)
        when {
            nombre.isBlank() -> error = "Pon el nombre del producto"
            precio == null || precio <= 0 ->
                error = "Pon un precio mayor que $0"
            imagenUrl.isNotBlank() &&
                !imagenUrl.trim().startsWith(
                    "https://", ignoreCase = true
                ) &&
                !imagenUrl.trim().startsWith(
                    "http://", ignoreCase = true
                ) ->
                error = "La URL de imagen debe empezar " +
                    "con https:// (o http://)"
            else -> alcance.launch {
                val duplicados = db.productoDao().contarDuplicados(
                    nombre.trim(), categoria,
                    variante.trim().ifBlank { "Normal" },
                    productoInicial?.id ?: 0
                )
                if (activo && duplicados > 0) {
                    error = "Ya hay un producto activo con ese nombre, " +
                        "categoría y variante"
                    return@launch
                }
                val producto = Producto(
                    id = productoInicial?.id ?: 0,
                    nombre = nombre.trim(),
                    categoria = categoria.trim(),
                    variante = variante.trim().ifBlank { "Normal" },
                    precioCentavos = precio,
                    unidad = unidad,
                    fotoRuta = fotoRuta,
                    activo = activo,
                    // Identidad en la nube desde el alta: si el
                    // producto nace sin uuid, una bajada de sync
                    // que llegue antes de la subida lo puede
                    // apagar y desaparece de Ventas.
                    uuid = productoInicial?.uuid
                        ?.takeIf { it.isNotBlank() }
                        ?: UUID.randomUUID().toString(),
                    actualizadoEn = System.currentTimeMillis(),
                    // URL pública de la foto (opcional): se
                    // sincroniza a todas las tablets. Vacío =
                    // sin imagen (inicial + color categoría).
                    imagenUrl = imagenUrl.trim()
                        .takeIf { it.isNotBlank() },
                    // Editar el producto no le quita lo
                    // frecuente ni su lugar en la cuadrícula.
                    frecuente = productoInicial?.frecuente ?: false,
                    frecuenteOrden =
                        productoInicial?.frecuenteOrden ?: 0
                )
                if (productoInicial == null) db.productoDao().insertar(producto)
                else db.productoDao().actualizar(producto)
                // Subida automática en segundo plano (solo
                // tablet Admin; si no hay red queda pendiente
                // y se reintenta sola).
                programarSubidaAutomatica(db)
                onCerrar()
            }
        }
    }

    AlertDialog(
        onDismissRequest = onCerrar,
        title = {
            Text(if (productoInicial == null) "Nuevo producto" else "Editar producto")
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = nombre,
                    onValueChange = { nombre = it },
                    label = { Text("Nombre") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                SelectorLista(
                    etiqueta = "Categoría",
                    valor = categoria,
                    opciones = categoriasLocales,
                    onElegir = { categoria = it }
                )
                TextButton(onClick = { creandoCategoria = true }) {
                    Text("+ Nueva categoría")
                }
                Spacer(Modifier.height(10.dp))
                // Variante estilo Loyverse: mismo nombre con
                // distinta variante se agrupa en UN solo boton
                // en Ventas y al tocarlo se despliegan las
                // opciones. Ej. Nombre "Tortillas" con variantes
                // Taco, Nopal, Color, Normal, cada una con su
                // precio. Se puede escribir una variante nueva.
                OutlinedTextField(
                    value = variante,
                    onValueChange = { variante = it },
                    label = { Text("Variante (ej. Taco, Nopal, Normal)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                (Variante.TODAS + "Color").distinct().chunked(4).forEach { fila ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    fila.forEach { opcion ->
                        OutlinedButton(
                            onClick = { variante = opcion },
                            modifier = Modifier.weight(1f),
                            contentPadding =
                                androidx.compose.foundation.layout
                                    .PaddingValues(horizontal = 2.dp)
                        ) {
                            Text(opcion, fontSize = 12.sp)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Mismo nombre + distinta variante = un solo " +
                        "botón en Ventas con las opciones al tocarlo.",
                    fontSize = 13.sp,
                    color = CafeClaro
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = precioTexto,
                    onValueChange = { precioTexto = it },
                    label = { Text("Precio ($)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                SelectorLista(
                    etiqueta = "Se vende por",
                    valor = if (unidad == Unidad.KG) "Kg" else "Pieza",
                    opciones = listOf("Kg", "Pieza"),
                    onElegir = { unidad = if (it == "Kg") Unidad.KG else Unidad.PIEZA }
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { selectorFoto.launch("image/*") }) {
                        Text(if (fotoRuta == null) "Agregar foto" else "Cambiar foto")
                    }
                    if (fotoRuta != null) {
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { fotoRuta = null }) {
                            Text("Quitar foto")
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Vista previa: se descarga sola al pegar la
                    // URL (con una espera corta para no bajar en
                    // cada tecla). Si falla, se ve la inicial.
                    FotoProducto(
                        producto = (productoInicial ?: Producto(
                            nombre = nombre.ifBlank { "?" },
                            categoria = categoria,
                            precioCentavos = 1
                        )).copy(
                            nombre = nombre.ifBlank { "?" },
                            imagenUrl = imagenUrl.trim()
                                .takeIf { it.isNotBlank() },
                            fotoRuta = fotoRuta
                        ),
                        tamano = 56,
                        esperaMs = 700
                    )
                    Spacer(Modifier.width(10.dp))
                    OutlinedTextField(
                        value = imagenUrl,
                        onValueChange = { imagenUrl = it },
                        label = { Text("URL de imagen (opcional)") },
                        placeholder = {
                            Text("https://ejemplo.com/foto.jpg")
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    "Foto por internet: se ve en Ventas y en " +
                        "todas las tablets. Déjalo vacío para " +
                        "ver la inicial con el color de la " +
                        "categoría.",
                    fontSize = 13.sp,
                    color = CafeClaro
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Activo (se ve en Ventas)", fontSize = 16.sp)
                    Switch(checked = activo, onCheckedChange = { activo = it })
                }
                val inicial = productoInicial
                if (inicial != null && !inicial.activo) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Este producto está eliminado/desactivado: " +
                            "no aparece en Ventas. Para que vuelva, " +
                            "enciende «Activo» y guarda.",
                        fontSize = 13.sp,
                        color = CafeClaro
                    )
                }
                if (esAdmin && inicial != null && inicial.activo) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            // Se arma el aviso con el uso real:
                            // ventas, pedidos, frecuente y si
                            // este aparato sube el catalogo.
                            alcance.launch {
                                val ventas = db.productoDao()
                                    .contarLineasTicket(inicial.id)
                                val pedidos = db.productoDao()
                                    .contarLineasPedido(inicial.id)
                                val hermanas = db.productoDao()
                                    .todosAhora().count {
                                        it.id != inicial.id &&
                                            it.activo &&
                                            it.nombre.equals(
                                                inicial.nombre,
                                                ignoreCase = true
                                            )
                                    }
                                val subeCatalogo = db
                                    .configuracionDao().obtener()
                                    ?.esTabletAdmin == true
                                val unidadTexto = when (
                                    inicial.unidad
                                ) {
                                    Unidad.KG -> " /kg"
                                    Unidad.LITRO -> " /litro"
                                    else -> " /pieza"
                                }
                                textoEliminar =
                                    "¿Eliminar «" + inicial.nombre +
                                    " • " + inicial.variante +
                                    "» (" +
                                    pesos(inicial.precioCentavos) +
                                    unidadTexto + ", " +
                                    inicial.categoria + ")?\n\n" +
                                    when {
                                        ventas > 0 || pedidos > 0 ->
                                            "Ya se usó: " +
                                            "$ventas línea(s) en " +
                                            "tickets y $pedidos " +
                                            "en pedidos. El " +
                                            "historial se conserva " +
                                            "igual (cada línea " +
                                            "guarda su nombre y " +
                                            "precio); solo deja de " +
                                            "aparecer para vender.\n\n"
                                        else ->
                                            "No tiene ventas ni " +
                                            "pedidos registrados.\n\n"
                                    } +
                                    if (inicial.frecuente)
                                        "Está en «Lo más " +
                                        "frecuente»: también " +
                                        "sale de ahí.\n\n"
                                    else "" +
                                    if (hermanas > 0)
                                        "Solo se elimina esta " +
                                        "variante; las demás de " +
                                        "«" + inicial.nombre +
                                        "» se quedan.\n\n"
                                    else "" +
                                    "Deja de aparecer en Ventas, " +
                                    "en los buscadores y en esta " +
                                    "lista (queda en «Ver " +
                                    "desactivados» por si hay " +
                                    "que reactivarlo). " +
                                    if (subeCatalogo)
                                        "Se sincroniza solo a " +
                                        "las demás tablets y " +
                                        "celulares."
                                    else
                                        "OJO: este aparato no " +
                                        "sube el catálogo (solo " +
                                        "la tablet Admin lo " +
                                        "hace): aquí se quita, " +
                                        "pero en los demás " +
                                        "seguirá apareciendo " +
                                        "hasta eliminarlo desde " +
                                        "la tablet Admin."
                                confirmandoEliminar = true
                            }
                        },
                        enabled = !eliminando,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Eliminar producto",
                            color = RojoError
                        )
                    }
                }
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = RojoError)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                // Si cambió el precio, confirmar que aplica de ahora en adelante.
                val precioNuevo = textoAPesosCentavos(precioTexto)
                if (productoInicial != null && precioNuevo != null &&
                    precioNuevo != productoInicial.precioCentavos
                ) {
                    confirmarPrecio = true
                } else {
                    guardar()
                }
            }) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(onClick = onCerrar) { Text("Cancelar") }
        }
    )

    if (confirmandoEliminar) {
        AlertDialog(
            onDismissRequest = {
                if (!eliminando) confirmandoEliminar = false
            },
            title = { Text("Eliminar producto") },
            text = { Text(textoEliminar) },
            confirmButton = {
                TextButton(
                    enabled = !eliminando,
                    onClick = {
                        val inicial = productoInicial
                            ?: return@TextButton
                        eliminando = true
                        alcance.launch {
                            // Baja logica sobre la version
                            // guardada (no la del formulario):
                            // activo=false y fuera de
                            // frecuentes. Viaja por sync como
                            // cualquier edicion del catalogo.
                            val actual = db.productoDao()
                                .todosAhora()
                                .firstOrNull { it.id == inicial.id }
                                ?: inicial
                            db.productoDao().actualizar(
                                actual.copy(
                                    activo = false,
                                    frecuente = false,
                                    actualizadoEn =
                                        System.currentTimeMillis()
                                )
                            )
                            programarSubidaAutomatica(db)
                            confirmandoEliminar = false
                            onEliminado(
                                "«" + actual.nombre + " • " +
                                    actual.variante +
                                    "» eliminado. Ya no aparece " +
                                    "en Ventas ni en Productos " +
                                    "(queda en «Ver " +
                                    "desactivados»); el " +
                                    "historial se conserva."
                            )
                            onCerrar()
                        }
                    }
                ) {
                    Text("Sí, eliminar", color = RojoError)
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !eliminando,
                    onClick = { confirmandoEliminar = false }
                ) { Text("Cancelar") }
            }
        )
    }

    if (confirmarPrecio) {
        AlertDialog(
            onDismissRequest = { confirmarPrecio = false },
            title = { Text("Cambio de precio") },
            text = {
                Text(
                    "El nuevo precio aplica de ahora en adelante. " +
                        "Los tickets ya cobrados no cambian."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmarPrecio = false
                    guardar()
                }) { Text("Sí, guardar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmarPrecio = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (creandoCategoria) {
        DialogoCategoria(
            db = db,
            categoriasExistentes = categoriasLocales,
            nombreInicial = null,
            colorInicial = ColorCategoria.GRIS,
            onCerrar = { creandoCategoria = false },
            onGuardada = { nombre ->
                categoriasLocales = categoriasLocales + nombre
                categoria = nombre
                creandoCategoria = false
            }
        )
    }
}

// Lista desplegable simple (categoría, variante, unidad).
@Composable
fun SelectorLista(
    etiqueta: String,
    valor: String,
    opciones: List<String>,
    onElegir: (String) -> Unit
) {
    var abierto by remember { mutableStateOf(false) }
    Box {
        OutlinedTextField(
            value = valor,
            onValueChange = { },
            readOnly = true,
            enabled = false,
            label = { Text(etiqueta) },
            trailingIcon = { Text("▼") },
            colors = OutlinedTextFieldDefaults.colors(
                disabledTextColor = CafeGarza,
                disabledBorderColor = CafeClaro,
                disabledLabelColor = CafeClaro,
                disabledTrailingIconColor = CafeClaro
            ),
            modifier = Modifier.fillMaxWidth()
        )
        // Capa transparente que recibe el toque y abre la lista.
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable { abierto = true }
        )
        DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
            opciones.forEach { opcion ->
                DropdownMenuItem(
                    text = { Text(opcion) },
                    onClick = {
                        onElegir(opcion)
                        abierto = false
                    }
                )
            }
        }
    }
}

// Detalle 21 dic: clave para ordenar alfabeticamente sin
// importar acentos ni mayusculas. Los numeros se rellenan
// para que "2" vaya antes que "10".
private fun claveAlfabeticaProductos(texto: String): String {
    val sinAcentos = java.text.Normalizer.normalize(
        texto.trim().lowercase(), java.text.Normalizer.Form.NFD
    ).replace(Regex("\\p{Mn}+"), "")
    return Regex("\\d+").replace(sinAcentos) {
        it.value.padStart(6, '0')
    }
}

// Misma busqueda tolerante de Pedidos (raizBusqueda alla es
// privada de su archivo; se copia aqui en vez de tocar
// PedidosScreen solo para compartirla): minusculas, sin
// acentos y raiz singular de cada palabra, para que
// "gordita" encuentre "Gorditas" y "sopes" encuentre "Sope".
private fun raizBusquedaProductos(texto: String): String {
    val sinAcentos = java.text.Normalizer.normalize(
        texto.lowercase(), java.text.Normalizer.Form.NFD
    ).replace(Regex("\\p{Mn}+"), "")
    return sinAcentos.split(Regex("[^a-z0-9]+"))
        .filter { it.isNotBlank() }
        .joinToString(" ") { palabra ->
            when {
                palabra.length > 4 && palabra.endsWith("es") ->
                    palabra.dropLast(2)
                palabra.length > 3 && palabra.endsWith("s") ->
                    palabra.dropLast(1)
                else -> palabra
            }
        }
}
