package app.nightstand.debug

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nightstand.standby.Scene
import app.nightstand.standby.WeatherScene

/** Debug builds only: the Weather card's scenes, eight to a screen, to check how each one looks. */
class SceneGalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = intent.getIntExtra("page", 0)
        val scenes = Scene.entries.drop(page * 8).take(8)
        setContent {
            Column(
                Modifier.fillMaxSize().background(Color.Black).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                scenes.chunked(4).forEach { row ->
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { scene ->
                            Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(24.dp))) {
                                WeatherScene(scene, isDay = true, animate = true, modifier = Modifier.fillMaxSize())
                                Text(
                                    scene.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
