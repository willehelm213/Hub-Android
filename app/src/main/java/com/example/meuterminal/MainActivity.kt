package com.example.meuterminal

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
    var output by remember { mutableStateOf("Terminal pronto.\nDigite um comando shell (ex: ls, getprop ro.product.model, uname -a) ou use os atalhos abaixo.\n") }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()

    fun runCommand(cmd: String) {
        if (cmd.isBlank()) return
        scope.launch {
            output += "\n$ $cmd\n"
            val result = executeShell(cmd)
            output += if (result.isBlank()) "[Sem saída]\n" else "$result\n"
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0D1117))
            .padding(12.dp)
    ) {
        Text(
            text = "Meu Terminal Android",
            color = Color(0xFF58A6FF),
            fontSize = 18.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        // Área de saída (Console)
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

        // Atalhos rápidos
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickButton("Modelo") { runCommand("getprop ro.product.model") }
            QuickButton("Android") { runCommand("getprop ro.build.version.release") }
            QuickButton("Memória") { runCommand("free -m") }
            QuickButton("Arquivos") { runCommand("ls -la") }
            QuickButton("Limpar") { output = "" }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Campo de entrada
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
