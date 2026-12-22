package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.data.PermisoRol
import com.garza.tortilleriaerp.data.Rol
import com.garza.tortilleriaerp.data.Seccion
import com.garza.tortilleriaerp.data.programarSubidaUsuarios
import com.garza.tortilleriaerp.data.sincronizarUsuarios
import kotlinx.coroutines.launch

/*
 * Roles y permisos (solo Admin): que secciones ve cada rol.
 * Admin siempre ve todo y no puede quitarse acceso. Los
 * usuarios y permisos son GLOBALES (2026-12-21): lo que se
 * marque aqui llega a las demas tablets y celulares al
 * sincronizar. El mismo usuario sirve en tablet y celular,
 * sin crear uno para cada aparato; en celular, quien no es
 * Admin solo levanta pedidos.
 */
@Composable
fun RolesScreen(db: AppDatabase, onVolver: () -> Unit) {
    val alcance = rememberCoroutineScope()
    val guardados by db.permisoRolDao().todos()
        .collectAsState(initial = emptyList())
    val mapa = guardados.associate { (it.rol to it.seccion) to it.permitido }
    // Al abrir, traer permisos marcados en otros aparatos.
    LaunchedEffect(Unit) { sincronizarUsuarios(db) }

    fun permitido(rol: String, seccion: String): Boolean =
        mapa[rol to seccion] ?: Seccion.porDefecto(rol, seccion)

    Column(Modifier.fillMaxSize()) {
        EncabezadoGarza(titulo = "Roles y permisos", onVolver = onVolver)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Text(
                "Admin siempre ve todo. En celular, quien no " +
                    "es Admin solo puede levantar pedidos; en " +
                    "tablet ve lo que marques aquí. El mismo " +
                    "usuario sirve en ambos aparatos. Usuarios " +
                    "y permisos son globales: se comparten " +
                    "entre tablets y celulares.",
                color = CafeClaro,
                fontSize = 15.sp
            )
            Spacer(Modifier.height(14.dp))
            listOf(
                Rol.JEFA, Rol.MOSTRADOR, Rol.REPARTIDOR,
                Rol.TORTILLERA
            ).forEach { rol ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = SuperficieGarza
                    )
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            textoRol(rol),
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = CafeGarza
                        )
                        Seccion.TODAS.forEach { seccion ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment =
                                    Alignment.CenterVertically
                            ) {
                                Text(
                                    Seccion.etiqueta(seccion),
                                    modifier = Modifier.weight(1f),
                                    color = CafeGarza,
                                    fontSize = 16.sp
                                )
                                Switch(
                                    checked = permitido(rol, seccion),
                                    onCheckedChange = { valor ->
                                        alcance.launch {
                                            db.permisoRolDao().guardar(
                                                PermisoRol(
                                                    rol = rol,
                                                    seccion = seccion,
                                                    permitido = valor,
                                                    actualizadoEn =
                                                        System
                                                            .currentTimeMillis(),
                                                    pendienteSubir = true
                                                )
                                            )
                                            programarSubidaUsuarios(db)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}
