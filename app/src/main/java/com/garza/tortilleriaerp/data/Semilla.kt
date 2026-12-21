package com.garza.tortilleriaerp.data

import kotlinx.coroutines.flow.first

/*
 * Datos semilla del primer arranque. Se ejecuta una sola vez:
 * si ya hay usuarios, no hace nada.
 *
 * - Admin inicial: usuario "admin", contraseña temporal "1234".
 *   La app pide cambiarla en el primer ingreso.
 * - Productos conocidos de Garza con su precio, para arrancar ya.
 *   DUDA: Largas va a $40/kg según los tickets recientes
 *   (el material de posadas decía $38). Es editable en Productos.
 */
suspend fun sembrarSiHaceFalta(db: AppDatabase) {
    // Categorías reales de Garza en Loyverse (arreglo 8), con su
    // color. Se siembran SOLO en el primer arranque (sin
    // usuarios todavía y tabla vacía): si el Admin elimina una
    // categoría, o todas, no resucita al reiniciar.
    val categoriasReales = listOf(
        CategoriaProducto("Bebidas", ColorCategoria.GRIS),
        CategoriaProducto("Dulces y Botanas", ColorCategoria.ROSA),
        CategoriaProducto("Frutas y Verduras", ColorCategoria.VERDE),
        CategoriaProducto("Granel y Otros", ColorCategoria.NARANJA),
        CategoriaProducto("Mostrador", ColorCategoria.GRIS),
        CategoriaProducto("Tortillería", ColorCategoria.AMARILLO)
    )
    val existentes = db.categoriaDao().todas().first()
    if (existentes.isEmpty() && db.usuarioDao().contar() == 0) {
        categoriasReales.forEach { db.categoriaDao().insertar(it) }
    }

    if (db.usuarioDao().contar() > 0) return

    db.configuracionDao().insertar(Configuracion())

    db.usuarioDao().insertar(
        Usuario(
            nombre = "Administrador",
            usuario = "admin",
            contrasenaHash = Seguridad.nuevaHuella("1234"),
            rol = Rol.ADMIN,
            activo = true,
            cambiarContrasena = true,
            // Semilla sin tocar: NO sube. Si ya existe el
            // Admin global en la nube, la primera
            // sincronizacion lo baja y reemplaza a este; si
            // es el primer aparato, al cambiar la contrasena
            // temporal se marca pendiente y sube como global.
            actualizadoEn = 0,
            pendienteSubir = false
        )
    )

    val productos = listOf(
        Producto(
            nombre = "Sope Grande", categoria = Categoria.FRITURA,
            variante = "Normal", precioCentavos = 6000, unidad = Unidad.KG
        ),
        Producto(
            nombre = "Gorditas", categoria = Categoria.FRITURA,
            variante = "Normal", precioCentavos = 5000, unidad = Unidad.KG
        ),
        Producto(
            nombre = "Largas", categoria = Categoria.FRITURA,
            variante = "Normal", precioCentavos = 4000, unidad = Unidad.KG
        ),
        Producto(
            nombre = "Masa Preparada (Dulce)", categoria = Categoria.MASA,
            variante = "Normal", precioCentavos = 4000, unidad = Unidad.KG
        ),
        Producto(
            nombre = "Masa Preparada (Salada)", categoria = Categoria.MASA,
            variante = "Normal", precioCentavos = 4000, unidad = Unidad.KG
        ),
        Producto(
            nombre = "Hojas de Tamal", categoria = Categoria.MASA,
            variante = "Para Tamal", precioCentavos = 2500, unidad = Unidad.PIEZA
        )
    )
    productos.forEach { db.productoDao().insertar(it) }
}
