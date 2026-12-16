package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Encabezado común: GARZA / Molino y Tortillería + título de pantalla.
@Composable
fun EncabezadoGarza(
    titulo: String,
    onVolver: (() -> Unit)? = null,
    accionDerecha: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CafeGarza)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onVolver != null) {
            IconButton(onClick = onVolver) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Volver",
                    tint = Color.White
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "GARZA",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Molino y Tortillería • $titulo",
                color = Color(0xFFD7CCC8),
                fontSize = 13.sp
            )
        }
        if (accionDerecha != null) accionDerecha()
    }
}

// Botón grande, pensado para tocarse rápido en el mostrador.
@Composable
fun BotonGrande(
    texto: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = VerdeGarza,
    habilitado: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = habilitado,
        modifier = modifier.height(56.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            disabledContainerColor = Color(0xFFBDBDBD)
        )
    ) {
        Text(texto, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun TarjetaResumen(
    titulo: String,
    valor: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(titulo, fontSize = 13.sp, color = CafeClaro)
            Spacer(Modifier.height(2.dp))
            Text(valor, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = CafeGarza)
        }
    }
}

// Fila etiqueta + monto, para desgloses de caja y resúmenes.
@Composable
fun FilaMonto(
    etiqueta: String,
    monto: String,
    negrita: Boolean = false,
    color: Color = CafeGarza
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            etiqueta,
            fontSize = 16.sp,
            fontWeight = if (negrita) FontWeight.Bold else FontWeight.Normal,
            color = color
        )
        Spacer(Modifier.width(12.dp))
        Text(
            monto,
            fontSize = 16.sp,
            fontWeight = if (negrita) FontWeight.Bold else FontWeight.Normal,
            color = color
        )
    }
}
