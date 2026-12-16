package com.garza.tortilleriaerp.data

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
