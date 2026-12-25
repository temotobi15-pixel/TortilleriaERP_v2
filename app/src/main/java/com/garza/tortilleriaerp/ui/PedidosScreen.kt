package com.garza.tortilleriaerp.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.EstadoPedido
import com.garza.tortilleriaerp.data.EstadoTicket
import com.garza.tortilleriaerp.data.FormaPago
import com.garza.tortilleriaerp.data.NotificacionesPedidos
import com.garza.tortilleriaerp.data.Rol
import com.garza.tortilleriaerp.data.TipoEventoMuse
import com.garza.tortilleriaerp.data.registrarEventoMuse
import com.garza.tortilleriaerp.data.Ticket
import com.garza.tortilleriaerp.data.asignarResponsable
import com.garza.tortilleriaerp.data.calcularReparto
import com.garza.tortilleriaerp.data.despachadoresEnTurno
import com.garza.tortilleriaerp.data.marcarEnTurno
import com.garza.tortilleriaerp.data.repartirPedidos
import com.garza.tortilleriaerp.data.saldoCentavos
import com.garza.tortilleriaerp.data.LineaPedidoEntrada
import com.garza.tortilleriaerp.data.Pedido
import com.garza.tortilleriaerp.data.PedidoLinea
import com.garza.tortilleriaerp.data.Producto
import com.garza.tortilleriaerp.data.Unidad
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.cambiarEstadoPedido
import com.garza.tortilleriaerp.data.cerrarPedidoEntregadoFueraAdmin
import com.garza.tortilleriaerp.data.guardarPedidoConTicket
import com.garza.tortilleriaerp.data.sincronizarCatalogo
import com.garza.tortilleriaerp.util.horaAmPm
import com.garza.tortilleriaerp.util.normalizarFechaPedido
import com.garza.tortilleriaerp.util.hoyFechaDia
import com.garza.tortilleriaerp.util.pesos
import com.garza.tortilleriaerp.util.textoAPesosCentavos
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Pedidos para recoger en mostrador (posadas), sincronizados
 * entre tablets y con el tablero TV via Supabase. Cada pedido
 * tiene su ticket guardado POR_COBRAR en Ventas, enlazado:
 * editar uno actualiza el otro y cobrar el ticket marca el
 * pedido Entregado. Nunca hay entrega a domicilio.
 */
private enum class VistaPedidos { HOY, MANANA, PROXIMOS, ENTREGADOS }

private enum class FiltroPedidos { TODOS, MIS, SIN_RESPONSABLE }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PedidosScreen(
    db: AppDatabase,
    usuario: Usuario,
    onVolver: () -> Unit,
    onImprimirAbono: ((folio: Long) -> Unit)? = null,
    onCompartirPedido: ((pedidoId: Long) -> Unit)? = null
) {
    val alcance = rememberCoroutineScope()
    val contexto = LocalContext.current
    val hoy = hoyFechaDia()
    val manana = LocalDate.parse(hoy).plusDays(1).toString()
    val ayer = LocalDate.parse(hoy).minusDays(1).toString()
    var vista by remember { mutableStateOf(VistaPedidos.HOY) }
    var creando by remember { mutableStateOf(false) }
    var editando by remember { mutableStateOf<Pedido?>(null) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var mostrarPreviaReparto by remember { mutableStateOf(false) }
    var folioAbonoImprimir by remember {
        mutableStateOf<Long?>(null)
    }
    // En celular de despachador arranca en Mis pedidos;
    // en tablet, en Todos.
    val esCelular =
        LocalConfiguration.current.smallestScreenWidthDp < 600
    var filtro by remember {
        mutableStateOf(
            if (esCelular &&
                (usuario.rol == Rol.MOSTRADOR ||
                    usuario.rol == Rol.REPARTIDOR)
            ) FiltroPedidos.MIS else FiltroPedidos.TODOS
        )
    }

    LaunchedEffect(Unit) {
        while (true) {
            sincronizarCatalogo(db)
            delay(45_000)
        }
    }
    val pedidos by db.pedidoDao().visibles(ayer)
        .collectAsState(initial = emptyList())
    val ids = pedidos.map { it.id }.ifEmpty { listOf(-1L) }
    val lineas by db.pedidoDao().lineasDe(ids)
        .collectAsState(initial = emptyList())
    val lineasPorPedido = lineas.groupBy { it.pedidoId }
    // Limite de capacidad kg/hora (Apariencia, solo Admin).
    val configuracion by db.configuracionDao().observar()
        .collectAsState(initial = null)
    val limiteKgHora =
        (configuracion?.capacidadPedidosKgHora ?: 20.0)
            .takeIf { it > 0 } ?: 20.0
    // Ticket enlazado de cada pedido (abonado/falta,
    // pagado por adelantado): tambien los ya cobrados.
    val ticketsPedidos by db.ticketDao().dePedidos()
        .collectAsState(initial = emptyList())
    val ticketPorUuid = ticketsPedidos
        .filter { it.uuid.isNotBlank() }
        .associateBy { it.uuid }
    // Canonico si hay duplicados del mismo pedido (23):
    // cobrado, luego por cobrar, eliminado al final; un
    // eliminado no tapa al ticket bueno.
    fun ticketDe(pedido: Pedido): Ticket? {
        val ligados = ticketsPedidos.filter {
            it.pedidoUuid.isNotBlank() &&
                it.pedidoUuid == pedido.uuid
        }
        return ligados.firstOrNull {
            it.uuid == pedido.ticketUuid &&
                it.estado != EstadoTicket.ELIMINADO
        } ?: ligados.firstOrNull {
            it.estado == EstadoTicket.COBRADO
        } ?: ligados.firstOrNull {
            it.estado == EstadoTicket.POR_COBRAR
        } ?: ticketPorUuid[pedido.ticketUuid]
            ?: ligados.firstOrNull()
    }
    val usuarios by db.usuarioDao().todos()
        .collectAsState(initial = emptyList())
    val yoFresco = usuarios.firstOrNull { it.id == usuario.id }
        ?: usuario
    val elegibles = despachadoresEnTurno(usuarios, hoy)
    val sinResponsableHoy = pedidos.count {
        it.estado == EstadoPedido.PENDIENTE &&
            it.fechaRecogida <= hoy &&
            it.asignadoUsuario.isBlank()
    }

    fun activo(p: Pedido) = p.estado == EstadoPedido.PENDIENTE ||
        p.estado == EstadoPedido.LISTO
    val visibles = when (vista) {
        // Hoy incluye los vencidos de dias anteriores que
        // siguen activos: no se pierden de vista.
        VistaPedidos.HOY -> pedidos.filter {
            it.fechaRecogida <= hoy && activo(it)
        }
        VistaPedidos.MANANA -> pedidos.filter {
            it.fechaRecogida == manana && activo(it)
        }
        VistaPedidos.PROXIMOS -> pedidos.filter {
            it.fechaRecogida > manana && activo(it)
        }
        VistaPedidos.ENTREGADOS -> pedidos.filter {
            it.estado == EstadoPedido.ENTREGADO ||
                it.estado == EstadoPedido.CANCELADO
        }.sortedWith(
            compareByDescending<Pedido> { it.fechaRecogida }
                .thenByDescending { it.horaRecogida }
        )
    }
    val visiblesFiltrados = when (filtro) {
        FiltroPedidos.TODOS -> visibles
        FiltroPedidos.MIS -> visibles.filter {
            it.asignadoUsuario.equals(
                usuario.usuario, ignoreCase = true
            )
        }
        FiltroPedidos.SIN_RESPONSABLE -> visibles.filter {
            it.asignadoUsuario.isBlank() &&
                it.estado == EstadoPedido.PENDIENTE
        }
    }
    val sinSubir = pedidos.count { it.pendienteSubir }
    // Resumen para producir del dia en vista (hoy/manana).
    val fechaResumen = when (vista) {
        VistaPedidos.HOY -> hoy
        VistaPedidos.MANANA -> manana
        else -> null
    }
    val activosResumen = if (fechaResumen == null) emptyList()
    else pedidos.filter { it.fechaRecogida == fechaResumen && activo(it) }
    // Para producir solo cuentan los Pendientes: un Listo
    // ya se hizo. El por cobrar de abajo si incluye listos.
    val resumen = activosResumen
        .filter { it.estado == EstadoPedido.PENDIENTE }
        .flatMap { lineasPorPedido[it.id].orEmpty() }
        .groupBy { it.nombreProducto to it.unidad }
        .mapValues { (_, ls) -> ls.sumOf { it.cantidad } }
        .entries.sortedByDescending { it.value }

    fun guardarAvisos(encendido: Boolean) {
        alcance.launch {
            val config = db.configuracionDao().obtener()
            if (config == null) {
                db.configuracionDao().insertar(
                    com.garza.tortilleriaerp.data.Configuracion(
                        avisosPedidos = encendido,
                        avisosUsuario = if (encendido)
                            usuario.usuario.lowercase() else ""
                    )
                )
            } else {
                db.configuracionDao().actualizar(
                    config.copy(
                        avisosPedidos = encendido,
                        avisosUsuario = if (encendido)
                            usuario.usuario.lowercase()
                        else config.avisosUsuario
                    )
                )
            }
            NotificacionesPedidos.iniciar(contexto)
            NotificacionesPedidos.reprogramar(db)
        }
    }
    val permisoAvisos = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { concedido ->
        if (concedido) {
            guardarAvisos(true)
        } else {
            mensaje = "Sin permiso de notificaciones no " +
                "puedo avisar en este celular. El semáforo " +
                "sigue funcionando con la app abierta."
        }
    }

    fun cambiarEstadoConAviso(pedido: Pedido, estado: String) {
        alcance.launch {
            val hecho = cambiarEstadoPedido(db, pedido, estado)
            mensaje = if (hecho) null else when (estado) {
                EstadoPedido.CANCELADO ->
                    "No se puede cancelar ${pedido.cliente}: " +
                        "ya tiene abonos. El dinero quedaría " +
                        "en el limbo; cóbralo o devuelve el " +
                        "abono primero."
                EstadoPedido.ENTREGADO ->
                    "Solo se marca entregado a mano con " +
                        "saldo $0 y ya pesado. Con saldo se " +
                        "entrega al cobrar en Ventas."
                else -> "No se pudo cambiar el estado."
            }
        }
    }

    fun cerrarFuera(pedido: Pedido) {
        alcance.launch {
            val hecho = cerrarPedidoEntregadoFueraAdmin(
                db, pedido, usuario.rol == Rol.ADMIN)
            mensaje = if (hecho) "Pedido de ${pedido.cliente} cerrado: ya entregado fuera."
                else "No se pudo cerrar el pedido."
        }
    }

    Column(Modifier.fillMaxSize()) {
        EncabezadoGarza(
            titulo = "Pedidos", onVolver = onVolver,
            accionDerecha = { SemaforoPedidos(db) }
        )
        // Un solo scroll para toda la pantalla (pestanas,
        // resumen y lista); solo el encabezado queda fijo.
        // Antes el resumen ocupaba su espacio y la lista
        // scrolleaba en la franja restante, muy pequena.
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "pestanas") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(
                        VistaPedidos.HOY to "Hoy",
                        VistaPedidos.MANANA to "Mañana",
                        VistaPedidos.PROXIMOS to "Próximos",
                        VistaPedidos.ENTREGADOS to "Entregados"
                    ).forEach { (v, etiqueta) ->
                        FilterChip(
                            selected = vista == v,
                            onClick = { vista = v },
                            label = { Text(etiqueta) }
                        )
                    }
                    BotonGrande(
                        texto = "+ Nuevo pedido",
                        onClick = { creando = true },
                        modifier = Modifier.width(240.dp)
                    )
                }
            }
            item(key = "controles") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = SuperficieGarza
                    )
                ) {
                    Column(Modifier.padding(12.dp)) {
                        if (usuario.rol == Rol.MOSTRADOR ||
                            usuario.rol == Rol.REPARTIDOR
                        ) {
                            Row(
                                verticalAlignment =
                                    Alignment.CenterVertically
                            ) {
                                Text(
                                    "Estoy en turno hoy",
                                    modifier = Modifier.weight(1f),
                                    color = CafeGarza,
                                    fontWeight = FontWeight.Bold
                                )
                                Switch(
                                    checked =
                                        yoFresco.enTurnoFecha == hoy,
                                    onCheckedChange = { enTurno ->
                                        alcance.launch {
                                            marcarEnTurno(
                                                db, yoFresco, enTurno
                                            )
                                        }
                                    }
                                )
                            }
                        }
                        Row(
                            verticalAlignment =
                                Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Avisarme en este celular",
                                    color = CafeGarza,
                                    fontWeight = FontWeight.Bold
                                )
                                val duenoAvisos = usuarios
                                    .firstOrNull {
                                        it.usuario.equals(
                                            configuracion
                                                ?.avisosUsuario
                                                .orEmpty(),
                                            ignoreCase = true
                                        )
                                    }
                                Text(
                                    if (configuracion
                                            ?.avisosPedidos == true &&
                                        duenoAvisos != null
                                    ) "Avisos para: " +
                                        duenoAvisos.nombre +
                                        " · 15 min antes y " +
                                        "vencidos, aunque la " +
                                        "app esté cerrada"
                                    else "15 min antes y " +
                                        "vencidos, aunque la " +
                                        "app esté cerrada. En " +
                                        "tablets compartidas " +
                                        "déjalo apagado.",
                                    color = CafeClaro,
                                    fontSize = 13.sp
                                )
                            }
                            Switch(
                                checked = configuracion
                                    ?.avisosPedidos == true &&
                                    configuracion?.avisosUsuario
                                        ?.equals(
                                            usuario.usuario,
                                            ignoreCase = true
                                        ) == true,
                                onCheckedChange = { encender ->
                                    if (!encender) {
                                        guardarAvisos(false)
                                    } else if (
                                        Build.VERSION.SDK_INT >= 33
                                    ) {
                                        permisoAvisos.launch(
                                            Manifest.permission
                                                .POST_NOTIFICATIONS
                                        )
                                    } else {
                                        guardarAvisos(true)
                                    }
                                }
                            )
                        }
                        if (configuracion?.avisosPedidos == true &&
                            !NotificacionesPedidos
                                .puedeAlarmaExacta(contexto)
                        ) {
                            TextButton(onClick = {
                                NotificacionesPedidos
                                    .abrirAjusteAlarmaExacta(
                                        contexto
                                    )
                            }) {
                                Text(
                                    "Para avisos puntuales " +
                                        "permite Alarmas y " +
                                        "recordatorios"
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        BotonGrande(
                            texto = "Repartir · " +
                                "$sinResponsableHoy sin " +
                                "responsable",
                            onClick = {
                                mensaje = when {
                                    sinResponsableHoy == 0 ->
                                        "No hay pedidos de hoy " +
                                            "sin responsable."
                                    elegibles.isEmpty() ->
                                        "Marca quién está en " +
                                            "turno hoy (cada " +
                                            "despachador en su " +
                                            "celular, o Admin en " +
                                            "Usuarios) y luego " +
                                            "toca Repartir."
                                    else -> null
                                }
                                if (sinResponsableHoy > 0 &&
                                    elegibles.isNotEmpty()
                                ) {
                                    mostrarPreviaReparto = true
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            habilitado = sinResponsableHoy > 0
                        )
                        Text(
                            "En turno hoy: " +
                                if (elegibles.isEmpty())
                                    "nadie marcado"
                                else elegibles.joinToString {
                                    it.nombre
                                },
                            color = CafeClaro, fontSize = 13.sp
                        )
                    }
                }
            }
            item(key = "filtro") {
                FlowRow(
                    horizontalArrangement =
                        Arrangement.spacedBy(8.dp),
                    verticalArrangement =
                        Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = filtro == FiltroPedidos.TODOS,
                        onClick = { filtro = FiltroPedidos.TODOS },
                        label = {
                            Text("Todos (${visibles.size})")
                        }
                    )
                    FilterChip(
                        selected = filtro == FiltroPedidos.MIS,
                        onClick = { filtro = FiltroPedidos.MIS },
                        label = {
                            Text(
                                "Mis pedidos (" +
                                    visibles.count {
                                        it.asignadoUsuario.equals(
                                            usuario.usuario,
                                            ignoreCase = true
                                        )
                                    } + ")"
                            )
                        }
                    )
                    FilterChip(
                        selected = filtro ==
                            FiltroPedidos.SIN_RESPONSABLE,
                        onClick = {
                            filtro =
                                FiltroPedidos.SIN_RESPONSABLE
                        },
                        label = {
                            Text(
                                "Sin responsable (" +
                                    visibles.count {
                                        it.asignadoUsuario
                                            .isBlank() &&
                                            it.estado ==
                                            EstadoPedido.PENDIENTE
                                    } + ")"
                            )
                        }
                    )
                }
            }
            if (mensaje != null) {
                item(key = "mensaje") {
                    Text(
                        mensaje!!,
                        color = RojoError,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
            if (sinSubir > 0) {
                item(key = "sin-subir") {
                    Text(
                        "⏳ $sinSubir pedido(s) sin subir todavía: se " +
                            "suben solos en cuanto haya internet y " +
                            "entonces aparecen en la tele y las demás " +
                            "tablets.",
                        color = RojoError,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (activosResumen.isNotEmpty()) {
                item(key = "resumen") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = SuperficieGarza
                        )
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                "Para producir " +
                                    if (vista == VistaPedidos.MANANA)
                                        "mañana" else "hoy",
                                fontWeight = FontWeight.Bold,
                                color = VerdeOscuro,
                                fontSize = 17.sp
                            )
                            if (resumen.isEmpty()) {
                                Text(
                                    "Nada pendiente de producir: " +
                                        "todo está listo.",
                                    color = CafeClaro
                                )
                            }
                            resumen.forEach { (clave, cantidad) ->
                                FilaMonto(
                                    etiqueta = clave.first,
                                    monto = formatoCantidad(
                                        cantidad, clave.second
                                    )
                                )
                            }
                            FilaMonto(
                                etiqueta = "Por cobrar de pedidos",
                                monto = pesos(
                                    activosResumen.sumOf { pedido ->
                                        ticketDe(pedido)
                                            ?.saldoCentavos()
                                            ?: pedido.totalCentavos
                                    }
                                ) + if (activosResumen.any { pedido ->
                                        lineasPorPedido[pedido.id]
                                            .orEmpty().any { it.porPesar }
                                    }
                                ) " + por pesar" else "",
                                negrita = true
                            )
                        }
                    }
                }
            }
            if (fechaResumen != null) {
                item(key = "capacidad") {
                    TarjetaCapacidadDia(
                        fecha = fechaResumen,
                        pedidos = pedidos,
                        lineasPorPedido = lineasPorPedido,
                        limiteKgHora = limiteKgHora
                    )
                }
            }
            if (visiblesFiltrados.isEmpty()) {
                item(key = "vacio") {
                    Text(
                        when (vista) {
                            VistaPedidos.HOY ->
                                "Sin pedidos para hoy. Toca + Nuevo " +
                                    "pedido para anotar un encargo."
                            VistaPedidos.MANANA ->
                                "Sin pedidos para mañana."
                            VistaPedidos.PROXIMOS ->
                                "Sin pedidos de fechas futuras."
                            VistaPedidos.ENTREGADOS ->
                                "Todavía no hay pedidos entregados."
                        },
                        color = CafeClaro,
                        fontSize = 16.sp
                    )
                }
            }
            if (vista == VistaPedidos.PROXIMOS ||
                vista == VistaPedidos.ENTREGADOS
            ) {
                visiblesFiltrados.groupBy { it.fechaRecogida }
                    .forEach { (fecha, delDia) ->
                        item(key = "fecha-$fecha") {
                            Text(
                                fechaLegible(fecha),
                                fontWeight = FontWeight.Bold,
                                color = VerdeOscuro,
                                fontSize = 17.sp
                            )
                        }
                        if (vista == VistaPedidos.PROXIMOS) {
                            item(key = "capacidad-$fecha") {
                                TarjetaCapacidadDia(
                                    fecha = fecha,
                                    pedidos = pedidos,
                                    lineasPorPedido =
                                        lineasPorPedido,
                                    limiteKgHora = limiteKgHora
                                )
                            }
                        }
                        items(delDia, key = { it.id }) { pedido ->
                            TarjetaPedido(
                                pedido = pedido,
                                lineas = lineasPorPedido[pedido.id]
                                    .orEmpty(),
                                ticket = ticketDe(pedido),
                                usuarios = usuarios,
                                hoy = hoy,
                                onEstado = { estado ->
                                    cambiarEstadoConAviso(
                                        pedido, estado
                                    )
                                },
                                onAsignar = { responsable ->
                                    alcance.launch {
                                        asignarResponsable(
                                            db, pedido, responsable
                                        )
                                    }
                                },
                                onEditar = { editando = pedido },
                                onCerrarFuera = if (usuario.rol == Rol.ADMIN)
                                    ({ cerrarFuera(pedido) }) else null,
                                onCompartir =
                                    onCompartirPedido?.let {
                                        compartir ->
                                        { compartir(pedido.id) }
                                    }
                            )
                        }
                    }
            } else {
                items(visiblesFiltrados, key = { it.id }) { pedido ->
                    TarjetaPedido(
                        pedido = pedido,
                        lineas = lineasPorPedido[pedido.id].orEmpty(),
                        ticket = ticketDe(pedido),
                        usuarios = usuarios,
                        hoy = hoy,
                        onEstado = { estado ->
                            cambiarEstadoConAviso(pedido, estado)
                        },
                        onAsignar = { responsable ->
                            alcance.launch {
                                asignarResponsable(
                                    db, pedido, responsable
                                )
                            }
                        },
                        onEditar = { editando = pedido },
                        onCerrarFuera = if (usuario.rol == Rol.ADMIN)
                            ({ cerrarFuera(pedido) }) else null,
                        onCompartir =
                            onCompartirPedido?.let { compartir ->
                                { compartir(pedido.id) }
                            }
                    )
                }
            }
        }
    }

    if (creando) {
        DialogoPedidoPasoAPaso(
            db = db,
            fechaInicial = when (vista) {
                VistaPedidos.MANANA -> manana
                else -> hoy
            },
            onCancelar = { creando = false },
            onGuardar = { cliente, telefono, fecha, hora, nota,
                    entradas, abono, formaAbono ->
                alcance.launch {
                    val pedidoId = guardarPedidoConTicket(
                        db, null, cliente, telefono, fecha, hora,
                        nota, entradas, usuario,
                        abonoCentavos = abono,
                        abonoFormaPago = formaAbono
                    )
                    if (pedidoId <= 0) {
                        mensaje = "No se guardó el pedido: " +
                            "revisa el abono y el total."
                    } else if (abono > 0 &&
                        onImprimirAbono != null
                    ) {
                        val pedido = db.pedidoDao()
                            .porId(pedidoId)
                        val ticket = pedido?.ticketUuid
                            ?.takeIf { it.isNotBlank() }
                            ?.let { db.ticketDao().porUuid(it) }
                        if (ticket != null) {
                            folioAbonoImprimir = ticket.id
                        }
                    }
                }
                creando = false
            }
        )
    }
    val pedidoEditar = editando
    if (pedidoEditar != null) {
        DialogoPedido(
            db = db,
            titulo = "Editar pedido · ${pedidoEditar.cliente}",
            fechaInicial = pedidoEditar.fechaRecogida,
            inicial = pedidoEditar,
            lineasIniciales = lineasPorPedido[pedidoEditar.id].orEmpty(),
            pedidosExistentes = pedidos,
            lineasExistentes = lineasPorPedido,
            limiteKgHora = limiteKgHora,
            abonadoInicial = ticketDe(pedidoEditar)
                ?.montoAbonadoCentavos ?: 0,
            pagadoCompleto = ticketDe(pedidoEditar)?.estado ==
                EstadoTicket.COBRADO,
            onCancelar = { editando = null },
            onGuardar = { cliente, telefono, fecha, hora, nota,
                    entradas, abono, formaAbono ->
                alcance.launch {
                    val pedidoId = guardarPedidoConTicket(
                        db, pedidoEditar, cliente, telefono,
                        fecha, hora, nota, entradas, usuario,
                        abonoCentavos = abono,
                        abonoFormaPago = formaAbono
                    )
                    if (pedidoId <= 0) {
                        mensaje = "No se guardaron los " +
                            "cambios: el total no puede " +
                            "quedar abajo de lo ya abonado " +
                            "ni cambiar si ya está pagado " +
                            "completo."
                    } else if (abono > 0 &&
                        onImprimirAbono != null
                    ) {
                        val pedido = db.pedidoDao()
                            .porId(pedidoId)
                        val ticket = pedido?.ticketUuid
                            ?.takeIf { it.isNotBlank() }
                            ?.let { db.ticketDao().porUuid(it) }
                        if (ticket != null) {
                            folioAbonoImprimir = ticket.id
                        }
                    }
                }
                editando = null
            }
        )
    }

    if (mostrarPreviaReparto) {
        val reparto = calcularReparto(
            pedidos, lineasPorPedido, elegibles, hoy
        )
        AlertDialog(
            onDismissRequest = { mostrarPreviaReparto = false },
            title = { Text("Repartir pedidos de hoy") },
            text = {
                Column {
                    Text(
                        "Equilibra conteo, kilos, hora de " +
                            "recogida y urgencia: los rojos " +
                            "no le caen todos a uno. Los que " +
                            "ya tienen responsable no se mueven.",
                        color = CafeClaro, fontSize = 14.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    elegibles.forEach { despachador ->
                        val nuevos = reparto.entries
                            .filter {
                                it.value.usuario.equals(
                                    despachador.usuario,
                                    ignoreCase = true
                                )
                            }
                            .mapNotNull { entrada ->
                                pedidos.firstOrNull {
                                    it.id == entrada.key
                                }
                            }
                            .sortedBy { it.horaRecogida }
                        val yaTenia = pedidos.count {
                            it.estado ==
                                EstadoPedido.PENDIENTE &&
                                it.fechaRecogida <= hoy &&
                                it.asignadoUsuario.equals(
                                    despachador.usuario,
                                    ignoreCase = true
                                )
                        }
                        val kgNuevos = nuevos.sumOf { pedido ->
                            lineasPorPedido[pedido.id].orEmpty()
                                .sumOf { kgDeLinea(it) }
                        }
                        Text(
                            "${despachador.nombre}: " +
                                "${nuevos.size} nuevo(s) · " +
                                formatoKg(kgNuevos) +
                                if (nuevos.isNotEmpty())
                                    " · " + nuevos.joinToString {
                                        horaAmPm(it.horaRecogida)
                                    }
                                else "",
                            fontWeight = FontWeight.Bold,
                            color = CafeGarza
                        )
                        if (yaTenia > 0) {
                            Text(
                                "  ya tenía $yaTenia asignado(s)",
                                color = CafeClaro,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            },
            confirmButton = {
                BotonGrande(
                    texto = "Confirmar reparto",
                    onClick = {
                        mostrarPreviaReparto = false
                        alcance.launch {
                            val cuantos = repartirPedidos(db)
                            mensaje = if (cuantos > 0)
                                null
                            else "No se repartió nada: " +
                                "revisa quién está en turno."
                        }
                    },
                    modifier = Modifier.width(240.dp)
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { mostrarPreviaReparto = false }
                ) { Text("Cancelar") }
            }
        )
    }

    val folioAbono = folioAbonoImprimir
    if (folioAbono != null) {
        AlertDialog(
            onDismissRequest = { folioAbonoImprimir = null },
            title = { Text("Abono registrado") },
            text = { Text("¿Imprimir recibo de abono?") },
            confirmButton = {
                TextButton(onClick = {
                    folioAbonoImprimir = null
                    onImprimirAbono?.invoke(folioAbono)
                }) { Text("Sí, imprimir") }
            },
            dismissButton = {
                TextButton(
                    onClick = { folioAbonoImprimir = null }
                ) { Text("No") }
            }
        )
    }
}

private fun formatoCantidad(cantidad: Double, unidad: String): String =
    if (unidad == Unidad.PIEZA) "${cantidad.roundToLong()} piezas"
    else String.format("%.3f", cantidad).trimEnd('0').trimEnd('.') +
        if (unidad == Unidad.LITRO) " litros" else " kg"

private fun fechaLegible(fecha: String): String = try {
    LocalDate.parse(fecha).format(
        DateTimeFormatter.ofPattern(
            "EEE d MMM yyyy", Locale.forLanguageTag("es-419")
        )
    )
} catch (e: Exception) {
    fecha
}

@Composable
private fun TarjetaPedido(
    pedido: Pedido,
    lineas: List<PedidoLinea>,
    ticket: Ticket? = null,
    usuarios: List<Usuario> = emptyList(),
    hoy: String = hoyFechaDia(),
    onEstado: (String) -> Unit,
    onAsignar: (Usuario?) -> Unit = {},
    onEditar: () -> Unit,
    onCerrarFuera: (() -> Unit)? = null,
    onCompartir: (() -> Unit)? = null
) {
    var mostrarSelector by remember { mutableStateOf(false) }
    var confirmarCerrarFuera by remember { mutableStateOf(false) }
    val abonado = ticket?.montoAbonadoCentavos ?: 0
    val saldo = ticket?.saldoCentavos() ?: pedido.totalCentavos
    val hayPorPesar = lineas.any { it.porPesar }
    val pagadoCompleto = ticket != null &&
        ticket.estado == EstadoTicket.COBRADO &&
        saldo == 0L && !hayPorPesar
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = SuperficieGarza)
    ) {
        // Celular vertical: la tarjeta es angosta, el precio
        // baja a su propio renglon y nunca se parte en
        // vertical; en tablet horizontal va en la misma fila.
        BoxWithConstraints {
            val estrecho = maxWidth < 520.dp
            Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${horaAmPm(pedido.horaRecogida)} · ${pedido.cliente}",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = CafeGarza,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    textoEstadoPedido(pedido.estado),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    color = when (pedido.estado) {
                        EstadoPedido.LISTO -> VerdeOscuro
                        EstadoPedido.CANCELADO -> RojoError
                        else -> CafeClaro
                    }
                )
                if (!estrecho) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        pesos(pedido.totalCentavos) +
                            if (lineas.any { it.porPesar })
                                " + por pesar" else "",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        color = VerdeOscuro
                    )
                }
            }
            if (estrecho) {
                Text(
                    pesos(pedido.totalCentavos) +
                        if (lineas.any { it.porPesar })
                            " + por pesar" else "",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    color = VerdeOscuro
                )
            }
            if (pedido.fechaRecogida < hoyFechaDia() &&
                (pedido.estado == EstadoPedido.PENDIENTE ||
                    pedido.estado == EstadoPedido.LISTO)
            ) {
                Text(
                    "⚠ Era para el " +
                        fechaLegible(pedido.fechaRecogida) +
                        " y sigue sin entregarse",
                    color = RojoError,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (pedido.pendienteSubir) {
                Text(
                    "⏳ Sin subir todavía (aún no se ve en la tele)",
                    color = RojoError,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            // Error de ESTE pedido (ej. fecha invalida): visible
            // aqui, con salida por Editar; no esconde los demas.
            val errorVisible = pedido.errorSync.ifBlank {
                if (normalizarFechaPedido(
                        pedido.fechaRecogida
                    ) == null
                ) "Fecha inválida \"" + pedido.fechaRecogida +
                    "\": toca Editar pedido y elige la fecha " +
                    "en el calendario. No se ha perdido."
                else ""
            }
            if (errorVisible.isNotBlank()) {
                Text(
                    "⚠ " + errorVisible,
                    color = RojoError,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                "Tomado por: " +
                    pedido.creadoPorNombre.ifBlank { "—" },
                color = CafeClaro,
                fontSize = 14.sp
            )
            // Responsable visible; tocar (solo Pendiente)
            // abre el selector para reasignar a mano.
            Text(
                if (pedido.asignadoUsuario.isBlank())
                    "Sin responsable" +
                        if (pedido.estado ==
                            EstadoPedido.PENDIENTE
                        ) " · toca para asignar" else ""
                else "Responsable: " +
                    pedido.asignadoNombre.ifBlank {
                        pedido.asignadoUsuario
                    } + if (pedido.estado ==
                        EstadoPedido.PENDIENTE
                    ) " · toca para cambiar" else "",
                color = if (pedido.asignadoUsuario.isBlank() &&
                    pedido.estado == EstadoPedido.PENDIENTE
                ) RojoError else VerdeOscuro,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = if (pedido.estado ==
                    EstadoPedido.PENDIENTE
                ) Modifier.clickable { mostrarSelector = true }
                else Modifier
            )
            if (abonado > 0 || pagadoCompleto) {
                Text(
                    when {
                        pagadoCompleto &&
                            pedido.estado !=
                            EstadoPedido.ENTREGADO ->
                            "Pagado · falta entregar"
                        pagadoCompleto -> "Pagado completo"
                        hayPorPesar ->
                            "Abonado ${pesos(abonado)} · " +
                                "Falta ${pesos(saldo)} + por pesar"
                        else ->
                            "Abonado ${pesos(abonado)} · " +
                                "Falta ${pesos(saldo)}"
                    },
                    color = VerdeOscuro,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (abonado > 0 &&
                pedido.estado != EstadoPedido.ENTREGADO &&
                pedido.estado != EstadoPedido.CANCELADO
            ) {
                Text(
                    "Con abonos no se puede cancelar.",
                    color = CafeClaro, fontSize = 12.sp
                )
            }
            if (pedido.telefono.isNotBlank()) {
                Text("Tel. ${pedido.telefono}", color = CafeClaro)
            }
            lineas.forEach { linea ->
                FilaMonto(
                    etiqueta = "${formatoCantidad(linea.cantidad, linea.unidad)}" +
                        " ${linea.nombreProducto}" +
                        if (linea.porPesar)
                            " · por pesar (se cobra al pesar)"
                        else "",
                    monto = if (linea.porPesar) "por pesar"
                    else pesos(linea.subtotalCentavos)
                )
            }
            if (pedido.nota.isNotBlank()) {
                Text("Nota: ${pedido.nota}", color = CafeClaro)
            }
            if (pedido.estado == EstadoPedido.LISTO) {
                // Sin boton Entregado con saldo: pasa a
                // Entregado solo al cobrar en Ventas. Con
                // saldo 0 (pagado anticipado) si hay boton.
                Text(
                    if (pagadoCompleto)
                        "En espera de entrega · ya pagado"
                    else "En espera de entrega · se entrega al " +
                        "cobrar su ticket en Ventas",
                    color = VerdeOscuro,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(8.dp))
            // Acciones segun estado (texto, esPrincipal, accion).
            val acciones: List<Triple<String, Boolean, () -> Unit>> =
                when (pedido.estado) {
                    EstadoPedido.PENDIENTE ->
                        (if (pagadoCompleto) listOf(
                            Triple("Marcar entregado", true) {
                                onEstado(EstadoPedido.ENTREGADO)
                            }
                        ) else emptyList()) + listOf(
                            Triple("Marcar listo", !pagadoCompleto) {
                                onEstado(EstadoPedido.LISTO)
                            },
                            Triple("Editar pedido", false) {
                                onEditar()
                            },
                            Triple("Cancelar", false) {
                                onEstado(EstadoPedido.CANCELADO)
                            }
                        )
                    EstadoPedido.LISTO ->
                        (if (pagadoCompleto) listOf(
                            Triple("Marcar entregado", true) {
                                onEstado(EstadoPedido.ENTREGADO)
                            }
                        ) else emptyList()) + listOf(
                            Triple("Editar pedido", false) {
                                onEditar()
                            },
                            Triple("Cancelar", false) {
                                onEstado(EstadoPedido.CANCELADO)
                            }
                        )
                    // Entregado = ya cobrado en Ventas: no se
                    // edita ni se reabre, o quedaria un pedido
                    // activo cuyo ticket ya se cobro (sin forma
                    // de cobrarlo otra vez) y la caja no cuadra.
                    EstadoPedido.ENTREGADO -> emptyList()
                    // Cancelado: primero reabrir y ya como
                    // pendiente se edita; editarlo cancelado
                    // resucitaba un ticket cobrable suelto.
                    EstadoPedido.CANCELADO -> listOf(
                        Triple("Reabrir como pendiente", false) {
                            onEstado(EstadoPedido.PENDIENTE)
                        }
                    )
                    else -> listOf(
                        Triple("Editar pedido", false) { onEditar() },
                        Triple("Reabrir como pendiente", false) {
                            onEstado(EstadoPedido.PENDIENTE)
                        }
                    )
                }
            // Celular vertical: principal a todo lo ancho y los
            // demas en 2 columnas (o apilados si el texto es
            // largo), para que ningun boton se parta. Tablet
            // horizontal: todos en una fila como antes.
            if (pedido.estado == EstadoPedido.ENTREGADO) {
                Text(
                    "Entregado y cobrado en Ventas",
                    color = VerdeOscuro,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (onCompartir != null) {
                Spacer(Modifier.height(8.dp))
                BotonSecundarioGarza(
                    texto = "Compartir ticket",
                    onClick = onCompartir,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (onCerrarFuera != null &&
                (pedido.estado == EstadoPedido.PENDIENTE ||
                    pedido.estado == EstadoPedido.LISTO)) {
                Spacer(Modifier.height(8.dp))
                BotonSecundarioGarza(
                    texto = "Cerrar: ya entregado fuera (Admin)",
                    onClick = { confirmarCerrarFuera = true },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (confirmarCerrarFuera) {
                AlertDialog(
                    onDismissRequest = { confirmarCerrarFuera = false },
                    title = { Text("¿Cerrar pedido de ${pedido.cliente}?") },
                    text = { Text("Ya se entregó fuera de la app. El abono queda en el corte; el saldo de ${pesos(saldo)} deja de cobrarse aquí.") },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmarCerrarFuera = false
                            onCerrarFuera?.invoke()
                        }) { Text("Sí, cerrar") }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmarCerrarFuera = false }) {
                            Text("No")
                        }
                    }
                )
            }
            when {
                acciones.isEmpty() -> Unit
                estrecho && acciones.size >= 3 -> Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BotonAccionPedido(
                        acciones[0], Modifier.fillMaxWidth()
                    )
                    Row(
                        horizontalArrangement =
                            Arrangement.spacedBy(8.dp)
                    ) {
                        acciones.drop(1).forEach { accion ->
                            BotonAccionPedido(
                                accion, Modifier.weight(1f)
                            )
                        }
                    }
                }
                estrecho &&
                    acciones.any { it.first.length > 14 } -> Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    acciones.forEach { accion ->
                        BotonAccionPedido(
                            accion, Modifier.fillMaxWidth()
                        )
                    }
                }
                else -> Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    acciones.forEach { accion ->
                        BotonAccionPedido(
                            accion, Modifier.weight(1f)
                        )
                    }
                }
            }
            }
        }
    }
    if (mostrarSelector) {
        val enTurno = usuarios.filter {
            it.activo && it.enTurnoFecha == hoy
        }
        val demas = usuarios.filter {
            it.activo && it.enTurnoFecha != hoy
        }
        AlertDialog(
            onDismissRequest = { mostrarSelector = false },
            title = {
                Text(
                    "Responsable de ${pedido.cliente} " +
                        horaAmPm(pedido.horaRecogida)
                )
            },
            text = {
                LazyColumn {
                    if (enTurno.isNotEmpty()) {
                        item {
                            Text(
                                "En turno hoy",
                                fontWeight = FontWeight.Bold,
                                color = VerdeOscuro
                            )
                        }
                        items(enTurno, key = { it.id }) { u ->
                            TextButton(onClick = {
                                mostrarSelector = false
                                onAsignar(u)
                            }) {
                                Text(
                                    u.nombre + " · " +
                                        textoRol(u.rol)
                                )
                            }
                        }
                    }
                    if (demas.isNotEmpty()) {
                        item {
                            Text(
                                "Demás activos",
                                fontWeight = FontWeight.Bold,
                                color = CafeClaro
                            )
                        }
                        items(demas, key = { it.id }) { u ->
                            TextButton(onClick = {
                                mostrarSelector = false
                                onAsignar(u)
                            }) {
                                Text(
                                    u.nombre + " · " +
                                        textoRol(u.rol)
                                )
                            }
                        }
                    }
                    item {
                        TextButton(onClick = {
                            mostrarSelector = false
                            onAsignar(null)
                        }) {
                            Text(
                                "Sin responsable",
                                color = RojoError
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { mostrarSelector = false }
                ) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun BotonAccionPedido(
    accion: Triple<String, Boolean, () -> Unit>,
    modifier: Modifier = Modifier
) {
    if (accion.second) {
        BotonGrande(
            texto = accion.first,
            onClick = accion.third,
            modifier = modifier
        )
    } else {
        BotonSecundarioGarza(
            texto = accion.first,
            onClick = accion.third,
            modifier = modifier
        )
    }
}

private fun textoEstadoPedido(estado: String): String = when (estado) {
    EstadoPedido.PENDIENTE -> "Pendiente"
    EstadoPedido.LISTO -> "Listo"
    EstadoPedido.ENTREGADO -> "Entregado"
    EstadoPedido.CANCELADO -> "Cancelado"
    else -> estado
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DialogoPedido(
    db: AppDatabase,
    titulo: String,
    fechaInicial: String,
    inicial: Pedido?,
    lineasIniciales: List<PedidoLinea>,
    pedidosExistentes: List<Pedido> = emptyList(),
    lineasExistentes: Map<Long, List<PedidoLinea>> = emptyMap(),
    limiteKgHora: Double = 20.0,
    abonadoInicial: Long = 0,
    pagadoCompleto: Boolean = false,
    onCancelar: () -> Unit,
    onGuardar: (
        cliente: String, telefono: String, fecha: String,
        hora: String, nota: String,
        lineas: List<LineaPedidoEntrada>,
        abonoCentavos: Long, abonoFormaPago: String
    ) -> Unit
) {
    val hoy = hoyFechaDia()
    val manana = LocalDate.parse(hoy).plusDays(1).toString()
    val alcance = rememberCoroutineScope()
    var dictado by remember { mutableStateOf<String?>(null) }
    // Volver a dictar REEMPLAZA el dictado anterior
    // completo (productos, nota, cliente, telefono,
    // fecha, hora y abono): nunca se suma encima.
    var yaDictoPedido by remember { mutableStateOf(false) }
    var sugerenciaDescartada by remember {
        mutableStateOf<String?>(null)
    }
    var cliente by remember { mutableStateOf(inicial?.cliente ?: "") }
    var telefono by remember { mutableStateOf(inicial?.telefono ?: "") }
    var fecha by remember { mutableStateOf(fechaInicial) }
    var hora by remember { mutableStateOf(inicial?.horaRecogida ?: "12:00") }
    var nota by remember { mutableStateOf(inicial?.nota ?: "") }
    var abonoTexto by remember { mutableStateOf("") }
    var abonoForma by remember {
        mutableStateOf(FormaPago.EFECTIVO)
    }
    var buscar by remember { mutableStateOf("") }
    var cantidadTexto by remember { mutableStateOf("") }
    var mostrarCalendario by remember { mutableStateOf(false) }
    var mostrarReloj by remember { mutableStateOf(false) }
    var seleccionado by remember { mutableStateOf<Producto?>(null) }
    var unidadElegida by remember { mutableStateOf(Unidad.KG) }
    var error by remember { mutableStateOf<String?>(null) }
    var sugerenciasOcultas by remember { mutableStateOf(false) }
    var mostrarBuscador by remember {
        mutableStateOf(lineasIniciales.isEmpty())
    }
    val borrador = remember {
        mutableStateListOf<LineaPedidoEntrada>().apply {
            addAll(lineasIniciales.map {
                LineaPedidoEntrada(
                    productoId = it.productoId,
                    nombre = it.nombreProducto,
                    cantidad = it.cantidad,
                    unidad = it.unidad,
                    precioCentavos = it.precioUnitarioCentavos,
                    porPesar = it.porPesar,
                    unidadVenta = it.unidadVenta,
                    cantidadPedida = it.cantidadPedida,
                    unidadPedida = it.unidadPedida
                )
            })
        }
    }

    val conocidosCrudos by db.pedidoDao().clientesConocidos()
        .collectAsState(initial = emptyList())
    val conocidos = conocidosCrudos
        .map { it.copy(nombre = it.nombre.trim()) }
        .filter {
            it.nombre.isNotBlank() &&
                !it.nombre.equals("Público en general", true) &&
                !it.nombre.startsWith("Ticket #", true)
        }
        .groupBy { it.nombre.lowercase() }
        .values.map { grupo ->
            grupo.firstOrNull { it.telefono.isNotBlank() } ?: grupo.first()
        }
    val sugerencias = if (sugerenciasOcultas || cliente.isBlank()) {
        emptyList()
    } else {
        conocidos.filter {
            it.nombre.contains(cliente.trim(), ignoreCase = true) &&
                !it.nombre.equals(cliente.trim(), ignoreCase = true)
        }.take(5)
    }

    val productos by db.productoDao().activosTodos()
        .collectAsState(initial = emptyList())
    // "Usualmente se vende con" tambien en Pedidos (14):
    // mismos pares aprendidos que Ventas + tortilla->papel.
    val desdeDiaPares = remember {
        LocalDate.parse(hoy).minusDays(70).toString()
    }
    val paresUsuales by db.ticketDetalleDao()
        .paresUsuales(desdeDiaPares)
        .collectAsState(initial = emptyList())
    val ultimaLineaPedido = borrador.lastOrNull()
    val idsEnPedido = borrador.map { it.productoId }.toSet()
    val sugeridoPedido: Producto? = run {
        if (ultimaLineaPedido == null) return@run null
        val aprendido = paresUsuales.filter {
            it.productoId == ultimaLineaPedido.productoId &&
                it.acompananteId !in idsEnPedido
        }.maxByOrNull { it.veces }?.let { par ->
            productos.firstOrNull { it.id == par.acompananteId }
        }
        if (aprendido != null) return@run aprendido
        val nombreUltima = ultimaLineaPedido.nombre.lowercase()
        if (!nombreUltima.contains("tortilla") ||
            nombreUltima.contains("harina")
        ) return@run null
        productos.firstOrNull {
            it.nombre.equals("Papel/Bolsa", true) &&
                it.id !in idsEnPedido
        }
    }
    val claveSugerenciaPedido =
        if (ultimaLineaPedido != null && sugeridoPedido != null)
            "${ultimaLineaPedido.productoId}->${sugeridoPedido.id}"
        else null
    val sugerenciaPedidoVisible =
        if (claveSugerenciaPedido != null &&
            claveSugerenciaPedido != sugerenciaDescartada
        ) sugeridoPedido else null
    // Busqueda tolerante: sin acentos, singular/plural
    // ("gordita" encuentra Gorditas, "sopes" encuentra Sope)
    // y sin opciones repetidas identicas del catalogo.
    val resultados = if (buscar.isBlank()) emptyList()
    else {
        val termino = raizBusqueda(buscar)
        productos.filter { producto ->
            val texto = raizBusqueda(
                producto.nombre + " " + producto.variante
            )
            termino.split(" ").filter { it.isNotBlank() }
                .all { texto.contains(it) }
        }.distinctBy {
            raizBusqueda(it.nombre) + "|" +
                raizBusqueda(it.variante) + "|" +
                it.precioCentavos + "|" + it.unidad
        }.take(6)
    }

    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text(titulo) },
        text = {
            // Responsive: en celular vertical los campos se
            // apilan; en tablet landscape van en fila. Nada se
            // encima ni se corta.
            BoxWithConstraints {
                val angosto = maxWidth < 560.dp
                LazyColumn {
                    item {
                        BotonVozGarza(
                            texto = "🎤 Dictar el pedido",
                            modifier = Modifier.fillMaxWidth(),
                            onTexto = { dicho ->
                                val v = interpretarPedidoVoz(
                                    dicho, productos, hoy
                                )
                                val reemplazaAnterior =
                                    yaDictoPedido
                                if (reemplazaAnterior) {
                                    // Dictado nuevo = pedido
                                    // nuevo: se borra TODO lo
                                    // que dejo el anterior,
                                    // tambien si este no trae
                                    // cliente/telefono/nota/
                                    // abono. Nada se suma.
                                    cliente = ""
                                    telefono = ""
                                    nota = ""
                                    abonoTexto = ""
                                    abonoForma =
                                        FormaPago.EFECTIVO
                                    borrador.clear()
                                    buscar = ""
                                    cantidadTexto = ""
                                    seleccionado = null
                                    sugerenciaDescartada = null
                                    error = null
                                }
                                yaDictoPedido = true
                                if (v.cliente.isNotBlank()) {
                                    cliente = v.cliente
                                    sugerenciasOcultas = true
                                } else if (reemplazaAnterior) {
                                    sugerenciasOcultas = false
                                }
                                if (v.telefono.isNotBlank()) {
                                    telefono = v.telefono
                                }
                                fecha = v.fecha
                                hora = v.hora
                                if (reemplazaAnterior) {
                                    // Solo la nota de ESTE
                                    // dictado (ej. masa
                                    // amarilla, nunca la rosa
                                    // del dictado anterior).
                                    nota = v.nota
                                } else if (v.nota.isNotBlank() &&
                                    !nota.contains(v.nota)
                                ) {
                                    nota = if (nota.isBlank()) {
                                        v.nota
                                    } else {
                                        nota.trim() + "; " + v.nota
                                    }
                                }
                                if (v.abonoCentavos > 0) {
                                    abonoTexto = if (
                                        v.abonoCentavos % 100L == 0L
                                    ) {
                                        (v.abonoCentavos / 100L)
                                            .toString()
                                    } else {
                                        String.format(
                                            java.util.Locale.US,
                                            "%.2f",
                                            v.abonoCentavos / 100.0
                                        )
                                    }
                                }
                                v.lineas.forEach { lv ->
                                    val uv =
                                        unidadVentaPedido(lv.producto)
                                    val porPesar =
                                        lv.unidad != uv
                                    val nombreLinea =
                                        nombrePedido(lv.producto)
                                    val idx = borrador
                                        .indexOfFirst {
                                            it.nombre == nombreLinea &&
                                                it.unidad == lv.unidad &&
                                                it.porPesar == porPesar
                                        }
                                    if (idx >= 0) {
                                        val ant = borrador[idx]
                                        borrador[idx] = ant.copy(
                                            cantidad = ant.cantidad +
                                                lv.cantidad
                                        )
                                    } else {
                                        borrador.add(
                                            LineaPedidoEntrada(
                                                productoId =
                                                    lv.producto.id,
                                                nombre = nombreLinea,
                                                cantidad = lv.cantidad,
                                                unidad = lv.unidad,
                                                precioCentavos =
                                                    lv.producto
                                                        .precioCentavos,
                                                porPesar = porPesar,
                                                unidadVenta = uv,
                                                cantidadPedida =
                                                    if (porPesar)
                                                        lv.cantidad
                                                    else 0.0,
                                                unidadPedida =
                                                    if (porPesar)
                                                        lv.unidad
                                                    else ""
                                            )
                                        )
                                    }
                                }
                                mostrarBuscador =
                                    v.lineas.isEmpty()
                                dictado = "Escuché: \"" +
                                    v.transcripcion +
                                    "\". Revisa cliente, " +
                                    "telefono, productos, " +
                                    "fecha, hora y abono " +
                                    "antes de guardar."
                                error = if (v.lineas.isEmpty())
                                    "Escuché: \"" +
                                        v.transcripcion +
                                        "\". No reconocí " +
                                        "productos; agrégalos " +
                                        "a mano."
                                else null
                                alcance.launch {
                                    registrarEventoMuse(
                                        db,
                                        TipoEventoMuse.VOZ_PEDIDO,
                                        detalle = v.lineas
                                            .joinToString {
                                                it.producto.nombre
                                            },
                                    )
                                }
                            },
                            onError = { error = it }
                        )
                        if (dictado != null) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                dictado!!,
                                color = VerdeOscuro,
                                fontSize = 14.sp
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        if (angosto) {
                            OutlinedTextField(
                                value = cliente,
                                onValueChange = {
                                    cliente = it
                                    sugerenciasOcultas = false
                                },
                                label = { Text("Cliente") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = telefono,
                                onValueChange = { telefono = it },
                                label = { Text("Teléfono (opcional)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Phone
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = cliente,
                                    onValueChange = {
                                        cliente = it
                                        sugerenciasOcultas = false
                                    },
                                    label = { Text("Cliente") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = telefono,
                                    onValueChange = { telefono = it },
                                    label = {
                                        Text("Teléfono (opcional)")
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Phone
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        if (sugerencias.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Clientes ya anotados, toca uno:",
                                color = CafeClaro,
                                fontSize = 13.sp
                            )
                            FlowRow(
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp),
                                verticalArrangement =
                                    Arrangement.spacedBy(4.dp)
                            ) {
                                sugerencias.forEach { conocido ->
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            cliente = conocido.nombre
                                            if (conocido.telefono
                                                    .isNotBlank()
                                            ) {
                                                telefono =
                                                    conocido.telefono
                                            }
                                            sugerenciasOcultas = true
                                            error = null
                                        },
                                        label = { Text(conocido.nombre) }
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement =
                                Arrangement.spacedBy(8.dp),
                            verticalArrangement =
                                Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = fecha == hoy,
                                onClick = { fecha = hoy },
                                label = { Text("Hoy") }
                            )
                            FilterChip(
                                selected = fecha == manana,
                                onClick = { fecha = manana },
                                label = { Text("Mañana") }
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        if (angosto) {
                            CampoFecha(fecha) {
                                mostrarCalendario = true
                            }
                            Spacer(Modifier.height(8.dp))
                            CampoHora(hora) { mostrarReloj = true }
                        } else {
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp)
                            ) {
                                Box(Modifier.weight(1f)) {
                                    CampoFecha(fecha) {
                                        mostrarCalendario = true
                                    }
                                }
                                Box(Modifier.width(150.dp)) {
                                    CampoHora(hora) {
                                        mostrarReloj = true
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Productos del pedido" +
                                if (borrador.isEmpty()) ""
                                else " (${borrador.size})",
                            fontWeight = FontWeight.Bold,
                            color = CafeGarza,
                            fontSize = 16.sp
                        )
                        if (borrador.isNotEmpty()) {
                            borrador.forEachIndexed { indice, linea ->
                                Row(
                                    verticalAlignment =
                                        Alignment.CenterVertically
                                ) {
                                    Text(
                                        formatoCantidad(
                                            linea.cantidad, linea.unidad
                                        ) + " ${linea.nombre}" +
                                            if (linea.porPesar)
                                                " · se cobra al pesar"
                                            else "",
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        if (linea.porPesar)
                                            "por pesar"
                                        else pesos(
                                            linea.subtotalCentavos
                                        )
                                    )
                                    TextButton(onClick = {
                                        borrador.removeAt(indice)
                                        if (borrador.isEmpty()) {
                                            mostrarBuscador = true
                                        }
                                    }) {
                                        Text("Quitar", color = RojoError)
                                    }
                                }
                            }
                            FilaMonto(
                                etiqueta = "Total acumulado",
                                monto = pesos(
                                    borrador.sumOf {
                                        it.subtotalCentavos
                                    }
                                ) + if (borrador.any {
                                    it.porPesar
                                }) " + por pesar" else "",
                                negrita = true
                            )
                        }
                        if (sugerenciaPedidoVisible != null) {
                            val sugerido = sugerenciaPedidoVisible
                            Spacer(Modifier.height(6.dp))
                            Row(
                                verticalAlignment =
                                    Alignment.CenterVertically,
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        alcance.launch {
                                            registrarEventoMuse(
                                                db,
                                                TipoEventoMuse
                                                    .SUGERENCIA_ACEPTADA,
                                                detalle =
                                                    sugerido.nombre,
                                                valorCentavos =
                                                    sugerido
                                                        .precioCentavos
                                            )
                                        }
                                        if (unidadVentaPedido(
                                                sugerido
                                            ) == Unidad.PIEZA
                                        ) {
                                            borrador.add(
                                                LineaPedidoEntrada(
                                                    productoId =
                                                        sugerido.id,
                                                    nombre =
                                                        nombrePedido(
                                                            sugerido
                                                        ),
                                                    cantidad = 1.0,
                                                    unidad =
                                                        Unidad.PIEZA,
                                                    precioCentavos =
                                                        sugerido
                                                            .precioCentavos,
                                                    unidadVenta =
                                                        Unidad.PIEZA
                                                )
                                            )
                                        } else {
                                            seleccionado = sugerido
                                            unidadElegida =
                                                unidadVentaPedido(
                                                    sugerido
                                                )
                                            mostrarBuscador = true
                                        }
                                        error = null
                                    },
                                    label = {
                                        Text(
                                            "Usualmente con " +
                                                nombrePedido(sugerido) +
                                                " · " +
                                                pesos(
                                                    sugerido
                                                        .precioCentavos
                                                ) +
                                                sufijoUnidad(
                                                    unidadVentaPedido(
                                                        sugerido
                                                    )
                                                )
                                        )
                                    }
                                )
                                TextButton(onClick = {
                                    alcance.launch {
                                        registrarEventoMuse(
                                            db,
                                            TipoEventoMuse
                                                .SUGERENCIA_DESCARTADA,
                                            detalle = sugerido.nombre
                                        )
                                    }
                                    sugerenciaDescartada =
                                        claveSugerenciaPedido
                                }) { Text("✕") }
                            }
                        }
                        if (!mostrarBuscador) {
                            Spacer(Modifier.height(6.dp))
                            BotonSecundarioGarza(
                                texto = "＋ Agregar más productos",
                                onClick = {
                                    mostrarBuscador = true
                                    error = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (mostrarBuscador) {
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = buscar,
                                onValueChange = { buscar = it },
                                label = {
                                    Text(
                                        if (borrador.isEmpty())
                                            "Buscar producto"
                                        else "Buscar otro producto"
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                "Toca el producto y luego pon " +
                                    "cantidad y unidad.",
                                color = CafeClaro,
                                fontSize = 13.sp
                            )
                        }
                    }
                    items(
                        if (mostrarBuscador) resultados else emptyList(),
                        key = { it.id }
                    ) { producto ->
                        val esSeleccionado =
                            seleccionado?.id == producto.id
                        OutlinedButton(
                            onClick = {
                                seleccionado = producto
                                unidadElegida = unidadVentaPedido(producto)
                                error = null
                            },
                            modifier = Modifier.fillMaxWidth()
                                .then(
                                    if (esSeleccionado) Modifier
                                        .background(
                                            SeleccionGarza,
                                            RoundedCornerShape(14.dp)
                                        )
                                        .border(
                                            2.dp, VerdeOscuro,
                                            RoundedCornerShape(14.dp)
                                        )
                                    else Modifier
                                )
                        ) {
                            Text(
                                (if (esSeleccionado) "✓ " else "") +
                                    "${nombrePedido(producto)} · " +
                                    pesos(producto.precioCentavos) +
                                    sufijoUnidad(unidadVentaPedido(producto)),
                                color = if (esSeleccionado)
                                    SobreSeleccionGarza else CafeGarza,
                                fontWeight = if (esSeleccionado)
                                    FontWeight.Bold
                                else FontWeight.Normal
                            )
                        }
                    }
                    if (seleccionado != null) {
                        item {
                            val producto = seleccionado!!
                            Spacer(Modifier.height(8.dp))
                            // Producto elegido, imposible de
                            // confundir antes de agregarlo.
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = SeleccionGarza
                                )
                            ) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(
                                        "✓ Seleccionado: " +
                                            nombrePedido(producto),
                                        fontWeight = FontWeight.Bold,
                                        color = SobreSeleccionGarza,
                                        fontSize = 18.sp
                                    )
                                    Text(
                                        pesos(producto.precioCentavos) +
                                            sufijoUnidad(unidadVentaPedido(producto)) +
                                            if (unidadElegida !=
                                                unidadVentaPedido(producto)
                                            ) " · en otra unidad: " +
                                                "se cobra al pesar"
                                            else "",
                                        color = SobreSeleccionGarza,
                                        fontSize = 16.sp
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp),
                                verticalArrangement =
                                    Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedTextField(
                                    value = cantidadTexto,
                                    onValueChange = {
                                        cantidadTexto = it
                                    },
                                    label = { Text("Cantidad") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType =
                                            KeyboardType.Decimal
                                    ),
                                    modifier = Modifier.width(150.dp)
                                )
                                listOf(
                                    Unidad.KG to "kg",
                                    Unidad.PIEZA to "piezas",
                                    Unidad.LITRO to "litros"
                                ).forEach { (unidad, etiqueta) ->
                                    FilterChip(
                                        selected =
                                            unidadElegida == unidad,
                                        onClick = {
                                            unidadElegida = unidad
                                        },
                                        label = { Text(etiqueta) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            BotonGrande(
                                texto = "Agregar al pedido",
                                onClick = {
                                    val cantidad = cantidadTexto.trim()
                                        .replace(",", ".")
                                        .toDoubleOrNull()
                                    if (cantidad == null ||
                                        cantidad <= 0
                                    ) {
                                        error = "Pon una cantidad " +
                                            "mayor que 0"
                                    } else {
                                        val nombreLinea =
                                            nombrePedido(producto)
                                        val porPesarLinea =
                                            unidadElegida !=
                                                unidadVentaPedido(producto)
                                        val indiceExistente =
                                            borrador.indexOfFirst {
                                                it.nombre == nombreLinea &&
                                                    it.unidad ==
                                                    unidadElegida &&
                                                    it.porPesar ==
                                                    porPesarLinea &&
                                                    it.precioCentavos ==
                                                    producto.precioCentavos
                                            }
                                        if (indiceExistente >= 0) {
                                            val anterior =
                                                borrador[indiceExistente]
                                            borrador[indiceExistente] =
                                                anterior.copy(
                                                    cantidad =
                                                        anterior.cantidad +
                                                        cantidad
                                                )
                                        } else {
                                            borrador.add(
                                                LineaPedidoEntrada(
                                                    productoId = producto.id,
                                                    nombre = nombreLinea,
                                                    cantidad = cantidad,
                                                    unidad = unidadElegida,
                                                    precioCentavos =
                                                        producto
                                                            .precioCentavos,
                                                    porPesar =
                                                        porPesarLinea,
                                                    unidadVenta =
                                                        unidadVentaPedido(producto),
                                                    cantidadPedida =
                                                        if (porPesarLinea)
                                                            cantidad
                                                        else 0.0,
                                                    unidadPedida =
                                                        if (porPesarLinea)
                                                            unidadElegida
                                                        else ""
                                                )
                                            )
                                        }
                                        seleccionado = null
                                        buscar = ""
                                        cantidadTexto = ""
                                        mostrarBuscador = false
                                        error = null
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    item {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = nota,
                            onValueChange = { nota = it },
                            label = { Text("Nota (opcional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        FilaMonto(
                            etiqueta = "Total del pedido",
                            monto = pesos(
                                borrador.sumOf { it.subtotalCentavos }
                            ) + if (borrador.any { it.porPesar })
                                " + por pesar" else "",
                            negrita = true
                        )
                        if (abonadoInicial > 0) {
                            FilaMonto(
                                etiqueta = "Ya abonado",
                                monto = pesos(abonadoInicial)
                            )
                        }
                        if (!pagadoCompleto) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "¿Dejó abono? (opcional)",
                                fontWeight = FontWeight.Bold,
                                color = CafeGarza
                            )
                            Text(
                                "Vacío = sin abono. Si liquida " +
                                    "todo por adelantado queda " +
                                    "\"Pagado · falta entregar\", " +
                                    "no se marca entregado.",
                                color = CafeClaro, fontSize = 13.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = abonoTexto,
                                onValueChange = {
                                    abonoTexto = it
                                },
                                label = { Text("Abono ($)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType =
                                        KeyboardType.Decimal
                                ),
                                modifier = Modifier.width(200.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    FormaPago.EFECTIVO to "Efectivo",
                                    FormaPago.TARJETA to "Tarjeta",
                                    FormaPago.TRANSFERENCIA to
                                        "Transferencia"
                                ).forEach { (forma, etiqueta) ->
                                    FilterChip(
                                        selected =
                                            abonoForma == forma,
                                        onClick = {
                                            abonoForma = forma
                                        },
                                        label = { Text(etiqueta) }
                                    )
                                }
                            }
                        } else {
                            Text(
                                "Pagado completo: el total ya " +
                                    "no se puede cambiar.",
                                color = VerdeOscuro,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (fecha < hoy) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "⚠ Esa fecha ya pasó (" +
                                    fechaLegible(fecha) +
                                    "). Revisa si es la correcta; " +
                                    "igual se puede guardar.",
                                color = RojoError,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        AvisoCapacidadPedido(
                            fecha = fecha,
                            hora = hora,
                            borrador = borrador,
                            pedidosExistentes = pedidosExistentes,
                            lineasExistentes = lineasExistentes,
                            excluirPedidoId = inicial?.id,
                            limiteKgHora = limiteKgHora
                        )
                        if (error != null) {
                            Text(error!!, color = RojoError)
                        }
                    }
                }
            }
        },
        confirmButton = {
            BotonGrande(
                texto = if (inicial == null) "Guardar pedido"
                else "Guardar cambios",
                onClick = {
                    val totalBorrador = borrador.sumOf {
                        it.subtotalCentavos
                    }
                    val hayPorPesarBorrador =
                        borrador.any { it.porPesar }
                    val saldoBorrador = totalBorrador -
                        abonadoInicial
                    val abono = if (abonoTexto.isBlank()) 0L
                        else textoAPesosCentavos(abonoTexto)
                    when {
                        cliente.isBlank() ->
                            error = "Pon el nombre del cliente"
                        normalizarFechaPedido(fecha) == null ->
                            error = "Esa fecha no es válida: " +
                                "tócala y elige el día en " +
                                "el calendario"
                        seleccionado != null ->
                            error = "Toca Agregar al pedido para " +
                                "incluir ese producto, o busca otro"
                        borrador.isEmpty() ->
                            error = "Agrega al menos un producto"
                        pagadoCompleto && inicial != null &&
                            totalBorrador !=
                            inicial.totalCentavos ->
                            error = "Ya está pagado completo: " +
                                "el total no se puede cambiar"
                        !hayPorPesarBorrador &&
                            totalBorrador < abonadoInicial ->
                            error = "El total no puede quedar " +
                                "abajo de lo ya abonado (" +
                                pesos(abonadoInicial) + ")"
                        abono == null || abono < 0 ->
                            error = "Revisa el monto del abono"
                        abono > saldoBorrador.coerceAtLeast(0) ->
                            error = "El abono pasa del saldo (" +
                                pesos(
                                    saldoBorrador.coerceAtLeast(0)
                                ) + ")"
                        hayPorPesarBorrador && abono > 0 &&
                            abono >= saldoBorrador ->
                            error = "Con productos por pesar el " +
                                "abono no puede cerrar el " +
                                "saldo sin pesar; deja menos " +
                                "que " + pesos(saldoBorrador)
                        else -> onGuardar(
                            cliente.trim(), telefono.trim(),
                            normalizarFechaPedido(fecha) ?: fecha,
                            hora.padStart(5, '0'), nota.trim(),
                            borrador.toList(), abono, abonoForma
                        )
                    }
                },
                modifier = Modifier.width(240.dp)
            )
        },
        dismissButton = {
            TextButton(onClick = onCancelar) { Text("Cancelar") }
        }
    )

    if (mostrarCalendario) {
        val estadoFecha = rememberDatePickerState(
            initialSelectedDateMillis = try {
                LocalDate.parse(fecha)
                    .atStartOfDay(ZoneOffset.UTC)
                    .toInstant().toEpochMilli()
            } catch (e: Exception) {
                null
            }
        )
        DatePickerDialog(
            onDismissRequest = { mostrarCalendario = false },
            confirmButton = {
                TextButton(onClick = {
                    estadoFecha.selectedDateMillis?.let { millis ->
                        fecha = Instant.ofEpochMilli(millis)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate().toString()
                    }
                    mostrarCalendario = false
                }) { Text("Aceptar") }
            },
            dismissButton = {
                TextButton(onClick = { mostrarCalendario = false }) {
                    Text("Cancelar")
                }
            }
        ) {
            DatePicker(state = estadoFecha, showModeToggle = false)
        }
    }

    if (mostrarReloj) {
        val partes = hora.split(":")
        val estadoHora = rememberTimePickerState(
            initialHour = partes.getOrNull(0)?.toIntOrNull() ?: 12,
            initialMinute = partes.getOrNull(1)?.toIntOrNull() ?: 0,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { mostrarReloj = false },
            title = { Text("Hora de recogida") },
            text = { TimePicker(state = estadoHora) },
            confirmButton = {
                TextButton(onClick = {
                    hora = String.format(
                        "%02d:%02d", estadoHora.hour, estadoHora.minute
                    )
                    mostrarReloj = false
                }) { Text("Aceptar") }
            },
            dismissButton = {
                TextButton(onClick = { mostrarReloj = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun CampoFecha(fecha: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = fechaLegible(fecha),
            onValueChange = {},
            readOnly = true,
            label = { Text("Fecha 📅") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Box(Modifier.matchParentSize().clickable { onClick() })
    }
}

@Composable
private fun CampoHora(hora: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = horaAmPm(hora),
            onValueChange = {},
            readOnly = true,
            label = { Text("Hora 🕐") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Box(Modifier.matchParentSize().clickable { onClick() })
    }
}

// Unidad de venta efectiva en Pedidos: Sope normal es por
// pieza aunque el catalogo viejo diga kg (150 x $3 = $450,
// nunca por pesar). El SQL 14 corrige el dato en la nube.
private fun unidadVentaPedido(producto: Producto): String =
    if (producto.nombre.trim().equals("Sope normal", true))
        Unidad.PIEZA
    else producto.unidad

private fun sufijoUnidad(unidad: String): String = when (unidad) {
    Unidad.PIEZA -> " /pieza"
    Unidad.LITRO -> " /litro"
    else -> " /kg"
}

private fun nombrePedido(producto: Producto): String {
    val variante = producto.variante.trim()
    val nombre = producto.nombre.trim()
    return when {
        variante.isBlank() -> nombre
        nombre.lowercase().contains(variante.lowercase()) -> nombre
        else -> "$nombre $variante"
    }
}

// Normaliza para buscar: minusculas, sin acentos y raiz
// singular de cada palabra (quita s/es final) para que
// "gordita" encuentre "Gorditas" y "sopes" encuentre "Sope".
private fun raizBusqueda(texto: String): String {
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

/*
 * Capacidad de pedidos (compilacion 5): 4 tortilleras hacen
 * 5 kg en 40-60 min cada una, o sea 20-30 kg por hora entre
 * todas. El limite conservador (20 kg/hora, ajustable por el
 * Admin en Apariencia) solo AVISA al capturar/editar y en el
 * resumen por hora; nunca bloquea guardar, porque el cliente
 * manda y a veces se puede apretar la produccion.
 *
 * Que cuenta como kilos:
 * - Lineas en kg (incluidas las por pesar pedidas en kg):
 *   su cantidad.
 * - Piezas de un producto que se vende por kg y van por
 *   pesar (10 largas, 50 gorditas): se estiman a 0.1 kg por
 *   pieza. Es una estimacion cautelosa para no prometer de
 *   mas; el peso real varia segun quien las haga.
 * - Litros por pesar de un producto por kg: 1 litro ~ 1 kg.
 * - Piezas/litros normales (sope por pieza, atole por
 *   litro): no cuentan como kilos de tortillera.
 * Solo cuentan pedidos PENDIENTES: un Listo ya se produjo.
 */
private const val KG_POR_PIEZA_POR_PESAR = 0.1

private fun kgEstimados(
    cantidad: Double,
    unidad: String,
    porPesar: Boolean,
    unidadVenta: String
): Double = when {
    unidad == Unidad.KG -> cantidad
    porPesar && unidad == Unidad.PIEZA &&
        unidadVenta == Unidad.KG ->
        cantidad * KG_POR_PIEZA_POR_PESAR
    porPesar && unidad == Unidad.LITRO &&
        unidadVenta == Unidad.KG -> cantidad
    else -> 0.0
}

private fun kgDeLinea(linea: PedidoLinea): Double = kgEstimados(
    linea.cantidad, linea.unidad, linea.porPesar, linea.unidadVenta
)

private fun kgDeEntrada(linea: LineaPedidoEntrada): Double =
    kgEstimados(
        linea.cantidad, linea.unidad, linea.porPesar,
        linea.unidadVenta
    )

private fun formatoKg(kg: Double): String =
    if (kg == kg.roundToLong().toDouble()) "${kg.roundToLong()} kg"
    else String.format(Locale.US, "%.1f", kg) + " kg"

private fun horaEntera(hora: String): Int =
    (hora.substringBefore(":").toIntOrNull() ?: 12).coerceIn(0, 23)

private fun kgComprometidos(
    fecha: String,
    hora: Int,
    pedidos: List<Pedido>,
    lineasPorPedido: Map<Long, List<PedidoLinea>>,
    excluirPedidoId: Long? = null
): Double = pedidos
    .filter {
        it.fechaRecogida == fecha &&
            it.estado == EstadoPedido.PENDIENTE &&
            horaEntera(it.horaRecogida) == hora &&
            it.id != excluirPedidoId
    }
    .sumOf { pedido ->
        lineasPorPedido[pedido.id].orEmpty().sumOf { kgDeLinea(it) }
    }

// Kilos comprometidos por hora del dia elegido, para ver de
// un vistazo que horas ya estan llenas antes de anotar mas.
@Composable
private fun TarjetaCapacidadDia(
    fecha: String,
    pedidos: List<Pedido>,
    lineasPorPedido: Map<Long, List<PedidoLinea>>,
    limiteKgHora: Double
) {
    val porHora = pedidos
        .filter {
            it.fechaRecogida == fecha &&
                it.estado == EstadoPedido.PENDIENTE
        }
        .groupBy { horaEntera(it.horaRecogida) }
        .mapValues { (_, delHora) ->
            delHora.sumOf { pedido ->
                lineasPorPedido[pedido.id].orEmpty()
                    .sumOf { kgDeLinea(it) }
            }
        }
        .filterValues { it > 0 }
        .entries.sortedBy { it.key }
    if (porHora.isEmpty()) return
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = SuperficieGarza
        )
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                "Kilos comprometidos por hora",
                fontWeight = FontWeight.Bold,
                color = VerdeOscuro,
                fontSize = 17.sp
            )
            Text(
                "Límite " + formatoKg(limiteKgHora) +
                    "/hora · solo pedidos pendientes; las " +
                    "piezas por pesar se estiman a 0.1 kg c/u",
                color = CafeClaro,
                fontSize = 13.sp
            )
            porHora.forEach { (hora, kg) ->
                val pasa = kg > limiteKgHora
                FilaMonto(
                    etiqueta = horaAmPm("$hora:00") + "–" +
                        horaAmPm("${(hora + 1) % 24}:00"),
                    monto = formatoKg(kg) +
                        if (pasa) " ⚠ pasa el límite" else "",
                    negrita = pasa,
                    color = if (pasa) RojoError else CafeGarza
                )
            }
        }
    }
}

// Aviso al capturar/editar: cuanto lleva esa hora, cuanto
// sumaria este pedido y, si pasa el límite, la siguiente
// hora con espacio. Nunca bloquea Guardar.
@Composable
private fun AvisoCapacidadPedido(
    fecha: String,
    hora: String,
    borrador: List<LineaPedidoEntrada>,
    pedidosExistentes: List<Pedido>,
    lineasExistentes: Map<Long, List<PedidoLinea>>,
    excluirPedidoId: Long?,
    limiteKgHora: Double
) {
    val kgEste = borrador.sumOf { kgDeEntrada(it) }
    if (kgEste <= 0) return
    val horaElegida = horaEntera(hora)
    val kgOtros = kgComprometidos(
        fecha, horaElegida, pedidosExistentes, lineasExistentes,
        excluirPedidoId
    )
    val kgTotal = kgOtros + kgEste
    val hayEstimadas = borrador.any {
        it.porPesar && it.unidad == Unidad.PIEZA &&
            it.unidadVenta == Unidad.KG
    }
    val notaEstimadas = if (hayEstimadas) {
        " Las piezas por pesar se estiman a 0.1 kg cada una."
    } else ""
    Spacer(Modifier.height(8.dp))
    if (kgTotal > limiteKgHora) {
        val sugerencia = (horaElegida + 1..20).firstOrNull { h ->
            kgComprometidos(
                fecha, h, pedidosExistentes, lineasExistentes,
                excluirPedidoId
            ) + kgEste <= limiteKgHora
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(
                containerColor = SuperficieGarza
            )
        ) {
            Column(Modifier.padding(12.dp)) {
                Text(
                    "⚠ Esa hora ya lleva " + formatoKg(kgOtros) +
                        " comprometidos; con este pedido (" +
                        formatoKg(kgEste) + ") serían " +
                        formatoKg(kgTotal) + " y el límite es " +
                        formatoKg(limiteKgHora) +
                        "/hora. Puede que no alcance a estar " +
                        "listo a tiempo." + notaEstimadas,
                    color = RojoError,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (sugerencia != null) {
                        val kgSugerencia = kgComprometidos(
                            fecha, sugerencia, pedidosExistentes,
                            lineasExistentes, excluirPedidoId
                        )
                        "Sugerencia: a las " +
                            horaAmPm("$sugerencia:00") +
                            " hay espacio (" +
                            formatoKg(kgSugerencia) +
                            " comprometidos). Igual puedes " +
                            "guardarlo a la hora elegida."
                    } else {
                        "Ninguna hora mas tarde hoy (hasta las " +
                            "8:00 PM) tiene espacio para todo " +
                            "este pedido. Igual puedes " +
                            "guardarlo a la hora elegida."
                    },
                    color = CafeGarza
                )
            }
        }
    } else {
        Text(
            "Capacidad " +
                horaAmPm("$horaElegida:00") + ": " +
                formatoKg(kgOtros) + " comprometidos + " +
                formatoKg(kgEste) + " de este pedido = " +
                formatoKg(kgTotal) + " (limite " +
                formatoKg(limiteKgHora) + "/hora)." +
                notaEstimadas,
            color = CafeClaro,
            fontSize = 14.sp
        )
    }
}

// Alta paso a paso (compilacion 32): una pregunta por
// pantalla. Muchas preguntas al mismo tiempo abruman y en
// papel se anota mas rapido; asi el alta compite con papel.
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DialogoPedidoPasoAPaso(
    db: AppDatabase,
    fechaInicial: String,
    onCancelar: () -> Unit,
    onGuardar: (
        cliente: String, telefono: String, fecha: String,
        hora: String, nota: String,
        lineas: List<LineaPedidoEntrada>,
        abonoCentavos: Long, abonoFormaPago: String
    ) -> Unit
) {
    val hoy = hoyFechaDia()
    val manana = LocalDate.parse(hoy).plusDays(1).toString()
    var paso by remember { mutableStateOf(0) }
    // Telemetria Muse (33): tiempo por paso y retrocesos.
    val alcanceTel = rememberCoroutineScope()
    var pasoPrevioTel by remember { mutableStateOf(0) }
    var inicioPasoTel by remember {
        mutableStateOf(System.currentTimeMillis())
    }
    LaunchedEffect(paso) {
        val ahoraTel = System.currentTimeMillis()
        if (paso != pasoPrevioTel) {
            val msTel = ahoraTel - inicioPasoTel
            val previoTel = pasoPrevioTel
            alcanceTel.launch {
                registrarEventoMuse(
                    db, TipoEventoMuse.TIEMPO_PASO,
                    detalle = "PEDIDO_$previoTel",
                    valorCentavos = msTel, cantidad = 1
                )
                if (paso < previoTel) registrarEventoMuse(
                    db, TipoEventoMuse.RETROCESO_WIZARD,
                    detalle = "PEDIDO_$paso", cantidad = 1
                )
            }
            pasoPrevioTel = paso
            inicioPasoTel = ahoraTel
        }
    }
    var cliente by remember { mutableStateOf("") }
    var telefono by remember { mutableStateOf("") }
    var fecha by remember { mutableStateOf(fechaInicial) }
    var hora by remember { mutableStateOf("12:00") }
    var nota by remember { mutableStateOf("") }
    var abonoTexto by remember { mutableStateOf("") }
    var abonoForma by remember { mutableStateOf(FormaPago.EFECTIVO) }
    var buscar by remember { mutableStateOf("") }
    var cantidadTexto by remember { mutableStateOf("") }
    var seleccionado by remember { mutableStateOf<Producto?>(null) }
    var unidadElegida by remember { mutableStateOf(Unidad.KG) }
    var error by remember { mutableStateOf<String?>(null) }
    var mostrarCalendario by remember { mutableStateOf(false) }
    var mostrarReloj by remember { mutableStateOf(false) }
    var confirmarCancelar by remember { mutableStateOf(false) }
    val borrador = remember {
        mutableStateListOf<LineaPedidoEntrada>()
    }
    val productos by db.productoDao().activosTodos()
        .collectAsState(initial = emptyList())
    val conocidosCrudos by db.pedidoDao().clientesConocidos()
        .collectAsState(initial = emptyList())
    val sugerencias = if (cliente.isBlank()) emptyList()
    else conocidosCrudos.map { it.nombre.trim() }
        .filter {
            it.isNotBlank() &&
                it.contains(cliente.trim(), ignoreCase = true) &&
                !it.equals(cliente.trim(), ignoreCase = true)
        }.distinctBy { it.lowercase() }.take(4)
    val resultados = if (buscar.isBlank()) emptyList()
    else {
        val termino = raizBusqueda(buscar)
        productos.filter { producto ->
            val texto = raizBusqueda(
                producto.nombre + " " + producto.variante
            )
            termino.split(" ").filter { it.isNotBlank() }
                .all { texto.contains(it) }
        }.distinctBy {
            raizBusqueda(it.nombre) + "|" +
                raizBusqueda(it.variante) + "|" +
                it.precioCentavos + "|" + it.unidad
        }.take(6)
    }
    val tituloPaso = when (paso) {
        0 -> "¿A nombre de quién?"
        1 -> "¿Cuándo recoge?"
        2 -> "¿Qué pedido?"
        3 -> "¿Cuánto?"
        4 -> "¿Agregar más productos?"
        5 -> "¿Deja algún abono?"
        6 -> "¿Número de contacto?"
        7 -> "¿Alguna nota?"
        else -> "Revisa y guarda"
    }
    // Compilacion 33: tocar fuera (o atras) NO cierra el
    // alta; solo Cancelar sale, y si ya hay datos capturados
    // pide confirmacion para no perderlos por un toque.
    val hayDatos = cliente.isNotBlank() ||
        telefono.isNotBlank() || nota.isNotBlank() ||
        abonoTexto.isNotBlank() || buscar.isNotBlank() ||
        cantidadTexto.isNotBlank() || borrador.isNotEmpty() ||
        seleccionado != null || fecha != fechaInicial ||
        hora != "12:00" || abonoForma != FormaPago.EFECTIVO
    // Alto del contenido segun la pantalla: en tablet
    // horizontal el resumen final se desplaza por dentro y
    // los botones (Guardar/Cancelar) quedan siempre visibles
    // fuera del scroll, nunca cortados.
    val altoContenido = (LocalConfiguration.current
        .screenHeightDp - 190).coerceIn(160, 420).dp
    AlertDialog(
        onDismissRequest = { },
        properties = DialogProperties(
            dismissOnClickOutside = false,
            dismissOnBackPress = false
        ),
        title = {
            Text("Nuevo pedido · " + tituloPaso)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = altoContenido)
                    .verticalScroll(rememberScrollState())
            ) {
                when (paso) {
                    0 -> {
                        OutlinedTextField(
                            value = cliente,
                            onValueChange = {
                                cliente = it; error = null
                            },
                            label = { Text("A nombre de") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        sugerencias.forEach { nombre ->
                            Spacer(Modifier.height(6.dp))
                            FilterChip(
                                selected = false,
                                onClick = { cliente = nombre },
                                label = { Text(nombre) }
                            )
                        }
                    }
                    1 -> {
                        FlowRow(
                            horizontalArrangement =
                                Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = fecha == hoy,
                                onClick = { fecha = hoy },
                                label = { Text("Hoy") }
                            )
                            FilterChip(
                                selected = fecha == manana,
                                onClick = { fecha = manana },
                                label = { Text("Mañana") }
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        CampoFecha(fecha) {
                            mostrarCalendario = true
                        }
                        Spacer(Modifier.height(8.dp))
                        CampoHora(hora) { mostrarReloj = true }
                    }
                    2 -> {
                        if (borrador.isNotEmpty()) {
                            Text(
                                "Ya lleva: " + borrador.joinToString {
                                    formatoCantidad(
                                        it.cantidad, it.unidad
                                    ) + " " + it.nombre
                                },
                                color = CafeClaro, fontSize = 14.sp
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        OutlinedTextField(
                            value = buscar,
                            onValueChange = {
                                buscar = it; error = null
                            },
                            label = { Text("Pedido") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        resultados.forEach { producto ->
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = {
                                    seleccionado = producto
                                    unidadElegida =
                                        unidadVentaPedido(producto)
                                    cantidadTexto = ""
                                    error = null
                                    paso = 3
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    nombrePedido(producto) + " · " +
                                        pesos(producto.precioCentavos) +
                                        sufijoUnidad(
                                            unidadVentaPedido(producto)
                                        )
                                )
                            }
                        }
                    }
                    3 -> {
                        val producto = seleccionado
                        if (producto == null) {
                            Text("Elige primero el producto.")
                        } else {
                            Text(
                                nombrePedido(producto) + " · " +
                                    pesos(producto.precioCentavos) +
                                    sufijoUnidad(
                                        unidadVentaPedido(producto)
                                    ),
                                fontWeight = FontWeight.Bold,
                                color = CafeGarza, fontSize = 18.sp
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = cantidadTexto,
                                onValueChange = {
                                    cantidadTexto = it
                                    error = null
                                },
                                label = { Text("Cantidad") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType =
                                        KeyboardType.Decimal
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Unidad",
                                fontWeight = FontWeight.Bold,
                                color = CafeGarza
                            )
                            FlowRow(
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    Unidad.KG to "kg",
                                    Unidad.PIEZA to "piezas",
                                    Unidad.LITRO to "litros"
                                ).forEach { (unidad, etiqueta) ->
                                    FilterChip(
                                        selected =
                                            unidadElegida == unidad,
                                        onClick = {
                                            unidadElegida = unidad
                                        },
                                        label = { Text(etiqueta) }
                                    )
                                }
                            }
                            if (unidadElegida !=
                                unidadVentaPedido(producto)
                            ) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Se vende por " +
                                        unidadVentaPedido(producto) +
                                        ": se cobra al pesar.",
                                    color = CafeClaro,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                    4 -> {
                        borrador.forEach { linea ->
                            Text(
                                formatoCantidad(
                                    linea.cantidad, linea.unidad
                                ) + " " + linea.nombre +
                                    if (linea.porPesar)
                                        " · por pesar"
                                    else " · " + pesos(
                                        linea.subtotalCentavos
                                    )
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Total: " + pesos(
                                borrador.sumOf {
                                    it.subtotalCentavos
                                }
                            ),
                            fontWeight = FontWeight.Bold,
                            color = CafeGarza
                        )
                    }
                    5 -> {
                        OutlinedTextField(
                            value = abonoTexto,
                            onValueChange = {
                                abonoTexto = it; error = null
                            },
                            label = {
                                Text("Abono (vacío = sin abono)")
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement =
                                Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                FormaPago.EFECTIVO to "Efectivo",
                                FormaPago.TRANSFERENCIA to
                                    "Transferencia",
                                FormaPago.TARJETA to "Tarjeta"
                            ).forEach { (forma, etiqueta) ->
                                FilterChip(
                                    selected = abonoForma == forma,
                                    onClick = { abonoForma = forma },
                                    label = { Text(etiqueta) }
                                )
                            }
                        }
                    }
                    6 -> {
                        OutlinedTextField(
                            value = telefono,
                            onValueChange = {
                                telefono = it.filter { c ->
                                    c.isDigit()
                                }.take(10)
                                error = null
                            },
                            label = {
                                Text("Teléfono 10 dígitos")
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Phone
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "Puede quedar vacío.",
                            color = CafeClaro, fontSize = 13.sp
                        )
                    }
                    7 -> {
                        OutlinedTextField(
                            value = nota,
                            onValueChange = { nota = it },
                            label = { Text("Nota (opcional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    else -> {
                        Text(
                            "Toca un renglón para corregirlo.",
                            color = CafeClaro, fontSize = 13.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        listOf(
                            0 to ("Cliente: " + cliente),
                            1 to ("Recoge: " +
                                fechaLegible(fecha) + " " +
                                horaAmPm(hora)),
                            2 to ("Productos: " +
                                borrador.joinToString {
                                    formatoCantidad(
                                        it.cantidad, it.unidad
                                    ) + " " + it.nombre
                                }),
                            5 to ("Abono: " +
                                if (abonoTexto.isBlank())
                                    "sin abono"
                                else "$" + abonoTexto),
                            6 to ("Teléfono: " +
                                telefono.ifBlank { "sin teléfono" }),
                            7 to ("Nota: " +
                                nota.ifBlank { "sin nota" })
                        ).forEach { (destino, texto) ->
                            OutlinedButton(
                                onClick = { paso = destino },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(texto) }
                            Spacer(Modifier.height(4.dp))
                        }
                        Text(
                            "Total: " + pesos(
                                borrador.sumOf {
                                    it.subtotalCentavos
                                }
                            ) + if (borrador.any { it.porPesar })
                                " + por pesar" else "",
                            fontWeight = FontWeight.Bold,
                            color = CafeGarza, fontSize = 18.sp
                        )
                    }
                }
                if (error != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(error!!, color = RojoError)
                }
            }
        },
        confirmButton = {
            when (paso) {
                4 -> Row(
                    horizontalArrangement =
                        Arrangement.spacedBy(8.dp)
                ) {
                    BotonSecundarioGarza(
                        texto = "Sí, otro",
                        onClick = {
                            buscar = ""; paso = 2
                        }
                    )
                    BotonGrande(
                        texto = "No, seguir",
                        onClick = { paso = 5 }
                    )
                }
                8 -> BotonGrande(
                    texto = "Guardar pedido",
                    onClick = {
                        val abono = if (abonoTexto.isBlank()) 0L
                        else textoAPesosCentavos(abonoTexto)
                        when {
                            cliente.isBlank() -> {
                                error = "Pon el nombre del cliente"
                                paso = 0
                            }
                            borrador.isEmpty() -> {
                                error = "Agrega un producto"
                                paso = 2
                            }
                            telefono.isNotEmpty() &&
                                telefono.length != 10 -> {
                                error = "El teléfono debe " +
                                    "tener 10 dígitos"
                                paso = 6
                            }
                            abono == null || abono < 0 ->
                                error = "Revisa el abono"
                            else -> onGuardar(
                                cliente.trim(), telefono.trim(),
                                fecha, hora, nota.trim(),
                                borrador.toList(), abono,
                                abonoForma
                            )
                        }
                    }
                )
                else -> BotonGrande(
                    texto = "Aceptar",
                    onClick = {
                        when (paso) {
                            0 -> if (cliente.isBlank()) {
                                error = "Pon el nombre del cliente"
                            } else paso = 1
                            1 -> paso = 2
                            2 -> error =
                                "Toca el producto de la lista"
                            3 -> {
                                val producto = seleccionado
                                val cantidad = cantidadTexto.trim()
                                    .replace(",", ".")
                                    .toDoubleOrNull()
                                if (producto == null) {
                                    paso = 2
                                } else if (cantidad == null ||
                                    cantidad <= 0
                                ) {
                                    error = "Pon una cantidad " +
                                        "mayor que 0"
                                } else {
                                    val porPesarLinea =
                                        unidadElegida !=
                                            unidadVentaPedido(
                                                producto
                                            )
                                    borrador.add(
                                        LineaPedidoEntrada(
                                            productoId = producto.id,
                                            nombre = nombrePedido(
                                                producto
                                            ),
                                            cantidad = cantidad,
                                            unidad = unidadElegida,
                                            precioCentavos =
                                                producto.precioCentavos,
                                            porPesar = porPesarLinea,
                                            unidadVenta =
                                                unidadVentaPedido(
                                                    producto
                                                ),
                                            cantidadPedida =
                                                if (porPesarLinea)
                                                    cantidad else 0.0,
                                            unidadPedida =
                                                if (porPesarLinea)
                                                    unidadElegida
                                                else ""
                                        )
                                    )
                                    seleccionado = null
                                    buscar = ""
                                    cantidadTexto = ""
                                    error = null
                                    paso = 4
                                }
                            }
                            5 -> {
                                val abono =
                                    if (abonoTexto.isBlank()) 0L
                                    else textoAPesosCentavos(
                                        abonoTexto
                                    )
                                if (abono == null || abono < 0) {
                                    error = "Revisa el abono"
                                } else paso = 6
                            }
                            6 -> if (telefono.isNotEmpty() &&
                                telefono.length != 10
                            ) {
                                error = "El teléfono debe " +
                                    "tener 10 dígitos"
                            } else paso = 7
                            7 -> paso = 8
                            else -> paso = 8
                        }
                    }
                )
            }
        },
        dismissButton = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (paso > 0) {
                    TextButton(onClick = {
                        error = null
                        paso = when (paso) {
                            3 -> 2
                            4 -> 2
                            else -> paso - 1
                        }
                    }) { Text("Atrás") }
                }
                TextButton(onClick = {
                    if (hayDatos) confirmarCancelar = true
                    else onCancelar()
                }) {
                    Text("Cancelar")
                }
            }
        }
    )
    if (confirmarCancelar) {
        AlertDialog(
            onDismissRequest = { confirmarCancelar = false },
            title = { Text("¿Descartar este pedido?") },
            text = {
                Text(
                    "Se perderá lo capturado hasta ahora."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmarCancelar = false
                    onCancelar()
                }) { Text("Sí, descartar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmarCancelar = false
                }) { Text("Seguir capturando") }
            }
        )
    }
    if (mostrarCalendario) {
        val estadoFecha = rememberDatePickerState(
            initialSelectedDateMillis = try {
                LocalDate.parse(fecha)
                    .atStartOfDay(ZoneOffset.UTC)
                    .toInstant().toEpochMilli()
            } catch (e: Exception) {
                null
            }
        )
        DatePickerDialog(
            onDismissRequest = { mostrarCalendario = false },
            confirmButton = {
                TextButton(onClick = {
                    estadoFecha.selectedDateMillis?.let { millis ->
                        fecha = Instant.ofEpochMilli(millis)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate().toString()
                    }
                    mostrarCalendario = false
                }) { Text("Aceptar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    mostrarCalendario = false
                }) { Text("Cancelar") }
            }
        ) {
            DatePicker(state = estadoFecha, showModeToggle = false)
        }
    }
    if (mostrarReloj) {
        val partes = hora.split(":")
        val estadoHora = rememberTimePickerState(
            initialHour = partes.getOrNull(0)?.toIntOrNull() ?: 12,
            initialMinute = partes.getOrNull(1)?.toIntOrNull() ?: 0,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { mostrarReloj = false },
            title = { Text("Hora de recogida") },
            text = { TimePicker(state = estadoHora) },
            confirmButton = {
                TextButton(onClick = {
                    hora = String.format(
                        "%02d:%02d", estadoHora.hour,
                        estadoHora.minute
                    )
                    mostrarReloj = false
                }) { Text("Aceptar") }
            },
            dismissButton = {
                TextButton(onClick = { mostrarReloj = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}
