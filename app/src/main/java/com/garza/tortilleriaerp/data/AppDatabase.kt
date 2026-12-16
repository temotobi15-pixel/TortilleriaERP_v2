package com.garza.tortilleriaerp.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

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
        CierreDia::class
    ],
    version = 1,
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

    companion object {
        @Volatile
        private var instancia: AppDatabase? = null

        fun obtener(contexto: Context): AppDatabase =
            instancia ?: synchronized(this) {
                instancia ?: Room.databaseBuilder(
                    contexto.applicationContext,
                    AppDatabase::class.java,
                    "garza-erp.db"
                ).build().also { instancia = it }
            }
    }
}
