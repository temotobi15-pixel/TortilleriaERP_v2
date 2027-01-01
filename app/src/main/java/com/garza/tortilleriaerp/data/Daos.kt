package com.garza.tortilleriaerp.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface UsuarioDao {
    @Query("SELECT * FROM Usuario WHERE usuario = :usuario LIMIT 1")
    suspend fun porUsuario(usuario: String): Usuario?

    @Query("SELECT * FROM Usuario WHERE id = :id LIMIT 1")
    suspend fun porId(id: Long): Usuario?

    @Query("SELECT * FROM Usuario ORDER BY nombre")
    fun todos(): Flow<List<Usuario>>

    // Tickets compartidos: emparejar el usuario de otra
    // tablet por nombre (los id locales no coinciden).
    @Query("SELECT * FROM Usuario ORDER BY nombre")
    suspend fun todosAhora(): List<Usuario>

    @Query("SELECT COUNT(*) FROM Usuario")
    suspend fun contar(): Int

    @Insert
    suspend fun insertar(usuario: Usuario): Long

    @Update
    suspend fun actualizar(usuario: Usuario)
}

@Dao
interface PermisoRolDao {
    @Query("SELECT * FROM PermisoRol")
    fun todos(): Flow<List<PermisoRol>>

    // Para sincronizar permisos globales (v17).
    @Query("SELECT * FROM PermisoRol")
    suspend fun todosAhora(): List<PermisoRol>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun guardar(permiso: PermisoRol)
}

@Dao
interface ProductoDao {
    // Sin importar mayúsculas ni espacios: un producto dado de
    // alta como "tortillería" o " Tortillería " debe salir en
    // su pestaña de Ventas igual que en Productos.
    @Query(
        "SELECT * FROM Producto WHERE activo = 1 AND " +
            "LOWER(TRIM(categoria)) = LOWER(TRIM(:categoria)) " +
            "ORDER BY nombre"
    )
    fun activosPorCategoria(categoria: String): Flow<List<Producto>>

    @Query("SELECT * FROM Producto ORDER BY categoria, nombre")
    fun todos(): Flow<List<Producto>>

    // Lo más frecuente: favoritos activos de cualquier
    // categoría, en el orden de la cuadrícula.
    @Query(
        "SELECT * FROM Producto WHERE activo = 1 AND frecuente = 1 " +
            "ORDER BY frecuenteOrden, nombre"
    )
    fun frecuentes(): Flow<List<Producto>>

    // Todos los activos (para elegir favoritos en Ventas).
    @Query(
        "SELECT * FROM Producto WHERE activo = 1 " +
            "ORDER BY categoria, nombre"
    )
    fun activosTodos(): Flow<List<Producto>>

    // actualizadoEn se renueva (38): si no, la bajada del
    // catalogo (que corre antes de subir) pisaba el cambio
    // de frecuente con lo viejo de la nube.
    @Query(
        "UPDATE Producto SET frecuente = :frecuente, " +
            "frecuenteOrden = :orden, " +
            "actualizadoEn = :ahora WHERE id = :id"
    )
    suspend fun marcarFrecuente(
        id: Long, frecuente: Boolean, orden: Int,
        ahora: Long = System.currentTimeMillis()
    )

    // Categorías que ya usan los productos (por si alguna no está
    // en la tabla de categorías dadas de alta).
    @Query(
        "SELECT DISTINCT categoria FROM Producto WHERE activo = 1 " +
            "ORDER BY categoria"
    )
    fun categoriasEnUso(): Flow<List<String>>

    // Duplicado = mismo nombre + categoría + variante entre ACTIVOS.
    @Query(
        "SELECT COUNT(*) FROM Producto WHERE activo = 1 AND id != :excluirId " +
            "AND LOWER(nombre) = LOWER(:nombre) AND categoria = :categoria " +
            "AND variante = :variante"
    )
    suspend fun contarDuplicados(
        nombre: String, categoria: String, variante: String, excluirId: Long
    ): Int

    // Uso historico de un producto (detalle 21 dic, eliminar
    // duplicado): solo para avisar antes de eliminar. Las
    // lineas guardan nombre y precio propios, asi que el
    // historial no se rompe al desactivarlo.
    @Query(
        "SELECT COUNT(*) FROM TicketDetalle " +
            "WHERE productoId = :productoId"
    )
    suspend fun contarLineasTicket(productoId: Long): Int

    @Query(
        "SELECT COUNT(*) FROM PedidoLinea " +
            "WHERE productoId = :productoId"
    )
    suspend fun contarLineasPedido(productoId: Long): Int


    // Sincronización: foto completa del catálogo (suspend).
    @Query("SELECT * FROM Producto ORDER BY categoria, nombre")
    suspend fun todosAhora(): List<Producto>

    @Query("SELECT * FROM Producto WHERE uuid = :uuid LIMIT 1")
    suspend fun porUuid(uuid: String): Producto?

    @Insert
    suspend fun insertar(producto: Producto): Long

    @Update
    suspend fun actualizar(producto: Producto)
}

@Dao
interface CategoriaDao {
    // Categorías dadas de alta, con su color (arreglo 8).
    @Query("SELECT * FROM CategoriaProducto ORDER BY nombre")
    fun todas(): Flow<List<CategoriaProducto>>


    // Sincronización: foto completa de categorías (suspend).
    @Query("SELECT * FROM CategoriaProducto ORDER BY nombre")
    suspend fun todasAhora(): List<CategoriaProducto>

    @Query("SELECT * FROM CategoriaProducto WHERE nombre = :nombre LIMIT 1")
    suspend fun porNombre(nombre: String): CategoriaProducto?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertar(categoria: CategoriaProducto)

    // Guardar color/nombre al editar una categoría.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun guardar(categoria: CategoriaProducto)

    @Query("DELETE FROM CategoriaProducto WHERE nombre = :nombre")
    suspend fun borrar(nombre: String)

    // Al renombrar una categoría, sus productos la siguen.
    @Query(
        "UPDATE Producto SET categoria = :nuevo " +
            "WHERE categoria = :viejo"
    )
    suspend fun renombrarEnProductos(viejo: String, nuevo: String)

    // Al eliminar una categoría sus productos NO se borran:
    // se mueven a "Sin categoría" (sin importar mayúsculas
    // ni espacios en el nombre guardado).
    @Query(
        "UPDATE Producto SET categoria = :nuevo " +
            "WHERE LOWER(TRIM(categoria)) = LOWER(TRIM(:viejo))"
    )
    suspend fun moverProductosDeCategoria(viejo: String, nuevo: String)
}

@Dao
interface TicketDao {
    @Insert
    suspend fun insertar(ticket: Ticket): Long

    @Update
    suspend fun actualizar(ticket: Ticket)

    @Query("SELECT * FROM Ticket WHERE id = :id LIMIT 1")
    suspend fun porId(id: Long): Ticket?

    // Folio que tocaria al siguiente ticket local: para
    // prellenar el flotante de cliente al guardar sin
    // cobrar (compilacion 9). Si otra tablet mete uno en
    // el inter, Ventas corrige la estampa con el folio real.
    @Query("SELECT COALESCE(MAX(id), 0) FROM Ticket")
    suspend fun maxId(): Long

    @Query(
        "UPDATE Ticket SET cliente = :cliente, " +
            "pendienteSubir = 1, actualizadoEn = :ahora " +
            "WHERE id = :id"
    )
    suspend fun actualizarCliente(
        id: Long, cliente: String, ahora: Long
    )

    @Query(
        "SELECT * FROM Ticket WHERE estado = 'POR_COBRAR' " +
            "ORDER BY fechaHoraCreacion DESC"
    )
    fun porCobrar(): Flow<List<Ticket>>

    // Solo lectura para la seccion Muse: tickets desde una fecha.
    @Query(
        "SELECT * FROM Ticket WHERE fechaDia >= :desdeDia " +
            "AND estado != 'ELIMINADO' ORDER BY fechaHoraCreacion"
    )
    fun desdeDia(desdeDia: String): Flow<List<Ticket>>

    // Administracion global (v20): tambien ELIMINADO, para
    // contar cancelados por caja. Solo lectura.
    @Query(
        "SELECT * FROM Ticket WHERE fechaDia >= :desdeDia " +
            "ORDER BY fechaHoraCreacion"
    )
    fun desdeDiaTodos(desdeDia: String): Flow<List<Ticket>>

    // Tickets compartidos (bajada de POR_COBRAR de la nube).
    @Query(
        "SELECT * FROM Ticket WHERE estado = 'POR_COBRAR' " +
            "ORDER BY fechaHoraCreacion DESC"
    )
    suspend fun porCobrarAhora(): List<Ticket>

    @Query("SELECT * FROM Ticket WHERE uuid = :uuid LIMIT 1")
    suspend fun porUuid(uuid: String): Ticket?

    // Tickets enlazados a pedidos, tambien los ya COBRADO
    // de un pedido pagado por adelantado que aun no se
    // entrega: Pedidos muestra abonado/falta con esto.
    @Query("SELECT * FROM Ticket WHERE pedidoUuid != ''")
    fun dePedidos(): Flow<List<Ticket>>

    // Canonico de un pedido: cobrado, luego por cobrar y
    // al final eliminado. Sin este orden, un duplicado
    // eliminado podia tapar al ticket bueno y la
    // reconciliacion creaba otro (tickets anidados).
    @Query(
        "SELECT * FROM Ticket WHERE pedidoUuid = :pedidoUuid " +
            "AND pedidoUuid != '' ORDER BY " +
            "CASE estado WHEN 'COBRADO' THEN 0 " +
            "WHEN 'POR_COBRAR' THEN 1 " +
            "WHEN 'ELIMINADO' THEN 2 ELSE 3 END, " +
            "actualizadoEn DESC, id DESC LIMIT 1"
    )
    suspend fun porPedidoUuid(pedidoUuid: String): Ticket?

    @Query(
        "SELECT * FROM Ticket WHERE pedidoUuid = :pedidoUuid " +
            "AND pedidoUuid != '' ORDER BY " +
            "CASE estado WHEN 'COBRADO' THEN 0 " +
            "WHEN 'POR_COBRAR' THEN 1 " +
            "WHEN 'ELIMINADO' THEN 2 ELSE 3 END, " +
            "actualizadoEn DESC, id DESC"
    )
    suspend fun todosPorPedidoUuid(
        pedidoUuid: String
    ): List<Ticket>

    // Recibos con movimiento en un rango (hoy): cobrados hoy o con
    // un pago/abono recibido hoy aunque sigan POR_COBRAR.
    @Query(
        "SELECT * FROM Ticket WHERE " +
            "(fechaHoraCobro BETWEEN :desde AND :hasta " +
            "AND estado IN ('COBRADO','DEVUELTO','DEVUELTO_PARCIAL')) " +
            "OR id IN (SELECT ticketId FROM PagoTicket " +
            "WHERE fechaHora BETWEEN :desde AND :hasta) " +
            "ORDER BY COALESCE(fechaHoraCobro, fechaHoraCreacion) DESC"
    )
    fun recibosEntre(desde: Long, hasta: Long): Flow<List<Ticket>>

    // Búsqueda en Recibos: por cliente (sin importar mayúsculas) o
    // folio. Incluye POR_COBRAR para poder registrarles abonos.
    @Query(
        "SELECT * FROM Ticket " +
            "WHERE (LOWER(cliente) LIKE '%' || LOWER(:texto) || '%' " +
            "OR CAST(id AS TEXT) = :texto) " +
            "ORDER BY COALESCE(fechaHoraCobro, fechaHoraCreacion) DESC " +
            "LIMIT 100"
    )
    fun buscarRecibos(texto: String): Flow<List<Ticket>>

    // Descuentos de los tickets que se terminaron de cobrar en el rango.
    @Query(
        "SELECT COALESCE(SUM(descuentoCentavos), 0) FROM Ticket " +
            "WHERE remoto = 0 AND " +
            "fechaHoraCobro BETWEEN :desde AND :hasta"
    )
    suspend fun sumaDescuentosEntre(desde: Long, hasta: Long): Long

    // Saldo pendiente real: total menos abonos ya recibidos.
    @Query(
        "SELECT COALESCE(SUM(totalCentavos - montoAbonadoCentavos), 0) " +
            "FROM Ticket WHERE estado = 'POR_COBRAR'"
    )
    suspend fun sumaPorCobrar(): Long

    @Query("SELECT COUNT(*) FROM Ticket WHERE estado = 'POR_COBRAR'")
    suspend fun contarPorCobrar(): Int

    // Sync fase 2a: pendientes de subir a Supabase.
    @Query(
        "SELECT * FROM Ticket WHERE pendienteSubir = 1 " +
            "ORDER BY fechaHoraCreacion DESC LIMIT 500"
    )
    suspend fun pendientesSubir(): List<Ticket>

    @Query("SELECT COUNT(*) FROM Ticket WHERE pendienteSubir = 1")
    suspend fun contarPendientesSubir(): Int

    // Marca subido solo si nadie lo editó mientras subía
    // (actualizadoEn igual al enviado); si cambió, sigue
    // pendiente y se reintenta con el dato nuevo.
    @Query(
        "UPDATE Ticket SET pendienteSubir = 0, uuid = :uuid, " +
            "origenTablet = :origen, " +
            "actualizadoEn = :actualizadoEnNuevo " +
            "WHERE id = :id AND actualizadoEn = :actualizadoEnAnterior"
    )
    suspend fun marcarSubido(
        id: Long, uuid: String, origen: String,
        actualizadoEnNuevo: Long, actualizadoEnAnterior: Long
    )

    @Query(
        "UPDATE Ticket SET uuid = :uuid, origenTablet = :origen " +
            "WHERE id = :id AND uuid = ''"
    )
    suspend fun fijarUuid(id: Long, uuid: String, origen: String)
}

data class VentaPorUsuario(
    val usuarioId: Long,
    val tickets: Int,
    val totalCentavos: Long
)

// Uso reciente de cada variante (compilacion 8): lineas en
// tickets locales de los ultimos 70 dias y cantidad total,
// para ordenar las variantes de mas pedida a menos y
// preseleccionar la mas usada. Solo lectura, sin esquema nuevo.
data class UsoVariante(
    val productoId: Long,
    val lineas: Int,
    val cantidad: Double
)

// Par "usualmente se vende con" (compilacion 9): cuantas
// veces el acompanante salio en el mismo ticket que el
// producto, ultimos 70 dias. Solo lectura.
data class ParUsual(
    val productoId: Long,
    val acompananteId: Long,
    val veces: Int
)

@Dao
interface TicketDetalleDao {
    @Query(
        "SELECT DISTINCT ticketId FROM TicketDetalle " +
            "WHERE porPesar = 1"
    )
    fun ticketIdsConPorPesar(): Flow<List<Long>>

    // Devueltos (total o parcial) y eliminados no cuentan:
    // solo COBRADO y POR_COBRAR. La cantidad por pesar no se
    // suma (es lo pedido en otra unidad, no kg reales); su
    // linea si cuenta como pedido de esa variante.
    @Query(
        "SELECT d.productoId AS productoId, " +
            "COUNT(*) AS lineas, " +
            "COALESCE(SUM(CASE WHEN d.porPesar = 0 " +
            "THEN d.cantidad ELSE 0 END), 0) AS cantidad " +
            "FROM TicketDetalle d " +
            "INNER JOIN Ticket t ON t.id = d.ticketId " +
            "WHERE t.fechaDia >= :desdeDia " +
            "AND t.estado IN ('COBRADO', 'POR_COBRAR') " +
            "GROUP BY d.productoId"
    )
    fun usoRecientePorProducto(
        desdeDia: String
    ): Flow<List<UsoVariante>>

    // Co-ocurrencia en el mismo ticket (COBRADO y
    // POR_COBRAR; devueltos/eliminados no cuentan). Un
    // ticket cuenta una vez por par aunque la linea se
    // repita.
    @Query(
        "SELECT a.productoId AS productoId, " +
            "b.productoId AS acompananteId, " +
            "COUNT(DISTINCT a.ticketId) AS veces " +
            "FROM TicketDetalle a " +
            "INNER JOIN TicketDetalle b " +
            "ON b.ticketId = a.ticketId " +
            "AND b.productoId != a.productoId " +
            "INNER JOIN Ticket t ON t.id = a.ticketId " +
            "WHERE t.fechaDia >= :desdeDia " +
            "AND t.estado IN ('COBRADO', 'POR_COBRAR') " +
            "AND a.productoId > 0 AND b.productoId > 0 " +
            "GROUP BY a.productoId, b.productoId " +
            "HAVING COUNT(DISTINCT a.ticketId) >= 2 " +
            "ORDER BY veces DESC"
    )
    fun paresUsuales(desdeDia: String): Flow<List<ParUsual>>

    @Insert
    suspend fun insertarTodas(lineas: List<TicketDetalle>)

    @Query("DELETE FROM TicketDetalle WHERE ticketId = :ticketId")
    suspend fun borrarDeTicket(ticketId: Long)

    @Query("SELECT * FROM TicketDetalle WHERE ticketId = :ticketId ORDER BY id")
    suspend fun deTicket(ticketId: Long): List<TicketDetalle>

    // Solo lectura para la seccion Muse: lineas de tickets desde una fecha.
    @Query(
        "SELECT d.* FROM TicketDetalle d " +
            "INNER JOIN Ticket t ON t.id = d.ticketId " +
            "WHERE t.fechaDia >= :desdeDia AND t.estado != 'ELIMINADO'"
    )
    fun desdeDia(desdeDia: String): Flow<List<TicketDetalle>>

    // Sync fase 2a.
    @Query(
        "SELECT * FROM TicketDetalle WHERE pendienteSubir = 1 " +
            "ORDER BY ticketId, id LIMIT 500"
    )
    suspend fun pendientesSubir(): List<TicketDetalle>

    @Query("SELECT COUNT(*) FROM TicketDetalle WHERE pendienteSubir = 1")
    suspend fun contarPendientesSubir(): Int

    @Query(
        "UPDATE TicketDetalle SET pendienteSubir = 0, " +
            "uuid = :uuid, origenTablet = :origen, " +
            "actualizadoEn = :actualizadoEnNuevo " +
            "WHERE id = :id AND actualizadoEn = :actualizadoEnAnterior"
    )
    suspend fun marcarSubido(
        id: Long, uuid: String, origen: String,
        actualizadoEnNuevo: Long, actualizadoEnAnterior: Long
    )
}

@Dao
interface DevolucionDao {
    @Insert
    suspend fun insertar(devolucion: Devolucion): Long

    @Query("SELECT * FROM Devolucion WHERE ticketId = :ticketId ORDER BY fechaHora")
    suspend fun deTicket(ticketId: Long): List<Devolucion>

    // Devoluciones que salen de caja: tickets que recibieron algo
    // en efectivo (pago completo o algun abono en efectivo).
    @Query(
        "SELECT COALESCE(SUM(d.montoCentavos), 0) FROM Devolucion d " +
            "WHERE d.fechaHora BETWEEN :desde AND :hasta AND EXISTS (" +
            "SELECT 1 FROM PagoTicket p WHERE p.ticketId = d.ticketId " +
            "AND p.formaPago = 'EFECTIVO')"
    )
    suspend fun sumaEfectivoEntre(desde: Long, hasta: Long): Long

    @Query(
        "SELECT COALESCE(SUM(montoCentavos), 0) FROM Devolucion " +
            "WHERE fechaHora BETWEEN :desde AND :hasta"
    )
    suspend fun sumaEntre(desde: Long, hasta: Long): Long

    // Sync fase 2a.
    @Query(
        "SELECT * FROM Devolucion WHERE pendienteSubir = 1 " +
            "ORDER BY fechaHora LIMIT 200"
    )
    suspend fun pendientesSubir(): List<Devolucion>

    @Query("SELECT COUNT(*) FROM Devolucion WHERE pendienteSubir = 1")
    suspend fun contarPendientesSubir(): Int

    @Query(
        "UPDATE Devolucion SET pendienteSubir = 0, " +
            "uuid = :uuid, origenTablet = :origen, " +
            "actualizadoEn = :actualizadoEnNuevo " +
            "WHERE id = :id AND actualizadoEn = :actualizadoEnAnterior"
    )
    suspend fun marcarSubido(
        id: Long, uuid: String, origen: String,
        actualizadoEnNuevo: Long, actualizadoEnAnterior: Long
    )
}

@Dao
interface PagoTicketDao {
    @Insert
    suspend fun insertar(pago: PagoTicket): Long

    @Query("SELECT * FROM PagoTicket WHERE ticketId = :ticketId ORDER BY fechaHora")
    suspend fun deTicket(ticketId: Long): List<PagoTicket>

    @Query("SELECT * FROM PagoTicket WHERE uuid = :uuid LIMIT 1")
    suspend fun porUuid(uuid: String): PagoTicket?

    // Administracion/Muse global (v20): todos los pagos del
    // periodo, locales y remotos; el desglose por caja usa
    // cajaUuid/origenTablet y la caja local sigue filtrando
    // remoto = 0 en sus sumas de siempre.
    @Query(
        "SELECT * FROM PagoTicket WHERE fechaDia >= :desdeDia " +
            "ORDER BY fechaHora"
    )
    fun desdeDia(desdeDia: String): Flow<List<PagoTicket>>

    // Cobrado en un rango por forma de pago (pagos completos + abonos).
    @Query(
        "SELECT COALESCE(SUM(montoCentavos), 0) FROM PagoTicket " +
            "WHERE remoto = 0 AND fechaHora BETWEEN :desde AND :hasta " +
            "AND formaPago = :formaPago"
    )
    suspend fun sumaEntre(desde: Long, hasta: Long, formaPago: String): Long

    // De lo cobrado en el rango, cuanto fueron abonos a POR_COBRAR.
    @Query(
        "SELECT COALESCE(SUM(montoCentavos), 0) FROM PagoTicket " +
            "WHERE remoto = 0 AND fechaHora BETWEEN :desde AND :hasta " +
            "AND esAbono = 1"
    )
    suspend fun sumaAbonosEntre(desde: Long, hasta: Long): Long

    // Cobrado por usuario en el rango (quien recibio el dinero).
    @Query(
        "SELECT usuarioId, COUNT(DISTINCT ticketId) AS tickets, " +
            "COALESCE(SUM(montoCentavos), 0) AS totalCentavos FROM PagoTicket " +
            "WHERE remoto = 0 AND fechaHora BETWEEN :desde AND :hasta " +
            "GROUP BY usuarioId"
    )
    suspend fun pagosPorUsuarioEntre(
        desde: Long, hasta: Long
    ): List<VentaPorUsuario>

    // Sync fase 2a.
    @Query(
        "SELECT * FROM PagoTicket WHERE pendienteSubir = 1 " +
            "ORDER BY fechaHora LIMIT 500"
    )
    suspend fun pendientesSubir(): List<PagoTicket>

    @Query("SELECT COUNT(*) FROM PagoTicket WHERE pendienteSubir = 1")
    suspend fun contarPendientesSubir(): Int

    @Query(
        "UPDATE PagoTicket SET pendienteSubir = 0, " +
            "uuid = :uuid, origenTablet = :origen, " +
            "actualizadoEn = :actualizadoEnNuevo " +
            "WHERE id = :id AND actualizadoEn = :actualizadoEnAnterior"
    )
    suspend fun marcarSubido(
        id: Long, uuid: String, origen: String,
        actualizadoEnNuevo: Long, actualizadoEnAnterior: Long
    )
}

@Dao
interface MovimientoCajaDao {
    @Insert
    suspend fun insertar(movimiento: MovimientoCaja): Long

    @Query(
        "SELECT * FROM MovimientoCaja WHERE fechaDia = :fechaDia " +
            "ORDER BY fechaHora DESC"
    )
    fun deDia(fechaDia: String): Flow<List<MovimientoCaja>>

    @Query(
        "SELECT COALESCE(SUM(montoCentavos), 0) FROM MovimientoCaja " +
            "WHERE fechaDia = :fechaDia AND tipo = :tipo"
    )
    suspend fun sumaPorTipo(fechaDia: String, tipo: String): Long

    // Sync fase 2a.
    @Query(
        "SELECT * FROM MovimientoCaja WHERE pendienteSubir = 1 " +
            "ORDER BY fechaHora LIMIT 200"
    )
    suspend fun pendientesSubir(): List<MovimientoCaja>

    @Query(
        "SELECT COUNT(*) FROM MovimientoCaja WHERE pendienteSubir = 1"
    )
    suspend fun contarPendientesSubir(): Int

    @Query(
        "UPDATE MovimientoCaja SET pendienteSubir = 0, " +
            "uuid = :uuid, origenTablet = :origen, " +
            "actualizadoEn = :actualizadoEnNuevo " +
            "WHERE id = :id AND actualizadoEn = :actualizadoEnAnterior"
    )
    suspend fun marcarSubido(
        id: Long, uuid: String, origen: String,
        actualizadoEnNuevo: Long, actualizadoEnAnterior: Long
    )
}

@Dao
interface ConfiguracionDao {
    @Query("SELECT * FROM Configuracion WHERE id = 1 LIMIT 1")
    fun observar(): Flow<Configuracion?>

    @Query("SELECT * FROM Configuracion WHERE id = 1 LIMIT 1")
    suspend fun obtener(): Configuracion?

    @Insert
    suspend fun insertar(configuracion: Configuracion)

    @Update
    suspend fun actualizar(configuracion: Configuracion)
}

@Dao
interface CierreDiaDao {
    @Query("SELECT * FROM CierreDia WHERE fechaDia = :fechaDia LIMIT 1")
    fun observar(fechaDia: String): Flow<CierreDia?>

    @Query("SELECT * FROM CierreDia WHERE fechaDia = :fechaDia LIMIT 1")
    suspend fun porDia(fechaDia: String): CierreDia?

    @Insert
    suspend fun insertar(cierre: CierreDia)

    @Update
    suspend fun actualizar(cierre: CierreDia)

    // Sync fase 2a.
    @Query(
        "SELECT * FROM CierreDia WHERE pendienteSubir = 1 " +
            "ORDER BY fechaDia LIMIT 100"
    )
    suspend fun pendientesSubir(): List<CierreDia>

    @Query("SELECT COUNT(*) FROM CierreDia WHERE pendienteSubir = 1")
    suspend fun contarPendientesSubir(): Int

    @Query(
        "UPDATE CierreDia SET pendienteSubir = 0, " +
            "uuid = :uuid, origenTablet = :origen, " +
            "actualizadoEn = :actualizadoEnNuevo " +
            "WHERE fechaDia = :fechaDia " +
            "AND actualizadoEn = :actualizadoEnAnterior"
    )
    suspend fun marcarSubido(
        fechaDia: String, uuid: String, origen: String,
        actualizadoEnNuevo: Long, actualizadoEnAnterior: Long
    )
}

// Cliente ya anotado antes (pedidos y tickets POR_COBRAR),
// para sugerirlo al crear un pedido nuevo.
data class ClienteConocido(
    val nombre: String,
    val telefono: String,
    val fecha: Long
)

@Dao
interface PedidoDao {
    @Query(
        "SELECT * FROM Pedido WHERE fechaRecogida IN (:hoy, :manana) " +
            "ORDER BY fechaRecogida, horaRecogida"
    )
    fun hoyYManana(hoy: String, manana: String): Flow<List<Pedido>>

    // Todos desde ayer en adelante: Hoy / Manana / Proximos /
    // Entregados se separan en pantalla por fecha y estado.
    @Query(
        "SELECT * FROM Pedido WHERE fechaRecogida >= :desde " +
            "ORDER BY fechaRecogida, horaRecogida"
    )
    fun desdeFecha(desde: String): Flow<List<Pedido>>

    // Como desdeFecha, pero un pedido activo (Pendiente/Listo)
    // nunca desaparece aunque su fecha ya paso hace dias:
    // antes un pendiente de hace 2 dias no salia ni en
    // Pedidos ni en el semaforo y se olvidaba.
    @Query(
        "SELECT * FROM Pedido WHERE fechaRecogida >= :desde " +
            "OR estado IN ('PENDIENTE', 'LISTO') " +
            "ORDER BY fechaRecogida, horaRecogida"
    )
    fun visibles(desde: String): Flow<List<Pedido>>

    @Query(
        "SELECT * FROM Pedido WHERE fechaRecogida >= :desde " +
            "ORDER BY fechaRecogida, horaRecogida"
    )
    suspend fun desdeFechaAhora(desde: String): List<Pedido>

    // Todos los pedidos activos (Pendiente/Listo), de
    // cualquier fecha: para asegurarles su ticket guardado.
    @Query(
        "SELECT * FROM Pedido " +
            "WHERE estado IN ('PENDIENTE', 'LISTO') " +
            "ORDER BY fechaRecogida, horaRecogida"
    )
    suspend fun activosAhora(): List<Pedido>

    // Pedidos activos de hoy para el aviso de proximo.
    @Query(
        "SELECT * FROM Pedido WHERE fechaRecogida = :hoy " +
            "AND estado IN ('PENDIENTE', 'LISTO') " +
            "ORDER BY horaRecogida"
    )
    fun activosDeHoy(hoy: String): Flow<List<Pedido>>

    @Query(
        "SELECT * FROM Pedido WHERE ticketUuid = :ticketUuid " +
            "AND ticketUuid != '' LIMIT 1"
    )
    suspend fun porTicketUuid(ticketUuid: String): Pedido?

    @Query(
        "SELECT COUNT(*) FROM Pedido WHERE pendienteSubir = 1"
    )
    suspend fun contarPendientesSubir(): Int

    // Nombres que ya se anotaron: pedidos anteriores (con su
    // telefono si lo dejaron) y tickets POR_COBRAR. Lo mas
    // reciente primero; la pantalla quita duplicados.
    @Query(
        "SELECT cliente AS nombre, telefono, creadoEn AS fecha " +
            "FROM Pedido WHERE TRIM(cliente) != '' " +
            "UNION ALL " +
            "SELECT cliente AS nombre, '' AS telefono, " +
            "fechaHoraCreacion AS fecha FROM Ticket " +
            "WHERE estado = 'POR_COBRAR' AND TRIM(cliente) != '' " +
            "ORDER BY fecha DESC LIMIT 300"
    )
    fun clientesConocidos(): Flow<List<ClienteConocido>>

    @Query("SELECT * FROM PedidoLinea WHERE pedidoId IN (:ids)")
    fun lineasDe(ids: List<Long>): Flow<List<PedidoLinea>>

    @Insert
    suspend fun insertar(pedido: Pedido): Long

    @Insert
    suspend fun insertarLineas(lineas: List<PedidoLinea>)

    // Cambiar estado sella actualizadoEn y marca pendiente:
    // el estado mas reciente gana entre tablets.
    @Query(
        "UPDATE Pedido SET estado = :estado, " +
            "actualizadoEn = :ahora, pendienteSubir = 1 " +
            "WHERE id = :id"
    )
    suspend fun cambiarEstado(id: Long, estado: String, ahora: Long)

    @Query("SELECT * FROM Pedido WHERE uuid = :uuid LIMIT 1")
    suspend fun porUuid(uuid: String): Pedido?

    @Query("SELECT * FROM Pedido WHERE id = :id LIMIT 1")
    suspend fun porId(id: Long): Pedido?

    @Query(
        // Mas nuevo primero (28): un pendiente viejo atorado
        // nunca debe tapar los pedidos de hoy detras del
        // limite; los viejos suben en las siguientes vueltas.
        "SELECT * FROM Pedido WHERE pendienteSubir = 1 " +
            "ORDER BY creadoEn DESC LIMIT 500"
    )
    suspend fun pendientesSubir(): List<Pedido>

    @Query(
        "SELECT * FROM PedidoLinea WHERE pendienteSubir = 1 " +
            "ORDER BY pedidoId, id LIMIT 2000"
    )
    suspend fun lineasPendientesSubir(): List<PedidoLinea>

    @Query("SELECT * FROM PedidoLinea WHERE pedidoId = :pedidoId")
    suspend fun lineasDePedido(pedidoId: Long): List<PedidoLinea>

    @Insert
    suspend fun insertarLinea(linea: PedidoLinea): Long

    @Update
    suspend fun actualizar(pedido: Pedido)

    @Query("DELETE FROM PedidoLinea WHERE pedidoId = :pedidoId")
    suspend fun borrarLineasDe(pedidoId: Long)

    // Marca subido solo si nadie lo edito mientras subia.
    @Query(
        "UPDATE Pedido SET pendienteSubir = 0, uuid = :uuid, " +
            "errorSync = '', " +
            "origenTablet = :origen, actualizadoEn = :actualizadoEnNuevo " +
            "WHERE id = :id AND actualizadoEn = :actualizadoEnAnterior"
    )
    suspend fun marcarSubido(
        id: Long, uuid: String, origen: String,
        actualizadoEnNuevo: Long, actualizadoEnAnterior: Long
    )

    @Query(
        "UPDATE Pedido SET uuid = :uuid, origenTablet = :origen " +
            "WHERE id = :id"
    )
    suspend fun fijarUuid(id: Long, uuid: String, origen: String)

    // Error de subida de un solo pedido: queda pendiente y
    // visible en su tarjeta; no bloquea a ningun otro.
    @Query(
        "UPDATE Pedido SET errorSync = :error WHERE id = :id"
    )
    suspend fun marcarErrorSync(id: Long, error: String)

    @Query(
        "UPDATE PedidoLinea SET pendienteSubir = 1 " +
            "WHERE id = :id"
    )
    suspend fun marcarLineaPendiente(id: Long)

    @Query(
        "UPDATE PedidoLinea SET pendienteSubir = 0, uuid = :uuid, " +
            "actualizadoEn = :actualizadoEnNuevo " +
            "WHERE id = :id AND actualizadoEn = :actualizadoEnAnterior"
    )
    suspend fun marcarLineaSubida(
        id: Long, uuid: String,
        actualizadoEnNuevo: Long, actualizadoEnAnterior: Long
    )
}

// Eventos Muse (v20): medicion para automejora, sin datos
// personales. Suben/bajan como agregado (upsert por uuid).
@Dao
interface EventoMuseDao {
    @Insert
    suspend fun insertar(evento: EventoMuse): Long

    @Query(
        "SELECT * FROM EventoMuse WHERE fechaDia >= :desdeDia " +
            "ORDER BY fechaHora"
    )
    fun desdeDia(desdeDia: String): Flow<List<EventoMuse>>

    @Query("SELECT * FROM EventoMuse WHERE uuid = :uuid LIMIT 1")
    suspend fun porUuid(uuid: String): EventoMuse?

    // Ultimo evento local de un tipo (para no repetir el
    // aviso de error de sync cada reintento).
    @Query(
        "SELECT MAX(fechaHora) FROM EventoMuse " +
            "WHERE tipo = :tipo AND remoto = 0"
    )
    suspend fun ultimoLocal(tipo: String): Long?

    @Query(
        "SELECT * FROM EventoMuse WHERE pendienteSubir = 1 " +
            "ORDER BY fechaHora LIMIT 500"
    )
    suspend fun pendientesSubir(): List<EventoMuse>

    @Query("SELECT COUNT(*) FROM EventoMuse WHERE pendienteSubir = 1")
    suspend fun contarPendientesSubir(): Int

    @Query(
        "UPDATE EventoMuse SET pendienteSubir = 0, " +
            "uuid = :uuid, origenTablet = :origen, " +
            "actualizadoEn = :actualizadoEnNuevo " +
            "WHERE id = :id AND actualizadoEn = :actualizadoEnAnterior"
    )
    suspend fun marcarSubido(
        id: Long, uuid: String, origen: String,
        actualizadoEnNuevo: Long, actualizadoEnAnterior: Long
    )
}

// Actividades (v21): checklist por empleado + encuesta.
// La pantalla filtra en memoria (hoy/empleado/pendientes);
// aqui solo rangos cortos para no cargar historial entero.
@Dao
interface TareaActividadDao {
    @Insert
    suspend fun insertar(tarea: TareaActividad): Long

    @Update
    suspend fun actualizar(tarea: TareaActividad)

    @Query(
        "SELECT * FROM TareaActividad WHERE activo = 1 " +
            "AND fechaDia >= :desdeDia AND fechaDia <= :hastaDia " +
            "ORDER BY fechaDia, horaBloque, asignadoNombre, titulo"
    )
    fun entreDias(
        desdeDia: String, hastaDia: String
    ): Flow<List<TareaActividad>>

    @Query("SELECT * FROM TareaActividad WHERE uuid = :uuid LIMIT 1")
    suspend fun porUuid(uuid: String): TareaActividad?

    @Query(
        "SELECT * FROM TareaActividad WHERE pendienteSubir = 1 " +
            "ORDER BY actualizadoEn LIMIT 500"
    )
    suspend fun pendientesSubir(): List<TareaActividad>

    @Query(
        "SELECT COUNT(*) FROM TareaActividad " +
            "WHERE pendienteSubir = 1"
    )
    suspend fun contarPendientesSubir(): Int

    @Query(
        "UPDATE TareaActividad SET pendienteSubir = 0, " +
            "uuid = :uuid, origenTablet = :origen, " +
            "actualizadoEn = :actualizadoEnNuevo " +
            "WHERE id = :id AND actualizadoEn = :actualizadoEnAnterior"
    )
    suspend fun marcarSubida(
        id: Long, uuid: String, origen: String,
        actualizadoEnNuevo: Long, actualizadoEnAnterior: Long
    )
}

@Dao
interface EncuestaAptitudDao {
    @Insert
    suspend fun insertar(encuesta: EncuestaAptitud): Long

    @Update
    suspend fun actualizar(encuesta: EncuestaAptitud)

    @Query("SELECT * FROM EncuestaAptitud ORDER BY nombre")
    fun todas(): Flow<List<EncuestaAptitud>>

    @Query(
        "SELECT * FROM EncuestaAptitud WHERE usuario = :usuario " +
            "LIMIT 1"
    )
    suspend fun porUsuario(usuario: String): EncuestaAptitud?

    @Query("SELECT * FROM EncuestaAptitud WHERE uuid = :uuid LIMIT 1")
    suspend fun porUuid(uuid: String): EncuestaAptitud?

    @Query(
        "SELECT * FROM EncuestaAptitud WHERE pendienteSubir = 1 " +
            "ORDER BY actualizadoEn LIMIT 200"
    )
    suspend fun pendientesSubir(): List<EncuestaAptitud>

    @Query(
        "UPDATE EncuestaAptitud SET pendienteSubir = 0, " +
            "uuid = :uuid, origenTablet = :origen, " +
            "actualizadoEn = :actualizadoEnNuevo " +
            "WHERE id = :id AND actualizadoEn = :actualizadoEnAnterior"
    )
    suspend fun marcarSubida(
        id: Long, uuid: String, origen: String,
        actualizadoEnNuevo: Long, actualizadoEnAnterior: Long
    )
}
