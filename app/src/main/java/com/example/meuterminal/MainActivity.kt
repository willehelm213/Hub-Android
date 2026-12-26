package com.example.meuterminal

import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TerminalApp()
        }
    }
}

@Composable
fun TerminalApp() {
    var command by remember { mutableStateOf("") }
    var shizukuStatus by remember { mutableStateOf(checkShizukuStatus()) }
    var output by remember {
        mutableStateOf(
            "Terminal pronto.\nStatus Shizuku: $shizukuStatus\n\nDicas de comandos:\n" +
                "• wm density (ver/mudar DPI)\n" +
                "• settings put global window_animation_scale 0.5\n" +
                "• pm list packages (listar apps)\n"
        )
    }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()

    DisposableEffect(Unit) {
        val permissionListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
            shizukuStatus = if (grantResult == PackageManager.PERMISSION_GRANTED) {
                "ATIVO (Autorizado)"
            } else {
                "Permissão negada"
            }
            output += "\n[Shizuku] Status: $shizukuStatus\n"
        }
        val binderListener = Shizuku.OnBinderReceivedListener {
            shizukuStatus = checkShizukuStatus()
        }
        Shizuku.addRequestPermissionResultListener(permissionListener)
        Shizuku.addBinderReceivedListener(binderListener)
        onDispose {
            Shizuku.removeRequestPermissionResultListener(permissionListener)
            Shizuku.removeBinderReceivedListener(binderListener)
        }
    }

    fun runCommand(cmd: String) {
        if (cmd.isBlank()) return
        scope.launch {
            val useShizuku = Shizuku.pingBinder() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            val prefix = if (useShizuku) "# " else "$ "
            output += "\n$prefix$cmd\n"
            val result = if (useShizuku) executeShizuku(cmd) else executeShell(cmd)
            output += if (result.isBlank()) "[OK - Sem saída]\n" else "$result\n"
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0D1117))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Meu Terminal Android",
                    color = Color(0xFF58A6FF),
                    fontSize = 18.sp,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "Shizuku: $shizukuStatus",
                    color = if (shizukuStatus.contains("ATIVO")) Color(0xFF3FB950) else Color(0xFFF0883E),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Button(onClick = { Shizuku.requestPermission(1001) }) {
                    Text("Autorizar", fontSize = 12.sp)
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color(0xFF010409))
                .padding(8.dp)
                .verticalScroll(scrollState)
        ) {
            Text(
                text = output,
                color = Color(0xFF3FB950),
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickButton("Ver DPI") { runCommand("wm density") }
            QuickButton("Animação 0.5x") {
                runCommand("settings put global window_animation_scale 0.5 && settings put global transition_animation_scale 0.5 && settings put global animator_duration_scale 0.5")
            }
            QuickButton("Animação 1x") {
                runCommand("settings put global window_animation_scale 1 && settings put global transition_animation_scale 1 && settings put global animator_duration_scale 1")
            }
            QuickButton("Modelo") { runCommand("getprop ro.product.model") }
            QuickButton("Limpar") { output = "" }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = command,
                onValueChange = { command = it },
                placeholder = { Text("Digite o comando...", color = Color.Gray) },
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(
                    color = Color.White,
                    fontFamily = FontFamily.Monospace
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    runCommand(command)
                    command = ""
                }),
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Button(onClick = {
                runCommand(command)
                command = ""
            }) {
                Text("Rodar")
            }
        }
    }
}

@Composable
fun QuickButton(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick) {
        Text(label, fontSize = 12.sp, color = Color(0xFFC9D1D9))
    }
}

fun checkShizukuStatus(): String {
    return try {
        if (!Shizuku.pingBinder()) {
            "Não iniciado"
        } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            "ATIVO (Autorizado)"
        } else {
            "Aguardando autorização"
        }
    } catch (e: Exception) {
        "Erro: ${e.message}"
    }
}

suspend fun executeShizuku(command: String): String = withContext(Dispatchers.IO) {
    try {
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        )
        method.isAccessible = true
        val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
        val stdOut = BufferedReader(InputStreamReader(process.inputStream)).readText()
        val stdErr = BufferedReader(InputStreamReader(process.errorStream)).readText()
        process.waitFor()
        buildString {
            if (stdOut.isNotBlank()) append(stdOut)
            if (stdErr.isNotBlank()) {
                if (isNotEmpty()) append("\n")
                append("[ERRO] ").append(stdErr)
            }
        }.trim()
    } catch (e: Exception) {
        "[EXCEÇÃO SHIZUKU] ${e.message}"
    }
}

suspend fun executeShell(command: String): String = withContext(Dispatchers.IO) {
    try {
        val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
        val stdOut = BufferedReader(InputStreamReader(process.inputStream)).readText()
        val stdErr = BufferedReader(InputStreamReader(process.errorStream)).readText()
        process.waitFor()
        buildString {
            if (stdOut.isNotBlank()) append(stdOut)
            if (stdErr.isNotBlank()) {
                if (isNotEmpty()) append("\n")
                append("[ERRO] ").append(stdErr)
            }
        }.trim()
    } catch (e: Exception) {
        "[EXCEÇÃO] ${e.message}"
    }
}
