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
        CategoriaProducto::class
    ],
    version = 3,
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

    companion object {
        @Volatile
        private var instancia: AppDatabase? = null

        fun obtener(contexto: Context): AppDatabase =
            instancia ?: synchronized(this) {
                instancia ?: Room.databaseBuilder(
                    contexto.applicationContext,
                    AppDatabase::class.java,
                    "garza-erp.db"
                ).addMigrations(MIGRACION_1_2, MIGRACION_2_3)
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
