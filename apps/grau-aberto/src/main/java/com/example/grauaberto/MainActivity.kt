package com.example.grauaberto

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GrauGameScreen()
        }
    }
}

// Função do terreno (mapa aberto com subidas e descidas suaves)
fun groundHeightAt(worldX: Float, baseGroundY: Float): Float {
    val hill1 = sin(worldX * 0.0018f) * 65f
    val hill2 = sin(worldX * 0.0007f) * 110f
    return baseGroundY - (hill1 + hill2)
}

@Composable
fun GrauGameScreen() {
    // Estados do jogo
    var worldX by remember { mutableFloatStateOf(0f) }
    var speed by remember { mutableFloatStateOf(0f) } // px por frame
    var wheelieAngle by remember { mutableFloatStateOf(0f) } // graus
    var angularVelocity by remember { mutableFloatStateOf(0f) }
    var score by remember { mutableIntStateOf(0) }
    var bestScore by remember { mutableIntStateOf(0) }
    var comboPoints by remember { mutableFloatStateOf(0f) }
    var isCrashed by remember { mutableStateOf(false) }

    // Controles pressionados
    var accelPressed by remember { mutableStateOf(false) }
    var brakePressed by remember { mutableStateOf(false) }
    var pullPressed by remember { mutableStateOf(false) }

    // Loop de física (aprox. 60 FPS)
    LaunchedEffect(isCrashed) {
        while (!isCrashed) {
            if (accelPressed) speed += 0.22f else speed *= 0.992f
            if (brakePressed) speed -= 0.45f
            speed = speed.coerceIn(0f, 22f)

            // Física do grau
            val gravityTorque = -0.18f
            var playerTorque = 0f
            if (pullPressed && speed > 1.5f) {
                playerTorque += 0.48f
            } else if (accelPressed && speed > 2f) {
                playerTorque += 0.14f
            }
            if (brakePressed && wheelieAngle > 5f) playerTorque -= 0.65f

            angularVelocity += gravityTorque + playerTorque
            angularVelocity *= 0.90f
            wheelieAngle += angularVelocity

            // Roda dianteira no chão: soma o combo
            if (wheelieAngle < 0f) {
                wheelieAngle = 0f
                angularVelocity = 0f
                if (comboPoints > 0f) {
                    score += comboPoints.toInt()
                    if (score > bestScore) bestScore = score
                    comboPoints = 0f
                }
            }

            // Capotou para trás
            if (wheelieAngle > 108f) {
                isCrashed = true
                comboPoints = 0f
                speed = 0f
            }

            if (wheelieAngle in 15f..105f && speed > 2f) {
                val multiplier = if (wheelieAngle > 65f) 2.5f else 1.2f
                comboPoints += speed * 0.08f * multiplier
            }

            worldX += speed
            delay(16L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF4FC3F7))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val baseGroundY = h * 0.72f
            val cameraScreenX = w * 0.28f

            // Montanhas ao fundo (parallax lento)
            val mountainPath = Path().apply {
                moveTo(0f, h)
                var sx = 0f
                while (sx <= w + 40f) {
                    val mx = sx + worldX * 0.15f
                    val my = baseGroundY - 120f - abs(sin(mx * 0.002f) * 140f)
                    lineTo(sx, my)
                    sx += 40f
                }
                lineTo(w, h)
                close()
            }
            drawPath(mountainPath, color = Color(0xFF2E7D32).copy(alpha = 0.55f))

            // Terreno
            val groundPath = Path().apply {
                moveTo(0f, h)
                var sx = 0f
                while (sx <= w + 20f) {
                    lineTo(sx, groundHeightAt(worldX - cameraScreenX + sx, baseGroundY))
                    sx += 20f
                }
                lineTo(w, h)
                close()
            }
            drawPath(groundPath, color = Color(0xFF37474F))

            // Faixa amarela
            val step = 120f
            var mx = floor((worldX - cameraScreenX) / step) * step
            while (mx < worldX + w) {
                val sx = mx - (worldX - cameraScreenX)
                val gy = groundHeightAt(mx, baseGroundY) + 18f
                drawRect(Color(0xFFFFD54F), Offset(sx, gy), Size(55f, 8f))
                mx += step
            }

            // Posição da moto
            val bikeGroundY = groundHeightAt(worldX, baseGroundY)
            val bikeNextY = groundHeightAt(worldX + 30f, baseGroundY)
            val slopeAngle = atan2(bikeNextY - bikeGroundY, 30f) * (180f / PI.toFloat())
            val totalAngle = slopeAngle - wheelieAngle

            val rearX = cameraScreenX
            val rearY = bikeGroundY - 26f
            val frontX = rearX + 115f

            rotate(degrees = totalAngle, pivot = Offset(rearX, rearY)) {
                // Rodas
                for (x in listOf(rearX, frontX)) {
                    drawCircle(Color.Black, 26f, Offset(x, rearY))
                    drawCircle(Color(0xFFB0BEC5), 12f, Offset(x, rearY))
                }
                // Quadro
                val red = Color(0xFFE53935)
                drawLine(red, Offset(rearX, rearY), Offset(rearX + 55f, rearY - 40f), 10f)
                drawLine(red, Offset(rearX + 55f, rearY - 40f), Offset(frontX, rearY), 10f)
                // Tanque / rabeta
                drawRect(Color(0xFFD32F2F), Offset(rearX - 18f, rearY - 56f), Size(85f, 22f))
                // Escapamento
                drawLine(Color(0xFFCFD8DC), Offset(rearX + 40f, rearY - 12f), Offset(rearX - 28f, rearY - 18f), 8f)
                // Piloto
                val jacket = Color(0xFF1565C0)
                drawCircle(Color(0xFF212121), 18f, Offset(rearX + 32f, rearY - 115f))
                drawLine(jacket, Offset(rearX + 20f, rearY - 55f), Offset(rearX + 32f, rearY - 98f), 16f)
                drawLine(jacket, Offset(rearX + 32f, rearY - 90f), Offset(frontX - 18f, rearY - 62f), 10f)
                // Guidão
                drawLine(Color.Black, Offset(frontX - 18f, rearY - 62f), Offset(frontX, rearY), 8f)
            }
        }

        // HUD
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "PONTOS: $score  |  RECORDE: $bestScore",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                if (comboPoints > 0f) {
                    Text(
                        text = "GRAU +${comboPoints.toInt()} (${wheelieAngle.toInt()}°)",
                        color = Color(0xFFFFEB3B),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${(speed * 6).toInt()} km/h",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "DIST: ${(worldX / 40).toInt()}m",
                    color = Color(0xFFE0F7FA),
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        // Controles
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(20.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ControlButton("FREAR", Color(0xFFD32F2F), { brakePressed = true }, { brakePressed = false })
                ControlButton("GRAU ▲", Color(0xFFF57C00), { pullPressed = true }, { pullPressed = false })
            }
            ControlButton("ACELERAR", Color(0xFF388E3C), { accelPressed = true }, { accelPressed = false })
        }

        // Tela de queda
        if (isCrashed) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "CAIU! VIROU NO GRAU",
                        color = Color(0xFFFF5252),
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Pontuação: $score  |  Recorde: $bestScore",
                        color = Color.White,
                        fontSize = 18.sp
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(
                        onClick = {
                            worldX = 0f
                            wheelieAngle = 0f
                            angularVelocity = 0f
                            speed = 0f
                            score = 0
                            comboPoints = 0f
                            isCrashed = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF388E3C))
                    ) {
                        Text("Tentar de Novo", fontSize = 16.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun ControlButton(
    label: String,
    color: Color,
    onPress: () -> Unit,
    onRelease: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(width = 120.dp, height = 64.dp)
            .background(color.copy(alpha = 0.85f), RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        onPress()
                        tryAwaitRelease()
                        onRelease()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}
