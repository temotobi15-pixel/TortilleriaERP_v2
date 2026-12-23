package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.EncuestaAptitud
import com.garza.tortilleriaerp.data.EstadoTarea
import com.garza.tortilleriaerp.data.MomentoTarea
import com.garza.tortilleriaerp.data.TipoEventoMuse
import com.garza.tortilleriaerp.data.registrarEventoMuse
import com.garza.tortilleriaerp.data.Rol
import com.garza.tortilleriaerp.data.TareaActividad
import com.garza.tortilleriaerp.data.Usuario
import com.garza.tortilleriaerp.data.programarSubidaActividades
import com.garza.tortilleriaerp.data.sincronizarCatalogo
import com.garza.tortilleriaerp.util.horaAmPm
import com.garza.tortilleriaerp.util.horaTexto
import com.garza.tortilleriaerp.util.hoyFechaDia
import com.garza.tortilleriaerp.util.normalizarFechaPedido
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Actividades (compilacion 12): checklist por empleado.
 * - Cada empleado ve SUS tareas por hora/bloque y marca
 *   cumpli / no cumpli (queda la hora en que marco).
 * - Admin crea tareas, las asigna a cualquier empleado sin
 *   importar su rol (uno o varios), con fecha y hora, y
 *   recurrentes cada hora (barrer/mostrador) como serie.
 * - Admin ve el tablero completo con filtros hoy/manana,
 *   empleado y solo pendientes, y las encuestas.
 * - Encuesta corta de aptitudes 1-5 por empleado.
 * Todo se guarda primero en el aparato y sincroniza solo;
 * sin internet el checklist funciona igual.
 */
private enum class VistaActividades {
    MIS_TAREAS, ENCUESTA, TABLERO, NUEVA, ENCUESTAS
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActividadesScreen(
    db: AppDatabase,
    usuario: Usuario,
    onVolver: () -> Unit
) {
    val alcance = rememberCoroutineScope()
    val esAdmin = usuario.rol == Rol.ADMIN
    // Jefa asigna actividades y ve el tablero (13).
    val puedeAsignar = esAdmin || usuario.rol == Rol.JEFA
    val hoy = hoyFechaDia()
    val manana = LocalDate.parse(hoy).plusDays(1).toString()
    val ayer = LocalDate.parse(hoy).minusDays(1).toString()
    val en7 = LocalDate.parse(hoy).plusDays(7).toString()
    val esJefa = usuario.rol == Rol.JEFA
    var vista by remember {
        mutableStateOf(
            // Jefa: solo Todas las tareas y Nueva tarea (14).
            if (esJefa) VistaActividades.TABLERO
            else VistaActividades.MIS_TAREAS
        )
    }
    var mensaje by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            sincronizarCatalogo(db)
            delay(45_000)
        }
    }
    val tareas by db.tareaActividadDao().entreDias(ayer, en7)
        .collectAsState(initial = emptyList())
    val usuarios by db.usuarioDao().todos()
        .collectAsState(initial = emptyList())
    val empleados = usuarios.filter { it.activo }
    val encuestas by db.encuestaAptitudDao().todas()
        .collectAsState(initial = emptyList())

    fun marcar(tarea: TareaActividad, estado: String) {
        alcance.launch {
            val ahora = System.currentTimeMillis()
            db.tareaActividadDao().actualizar(
                tarea.copy(
                    estado = estado,
                    marcadaEn = if (estado == EstadoTarea.PENDIENTE)
                        0 else ahora,
                    actualizadoEn = ahora,
                    pendienteSubir = true
                )
            )
            programarSubidaActividades(db)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        EncabezadoGarza(titulo = "Actividades", onVolver = onVolver)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!esJefa) FilterChip(
                    selected = vista == VistaActividades.MIS_TAREAS,
                    onClick = { vista = VistaActividades.MIS_TAREAS },
                    label = { Text("Mis tareas") }
                )
                if (!esJefa) FilterChip(
                    selected = vista == VistaActividades.ENCUESTA,
                    onClick = { vista = VistaActividades.ENCUESTA },
                    label = { Text("Mi encuesta") }
                )
                if (puedeAsignar) {
                    FilterChip(
                        selected = vista == VistaActividades.TABLERO,
                        onClick = { vista = VistaActividades.TABLERO },
                        label = { Text("Todas las tareas") }
                    )
                    FilterChip(
                        selected = vista == VistaActividades.NUEVA,
                        onClick = { vista = VistaActividades.NUEVA },
                        label = { Text("Nueva tarea") }
                    )
                }
                if (esAdmin) {
                    FilterChip(
                        selected = vista == VistaActividades.ENCUESTAS,
                        onClick = { vista = VistaActividades.ENCUESTAS },
                        label = { Text("Encuestas") }
                    )
                }
            }
            if (mensaje != null) {
                Spacer(Modifier.height(6.dp))
                Text(mensaje!!, fontSize = 15.sp, color = VerdeOscuro)
            }
            Spacer(Modifier.height(10.dp))
            when (vista) {
                VistaActividades.MIS_TAREAS -> MisTareas(
                    tareas = tareas.filter {
                        it.asignadoUsuario == usuario.usuario
                    },
                    hoy = hoy,
                    manana = manana,
                    onMarcar = { tarea, estado -> marcar(tarea, estado) }
                )
                VistaActividades.ENCUESTA -> EncuestaPropia(
                    db = db,
                    usuario = usuario,
                    existente = encuestas.firstOrNull {
                        it.usuario == usuario.usuario
                    },
                    onGuardada = {
                        mensaje = "Encuesta guardada. Gracias 💜"
                        vista = VistaActividades.MIS_TAREAS
                    }
                )
                VistaActividades.TABLERO -> if (puedeAsignar) TableroAdmin(
                    tareas = tareas,
                    empleados = empleados,
                    hoy = hoy,
                    manana = manana,
                    onMarcar = { tarea, estado -> marcar(tarea, estado) },
                    onCancelar = { tarea ->
                        alcance.launch {
                            db.tareaActividadDao().actualizar(
                                tarea.copy(
                                    activo = false,
                                    actualizadoEn =
                                        System.currentTimeMillis(),
                                    pendienteSubir = true
                                )
                            )
                            programarSubidaActividades(db)
                        }
                    }
                )
                VistaActividades.NUEVA -> if (puedeAsignar) NuevaTarea(
                    db = db,
                    usuario = usuario,
                    empleados = empleados,
                    hoy = hoy,
                    onCreada = { cuantas ->
                        mensaje = if (cuantas == 1)
                            "Tarea creada y asignada 💜"
                        else "$cuantas tareas creadas y asignadas 💜"
                        vista = VistaActividades.TABLERO
                    }
                )
                VistaActividades.ENCUESTAS -> if (esAdmin)
                    EncuestasAdmin(
                        encuestas = encuestas,
                        empleados = empleados
                    )
            }
        }
    }
}

private fun ordenMomento(tarea: TareaActividad): Int =
    when (tarea.momento) {
        MomentoTarea.TODO_DIA -> 0
        MomentoTarea.FIN_TURNO -> 2
        else -> 1
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MisTareas(
    tareas: List<TareaActividad>,
    hoy: String,
    manana: String,
    onMarcar: (TareaActividad, String) -> Unit
) {
    var verManana by remember { mutableStateOf(false) }
    val fecha = if (verManana) manana else hoy
    // Hoy incluye pendientes de ayer para que no se pierdan.
    val visibles = tareas.filter {
        it.fechaDia == fecha ||
            (!verManana && it.fechaDia < hoy &&
                it.estado == EstadoTarea.PENDIENTE)
    }.sortedWith(
        compareBy<TareaActividad> { it.fechaDia }
            .thenBy { ordenMomento(it) }
            .thenBy { it.horaBloque }
            .thenBy { it.titulo }
    )
    val pendientes = visibles.count {
        it.estado == EstadoTarea.PENDIENTE
    }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !verManana,
                onClick = { verManana = false },
                label = { Text("Hoy") }
            )
            FilterChip(
                selected = verManana,
                onClick = { verManana = true },
                label = { Text("Mañana") }
            )
            Spacer(Modifier.width(8.dp))
            Text(
                if (visibles.isEmpty()) "Sin tareas"
                else "$pendientes pendiente(s) de ${visibles.size}",
                fontSize = 15.sp,
                color = CafeClaro,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        if (visibles.isEmpty()) {
            Text(
                "No tienes tareas asignadas para " +
                    (if (verManana) "mañana." else "hoy.") +
                    " Si falta tu encuesta, está en Mi encuesta.",
                fontSize = 16.sp,
                color = CafeClaro
            )
        }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(visibles, key = { it.id }) { tarea ->
                TarjetaTarea(
                    tarea = tarea,
                    mostrarAsignado = false,
                    hoy = hoy,
                    onMarcar = onMarcar,
                    onCancelar = null
                )
            }
        }
    }
}

@Composable
private fun TarjetaTarea(
    tarea: TareaActividad,
    mostrarAsignado: Boolean,
    hoy: String,
    onMarcar: (TareaActividad, String) -> Unit,
    onCancelar: ((TareaActividad) -> Unit)?
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = SuperficieGarza
        ),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (tarea.estado) {
                        EstadoTarea.CUMPLIDA -> "✅"
                        EstadoTarea.NO_CUMPLIDA -> "❌"
                        else -> "⬜"
                    },
                    fontSize = 20.sp
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tarea.titulo,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = CafeGarza
                    )
                    val partes = mutableListOf<String>()
                    when (tarea.momento) {
                        MomentoTarea.TODO_DIA ->
                            partes.add("Durante todo el día")
                        MomentoTarea.FIN_TURNO ->
                            partes.add("Al final del turno")
                        else -> if (tarea.horaBloque.isNotBlank()) {
                            partes.add(horaAmPm(tarea.horaBloque))
                        }
                    }
                    if (tarea.fechaDia != hoy) {
                        partes.add(tarea.fechaDia)
                    }
                    if (mostrarAsignado) {
                        partes.add(
                            tarea.asignadoNombre.ifBlank {
                                tarea.asignadoUsuario
                            }
                        )
                    }
                    if (tarea.detalle.isNotBlank()) {
                        partes.add(tarea.detalle)
                    }
                    if (partes.isNotEmpty()) {
                        Text(
                            partes.joinToString(" · "),
                            fontSize = 14.sp,
                            color = CafeClaro
                        )
                    }
                    if (tarea.estado != EstadoTarea.PENDIENTE &&
                        tarea.marcadaEn > 0
                    ) {
                        Text(
                            (if (tarea.estado == EstadoTarea.CUMPLIDA)
                                "Cumplida " else "No cumplida ") +
                                horaTexto(tarea.marcadaEn),
                            fontSize = 14.sp,
                            color = VerdeOscuro
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BotonGrande(
                    texto = "Cumplí",
                    onClick = { onMarcar(tarea, EstadoTarea.CUMPLIDA) },
                    modifier = Modifier.weight(1f),
                    habilitado = tarea.estado != EstadoTarea.CUMPLIDA
                )
                BotonSecundarioGarza(
                    texto = "No cumplí",
                    onClick = {
                        onMarcar(tarea, EstadoTarea.NO_CUMPLIDA)
                    },
                    modifier = Modifier.weight(1f),
                    habilitado = tarea.estado != EstadoTarea.NO_CUMPLIDA
                )
                if (tarea.estado != EstadoTarea.PENDIENTE) {
                    BotonSecundarioGarza(
                        texto = "Desmarcar",
                        onClick = {
                            onMarcar(tarea, EstadoTarea.PENDIENTE)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (onCancelar != null) {
                    BotonSecundarioGarza(
                        texto = "Quitar",
                        onClick = { onCancelar(tarea) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TableroAdmin(
    tareas: List<TareaActividad>,
    empleados: List<Usuario>,
    hoy: String,
    manana: String,
    onMarcar: (TareaActividad, String) -> Unit,
    onCancelar: (TareaActividad) -> Unit
) {
    // 0 hoy, 1 manana, 2 proximos 7 dias.
    var rango by remember { mutableStateOf(0) }
    var empleado by remember { mutableStateOf<String?>(null) }
    var soloPendientes by remember { mutableStateOf(false) }
    val visibles = tareas.filter { tarea ->
        val enRango = when (rango) {
            0 -> tarea.fechaDia == hoy ||
                (tarea.fechaDia < hoy &&
                    tarea.estado == EstadoTarea.PENDIENTE)
            1 -> tarea.fechaDia == manana
            else -> tarea.fechaDia >= hoy
        }
        enRango &&
            (empleado == null || tarea.asignadoUsuario == empleado) &&
            (!soloPendientes ||
                tarea.estado == EstadoTarea.PENDIENTE)
    }.sortedWith(
        compareBy<TareaActividad> { it.fechaDia }
            .thenBy { ordenMomento(it) }
            .thenBy { it.horaBloque }
            .thenBy { it.asignadoNombre }
            .thenBy { it.titulo }
    )
    val cumplidas = visibles.count {
        it.estado == EstadoTarea.CUMPLIDA
    }
    val noCumplidas = visibles.count {
        it.estado == EstadoTarea.NO_CUMPLIDA
    }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = rango == 0,
                onClick = { rango = 0 },
                label = { Text("Hoy") }
            )
            FilterChip(
                selected = rango == 1,
                onClick = { rango = 1 },
                label = { Text("Mañana") }
            )
            FilterChip(
                selected = rango == 2,
                onClick = { rango = 2 },
                label = { Text("Próximos") }
            )
            FilterChip(
                selected = soloPendientes,
                onClick = { soloPendientes = !soloPendientes },
                label = { Text("Solo pendientes") }
            )
            FilterChip(
                selected = empleado == null,
                onClick = { empleado = null },
                label = { Text("Todos") }
            )
            empleados.forEach { emp ->
                FilterChip(
                    selected = empleado == emp.usuario,
                    onClick = { empleado = emp.usuario },
                    label = {
                        Text(emp.nombre, fontSize = 18.sp)
                    },
                    modifier = Modifier.height(56.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "${visibles.size} tarea(s) · $cumplidas cumplida(s) · " +
                "$noCumplidas no cumplida(s) · " +
                "${visibles.size - cumplidas - noCumplidas} " +
                "pendiente(s)",
            fontSize = 15.sp,
            color = CafeClaro
        )
        Spacer(Modifier.height(10.dp))
        if (visibles.isEmpty()) {
            Text(
                "Sin tareas con esos filtros. Crea una en " +
                    "Nueva tarea.",
                fontSize = 16.sp,
                color = CafeClaro
            )
        }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(visibles, key = { it.id }) { tarea ->
                TarjetaTarea(
                    tarea = tarea,
                    mostrarAsignado = true,
                    hoy = hoy,
                    onMarcar = onMarcar,
                    onCancelar = onCancelar
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NuevaTarea(
    db: AppDatabase,
    usuario: Usuario,
    empleados: List<Usuario>,
    hoy: String,
    onCreada: (Int) -> Unit
) {
    val alcance = rememberCoroutineScope()
    var titulo by remember { mutableStateOf("") }
    var detalle by remember { mutableStateOf("") }
    var fecha by remember { mutableStateOf(hoy) }
    var hora by remember { mutableStateOf("09:00") }
    val esJefa = usuario.rol == Rol.JEFA
    // Jefa sin hora especifica; Admin puede hora/recurrente.
    var momento by remember {
        mutableStateOf(
            if (esJefa) MomentoTarea.TODO_DIA
            else MomentoTarea.HORA
        )
    }
    var dictado by remember { mutableStateOf<String?>(null) }
    var hasta by remember { mutableStateOf("") }
    var seleccionados by remember {
        mutableStateOf<Set<String>>(emptySet())
    }
    var error by remember { mutableStateOf<String?>(null) }
    var mostrarCalendario by remember { mutableStateOf(false) }
    val plantillas = listOf(
        "Barrer y limpiar mostrador",
        "Llevar masa a tortilleras",
        "Picar verdura del pozole",
        "Despachar pozole",
        "Acomodar pedidos",
        "Entregar pedidos listos",
        "Lavar cubetas y tinas",
        "Lavar trastes de cocina"
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        BotonVozGarza(
            texto = "🎤 Dictar la tarea",
            modifier = Modifier.fillMaxWidth(),
            onTexto = { dicho ->
                val t = interpretarTareaVoz(
                    dicho, empleados, plantillas, hoy
                )
                // Redictar reemplaza completo: nada del
                // dictado anterior se suma ni se hereda.
                titulo = t.titulo
                seleccionados =
                    t.empleados.map { it.usuario }.toSet()
                momento = t.momento
                fecha = t.fecha
                if (t.hora.isNotBlank()) hora = t.hora
                hasta = ""
                dictado = "Escuché: \"" + t.transcripcion +
                    "\". Revisa y toca Crear y asignar."
                error = if (t.titulo.isBlank())
                    "Escuché: \"" + t.transcripcion +
                        "\". No reconocí la tarea; " +
                        "escríbela a mano."
                else null
                alcance.launch {
                    registrarEventoMuse(
                        db, TipoEventoMuse.VOZ_TAREA,
                        detalle = t.titulo
                    )
                }
            },
            onError = { error = it }
        )
        if (dictado != null) {
            Text(dictado!!, fontSize = 15.sp, color = VerdeOscuro)
        }
        Text(
            "1. ¿Qué hay que hacer? Toca una:",
            fontSize = 19.sp, fontWeight = FontWeight.Bold,
            color = CafeGarza
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            plantillas.forEach { plantilla ->
                FilterChip(
                    selected = titulo == plantilla,
                    onClick = { titulo = plantilla },
                    label = {
                        Text(plantilla, fontSize = 17.sp)
                    },
                    modifier = Modifier.height(56.dp)
                )
            }
        }
        OutlinedTextField(
            value = titulo,
            onValueChange = { titulo = it },
            label = { Text("Tarea") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = AlturaCampoGarza)
        )
        OutlinedTextField(
            value = detalle,
            onValueChange = { detalle = it },
            label = { Text("Detalle (opcional)") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = AlturaCampoGarza)
        )
        Text(
            "2. ¿Quién lo hace? Toca su nombre:",
            fontSize = 19.sp, fontWeight = FontWeight.Bold,
            color = CafeGarza
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            empleados.forEach { emp ->
                FilterChip(
                    selected = emp.usuario in seleccionados,
                    onClick = {
                        seleccionados = if (emp.usuario in seleccionados)
                            seleccionados - emp.usuario
                        else seleccionados + emp.usuario
                    },
                    label = { Text(emp.nombre) }
                )
            }
        }
        Text(
            "3. ¿Cuándo?",
            fontSize = 19.sp, fontWeight = FontWeight.Bold,
            color = CafeGarza
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val mananaFecha = LocalDate.parse(hoy)
                .plusDays(1).toString()
            FilterChip(
                selected = fecha == hoy,
                onClick = { fecha = hoy },
                label = { Text("Hoy", fontSize = 18.sp) },
                modifier = Modifier.height(56.dp)
            )
            FilterChip(
                selected = fecha == mananaFecha,
                onClick = { fecha = mananaFecha },
                label = { Text("Mañana", fontSize = 18.sp) },
                modifier = Modifier.height(56.dp)
            )
            BotonSecundarioGarza(
                texto = "📅 Elegir día: " + fecha,
                onClick = { mostrarCalendario = true },
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = momento == MomentoTarea.TODO_DIA,
                onClick = { momento = MomentoTarea.TODO_DIA },
                label = {
                    Text("Durante todo el día", fontSize = 17.sp)
                },
                modifier = Modifier.height(56.dp)
            )
            FilterChip(
                selected = momento == MomentoTarea.FIN_TURNO,
                onClick = { momento = MomentoTarea.FIN_TURNO },
                label = {
                    Text("Al final del turno", fontSize = 17.sp)
                },
                modifier = Modifier.height(56.dp)
            )
            // Jefa: el box de hora solo aparece cuando
            // dicta una hora, ya seleccionado y con la
            // hora a la vista; sin dictarla sigue simple
            // (todo el dia / al final del turno).
            if (!esJefa || momento == MomentoTarea.HORA) {
                FilterChip(
                    selected = momento == MomentoTarea.HORA,
                    onClick = { momento = MomentoTarea.HORA },
                    label = {
                        Text(
                            if (esJefa) {
                                "A una hora: " + horaAmPm(hora)
                            } else "A una hora",
                            fontSize = 17.sp
                        )
                    },
                    modifier = Modifier.height(56.dp)
                )
            }
        }
        if (momento == MomentoTarea.HORA) {
        // Horas grandes de un toque (AM/PM); el campo de
        // abajo queda para ajustar minutos si hace falta.
        Row(
            modifier = Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // La hora dictada siempre tiene su box
            // seleccionado, aunque traiga minutos.
            (listOf(
                "07:00", "08:00", "09:00", "10:00", "11:00",
                "12:00", "13:00", "14:00", "15:00", "16:00"
            ) + hora).distinct().sorted()
                .forEach { horaChip ->
                FilterChip(
                    selected = hora == horaChip,
                    onClick = { hora = horaChip },
                    label = {
                        Text(horaAmPm(horaChip), fontSize = 17.sp)
                    },
                    modifier = Modifier.height(56.dp)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = hora,
                onValueChange = { hora = it },
                label = { Text("Hora exacta") },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = AlturaCampoGarza)
            )
            // Repetir cada hora es solo de Admin; a la
            // Jefa no se le complica la pantalla.
            if (!esJefa) OutlinedTextField(
                value = hasta,
                onValueChange = { hasta = it },
                label = { Text("Repetir cada hora hasta") },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = AlturaCampoGarza)
            )
        }
        if (!esJefa) Text(
            "Ejemplo recurrente: hora 09:00 y hasta 16:00 crea " +
                "una tarea cada hora. Vacío = una sola.",
            fontSize = 14.sp,
            color = CafeClaro
        )
        }
        if (error != null) {
            Text(error!!, fontSize = 15.sp, color = RojoError)
        }
        BotonGrande(
            texto = "Crear y asignar",
            onClick = {
                val fechaOk = normalizarFechaPedido(fecha)
                val horaOk = if (momento == MomentoTarea.HORA)
                    horaValida(hora) else ""
                val hastaOk = if (momento != MomentoTarea.HORA ||
                    hasta.isBlank()
                ) null else horaValida(hasta)
                error = when {
                    titulo.isBlank() -> "Escribe la tarea."
                    seleccionados.isEmpty() ->
                        "Elige al menos un empleado."
                    fechaOk == null ->
                        "Elige el día en el calendario."
                    momento == MomentoTarea.HORA &&
                        horaOk == null ->
                        "Hora no válida, usa 09:00."
                    momento == MomentoTarea.HORA &&
                        hasta.isNotBlank() && hastaOk == null ->
                        "Hora final no válida, usa 16:00."
                    hastaOk != null && hastaOk < horaOk!! ->
                        "La hora final va después de la inicial."
                    else -> null
                }
                if (error == null) {
                    alcance.launch {
                        val ahora = System.currentTimeMillis()
                        val serie = if (hastaOk != null)
                            UUID.randomUUID().toString() else ""
                        val horas = mutableListOf<String>()
                        var actual = horaOk ?: ""
                        while (true) {
                            horas.add(actual)
                            if (hastaOk == null || actual >= hastaOk) {
                                break
                            }
                            actual = sumarUnaHora(actual)
                        }
                        var cuantas = 0
                        empleados
                            .filter { it.usuario in seleccionados }
                            .forEach { emp ->
                                horas.forEach { horaBloque ->
                                    db.tareaActividadDao().insertar(
                                        TareaActividad(
                                            titulo = titulo.trim(),
                                            detalle = detalle.trim(),
                                            fechaDia = fechaOk!!,
                                            horaBloque = horaBloque,
                                            momento = momento,
                                            asignadoUsuario = emp.usuario,
                                            asignadoNombre = emp.nombre,
                                            creadoPorNombre = usuario.nombre,
                                            serieUuid = serie,
                                            uuid = UUID.randomUUID()
                                                .toString(),
                                            actualizadoEn = ahora,
                                            pendienteSubir = true
                                        )
                                    )
                                    cuantas++
                                }
                            }
                        programarSubidaActividades(db)
                        onCreada(cuantas)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
    if (mostrarCalendario) {
        // Calendario real: la fecha sale canonica yyyy-MM-dd
        // y validada; nunca una fecha imposible (13).
        val estadoFecha = rememberDatePickerState(
            initialSelectedDateMillis = try {
                LocalDate.parse(
                    normalizarFechaPedido(fecha) ?: hoy
                ).atStartOfDay(ZoneOffset.UTC)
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
                        val elegida = Instant.ofEpochMilli(millis)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate().toString()
                        // Solo se guarda si valida canonica.
                        normalizarFechaPedido(elegida)?.let {
                            fecha = it
                        }
                    }
                    mostrarCalendario = false
                }) { Text("Aceptar") }
            },
            dismissButton = {
                TextButton(
                    onClick = { mostrarCalendario = false }
                ) { Text("Cancelar") }
            }
        ) {
            DatePicker(state = estadoFecha, showModeToggle = false)
        }
    }
}

private fun horaValida(texto: String): String? {
    val partes = texto.trim().split(":")
    if (partes.size != 2) return null
    val hora = partes[0].toIntOrNull() ?: return null
    val minuto = partes[1].toIntOrNull() ?: return null
    if (hora !in 0..23 || minuto !in 0..59) return null
    return String.format(
        java.util.Locale.US, "%02d:%02d", hora, minuto
    )
}

private fun sumarUnaHora(hora: String): String {
    val partes = hora.split(":")
    val nueva = ((partes[0].toIntOrNull() ?: 0) + 1)
        .coerceAtMost(23)
    return String.format(
        java.util.Locale.US, "%02d:%s", nueva, partes[1]
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EncuestaPropia(
    db: AppDatabase,
    usuario: Usuario,
    existente: EncuestaAptitud?,
    onGuardada: () -> Unit
) {
    val alcance = rememberCoroutineScope()
    var atender by remember(usuario.usuario) {
        mutableStateOf(existente?.atender ?: 3)
    }
    var cobrar by remember(usuario.usuario) {
        mutableStateOf(existente?.cobrar ?: 3)
    }
    var pedidos by remember(usuario.usuario) {
        mutableStateOf(existente?.pedidos ?: 3)
    }
    var entregar by remember(usuario.usuario) {
        mutableStateOf(existente?.entregar ?: 3)
    }
    var despachar by remember(usuario.usuario) {
        mutableStateOf(existente?.despachar ?: 3)
    }
    var presion by remember(usuario.usuario) {
        mutableStateOf(existente?.presion ?: 3)
    }
    var limpieza by remember(usuario.usuario) {
        mutableStateOf(existente?.limpieza ?: 3)
    }
    var pozole by remember(usuario.usuario) {
        mutableStateOf(existente?.pozole ?: 3)
    }
    var nota by remember(usuario.usuario) {
        mutableStateOf(existente?.nota ?: "")
    }
    // Aptitud extra que el empleado quiera agregar (13):
    // se guarda dentro de la nota como "Extra: X (n/5)" y
    // Admin la ve en Encuestas. Sin cambio de esquema.
    var extra by remember(usuario.usuario) { mutableStateOf("") }
    var extraValor by remember(usuario.usuario) {
        mutableStateOf(3)
    }
    var cargada by remember(usuario.usuario) {
        mutableStateOf(false)
    }
    LaunchedEffect(existente?.id) {
        // Cargar la guardada UNA vez, sin borrar lo que ya
        // se este tecleando si llega tarde de sincronizar.
        if (!cargada && existente != null) {
            atender = existente.atender; cobrar = existente.cobrar
            pedidos = existente.pedidos
            entregar = existente.entregar
            despachar = existente.despachar
            presion = existente.presion
            limpieza = existente.limpieza
            pozole = existente.pozole
            if (nota.isBlank()) nota = existente.nota
            cargada = true
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "¿Qué tan cómodo te sientes en cada tarea? " +
                "1 = me cuesta, 5 = lo domino. Es para " +
                "asignarte mejor, no para calificarte.",
            fontSize = 16.sp,
            color = CafeClaro
        )
        PreguntaAptitud("Atender a la gente", atender) { atender = it }
        PreguntaAptitud("Cobrar en caja", cobrar) { cobrar = it }
        PreguntaAptitud(
            "Acomodar y tomar pedidos", pedidos
        ) { pedidos = it }
        PreguntaAptitud("Entregar pedidos", entregar) { entregar = it }
        PreguntaAptitud(
            "Despachar tortillas / pesar", despachar
        ) { despachar = it }
        PreguntaAptitud(
            "Trabajar bajo presión", presion
        ) { presion = it }
        PreguntaAptitud("Limpieza y aseo", limpieza) { limpieza = it }
        PreguntaAptitud("Despachar pozole", pozole) { pozole = it }
        OutlinedTextField(
            value = extra,
            onValueChange = { extra = it },
            label = {
                Text("Agregar otra aptitud (opcional)")
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = AlturaCampoGarza)
        )
        if (extra.isNotBlank()) {
            PreguntaAptitud(
                "¿Qué tan bien la dominas?", extraValor
            ) { extraValor = it }
        }
        OutlinedTextField(
            value = nota,
            onValueChange = { nota = it },
            label = { Text("Algo más que debamos saber (opcional)") },
            modifier = Modifier.fillMaxWidth()
        )
        BotonGrande(
            texto = "Guardar encuesta",
            onClick = {
                alcance.launch {
                    val ahora = System.currentTimeMillis()
                    val encuesta = EncuestaAptitud(
                        id = existente?.id ?: 0,
                        usuario = usuario.usuario,
                        nombre = usuario.nombre,
                        atender = atender,
                        cobrar = cobrar,
                        pedidos = pedidos,
                        entregar = entregar,
                        despachar = despachar,
                        presion = presion,
                        limpieza = limpieza,
                        pozole = pozole,
                        nota = listOf(
                            nota.trim(),
                            if (extra.isBlank()) ""
                            else "Extra: " + extra.trim() +
                                " (" + extraValor + "/5)"
                        ).filter { it.isNotBlank() }
                            .joinToString(" · "),
                        respondidaEn = ahora,
                        uuid = existente?.uuid?.ifBlank {
                            UUID.randomUUID().toString()
                        } ?: UUID.randomUUID().toString(),
                        actualizadoEn = ahora,
                        pendienteSubir = true,
                        origenTablet = existente?.origenTablet ?: ""
                    )
                    if (existente == null) {
                        db.encuestaAptitudDao().insertar(encuesta)
                    } else {
                        db.encuestaAptitudDao().actualizar(encuesta)
                    }
                    programarSubidaActividades(db)
                    onGuardada()
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PreguntaAptitud(
    pregunta: String,
    valor: Int,
    onValor: (Int) -> Unit
) {
    Column {
        Text(
            pregunta,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = CafeGarza
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (1..5).forEach { numero ->
                FilterChip(
                    selected = valor == numero,
                    onClick = { onValor(numero) },
                    label = { Text(numero.toString()) }
                )
            }
        }
    }
}

@Composable
private fun EncuestasAdmin(
    encuestas: List<EncuestaAptitud>,
    empleados: List<Usuario>
) {
    val porUsuario = encuestas.associateBy { it.usuario }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(empleados, key = { it.id }) { emp ->
            val enc = porUsuario[emp.usuario]
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = SuperficieGarza
                ),
                elevation = CardDefaults.cardElevation(2.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        emp.nombre,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = CafeGarza
                    )
                    if (enc == null) {
                        Text(
                            "Todavía no responde su encuesta.",
                            fontSize = 15.sp,
                            color = CafeClaro
                        )
                    } else {
                        Text(
                            "Atender ${enc.atender} · Cobrar " +
                                "${enc.cobrar} · Pedidos " +
                                "${enc.pedidos} · Entregar " +
                                "${enc.entregar}",
                            fontSize = 15.sp,
                            color = CafeGarza
                        )
                        Text(
                            "Despachar ${enc.despachar} · Presión " +
                                "${enc.presion} · Limpieza " +
                                "${enc.limpieza} · Pozole " +
                                "${enc.pozole}",
                            fontSize = 15.sp,
                            color = CafeGarza
                        )
                        if (enc.nota.isNotBlank()) {
                            Text(
                                "“${enc.nota}”",
                                fontSize = 15.sp,
                                color = CafeClaro
                            )
                        }
                    }
                }
            }
        }
    }
}
