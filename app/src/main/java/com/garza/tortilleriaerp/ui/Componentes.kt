package com.garza.tortilleriaerp.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import com.garza.tortilleriaerp.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Estilo homogeneo Garza (compilacion 10): una sola forma
// y alturas para botones y campos en toda la app. Los
// campos llevan 64dp para que la etiqueta flotante nunca
// corte los numeros (detalle del cobro dividido).
val FormaGarza = RoundedCornerShape(14.dp)
val AlturaBotonGarza = 56.dp
val AlturaCampoGarza = 64.dp

// Encabezado común: GARZA / Molino y Tortillería + título de pantalla.
@Composable
fun EncabezadoGarza(
    titulo: String,
    onVolver: (() -> Unit)? = null,
    accionDerecha: @Composable (() -> Unit)? = null,
    // Detalle 21 dic (Ventas): botones a la izquierda, junto
    // a Volver y antes del logo, para que el panel del ticket
    // suba hasta el margen superior. Opcional: las demas
    // pantallas no lo pasan y se ven igual que hoy.
    accionIzquierda: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // Barra: color del tema; en alto contraste, negra
            // como el fondo (CafeGarza ahí es el texto blanco).
            .background(
                if (EstadoTema.tema.esOscuro) Color.Black
                else CafeGarza
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onVolver != null) {
            IconButton(onClick = onVolver) {
                Icon(
                    Icons.Filled.ArrowBack,
                    contentDescription = "Volver",
                    tint = Color.White
                )
            }
        }
        if (accionIzquierda != null) accionIzquierda()
        // Logo nuevo (milpa C, desde 1989) en la parte de
        // arriba de toda la app.
        Image(
            painter = painterResource(R.drawable.logo_garza),
            contentDescription = "Logo Garza",
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black)
        )
        Spacer(Modifier.width(10.dp))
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
                fontSize = 13.sp,
                // Una sola linea: con botones a la izquierda
                // (Ventas) el titulo se recorta con puntos
                // suspensivos en vez de hacer crecer la barra.
                maxLines = 1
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
        modifier = modifier.heightIn(min = AlturaBotonGarza),
        shape = FormaGarza,
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            // En alto contraste el principal es blanco: texto
            // negro para que se lea.
            contentColor = if (color == VerdeGarza)
                SobrePrincipalGarza else Color.White,
            disabledContainerColor = DivisorGarza,
            disabledContentColor = CafeClaro
        )
    ) {
        Text(
            texto,
            fontSize = 17.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Bold
        )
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
        colors = CardDefaults.cardColors(containerColor = SuperficieGarza),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(titulo, fontSize = 13.sp, color = CafeClaro)
            Spacer(Modifier.height(2.dp))
            Text(
                valor,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.Bold,
                color = CafeGarza
            )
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
        // La etiqueta toma el espacio sobrante y el monto
        // nunca se parte en vertical (celular angosto).
        Text(
            etiqueta,
            fontSize = 16.sp,
            lineHeight = 21.sp,
            fontWeight = if (negrita) FontWeight.Bold else FontWeight.Normal,
            color = color,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            monto,
            fontSize = 16.sp,
            lineHeight = 21.sp,
            fontWeight = if (negrita) FontWeight.Bold else FontWeight.Normal,
            color = color,
            maxLines = 1,
            softWrap = false
        )
    }
}

// Boton secundario homogeneo: misma altura y forma que
// BotonGrande, contorno del tema, para Cancelar y acciones
// de apoyo en toda la app.
@Composable
fun BotonSecundarioGarza(
    texto: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    habilitado: Boolean = true
) {
    OutlinedButton(
        onClick = onClick,
        enabled = habilitado,
        modifier = modifier.heightIn(min = AlturaBotonGarza),
        shape = FormaGarza
    ) {
        Text(
            texto,
            fontSize = 16.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
