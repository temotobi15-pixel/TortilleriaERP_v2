package com.garza.tortilleriaerp.data

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.garza.tortilleriaerp.MainActivity
import com.garza.tortilleriaerp.util.horaAmPm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/*
 * Avisos locales de pedidos proximos (compilacion 6,
 * fase 1 sin cuentas nuevas).
 *
 * El celular avisa de los pedidos que YA conoce (ya
 * sincronizaron a ese aparato), aunque la app este
 * cerrada o la pantalla apagada: alarma local a la hora
 * de recogida menos 15 minutos, y aviso inmediato si al
 * sincronizar/asignar ya faltan <=15 min o ya vencio.
 *
 * Limite honesto: un pedido nuevo creado en otra tablet
 * NO llega a un celular con la app cerrada (nada despierta
 * la app sin push). Si el despachador abre la app o la
 * deja en Pedidos, sincroniza en <=45 s y ahi si avisa.
 * Push real (FCM) queda para despues del 24.
 * Forzar detencion cancela alarmas hasta reabrir la app
 * (regla de Android); cerrar desde recientes las conserva.
 *
 * A quien: solo al responsable asignado. Sin responsable
 * avisa a quien tenga el interruptor encendido con rol
 * MOSTRADOR/REPARTIDOR/ADMIN, como respaldo. Nunca de
 * pedidos de otros. Un solo aviso por pedido: clave
 * persistente uuid|fechaHora|asignado ya avisada; si
 * cambia la hora o el responsable, la clave cambia y el
 * aviso nuevo si sale (y el viejo se cancela).
 */
object NotificacionesPedidos {

    private const val CANAL = "pedidos_proximos"
    private const val PREFS = "avisos_pedidos"
    private const val EXTRA_UUID = "pedido_uuid"
    private const val MINUTOS_ANTES = 15L

    @Volatile
    private var contextoApp: Context? = null
    private val alcance =
        CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun iniciar(contexto: Context) {
        contextoApp = contexto.applicationContext
        crearCanal(contexto.applicationContext)
    }

    private fun crearCanal(contexto: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val canal = NotificationChannel(
            CANAL,
            "Pedidos próximos",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description =
                "Aviso 15 minutos antes de la recogida"
            enableVibration(true)
        }
        contexto.getSystemService(NotificationManager::class.java)
            ?.createNotificationChannel(canal)
    }

    // Android 14+ con target 34: la alarma exacta ya no
    // viene dada; sin ella se usa inexacta (puede
    // atrasarse minutos en reposo) y Pedidos ofrece el
    // ajuste de un toque. No se usa USE_EXACT_ALARM.
    fun puedeAlarmaExacta(contexto: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true
        }
        val alarmas = contexto.getSystemService(
            AlarmManager::class.java
        ) ?: return false
        return alarmas.canScheduleExactAlarms()
    }

    fun abrirAjusteAlarmaExacta(contexto: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        try {
            contexto.startActivity(
                Intent(
                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:${contexto.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            // Sin pantalla de ajuste: queda la inexacta.
        }
    }

    private fun claveDe(pedido: Pedido): String =
        pedido.uuid + "|" + pedido.fechaRecogida + " " +
            pedido.horaRecogida + "|" + pedido.asignadoUsuario

    private fun recogidaDe(pedido: Pedido): LocalDateTime {
        val fecha = try {
            LocalDate.parse(pedido.fechaRecogida)
        } catch (e: Exception) {
            LocalDate.now()
        }
        val partes = pedido.horaRecogida.split(":")
        val hora = LocalTime.of(
            (partes.getOrNull(0)?.toIntOrNull() ?: 12)
                .coerceIn(0, 23),
            (partes.getOrNull(1)?.toIntOrNull() ?: 0)
                .coerceIn(0, 59)
        )
        return LocalDateTime.of(fecha, hora)
    }

    private fun intentAviso(
        contexto: Context, uuid: String
    ): PendingIntent {
        val intent = Intent(
            contexto, AvisoPedidoReceiver::class.java
        ).putExtra(EXTRA_UUID, uuid)
        return PendingIntent.getBroadcast(
            contexto,
            uuid.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun cancelar(contexto: Context, uuid: String) {
        try {
            contexto.getSystemService(AlarmManager::class.java)
                ?.cancel(intentAviso(contexto, uuid))
        } catch (e: Exception) {
            // Nada que cancelar.
        }
        NotificationManagerCompat.from(contexto)
            .cancel(uuid.hashCode())
    }

    /*
     * Recalcula todo desde Room: programa la alarma de
     * cada pedido PENDIENTE mio (o sin responsable),
     * avisa de inmediato los que ya entraron a 15 min o
     * vencieron y los recien asignados proximos (<=120
     * min), y cancela alarma+notificacion de los que ya
     * no aplican (listo/entregado/cancelado/reasignado).
     * Idempotente: sincronizar 20 veces no duplica.
     */
    fun reprogramar(db: AppDatabase) {
        val contexto = contextoApp ?: return
        alcance.launch {
            try {
                reprogramarInterno(contexto, db)
            } catch (e: Exception) {
                // Un aviso que falla nunca atora la app.
            }
        }
    }

    private suspend fun reprogramarInterno(
        contexto: Context, db: AppDatabase
    ) {
        val prefs = contexto.getSharedPreferences(
            PREFS, Context.MODE_PRIVATE
        )
        val programados = prefs.getStringSet(
            "programados", emptySet()
        )?.toMutableSet() ?: mutableSetOf()
        val config = db.configuracionDao().obtener()
        val miUsuario = config?.avisosUsuario
            ?.trim()?.lowercase().orEmpty()
        if (config == null || !config.avisosPedidos ||
            miUsuario.isBlank()
        ) {
            programados.forEach { cancelar(contexto, it) }
            prefs.edit()
                .putStringSet("programados", emptySet<String>())
                .putStringSet("vistos", emptySet<String>())
                .putBoolean("inicializado", false)
                .apply()
            return
        }
        val yo = db.usuarioDao().porUsuario(miUsuario)
        if (yo == null || !yo.activo) {
            programados.forEach { cancelar(contexto, it) }
            prefs.edit()
                .putStringSet("programados", emptySet<String>())
                .apply()
            return
        }
        val respaldoSinResponsable =
            yo.rol == Rol.MOSTRADOR ||
                yo.rol == Rol.REPARTIDOR ||
                yo.rol == Rol.ADMIN
        val ahora = LocalDateTime.now()
        val aplicables = db.pedidoDao().activosAhora().filter {
            it.estado == EstadoPedido.PENDIENTE &&
                it.uuid.isNotBlank() &&
                (it.asignadoUsuario.lowercase() == miUsuario ||
                    (it.asignadoUsuario.isBlank() &&
                        respaldoSinResponsable))
        }
        val ya = prefs.getStringSet("ya", emptySet())
            ?.toMutableSet() ?: mutableSetOf()
        val vistos = prefs.getStringSet("vistos", emptySet())
            ?.toMutableSet() ?: mutableSetOf()
        val inicializado = prefs.getBoolean("inicializado", false)
        val alarmas = contexto.getSystemService(
            AlarmManager::class.java
        )
        val vigentes = mutableSetOf<String>()

        aplicables.forEach { pedido ->
            vigentes.add(pedido.uuid)
            val clave = claveDe(pedido)
            val minutos = pedido.minutosParaRecogida(ahora)
            val esNuevoParaMi = clave !in vistos
            vistos.add(clave)
            when {
                clave in ya -> {
                    // Ya se aviso esta version del pedido.
                }
                minutos <= MINUTOS_ANTES -> {
                    // Ya entro a 15 min o vencio: inmediato,
                    // salvo vencidos de hace mas de 12 h
                    // (esos ya los muestra el semaforo).
                    if (minutos >= -720) {
                        notificar(contexto, db, pedido, minutos)
                    }
                    ya.add(clave)
                    cancelarAlarma(contexto, pedido.uuid)
                }
                esNuevoParaMi && inicializado &&
                    minutos <= 120 -> {
                    // Recien asignado (o sin responsable)
                    // proximo: enterarse al momento, un
                    // solo aviso en total por pedido.
                    notificar(
                        contexto, db, pedido, minutos,
                        recienAsignado = true
                    )
                    ya.add(clave)
                    cancelarAlarma(contexto, pedido.uuid)
                }
                else -> {
                    val avisoEn = recogidaDe(pedido)
                        .minusMinutes(MINUTOS_ANTES)
                    val millis = avisoEn.atZone(
                        java.time.ZoneId.systemDefault()
                    ).toInstant().toEpochMilli()
                    val pendiente = intentAviso(
                        contexto, pedido.uuid
                    )
                    try {
                        if (puedeAlarmaExacta(contexto)) {
                            alarmas?.setExactAndAllowWhileIdle(
                                AlarmManager.RTC_WAKEUP,
                                millis, pendiente
                            )
                        } else {
                            alarmas?.setAndAllowWhileIdle(
                                AlarmManager.RTC_WAKEUP,
                                millis, pendiente
                            )
                        }
                    } catch (e: SecurityException) {
                        alarmas?.setAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP,
                            millis, pendiente
                        )
                    }
                }
            }
        }
        // Los que ya no aplican: cancelar alarma y aviso.
        (programados - vigentes).forEach { uuid ->
            cancelar(contexto, uuid)
        }
        // Podar claves viejas (fecha de hace >7 dias).
        val limite = LocalDate.now().minusDays(7).toString()
        fun podar(claves: MutableSet<String>) {
            claves.removeAll { clave ->
                val fecha = clave.split("|").getOrNull(1)
                    ?.substringBefore(" ").orEmpty()
                fecha.isNotBlank() && fecha < limite
            }
        }
        podar(ya)
        podar(vistos)
        prefs.edit()
            .putStringSet("programados", vigentes)
            .putStringSet("ya", ya)
            .putStringSet("vistos", vistos)
            .putBoolean("inicializado", true)
            .apply()
    }

    private fun cancelarAlarma(contexto: Context, uuid: String) {
        try {
            contexto.getSystemService(AlarmManager::class.java)
                ?.cancel(intentAviso(contexto, uuid))
        } catch (e: Exception) {
            // Nada que cancelar.
        }
    }

    // Disparo de la alarma: releer Room y solo notificar
    // si sigue PENDIENTE y sigue siendo mio.
    suspend fun alDisparar(contexto: Context, uuid: String) {
        iniciar(contexto)
        val db = AppDatabase.obtener(contexto)
        val config = db.configuracionDao().obtener() ?: return
        if (!config.avisosPedidos) return
        val miUsuario = config.avisosUsuario.trim().lowercase()
        if (miUsuario.isBlank()) return
        val pedido = db.pedidoDao().porUuid(uuid) ?: return
        if (pedido.estado != EstadoPedido.PENDIENTE) return
        val yo = db.usuarioDao().porUsuario(miUsuario) ?: return
        val mio = pedido.asignadoUsuario.lowercase() == miUsuario
        val respaldo = pedido.asignadoUsuario.isBlank() &&
            (yo.rol == Rol.MOSTRADOR ||
                yo.rol == Rol.REPARTIDOR ||
                yo.rol == Rol.ADMIN)
        if (!mio && !respaldo) return
        val prefs = contexto.getSharedPreferences(
            PREFS, Context.MODE_PRIVATE
        )
        val ya = prefs.getStringSet("ya", emptySet())
            ?.toMutableSet() ?: mutableSetOf()
        val clave = claveDe(pedido)
        if (clave in ya) return
        notificar(
            contexto, db, pedido,
            pedido.minutosParaRecogida()
        )
        ya.add(clave)
        prefs.edit().putStringSet("ya", ya).apply()
    }

    private suspend fun notificar(
        contexto: Context,
        db: AppDatabase,
        pedido: Pedido,
        minutos: Long,
        recienAsignado: Boolean = false
    ) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                contexto, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        crearCanal(contexto)
        val lineas = db.pedidoDao().lineasDePedido(pedido.id)
        val resumen = lineas.joinToString(", ") { linea ->
            val cantidad = if (linea.cantidad % 1.0 == 0.0) {
                linea.cantidad.toLong().toString()
            } else {
                String.format(
                    java.util.Locale.US, "%.3f", linea.cantidad
                ).trimEnd('0').trimEnd('.')
            }
            val unidad = when (linea.unidad) {
                Unidad.KG -> "kg"
                Unidad.PIEZA -> "pzas"
                Unidad.LITRO -> "litros"
                else -> linea.unidad.lowercase()
            }
            "$cantidad $unidad ${linea.nombreProducto}"
        }
        val cuando = when {
            minutos > 1 -> "faltan $minutos min"
            minutos == 1L -> "falta 1 min"
            minutos == 0L -> "¡ya es hora!"
            else -> "vencido hace ${-minutos} min"
        }
        val titulo = when {
            recienAsignado &&
                pedido.asignadoUsuario.isNotBlank() ->
                "Te asignaron un pedido ${horaAmPm(pedido.horaRecogida)}" +
                    " · ${pedido.cliente}"
            pedido.asignadoUsuario.isBlank() ->
                "Pedido sin responsable ${horaAmPm(pedido.horaRecogida)}" +
                    " · ${pedido.cliente}"
            else ->
                "Pedido ${horaAmPm(pedido.horaRecogida)} · ${pedido.cliente}"
        }
        val abrir = PendingIntent.getActivity(
            contexto,
            pedido.uuid.hashCode(),
            Intent(contexto, MainActivity::class.java)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                ),
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )
        val notificacion = NotificationCompat.Builder(
            contexto, CANAL
        )
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(titulo)
            .setContentText("$resumen · $cuando")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("$resumen · $cuando")
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(abrir)
            .build()
        NotificationManagerCompat.from(contexto)
            .notify(pedido.uuid.hashCode(), notificacion)
    }
}

// Alarma de un pedido (15 min antes de la recogida).
class AvisoPedidoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val uuid = intent.getStringExtra("pedido_uuid") ?: return
        val pendiente = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                NotificacionesPedidos.alDisparar(context, uuid)
            } catch (e: Exception) {
                // Nunca tronar por un aviso.
            } finally {
                pendiente.finish()
            }
        }
    }
}

// Reinicio del celular o actualizacion de la app:
// reprogramar los avisos desde Room.
class ArranqueAvisosReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        NotificacionesPedidos.iniciar(context)
        NotificacionesPedidos.reprogramar(
            AppDatabase.obtener(context)
        )
    }
}
