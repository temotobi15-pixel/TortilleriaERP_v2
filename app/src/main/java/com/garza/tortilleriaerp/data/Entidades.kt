package com.garza.tortilleriaerp.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * ESQUEMA v1 — CONGELADO (ver 19-base-de-datos.txt).
 * v2 (arreglo 7): se AGREGA la tabla CategoriaProducto para dar
 * de alta categorías nuevas; migración segura, sin tocar datos.
 * v3 (arreglo 8): CategoriaProducto gana la columna color
 * (estilo Loyverse); migración segura 2->3 con default GRIS.
 * v4 (sync fase 1): Producto y CategoriaProducto ganan uuid +
 * actualizadoEn (identidad global entre tablets) y
 * Configuracion gana los datos de Supabase; migración 3->4
 * solo agrega columnas con default, sin tocar datos.
 * v5 (sync fase 2a): Ticket, TicketDetalle, PagoTicket,
 * Devolucion, MovimientoCaja y CierreDia ganan uuid +
 * actualizadoEn + pendienteSubir + origenTablet, y
 * Configuracion gana nombreCaja; migración 4->5 solo agrega
 * columnas con default. Lo ya guardado queda pendiente de
 * subir una vez (historial completo a la nube).
 * v6 (imagen por URL): Producto gana imagenUrl (URL pública de
 * la foto, sincronizada como imagen_url en Supabase; el CSV de
 * Loyverse no trae imágenes); migración 5->6 solo agrega la
 * columna, sin tocar datos. fotoRuta sigue siendo la foto
 * local de cada tablet y no se sincroniza.
 * v7 (Lo más frecuente): Producto gana frecuente +
 * frecuenteOrden (pestaña de favoritos estilo Loyverse, se
 * sincroniza como frecuente/frecuente_orden en Supabase) y
 * Configuracion gana frecuentesPrecargados (la precarga de
 * favoritos se hace una sola vez); migración 6->7 solo agrega
 * columnas con default.
 * Reglas: dinero en CENTAVOS enteros; nada se borra físicamente
 * (activo = false); cada línea guarda su precio histórico.
 * Incluye Produccion y campos de empleado aunque Ventas v1 no los
 * usa todavía: así el próximo año no hay que migrar la base.
 * De aquí en adelante solo se AGREGAN tablas/campos con migración.
 */

// ---------- Valores cerrados (texto, para no usar convertidores) ----------
object Rol {
    const val ADMIN = "ADMIN"
    const val TORTILLERA = "TORTILLERA"
    const val REPARTIDOR = "REPARTIDOR"
    const val MOSTRADOR = "MOSTRADOR"
    // Jefa (Fabiola, compilacion 13): numeros generales
    // del dia y asignar actividades; nada mas de Admin.
    const val JEFA = "JEFA"
}

// Secciones que Admin puede permitir por rol (v15).
object Seccion {
    const val VENTAS = "VENTAS"
    const val PEDIDOS = "PEDIDOS"
    const val MOSTRADOR = "MOSTRADOR"
    const val PRODUCTOS = "PRODUCTOS"
    const val ADMINISTRACION = "ADMINISTRACION"
    const val DISENO_TICKET = "DISENO_TICKET"
    const val SINCRONIZACION = "SINCRONIZACION"
    const val USUARIOS = "USUARIOS"
    const val APARIENCIA = "APARIENCIA"
    const val MUSE = "MUSE"
    const val ROLES = "ROLES"
    const val ACTIVIDADES = "ACTIVIDADES"
    const val GARZITA = "GARZITA"
    val TODAS = listOf(
        VENTAS, PEDIDOS, MOSTRADOR, PRODUCTOS, ADMINISTRACION,
        DISENO_TICKET, SINCRONIZACION, USUARIOS, APARIENCIA,
        MUSE, ROLES, ACTIVIDADES, GARZITA
    )
    fun etiqueta(seccion: String): String = when (seccion) {
        VENTAS -> "Ventas"
        PEDIDOS -> "Pedidos"
        MOSTRADOR -> "Mis pedidos"
        PRODUCTOS -> "Productos"
        ADMINISTRACION -> "Administración"
        DISENO_TICKET -> "Diseño del ticket"
        SINCRONIZACION -> "Sincronización"
        USUARIOS -> "Usuarios"
        APARIENCIA -> "Apariencia"
        MUSE -> "Muse"
        ROLES -> "Roles y permisos"
        ACTIVIDADES -> "Actividades"
        GARZITA -> "Garzita"
        else -> seccion
    }
    // Permiso inicial si Admin aun no guarda nada: igual que
    // antes de v15 (vendedor/despachador Ventas+Pedidos; en
    // celular la app ademas limita a Pedidos, ver App.kt).
    fun porDefecto(rol: String, seccion: String): Boolean =
        when {
            // Actividades es de todo empleado, sin importar
            // su rol (compilacion 12): cada quien ve su
            // checklist y su encuesta; Admin crea y ve todo.
            seccion == ACTIVIDADES -> true
            // Garzita (compilacion 34): chat local de
            // consulta, para todo empleado.
            seccion == GARZITA -> true
            rol == Rol.ADMIN -> true
            rol == Rol.JEFA -> seccion == ADMINISTRACION
            rol == Rol.MOSTRADOR || rol == Rol.REPARTIDOR ->
                seccion == VENTAS || seccion == PEDIDOS ||
                    seccion == MOSTRADOR
            else -> false
        }
}

object Categoria {
    const val TORTILLA = "Tortilla"
    const val MASA = "Masa"
    const val FRITURA = "Fritura"
    val TODAS = listOf(TORTILLA, MASA, FRITURA)
}

// Categoría dada de alta por el usuario (arreglo 7). Las base
// (Tortilla/Masa/Fritura) viven en Categoria.TODAS; esta tabla
// guarda las nuevas para que aparezcan como pestaña en Ventas
// aunque todavía no tengan productos. Producto.categoria sigue
// siendo texto: nada de lo existente cambia.
@Entity(tableName = "CategoriaProducto")
data class CategoriaProducto(
    @PrimaryKey val nombre: String,
    // Color estilo Loyverse (arreglo 8): nombre de la paleta
    // ColorCategoria. Default GRIS para las ya existentes.
    @androidx.room.ColumnInfo(defaultValue = "'GRIS'")
    val color: String = ColorCategoria.GRIS,
    // Identidad global para sincronizar (v4). Vacio = aun no
    // se le asigna; se asigna al subir el catalogo.
    @androidx.room.ColumnInfo(defaultValue = "''")
    val uuid: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val actualizadoEn: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "1")
    val activo: Boolean = true
)

// Paleta de colores de categoría, igual que Loyverse.
object ColorCategoria {
    const val GRIS = "GRIS"
    const val ROJO = "ROJO"
    const val ROSA = "ROSA"
    const val NARANJA = "NARANJA"
    const val AMARILLO = "AMARILLO"
    const val VERDE = "VERDE"
    const val AZUL = "AZUL"
    const val MORADO = "MORADO"
    val TODOS = listOf(
        GRIS, ROJO, ROSA, NARANJA, AMARILLO, VERDE, AZUL, MORADO
    )
}

object Variante {
    val TODAS = listOf(
        "Normal", "Nopal", "Taco", "Azul", "Para Tamal", "Totopo", "Tostada"
    )
}

object Unidad {
    const val KG = "KG"
    const val PIEZA = "PIEZA"
    const val LITRO = "LITRO"
}

object EstadoTicket {
    const val COBRADO = "COBRADO"
    const val POR_COBRAR = "POR_COBRAR"
    const val DEVUELTO = "DEVUELTO"
    const val DEVUELTO_PARCIAL = "DEVUELTO_PARCIAL"
    // Ticket guardado eliminado por el vendedor (v9): baja
    // lógica que viaja a todas las tablets; no se borra el
    // registro ni cuenta en caja/administración.
    const val ELIMINADO = "ELIMINADO"
}

object FormaPago {
    const val EFECTIVO = "EFECTIVO"
    const val TARJETA = "TARJETA"
    const val TRANSFERENCIA = "TRANSFERENCIA"
    // Ticket pagado con mas de una forma (abonos distintos).
    const val MIXTO = "MIXTO"
    val TODAS = listOf(EFECTIVO, TARJETA, TRANSFERENCIA)
}

// Nombre visible de una forma de pago (recibo, listas, corte).
fun textoFormaPago(formaPago: String?): String = when (formaPago) {
    FormaPago.EFECTIVO -> "Efectivo"
    FormaPago.TARJETA -> "Tarjeta"
    FormaPago.TRANSFERENCIA -> "Transferencia"
    FormaPago.MIXTO -> "Mixto"
    else -> "Por cobrar"
}

object TipoMovimiento {
    const val FONDO = "FONDO"
    const val ENTRADA = "ENTRADA"
    const val RETIRO = "RETIRO"
}

// ---------- Tablas ----------

@Entity(
    tableName = "Usuario",
    indices = [
        Index(value = ["usuario"], unique = true),
        Index(value = ["codigoQR"], unique = true)
    ]
)
data class Usuario(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nombre: String,
    val usuario: String,                 // siempre en minúsculas
    // Huella PBKDF2 con sal (ver Seguridad.kt), nunca texto
    // plano. Huellas viejas SHA-256 se migran al entrar.
    val contrasenaHash: String,
    val rol: String = Rol.ADMIN,
    val pagoPorBolaCentavos: Long? = null, // solo TORTILLERA (próximo año)
    val codigoQR: String? = null,          // solo TORTILLERA (próximo año)
    val activo: Boolean = true,
    val cambiarContrasena: Boolean = false, // true en el Admin semilla
    // Usuarios globales (v17): el nombre de usuario es la
    // identidad en todos los aparatos; el cambio mas reciente
    // gana. actualizadoEn 0 = anterior a v17 o Admin semilla
    // sin tocar (ese no sube: baja el Admin global).
    @androidx.room.ColumnInfo(defaultValue = "0")
    val actualizadoEn: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "1")
    val pendienteSubir: Boolean = true,
    // En turno (v18): "yyyy-MM-dd" del dia en que se marco
    // en turno; en turno hoy = igual a hoy. Se apaga solo
    // al dia siguiente. Viaja con la sync de usuarios.
    @androidx.room.ColumnInfo(defaultValue = "''")
    val enTurnoFecha: String = ""
)

@Entity(
    tableName = "Producto",
    indices = [Index(value = ["categoria", "activo"])]
)
data class Producto(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nombre: String,
    val categoria: String,
    val variante: String = "Normal",
    val precioCentavos: Long,
    val unidad: String = Unidad.KG,
    val fotoRuta: String? = null,
    val activo: Boolean = true,
    // Identidad global para sincronizar (v4); el id Long sigue
    // siendo local de cada tablet.
    @androidx.room.ColumnInfo(defaultValue = "''")
    val uuid: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val actualizadoEn: Long = 0,
    // Foto por URL pública (v6): se sincroniza entre tablets
    // (imagen_url en Supabase). Null = sin imagen, se ve la
    // inicial con el color de la categoría.
    val imagenUrl: String? = null,
    // Lo más frecuente (v7): favorito en la primera pestaña
    // de Ventas, aunque sea de otra categoría. El orden es el
    // de la cuadrícula (menor primero).
    @androidx.room.ColumnInfo(defaultValue = "0")
    val frecuente: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "0")
    val frecuenteOrden: Int = 0
)

@Entity(
    tableName = "Ticket",
    foreignKeys = [
        ForeignKey(
            entity = Usuario::class, parentColumns = ["id"],
            childColumns = ["creadoPorId"], onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = Usuario::class, parentColumns = ["id"],
            childColumns = ["cobradoPorId"], onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["fechaDia", "estado"]),
        Index(value = ["estado"]),
        Index(value = ["creadoPorId"]),
        Index(value = ["cobradoPorId"])
    ]
)
data class Ticket(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, // es el folio visible
    val fechaHoraCreacion: Long,
    val fechaDia: String,                // "yyyy-MM-dd" de creación
    val cliente: String,
    val creadoPorId: Long,
    val estado: String = EstadoTicket.POR_COBRAR,
    val formaPago: String? = null,       // null mientras POR_COBRAR
    // totalCentavos es lo que se cobra: subtotal de lineas menos
    // descuento. El subtotal se reconstruye sumando TicketDetalle.
    val totalCentavos: Long = 0,
    val descuentoCentavos: Long = 0,     // descuento ocasional (0 = sin)
    val descuentoMotivo: String = "",
    val montoAbonadoCentavos: Long = 0,  // suma de PagoTicket del ticket
    val fechaHoraCobro: Long? = null,    // cuando el saldo llego a cero
    val cobradoPorId: Long? = null,
    val montoDevueltoCentavos: Long = 0,
    // Sync fase 2a (v5): identidad global + subida pendiente.
    @androidx.room.ColumnInfo(defaultValue = "''")
    val uuid: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val actualizadoEn: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "1")
    val pendienteSubir: Boolean = true,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val origenTablet: String = "",
    // Ticket guardado que nació en otra tablet y bajó de la
    // nube (v8): se ve y se cobra aquí, pero su descuento no
    // cuenta en el corte de esta tablet.
    @androidx.room.ColumnInfo(defaultValue = "0")
    val remoto: Boolean = false,
    // Con cuánto pagaron al cobrar (v9, efectivo): se muestra
    // en pantalla e impreso junto con el cambio. 0 = no aplica
    // (tarjeta/transferencia o ticket anterior a v9).
    @androidx.room.ColumnInfo(defaultValue = "0")
    val recibidoCentavos: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "0")
    val cambioCentavos: Long = 0,
    // Tiempos de venta (v10): segundos desde que se agrego el
    // primer producto hasta confirmar el cobro, y de esos,
    // cuantos en la pantalla Cobrar. 0 = no medido (ticket
    // anterior, guardado o reabierto). Sirve para detectar
    // donde se atora el cajero y optimizar.
    @androidx.room.ColumnInfo(defaultValue = "0")
    val duracionVentaSeg: Int = 0,
    @androidx.room.ColumnInfo(defaultValue = "0")
    val duracionCobroSeg: Int = 0,
    // Enlace pedido<->ticket guardado (v14): uuid del pedido
    // que creo este ticket; "" = venta normal sin pedido.
    @androidx.room.ColumnInfo(defaultValue = "''")
    val pedidoUuid: String = "",
    // Identidad estable de la caja que creo el ticket (v20,
    // compilacion 11): no cambia aunque se renombre la caja;
    // origenTablet queda como el nombre visible. "" = anterior.
    @androidx.room.ColumnInfo(defaultValue = "''")
    val cajaUuid: String = ""
)

// Saldo pendiente de un POR_COBRAR (total menos abonos).
fun Ticket.saldoCentavos(): Long =
    (totalCentavos - montoAbonadoCentavos).coerceAtLeast(0)

@Entity(
    tableName = "TicketDetalle",
    foreignKeys = [
        ForeignKey(
            entity = Ticket::class, parentColumns = ["id"],
            childColumns = ["ticketId"], onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = Producto::class, parentColumns = ["id"],
            childColumns = ["productoId"], onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index(value = ["ticketId"]), Index(value = ["productoId"])]
)
data class TicketDetalle(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ticketId: Long,
    val productoId: Long,
    val nombreProducto: String,          // copia al vender (histórico)
    val cantidad: Double,                // kg con 3 decimales o piezas
    val unidad: String,
    val precioUnitarioCentavos: Long,    // precio histórico de la línea
    val subtotalCentavos: Long,
    // Por pesar (v15): pidieron en otra unidad (ej. 10 piezas
    // de un producto por kg); subtotal 0 hasta capturar el
    // peso real al cobrar. cantidad/unidad = lo pedido;
    // unidadVenta = unidad en que se cobra el producto.
    @androidx.room.ColumnInfo(defaultValue = "0")
    val porPesar: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val unidadVenta: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val cantidadPedida: Double = 0.0,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val unidadPedida: String = "",
    // Sync fase 2a (v5): identidad global + subida pendiente.
    @androidx.room.ColumnInfo(defaultValue = "''")
    val uuid: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val actualizadoEn: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "1")
    val pendienteSubir: Boolean = true,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val origenTablet: String = ""
)

// Cada pago recibido contra un ticket: el pago completo al cobrar
// (esAbono = false) y cada abono parcial a un POR_COBRAR
// (esAbono = true). La caja y el corte cuentan por fecha de PAGO,
// no de creacion del ticket: un abono en efectivo entra a la caja
// del dia en que se recibe; tarjeta/transferencia no tocan caja.
@Entity(
    tableName = "PagoTicket",
    foreignKeys = [
        ForeignKey(
            entity = Ticket::class, parentColumns = ["id"],
            childColumns = ["ticketId"], onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = Usuario::class, parentColumns = ["id"],
            childColumns = ["usuarioId"], onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["ticketId"]),
        Index(value = ["fechaDia", "formaPago"]),
        Index(value = ["usuarioId"])
    ]
)
data class PagoTicket(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ticketId: Long,
    val montoCentavos: Long,
    val formaPago: String,               // EFECTIVO / TARJETA / TRANSFERENCIA
    val usuarioId: Long,                 // quien recibio el pago
    val fechaHora: Long,
    val fechaDia: String,                // dia en que entro el dinero
    val esAbono: Boolean = false,
    // Sync fase 2a (v5): identidad global + subida pendiente.
    @androidx.room.ColumnInfo(defaultValue = "''")
    val uuid: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val actualizadoEn: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "1")
    val pendienteSubir: Boolean = true,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val origenTablet: String = "",
    // Pago recibido en otra tablet y bajado de la nube (v8):
    // se ve en el historial, pero NO entra a la caja ni al
    // corte de esta tablet (el dinero entró en la otra).
    @androidx.room.ColumnInfo(defaultValue = "0")
    val remoto: Boolean = false,
    // Caja que RECIBIO el dinero (v20): puede ser otra que la
    // que creo el ticket (abono/cobro en otra tablet).
    @androidx.room.ColumnInfo(defaultValue = "''")
    val cajaUuid: String = ""
)

@Entity(
    tableName = "Devolucion",
    foreignKeys = [
        ForeignKey(
            entity = Ticket::class, parentColumns = ["id"],
            childColumns = ["ticketId"], onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = Usuario::class, parentColumns = ["id"],
            childColumns = ["usuarioId"], onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index(value = ["ticketId"]), Index(value = ["usuarioId"])]
)
data class Devolucion(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ticketId: Long,
    val tipo: String,                    // TOTAL / PARCIAL
    val montoCentavos: Long,
    val motivo: String,
    val usuarioId: Long,
    val fechaHora: Long,
    val detalleLineas: String = "",      // ej. "Gorditas 0.500 kg"
    // Sync fase 2a (v5): identidad global + subida pendiente.
    @androidx.room.ColumnInfo(defaultValue = "''")
    val uuid: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val actualizadoEn: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "1")
    val pendienteSubir: Boolean = true,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val origenTablet: String = ""
)

@Entity(
    tableName = "MovimientoCaja",
    foreignKeys = [
        ForeignKey(
            entity = Usuario::class, parentColumns = ["id"],
            childColumns = ["usuarioId"], onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index(value = ["fechaDia"]), Index(value = ["usuarioId"])]
)
data class MovimientoCaja(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tipo: String,                    // FONDO / ENTRADA / RETIRO
    val montoCentavos: Long,
    val motivo: String,
    val usuarioId: Long,
    val fechaHora: Long,
    val fechaDia: String,
    // Sync fase 2a (v5): identidad global + subida pendiente.
    @androidx.room.ColumnInfo(defaultValue = "''")
    val uuid: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val actualizadoEn: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "1")
    val pendienteSubir: Boolean = true,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val origenTablet: String = ""
)

// Reservada para el próximo año (empleados/producción). Sin pantalla
// en Ventas v1, pero la tabla ya existe para no migrar después.
@Entity(
    tableName = "Produccion",
    foreignKeys = [
        ForeignKey(
            entity = Usuario::class, parentColumns = ["id"],
            childColumns = ["tortilleraId"], onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = Usuario::class, parentColumns = ["id"],
            childColumns = ["entregadoPorId"], onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["tortilleraId", "fechaDia"]),
        Index(value = ["fechaDia"]),
        Index(value = ["entregadoPorId"])
    ]
)
data class Produccion(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tortilleraId: Long,
    val fechaDia: String,
    val semanaId: String,                // "yyyy-'W'ww"
    val fechaHora: Long,
    val bolaNumero: Int,
    val kg: Double,
    val pagoPorBolaCentavos: Long,
    val gananciaCentavos: Long,
    val entregadoPorId: Long,
    val origen: String = "MANUAL"        // QR / MANUAL
)

// Fila única (id = 1). Guarda Diseño del ticket (aprobado) y deja
// listos los campos de Apariencia para después.
@Entity(tableName = "Configuracion")
data class Configuracion(
    @PrimaryKey val id: Int = 1,
    val nombreEmpresa: String = "Garza Molino y Tortillería",
    val telefono: String = "443 323 1637",
    val direccion: String = "",
    // Apariencia (sin pantalla en Ventas v1)
    val colorPrincipal: String = "Café Garza",
    val colorBoton: String = "Verde",
    val colorFondo: String = "Crema",
    val colorTexto: String = "Café oscuro",
    val fuente: String = "NORMAL",
    val tamanoLetra: String = "MEDIANA",
    val logoRuta: String? = null,
    val disposicionBotones: String = "LISTA_VERTICAL",
    val tamanoBotones: String = "GRANDE",
    // Diseño del ticket (pantalla 9, aprobada)
    val logoMostrar: Boolean = false,
    val logoTamano: String = "MEDIANO",  // PEQUENO / MEDIANO / GRANDE
    val mostrarTelefono: Boolean = true,
    val mostrarDireccion: Boolean = true,
    val mostrarFecha: Boolean = true,
    val mostrarCliente: Boolean = true,
    val mostrarVendedor: Boolean = true,
    val mostrarPrecioUnitario: Boolean = true,
    val mostrarCantidad: Boolean = true,
    val totalGrande: Boolean = true,
    val mensajeFinal: String = "¡Gracias por su compra!",
    val anchoTicket: Int = 58,           // Garza tiene impresora de 58 mm
    // Impresora térmica Bluetooth de 58 mm. Se activa en Diseño
    // del ticket al capturar su dirección MAC.
    val impresoraActiva: Boolean = false,
    val impresoraMetodo: String = "BLUETOOTH", // fijo: solo Bluetooth
    val impresoraMac: String = "",       // dirección Bluetooth, ej. 00:11:22:33:44:55
    // Sincronización Supabase (v4, fase 1: catálogo compartido).
    // La anon key se pega en la pantalla Sincronización de cada
    // tablet; nunca va escrita en el código.
    @androidx.room.ColumnInfo(
        defaultValue = "'https://hihjodefjekrvbwgamkc.supabase.co'"
    )
    val supabaseUrl: String = "https://hihjodefjekrvbwgamkc.supabase.co",
    @androidx.room.ColumnInfo(defaultValue = "''")
    val supabaseAnonKey: String = "",
    // Solo la tablet Admin sube el catálogo; las demás bajan.
    @androidx.room.ColumnInfo(defaultValue = "0")
    val esTabletAdmin: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "0")
    val ultimaSincronizacion: Long = 0,
    // Nombre de esta caja para la nube (fase 2a): "Caja 1",
    // "Mostrador", "Admin"... Se pone en Sincronización.
    @androidx.room.ColumnInfo(defaultValue = "''")
    val nombreCaja: String = "",
    // La precarga de "Lo más frecuente" (los favoritos de
    // Loyverse) se hace una sola vez; si el Admin quita todos
    // los favoritos, no vuelven solos (v7).
    @androidx.room.ColumnInfo(defaultValue = "0")
    val frecuentesPrecargados: Boolean = false,
    // Estilo de tarjetas de "Lo mas frecuente" en esta tablet
    // (Apariencia, v12): FONDO / IZQUIERDA / ARRIBA.
    @androidx.room.ColumnInfo(defaultValue = "'FONDO'")
    val estiloFrecuentes: String = "FONDO",
    // Capacidad de pedidos (v16): kilos por hora que las
    // tortilleras alcanzan a producir para recogida. 4
    // tortilleras x 5 kg en 40-60 min = 20-30 kg/h; el
    // limite conservador es 20. Solo avisa, nunca bloquea
    // guardar un pedido. El Admin lo ajusta en Apariencia
    // (por tablet, como el estilo de frecuentes).
    @androidx.room.ColumnInfo(defaultValue = "20")
    val capacidadPedidosKgHora: Double = 20.0,
    // Avisos de pedidos en ESTE aparato (v18, local, no
    // sincroniza): interruptor + de quien es el celular
    // (usuario global en minusculas). En tablets
    // compartidas queda apagado: ya tienen semaforo.
    @androidx.room.ColumnInfo(defaultValue = "0")
    val avisosPedidos: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val avisosUsuario: String = "",
    // Identidad estable de ESTE aparato como caja (v20): se
    // genera una vez y no cambia; nombreCaja es solo la
    // etiqueta editable que se muestra en Administracion.
    @androidx.room.ColumnInfo(defaultValue = "''")
    val cajaUuid: String = ""
)

@Entity(
    tableName = "CierreDia",
    foreignKeys = [
        ForeignKey(
            entity = Usuario::class, parentColumns = ["id"],
            childColumns = ["cerradoPorId"], onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = Usuario::class, parentColumns = ["id"],
            childColumns = ["reabiertoPorId"], onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index(value = ["cerradoPorId"]), Index(value = ["reabiertoPorId"])]
)
data class CierreDia(
    @PrimaryKey val fechaDia: String,    // un cierre por día
    val fondoCentavos: Long,
    // Cobrado ese dia por forma de pago (incluye abonos recibidos).
    val ventasEfectivoCentavos: Long,
    val ventasTarjetaCentavos: Long,
    val ventasTransferenciaCentavos: Long = 0,
    val abonosCentavos: Long = 0,        // de lo cobrado, cuanto fue abono
    val descuentosCentavos: Long = 0,    // descuentos de tickets cerrados
    val devolucionesEfectivoCentavos: Long,
    val entradasCentavos: Long,
    val retirosCentavos: Long,
    val dineroEnCajaCentavos: Long,      // teórico según el sistema
    val efectivoRealCentavos: Long? = null, // contado al cerrar (arqueo)
    val diferenciaCentavos: Long? = null,   // real - teórico
    val porCobrarPendientesCentavos: Long,
    val cerradoPorId: Long,
    val fechaHoraCierre: Long,
    val reabiertoPorId: Long? = null,
    val fechaHoraReapertura: Long? = null,
    // Sync fase 2a (v5): identidad global + subida pendiente.
    @androidx.room.ColumnInfo(defaultValue = "''")
    val uuid: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val actualizadoEn: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "1")
    val pendienteSubir: Boolean = true,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val origenTablet: String = ""
) {
    // El día está cerrado si existe el registro y nadie lo reabrió.
    val estaCerrado: Boolean get() = reabiertoPorId == null
}

// ---------- Pedidos para recoger en mostrador (v11) ----------
// Encargos de clientes (posadas): se recogen en mostrador,
// nunca hay entrega a domicilio. Local primero: la
// sincronizacion entre tablets es el siguiente paso.
object EstadoPedido {
    const val PENDIENTE = "PENDIENTE"
    const val LISTO = "LISTO"
    const val ENTREGADO = "ENTREGADO"
    const val CANCELADO = "CANCELADO"
}

@Entity(
    tableName = "Pedido",
    indices = [Index(value = ["fechaRecogida", "estado"]), Index(value = ["uuid"])]
)
data class Pedido(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cliente: String,
    val telefono: String = "",
    val fechaRecogida: String,        // "yyyy-MM-dd"
    val horaRecogida: String,         // "HH:mm"
    val estado: String = EstadoPedido.PENDIENTE,
    val totalCentavos: Long = 0,
    val nota: String = "",
    val creadoPorNombre: String = "",
    val creadoEn: Long = 0,
    // Sync pedidos (v13): identidad global + subida pendiente,
    // mismo patron que Ticket. pendienteSubir nace en 1.
    @androidx.room.ColumnInfo(defaultValue = "''")
    val uuid: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val actualizadoEn: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "1")
    val pendienteSubir: Boolean = true,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val origenTablet: String = "",
    // Enlace pedido<->ticket guardado (v14): uuid del ticket
    // POR_COBRAR que se ve en Ventas; "" = aun sin ticket
    // (pedidos anteriores a v14, se enlaza al editarlos).
    @androidx.room.ColumnInfo(defaultValue = "''")
    val ticketUuid: String = "",
    // Responsable/despachador asignado (v18): identidad =
    // usuario global en minusculas + foto del nombre para
    // mostrar (mismo patron que creadoPorNombre).
    // "" = sin responsable.
    @androidx.room.ColumnInfo(defaultValue = "''")
    val asignadoUsuario: String = "",
    @androidx.room.ColumnInfo(defaultValue = "''")
    val asignadoNombre: String = "",
    // Ultimo error al subir ESTE pedido (v19), solo local:
    // nunca viaja a Supabase. "" = sin error. Se muestra en
    // su tarjeta para corregirlo sin esconder los demas.
    @androidx.room.ColumnInfo(defaultValue = "''")
    val errorSync: String = ""
)

@Entity(
    tableName = "PedidoLinea",
    indices = [Index(value = ["pedidoId"]), Index(value = ["uuid"])]
)
data class PedidoLinea(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pedidoId: Long,
    val nombreProducto: String,       // con variante, precio historico
    // Producto del catalogo (v14) para crear/editar el ticket
    // guardado enlazado; 0 = linea anterior sin producto.
    @androidx.room.ColumnInfo(defaultValue = "0")
    val productoId: Long = 0,
    val cantidad: Double,
    val unidad: String = Unidad.KG,
    val precioUnitarioCentavos: Long,
    val subtotalCentavos: Long,
    // Por pesar (v15): igual que en TicketDetalle.
    @androidx.room.ColumnInfo(defaultValue = "0")
    val porPesar: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val unidadVenta: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val cantidadPedida: Double = 0.0,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val unidadPedida: String = "",
    @androidx.room.ColumnInfo(defaultValue = "''")
    val uuid: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val actualizadoEn: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "1")
    val pendienteSubir: Boolean = true
)

// Contenido corto de un pedido para alertas (14): que hay
// que hacer, no solo hora y nombre. Primeras 3 lineas y
// "+N mas"; por pesar se marca.
fun resumenLineasPedido(lineas: List<PedidoLinea>): String {
    if (lineas.isEmpty()) return "sin productos anotados"
    fun cantidad(c: Double): String =
        if (c % 1.0 == 0.0) c.toLong().toString()
        else String.format(
            java.util.Locale.US, "%.3f", c
        ).trimEnd('0').trimEnd('.')
    val partes = lineas.take(3).map { linea ->
        val unidad = when (linea.unidad) {
            Unidad.KG -> "kg"
            Unidad.PIEZA -> "pzas"
            Unidad.LITRO -> "litros"
            else -> linea.unidad.lowercase()
        }
        cantidad(linea.cantidad) + " " + unidad + " " +
            linea.nombreProducto +
            if (linea.porPesar) " (por pesar)" else ""
    }
    val resto = lineas.size - partes.size
    return partes.joinToString(", ") +
        if (resto > 0) " +$resto más" else ""
}

// Permisos por rol (v15): Admin decide que secciones ve cada
// rol. Admin siempre ve todo (no se guarda ni se puede
// quitar). Desde v17 tambien son globales: viajan a todos
// los aparatos como los usuarios, el cambio mas reciente
// gana. Solo se guardan los que Admin toco; el resto usa
// Seccion.porDefecto en cada aparato.
@Entity(
    tableName = "PermisoRol",
    primaryKeys = ["rol", "seccion"]
)
data class PermisoRol(
    val rol: String,
    val seccion: String,
    val permitido: Boolean,
    @androidx.room.ColumnInfo(defaultValue = "0")
    val actualizadoEn: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "1")
    val pendienteSubir: Boolean = true
)

// ---------- Ayudas de pedidos (v18, compartidas) ----------

// Kilos estimados de una linea de pedido (misma estimacion
// de la tarjeta de capacidad): kg directo; por pesar en
// piezas de producto por kg = 0.1 kg c/u; por pesar en
// litros de producto por kg = 1 kg; piezas/litros normales
// no cuentan como kilos de tortillera.
fun kgEstimadosPedido(
    cantidad: Double,
    unidad: String,
    porPesar: Boolean,
    unidadVenta: String
): Double = when {
    unidad == Unidad.KG -> cantidad
    porPesar && unidad == Unidad.PIEZA &&
        unidadVenta == Unidad.KG -> cantidad * 0.1
    porPesar && unidad == Unidad.LITRO &&
        unidadVenta == Unidad.KG -> cantidad
    else -> 0.0
}

fun PedidoLinea.kgEstimados(): Double = kgEstimadosPedido(
    cantidad, unidad, porPesar, unidadVenta
)

// Minutos hasta la recogida (negativo = vencido).
fun Pedido.minutosParaRecogida(
    ahora: java.time.LocalDateTime =
        java.time.LocalDateTime.now()
): Long {
    val fecha = try {
        java.time.LocalDate.parse(fechaRecogida)
    } catch (e: Exception) {
        ahora.toLocalDate()
    }
    val partes = horaRecogida.split(":")
    val hora = java.time.LocalTime.of(
        (partes.getOrNull(0)?.toIntOrNull() ?: 12).coerceIn(0, 23),
        (partes.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, 59)
    )
    return java.time.temporal.ChronoUnit.MINUTES.between(
        ahora, java.time.LocalDateTime.of(fecha, hora)
    )
}

// Liquidar por adelantado NO es entregar: el pedido solo
// pasa a Entregado solo (al cobrar/abonar el saldo) si ya
// esta Listo o su recogida es hoy/vencida. Si liquida
// antes, sigue Pendiente/Listo como "Pagado · falta
// entregar" y se marca entregado a mano (saldo 0).
fun Pedido.puedeEntregarseSolo(hoy: String): Boolean =
    estado == EstadoPedido.LISTO || fechaRecogida <= hoy

// ---------- Eventos Muse (v20, compilacion 11) ----------
// Medicion minima para automejora, sin datos personales: que
// paso, en que caja, quien (nombre de usuario del negocio) y
// un detalle corto (producto o metodo, nunca cliente).
// Sincroniza como agregado entre aparatos (upsert por uuid)
// para que la pantalla Muse vea el negocio completo.
object TipoEventoMuse {
    const val SUGERENCIA_ACEPTADA = "SUGERENCIA_ACEPTADA"
    const val SUGERENCIA_DESCARTADA = "SUGERENCIA_DESCARTADA"
    const val PAGO_DIVIDIDO = "PAGO_DIVIDIDO"
    const val TICKET_ELIMINADO = "TICKET_ELIMINADO"
    const val PEDIDO_CANCELADO = "PEDIDO_CANCELADO"
    const val ERROR_SYNC = "ERROR_SYNC"
    const val VOZ_PEDIDO = "VOZ_PEDIDO"
    const val VOZ_TAREA = "VOZ_TAREA"
    // Friccion de uso (compilacion 32), sin migracion: tipo
    // y detalle ya son texto libre. Convencion de campos:
    // - TOQUES_FLUJO (F1): un evento por flujo terminado,
    //   cantidad = toques que costo, detalle = flujo
    //   ("VENTA", "COBRO", "PEDIDO"...).
    // - RETROCESO_WIZARD (F2): cantidad = retrocesos,
    //   detalle = paso al que regreso ("PEDIDO_2"...).
    // - TIEMPO_PASO (T1), RESPUESTA_TOQUE (T2) y
    //   CARGA_IMAGEN (I1): valorCentavos guarda la SUMA de
    //   milisegundos (el nombre es historico) y cantidad
    //   las muestras; vale un evento por medicion
    //   (cantidad=1) o un lote acumulado en memoria.
    //   detalle = paso/pantalla ("COBRAR", "VENTAS"...);
    //   en CARGA_IMAGEN detalle empieza con "OK" o
    //   "ERROR" (ej. "OK:URL", "ERROR:TIMEOUT").
    // Nunca cliente ni texto libre del usuario en detalle.
    const val TOQUES_FLUJO = "TOQUES_FLUJO"
    const val RETROCESO_WIZARD = "RETROCESO_WIZARD"
    const val TIEMPO_PASO = "TIEMPO_PASO"
    const val RESPUESTA_TOQUE = "RESPUESTA_TOQUE"
    const val CARGA_IMAGEN = "CARGA_IMAGEN"
}

@Entity(
    tableName = "EventoMuse",
    indices = [
        Index(value = ["uuid"]),
        Index(value = ["fechaDia", "tipo"])
    ]
)
data class EventoMuse(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tipo: String,
    val fechaHora: Long,
    val fechaDia: String,
    val detalle: String = "",
    val valorCentavos: Long = 0,
    val cantidad: Int = 1,
    val usuarioNombre: String = "",
    @androidx.room.ColumnInfo(defaultValue = "''")
    val uuid: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val actualizadoEn: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "1")
    val pendienteSubir: Boolean = true,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val origenTablet: String = "",
    @androidx.room.ColumnInfo(defaultValue = "''")
    val cajaUuid: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val remoto: Boolean = false
)

// ---------- Actividades y encuesta (v21, compilacion 12) ----------
// Checklist por empleado: Admin crea tareas y las asigna a
// cualquier empleado sin importar su rol; cada quien marca
// cumpli / no cumpli con la hora. Las recurrentes horarias
// (barrer, mostrador) se crean como instancias de una serie
// (serieUuid) para que cada hora se marque por separado.
// Sincroniza por uuid, el cambio mas reciente gana; offline
// se guarda local y sube despues. Nada se borra: activo=false.
// Momento de la tarea (compilacion 14): la Jefa asigna
// sin hora ("durante todo el dia" / "al final del turno");
// Admin tambien puede poner hora y recurrencia horaria.
// Las tareas viejas quedan HORA con su horaBloque.
object MomentoTarea {
    const val TODO_DIA = "TODO_DIA"
    const val HORA = "HORA"
    const val FIN_TURNO = "FIN_TURNO"
}

object EstadoTarea {
    const val PENDIENTE = "PENDIENTE"
    const val CUMPLIDA = "CUMPLIDA"
    const val NO_CUMPLIDA = "NO_CUMPLIDA"
}

@Entity(
    tableName = "TareaActividad",
    indices = [
        Index(value = ["uuid"]),
        Index(value = ["fechaDia", "asignadoUsuario"]),
        Index(value = ["serieUuid"])
    ]
)
data class TareaActividad(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val titulo: String,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val detalle: String = "",
    val fechaDia: String,
    // Hora del bloque "HH:mm" (24h guardado, AM/PM visible).
    @androidx.room.ColumnInfo(defaultValue = "''")
    val horaBloque: String = "",
    // Momento explicito (v22): TODO_DIA / HORA / FIN_TURNO.
    // Sin hora especifica salvo HORA.
    @androidx.room.ColumnInfo(defaultValue = "'HORA'")
    val momento: String = MomentoTarea.HORA,
    // Identidad global del empleado: usuario en minusculas.
    val asignadoUsuario: String,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val asignadoNombre: String = "",
    @androidx.room.ColumnInfo(defaultValue = "''")
    val creadoPorNombre: String = "",
    @androidx.room.ColumnInfo(defaultValue = "'PENDIENTE'")
    val estado: String = EstadoTarea.PENDIENTE,
    // Cuando marco cumpli/no cumpli (millis); 0 = sin marcar.
    @androidx.room.ColumnInfo(defaultValue = "0")
    val marcadaEn: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val serieUuid: String = "",
    @androidx.room.ColumnInfo(defaultValue = "1")
    val activo: Boolean = true,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val uuid: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val actualizadoEn: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "1")
    val pendienteSubir: Boolean = true,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val origenTablet: String = ""
)

// Encuesta corta de aptitudes (1 a 5) que responde cada
// empleado; Admin la ve para asignar mejor. Una por usuario
// global: al responder de nuevo se actualiza la misma.
@Entity(
    tableName = "EncuestaAptitud",
    indices = [Index(value = ["uuid"]), Index(value = ["usuario"])]
)
data class EncuestaAptitud(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val usuario: String,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val nombre: String = "",
    @androidx.room.ColumnInfo(defaultValue = "3")
    val atender: Int = 3,
    @androidx.room.ColumnInfo(defaultValue = "3")
    val cobrar: Int = 3,
    @androidx.room.ColumnInfo(defaultValue = "3")
    val pedidos: Int = 3,
    @androidx.room.ColumnInfo(defaultValue = "3")
    val entregar: Int = 3,
    @androidx.room.ColumnInfo(defaultValue = "3")
    val despachar: Int = 3,
    @androidx.room.ColumnInfo(defaultValue = "3")
    val presion: Int = 3,
    @androidx.room.ColumnInfo(defaultValue = "3")
    val limpieza: Int = 3,
    @androidx.room.ColumnInfo(defaultValue = "3")
    val pozole: Int = 3,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val nota: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val respondidaEn: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val uuid: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val actualizadoEn: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "1")
    val pendienteSubir: Boolean = true,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val origenTablet: String = ""
)
