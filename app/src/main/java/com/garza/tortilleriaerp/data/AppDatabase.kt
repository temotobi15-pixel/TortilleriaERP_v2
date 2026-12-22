package com.garza.tortilleriaerp.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        Usuario::class,
        Producto::class,
        Ticket::class,
        TicketDetalle::class,
        PagoTicket::class,
        Devolucion::class,
        MovimientoCaja::class,
        Produccion::class,
        Configuracion::class,
        CierreDia::class,
        CategoriaProducto::class,
        Pedido::class,
        PedidoLinea::class,
        PermisoRol::class,
        EventoMuse::class,
        TareaActividad::class,
        EncuestaAptitud::class
    ],
    version = 22,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun usuarioDao(): UsuarioDao
    abstract fun productoDao(): ProductoDao
    abstract fun ticketDao(): TicketDao
    abstract fun ticketDetalleDao(): TicketDetalleDao
    abstract fun pagoTicketDao(): PagoTicketDao
    abstract fun devolucionDao(): DevolucionDao
    abstract fun movimientoCajaDao(): MovimientoCajaDao
    abstract fun configuracionDao(): ConfiguracionDao
    abstract fun cierreDiaDao(): CierreDiaDao
    abstract fun categoriaDao(): CategoriaDao
    abstract fun pedidoDao(): PedidoDao
    abstract fun permisoRolDao(): PermisoRolDao
    abstract fun eventoMuseDao(): EventoMuseDao
    abstract fun tareaActividadDao(): TareaActividadDao
    abstract fun encuestaAptitudDao(): EncuestaAptitudDao

    companion object {
        @Volatile
        private var instancia: AppDatabase? = null

        fun obtener(contexto: Context): AppDatabase =
            instancia ?: synchronized(this) {
                instancia ?: Room.databaseBuilder(
                    contexto.applicationContext,
                    AppDatabase::class.java,
                    "garza-erp.db"
                ).addMigrations(
                    MIGRACION_1_2, MIGRACION_2_3,
                    MIGRACION_3_4, MIGRACION_4_5, MIGRACION_5_6,
                    MIGRACION_6_7, MIGRACION_7_8, MIGRACION_8_9,
                    MIGRACION_9_10, MIGRACION_10_11, MIGRACION_11_12,
                    MIGRACION_12_13, MIGRACION_13_14, MIGRACION_14_15,
                    MIGRACION_15_16, MIGRACION_16_17,
                    MIGRACION_17_18, MIGRACION_18_19,
                    MIGRACION_19_20, MIGRACION_20_21,
                    MIGRACION_21_22
                )
                    .build().also { instancia = it }
            }
    }
}

// Migración 1 -> 2 (arreglo 7): solo crea la tabla de categorías
// nuevas. No toca ninguna tabla ni dato existente, así que el APK
// se instala encima sin perder productos, tickets ni ventas.
val MIGRACION_1_2 = object : androidx.room.migration.Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `CategoriaProducto` " +
                "(`nombre` TEXT NOT NULL, PRIMARY KEY(`nombre`))"
        )
    }
}

// Migración 2 -> 3 (arreglo 8): agrega la columna color a
// CategoriaProducto con default GRIS. No toca ningún dato;
// el APK se instala encima sin perder nada.
val MIGRACION_2_3 = object : androidx.room.migration.Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `CategoriaProducto` ADD COLUMN " +
                "`color` TEXT NOT NULL DEFAULT 'GRIS'"
        )
    }
}

// Migración 3 -> 4 (sync fase 1): columnas uuid/actualizadoEn en
// Producto y CategoriaProducto, activo en CategoriaProducto y
// datos de Supabase en Configuracion. Solo agrega columnas con
// default; no toca ningún dato, el APK se instala encima.
val MIGRACION_3_4 = object : androidx.room.migration.Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `Producto` ADD COLUMN " +
                "`uuid` TEXT NOT NULL DEFAULT ''"
        )
        db.execSQL(
            "ALTER TABLE `Producto` ADD COLUMN " +
                "`actualizadoEn` INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE `CategoriaProducto` ADD COLUMN " +
                "`uuid` TEXT NOT NULL DEFAULT ''"
        )
        db.execSQL(
            "ALTER TABLE `CategoriaProducto` ADD COLUMN " +
                "`actualizadoEn` INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE `CategoriaProducto` ADD COLUMN " +
                "`activo` INTEGER NOT NULL DEFAULT 1"
        )
        db.execSQL(
            "ALTER TABLE `Configuracion` ADD COLUMN " +
                "`supabaseUrl` TEXT NOT NULL DEFAULT " +
                "'https://hihjodefjekrvbwgamkc.supabase.co'"
        )
        db.execSQL(
            "ALTER TABLE `Configuracion` ADD COLUMN " +
                "`supabaseAnonKey` TEXT NOT NULL DEFAULT ''"
        )
        db.execSQL(
            "ALTER TABLE `Configuracion` ADD COLUMN " +
                "`esTabletAdmin` INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE `Configuracion` ADD COLUMN " +
                "`ultimaSincronizacion` INTEGER NOT NULL DEFAULT 0"
        )
    }
}

// Migración 4 -> 5 (sync fase 2a, paso S6): columnas de subida
// en ventas/caja/cierre y nombre de caja en Configuracion.
// Solo agrega columnas con default; no toca ningún dato y el
// APK se instala encima. pendienteSubir nace en 1: el historial
// ya guardado sube una vez a la nube en la primera sync.
val MIGRACION_4_5 = object : androidx.room.migration.Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        for (tabla in listOf(
            "Ticket", "TicketDetalle", "PagoTicket",
            "Devolucion", "MovimientoCaja", "CierreDia"
        )) {
            db.execSQL(
                "ALTER TABLE `$tabla` ADD COLUMN " +
                    "`uuid` TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE `$tabla` ADD COLUMN " +
                    "`actualizadoEn` INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE `$tabla` ADD COLUMN " +
                    "`pendienteSubir` INTEGER NOT NULL DEFAULT 1"
            )
            db.execSQL(
                "ALTER TABLE `$tabla` ADD COLUMN " +
                    "`origenTablet` TEXT NOT NULL DEFAULT ''"
            )
        }
        db.execSQL(
            "ALTER TABLE `Configuracion` ADD COLUMN " +
                "`nombreCaja` TEXT NOT NULL DEFAULT ''"
        )
    }
}

// Migración 5 -> 6 (imagen de producto por URL): solo agrega
// la columna imagenUrl a Producto. No toca ningún dato; el APK
// se instala encima sin perder productos, tickets ni ventas.
// La imagen en sí no vive en la base: se descarga de la URL y
// se guarda en caché (ver ui/ImagenProducto.kt).
val MIGRACION_5_6 = object : androidx.room.migration.Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `Producto` ADD COLUMN " +
                "`imagenUrl` TEXT"
        )
    }
}

// Migración 6 -> 7 (Lo más frecuente): frecuente y
// frecuenteOrden en Producto y frecuentesPrecargados en
// Configuracion. Solo agrega columnas con default; no toca
// ningún dato y el APK se instala encima sin perder nada.
val MIGRACION_6_7 = object : androidx.room.migration.Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `Producto` ADD COLUMN " +
                "`frecuente` INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE `Producto` ADD COLUMN " +
                "`frecuenteOrden` INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE `Configuracion` ADD COLUMN " +
                "`frecuentesPrecargados` INTEGER NOT NULL DEFAULT 0"
        )
    }
}

// Migración 7 -> 8 (tickets guardados compartidos): remoto en
// Ticket y PagoTicket. Un ticket POR_COBRAR guardado en otra
// tablet baja de Supabase y se ve/cobra en todas; sus pagos
// remotos no entran a la caja de esta tablet. Solo agrega
// columnas con default; no toca ningún dato.
val MIGRACION_7_8 = object : androidx.room.migration.Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `Ticket` ADD COLUMN " +
                "`remoto` INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE `PagoTicket` ADD COLUMN " +
                "`remoto` INTEGER NOT NULL DEFAULT 0"
        )
    }
}

// Migración 8 -> 9 (compilación fin de día 19 dic): con cuánto
// pagaron y cambio en Ticket. Solo agrega columnas con default.
val MIGRACION_8_9 = object : androidx.room.migration.Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `Ticket` ADD COLUMN " +
                "`recibidoCentavos` INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE `Ticket` ADD COLUMN " +
                "`cambioCentavos` INTEGER NOT NULL DEFAULT 0"
        )
    }
}

// Migración 9 -> 10 (tiempos de venta): solo agrega columnas
// con default 0. No toca datos existentes.
val MIGRACION_9_10 = object : androidx.room.migration.Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `Ticket` ADD COLUMN " +
                "`duracionVentaSeg` INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE `Ticket` ADD COLUMN " +
                "`duracionCobroSeg` INTEGER NOT NULL DEFAULT 0"
        )
    }
}

// Migracion 10 -> 11 (Pedidos): crea Pedido y PedidoLinea.
// Solo tablas nuevas; no toca ningun dato existente.
val MIGRACION_10_11 = object : androidx.room.migration.Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `Pedido` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`cliente` TEXT NOT NULL, `telefono` TEXT NOT NULL, " +
                "`fechaRecogida` TEXT NOT NULL, " +
                "`horaRecogida` TEXT NOT NULL, " +
                "`estado` TEXT NOT NULL, " +
                "`totalCentavos` INTEGER NOT NULL, " +
                "`nota` TEXT NOT NULL, " +
                "`creadoPorNombre` TEXT NOT NULL, " +
                "`creadoEn` INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_Pedido_fechaRecogida_estado` " +
                "ON `Pedido` (`fechaRecogida`, `estado`)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `PedidoLinea` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`pedidoId` INTEGER NOT NULL, " +
                "`nombreProducto` TEXT NOT NULL, " +
                "`cantidad` REAL NOT NULL, `unidad` TEXT NOT NULL, " +
                "`precioUnitarioCentavos` INTEGER NOT NULL, " +
                "`subtotalCentavos` INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_PedidoLinea_pedidoId` " +
                "ON `PedidoLinea` (`pedidoId`)"
        )
    }
}

// Migracion 11 -> 12 (estilo de frecuentes): solo agrega la
// columna de preferencia por tablet, con default FONDO (A).
val MIGRACION_11_12 = object : androidx.room.migration.Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `Configuracion` ADD COLUMN " +
                "`estiloFrecuentes` TEXT NOT NULL DEFAULT 'FONDO'"
        )
    }
}

// Migracion 12 -> 13 (sync de Pedidos entre tablets y futuro
// tablero TV): uuid/actualizadoEn/pendienteSubir/origenTablet
// en Pedido y uuid/actualizadoEn/pendienteSubir en PedidoLinea.
// Solo agrega columnas con default; pendienteSubir nace en 1
// para que los pedidos ya anotados suban una vez a la nube.
val MIGRACION_12_13 = object : androidx.room.migration.Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        for (columna in listOf(
            "`uuid` TEXT NOT NULL DEFAULT ''",
            "`actualizadoEn` INTEGER NOT NULL DEFAULT 0",
            "`pendienteSubir` INTEGER NOT NULL DEFAULT 1",
            "`origenTablet` TEXT NOT NULL DEFAULT ''"
        )) {
            db.execSQL("ALTER TABLE `Pedido` ADD COLUMN $columna")
        }
        for (columna in listOf(
            "`uuid` TEXT NOT NULL DEFAULT ''",
            "`actualizadoEn` INTEGER NOT NULL DEFAULT 0",
            "`pendienteSubir` INTEGER NOT NULL DEFAULT 1"
        )) {
            db.execSQL("ALTER TABLE `PedidoLinea` ADD COLUMN $columna")
        }
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_Pedido_uuid` " +
                "ON `Pedido` (`uuid`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_PedidoLinea_uuid` " +
                "ON `PedidoLinea` (`uuid`)"
        )
    }
}

// Migracion 13 -> 14 (compilacion de Pedidos 2026-12-20):
// enlace pedido<->ticket guardado (Pedido.ticketUuid,
// Ticket.pedidoUuid) y producto de cada linea de pedido.
// Solo agrega columnas con default; no toca datos.
val MIGRACION_13_14 = object : androidx.room.migration.Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `Pedido` ADD COLUMN " +
                "`ticketUuid` TEXT NOT NULL DEFAULT ''"
        )
        db.execSQL(
            "ALTER TABLE `Ticket` ADD COLUMN " +
                "`pedidoUuid` TEXT NOT NULL DEFAULT ''"
        )
        db.execSQL(
            "ALTER TABLE `PedidoLinea` ADD COLUMN " +
                "`productoId` INTEGER NOT NULL DEFAULT 0"
        )
    }
}

// Migracion 14 -> 15 (compilacion 2, 2026-12-20): lineas
// "por pesar" en TicketDetalle/PedidoLinea y tabla
// PermisoRol. Solo agrega columnas con default y una tabla
// nueva; no toca datos.
val MIGRACION_14_15 = object : androidx.room.migration.Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        for (tabla in listOf("TicketDetalle", "PedidoLinea")) {
            db.execSQL(
                "ALTER TABLE `$tabla` ADD COLUMN " +
                    "`porPesar` INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE `$tabla` ADD COLUMN " +
                    "`unidadVenta` TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE `$tabla` ADD COLUMN " +
                    "`cantidadPedida` REAL NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE `$tabla` ADD COLUMN " +
                    "`unidadPedida` TEXT NOT NULL DEFAULT ''"
            )
        }
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `PermisoRol` (" +
                "`rol` TEXT NOT NULL, `seccion` TEXT NOT NULL, " +
                "`permitido` INTEGER NOT NULL, " +
                "PRIMARY KEY(`rol`, `seccion`))"
        )
    }
}

// Migracion 15 -> 16 (compilacion 5, 2026-12-20): limite de
// capacidad de pedidos en kg/hora en Configuracion, con
// default 20. Solo agrega una columna con default; no toca
// datos y el APK se instala encima.
val MIGRACION_15_16 = object : androidx.room.migration.Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `Configuracion` ADD COLUMN " +
                "`capacidadPedidosKgHora` REAL NOT NULL DEFAULT 20"
        )
    }
}

// Migracion 16 -> 17 (usuarios globales, 2026-12-21): Usuario
// y PermisoRol ganan actualizadoEn + pendienteSubir para
// sincronizarse entre aparatos (el cambio mas reciente gana).
// Solo agrega columnas con default; los usuarios existentes
// quedan pendientes de subir una vez y el Admin semilla sin
// tocar (actualizadoEn 0, pendiente 1 por default de columna:
// la primera sincronizacion lo reconcilia por nombre de
// usuario contra la nube, sin duplicar). No toca datos.
val MIGRACION_16_17 = object : androidx.room.migration.Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        for (tabla in listOf("Usuario", "PermisoRol")) {
            db.execSQL(
                "ALTER TABLE `$tabla` ADD COLUMN " +
                    "`actualizadoEn` INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE `$tabla` ADD COLUMN " +
                    "`pendienteSubir` INTEGER NOT NULL DEFAULT 1"
            )
        }
    }
}

// Migracion 17 -> 18 (compilacion 6, 2026-12-21): reparto
// de pedidos + avisos locales. Usuario gana enTurnoFecha,
// Pedido gana asignadoUsuario/asignadoNombre y
// Configuracion gana avisosPedidos/avisosUsuario (local).
// Solo agrega columnas con default; no toca datos y el
// APK se instala encima.
val MIGRACION_17_18 = object : androidx.room.migration.Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `Usuario` ADD COLUMN " +
                "`enTurnoFecha` TEXT NOT NULL DEFAULT ''"
        )
        db.execSQL(
            "ALTER TABLE `Pedido` ADD COLUMN " +
                "`asignadoUsuario` TEXT NOT NULL DEFAULT ''"
        )
        db.execSQL(
            "ALTER TABLE `Pedido` ADD COLUMN " +
                "`asignadoNombre` TEXT NOT NULL DEFAULT ''"
        )
        db.execSQL(
            "ALTER TABLE `Configuracion` ADD COLUMN " +
                "`avisosPedidos` INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE `Configuracion` ADD COLUMN " +
                "`avisosUsuario` TEXT NOT NULL DEFAULT ''"
        )
    }
}

// Migracion 18 -> 19 (compilacion 7): errorSync local en Pedido
// para mostrar en su tarjeta por que no subio (ej. fecha
// invalida). Solo agrega una columna con default; ningun dato
// se toca y el pedido atorado se conserva tal cual.
val MIGRACION_18_19 = object : androidx.room.migration.Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `Pedido` ADD COLUMN " +
                "`errorSync` TEXT NOT NULL DEFAULT ''"
        )
    }
}

// Migracion 19 -> 20 (compilacion 11): Administracion global
// por caja + pantalla Muse con datos medidos. Configuracion,
// Ticket y PagoTicket ganan cajaUuid (identidad estable de la
// caja; nombreCaja sigue editable) y nace EventoMuse
// (medicion sin datos personales). Solo agrega; no toca datos.
val MIGRACION_19_20 = object : androidx.room.migration.Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        for (tabla in listOf("Configuracion", "Ticket", "PagoTicket")) {
            db.execSQL(
                "ALTER TABLE `$tabla` ADD COLUMN " +
                    "`cajaUuid` TEXT NOT NULL DEFAULT ''"
            )
        }
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `EventoMuse` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`tipo` TEXT NOT NULL, " +
                "`fechaHora` INTEGER NOT NULL, " +
                "`fechaDia` TEXT NOT NULL, " +
                "`detalle` TEXT NOT NULL DEFAULT '', " +
                "`valorCentavos` INTEGER NOT NULL DEFAULT 0, " +
                "`cantidad` INTEGER NOT NULL DEFAULT 1, " +
                "`usuarioNombre` TEXT NOT NULL DEFAULT '', " +
                "`uuid` TEXT NOT NULL DEFAULT '', " +
                "`actualizadoEn` INTEGER NOT NULL DEFAULT 0, " +
                "`pendienteSubir` INTEGER NOT NULL DEFAULT 1, " +
                "`origenTablet` TEXT NOT NULL DEFAULT '', " +
                "`cajaUuid` TEXT NOT NULL DEFAULT '', " +
                "`remoto` INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS " +
                "`index_EventoMuse_uuid` ON `EventoMuse` (`uuid`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS " +
                "`index_EventoMuse_fechaDia_tipo` " +
                "ON `EventoMuse` (`fechaDia`, `tipo`)"
        )
    }
}

// Migracion 20 -> 21 (compilacion 12): Actividades.
// Solo crea TareaActividad y EncuestaAptitud; no toca
// ninguna tabla ni dato existente.
val MIGRACION_20_21 = object : androidx.room.migration.Migration(20, 21) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `TareaActividad` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`titulo` TEXT NOT NULL, " +
                "`detalle` TEXT NOT NULL DEFAULT '', " +
                "`fechaDia` TEXT NOT NULL, " +
                "`horaBloque` TEXT NOT NULL DEFAULT '', " +
                "`asignadoUsuario` TEXT NOT NULL, " +
                "`asignadoNombre` TEXT NOT NULL DEFAULT '', " +
                "`creadoPorNombre` TEXT NOT NULL DEFAULT '', " +
                "`estado` TEXT NOT NULL DEFAULT 'PENDIENTE', " +
                "`marcadaEn` INTEGER NOT NULL DEFAULT 0, " +
                "`serieUuid` TEXT NOT NULL DEFAULT '', " +
                "`activo` INTEGER NOT NULL DEFAULT 1, " +
                "`uuid` TEXT NOT NULL DEFAULT '', " +
                "`actualizadoEn` INTEGER NOT NULL DEFAULT 0, " +
                "`pendienteSubir` INTEGER NOT NULL DEFAULT 1, " +
                "`origenTablet` TEXT NOT NULL DEFAULT '')"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS " +
                "`index_TareaActividad_uuid` " +
                "ON `TareaActividad` (`uuid`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS " +
                "`index_TareaActividad_fechaDia_asignadoUsuario` " +
                "ON `TareaActividad` (`fechaDia`, `asignadoUsuario`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS " +
                "`index_TareaActividad_serieUuid` " +
                "ON `TareaActividad` (`serieUuid`)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `EncuestaAptitud` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`usuario` TEXT NOT NULL, " +
                "`nombre` TEXT NOT NULL DEFAULT '', " +
                "`atender` INTEGER NOT NULL DEFAULT 3, " +
                "`cobrar` INTEGER NOT NULL DEFAULT 3, " +
                "`pedidos` INTEGER NOT NULL DEFAULT 3, " +
                "`entregar` INTEGER NOT NULL DEFAULT 3, " +
                "`despachar` INTEGER NOT NULL DEFAULT 3, " +
                "`presion` INTEGER NOT NULL DEFAULT 3, " +
                "`limpieza` INTEGER NOT NULL DEFAULT 3, " +
                "`pozole` INTEGER NOT NULL DEFAULT 3, " +
                "`nota` TEXT NOT NULL DEFAULT '', " +
                "`respondidaEn` INTEGER NOT NULL DEFAULT 0, " +
                "`uuid` TEXT NOT NULL DEFAULT '', " +
                "`actualizadoEn` INTEGER NOT NULL DEFAULT 0, " +
                "`pendienteSubir` INTEGER NOT NULL DEFAULT 1, " +
                "`origenTablet` TEXT NOT NULL DEFAULT '')"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS " +
                "`index_EncuestaAptitud_uuid` " +
                "ON `EncuestaAptitud` (`uuid`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS " +
                "`index_EncuestaAptitud_usuario` " +
                "ON `EncuestaAptitud` (`usuario`)"
        )
    }
}

// Migracion 21 -> 22 (compilacion 14): momento explicito
// de la tarea (todo el dia / hora / final del turno).
// Solo agrega la columna; las tareas con hora quedan HORA.
val MIGRACION_21_22 = object : androidx.room.migration.Migration(21, 22) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `TareaActividad` ADD COLUMN " +
                "`momento` TEXT NOT NULL DEFAULT 'HORA'"
        )
    }
}
