package com.garza.tortilleriaerp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.ui.GarzaApp
import com.garza.tortilleriaerp.ui.TemaGarza

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        esconderBarraTareas()
        val db = AppDatabase.obtener(this)
        setContent {
            TemaGarza {
                GarzaApp(db)
            }
        }
    }

    // Al volver de un dialogo del sistema (compartir,
    // imprimir, teclado, instalador) la barra puede
    // reaparecer: se vuelve a esconder sola (41).
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) esconderBarraTareas()
    }

    /*
     * Pantalla completa de trabajo (41): en tablet la barra
     * de tareas/navegacion de Android quita espacio util en
     * Ventas/Cobrar y no hay ajuste del sistema para
     * quitarla (los launchers no la tocan: es del sistema).
     * Se esconde SOLO la barra inferior; la superior (hora,
     * bateria, wifi) se queda visible porque sirve en
     * mostrador. Deslizar desde el borde inferior la muestra
     * un momento y se vuelve a esconder sola.
     *
     * Solo en pantallas tipo tablet (ancho menor >= 600dp):
     * en celulares de vendedores no se toca nada, su barra
     * de gestos es fina y esconderla solo estorbaria.
     * El teclado numerico/PIN es propio de la app y los
     * dialogos/compartir/imprimir no dependen de esta barra.
     */
    private fun esconderBarraTareas() {
        val esTablet =
            resources.configuration.smallestScreenWidthDp >= 600
        if (!esTablet) return
        try {
            val controlador = WindowCompat.getInsetsController(
                window, window.decorView
            )
            controlador.systemBarsBehavior =
                WindowInsetsControllerCompat
                    .BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controlador.hide(WindowInsetsCompat.Type.navigationBars())
        } catch (e: Exception) {
            // Si el aparato no lo permite, la app sigue igual
            // con la barra visible: vender nunca se atora.
        }
    }
}
