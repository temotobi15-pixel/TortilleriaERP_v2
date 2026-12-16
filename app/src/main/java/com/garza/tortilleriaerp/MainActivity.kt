package com.garza.tortilleriaerp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.garza.tortilleriaerp.data.AppDatabase
import com.garza.tortilleriaerp.ui.GarzaApp
import com.garza.tortilleriaerp.ui.TemaGarza

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = AppDatabase.obtener(this)
        setContent {
            TemaGarza {
                GarzaApp(db)
            }
        }
    }
}
