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
    // color. Se siembran una sola vez (arreglo 9): solo si
    // ninguna de las seis existe todavía. Así, si el usuario
    // renombra o borra una, no reaparece vacía al reiniciar.
    val categoriasReales = listOf(
        CategoriaProducto("Bebidas", ColorCategoria.GRIS),
        CategoriaProducto("Dulces y Botanas", ColorCategoria.ROSA),
        CategoriaProducto("Frutas y Verduras", ColorCategoria.VERDE),
        CategoriaProducto("Granel y Otros", ColorCategoria.NARANJA),
        CategoriaProducto("Mostrador", ColorCategoria.GRIS),
        CategoriaProducto("Tortillería", ColorCategoria.AMARILLO)
    )
    val existentes = db.categoriaDao().todas().first()
        .map { it.nombre }.toSet()
    if (categoriasReales.none { it.nombre in existentes }) {
        categoriasReales.forEach { db.categoriaDao().insertar(it) }
    }

    if (db.usuarioDao().contar() > 0) return

    db.configuracionDao().insertar(Configuracion())

    db.usuarioDao().insertar(
        Usuario(
            nombre = "Administrador",
            usuario = "admin",
            contrasenaHash = Seguridad.huella("admin", "1234"),
            rol = Rol.ADMIN,
            activo = true,
            cambiarContrasena = true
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
