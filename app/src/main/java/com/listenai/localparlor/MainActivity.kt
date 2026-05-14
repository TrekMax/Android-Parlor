package com.listenai.localparlor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.listenai.localparlor.theme.LocalParlorTheme
import com.listenai.localparlor.ui.parlor.ParlorScreen

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    enableEdgeToEdge()
    setContent {
      LocalParlorTheme { ParlorScreen(modifier = Modifier.fillMaxSize()) }
    }
  }
}
