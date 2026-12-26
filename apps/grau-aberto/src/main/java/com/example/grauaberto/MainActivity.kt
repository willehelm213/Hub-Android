package com.example.grauaberto

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.opengl.GLES20 as GL
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

/** Motos fictícias, baseadas nas categorias mais comuns nas ruas do Brasil. */
class Moto(val nome: String, val cor: Int, val max: Float, val acel: Float,
           val puxada: Float, val raio: Float, val altura: Float, val tanque: Float)

val MOTOS = listOf(
    Moto("Popular 110", 0xC62828, 24f, 6f, 0.42f, 0.29f, 0.00f, 0.22f),
    Moto("Rua 160", 0x1565C0, 31f, 8f, 0.48f, 0.32f, 0.02f, 0.34f),
    Moto("Trilha 160", 0xEEEEEE, 29f, 8f, 0.54f, 0.37f, 0.14f, 0.30f),
    Moto("Naked 250", 0xF9A825, 38f, 11f, 0.50f, 0.33f, 0.04f, 0.42f),
)

class MainActivity : Activity() {
    private lateinit var tela: GLSurfaceView
    private lateinit var jogo: Jogo

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val hud = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 18f; setShadowLayer(4f, 2f, 2f, Color.BLACK)
            setPadding(32, 24, 32, 24)
        }
        val prefs = getSharedPreferences("grau", Context.MODE_PRIVATE)
        jogo = Jogo(prefs.getInt("recorde", 0)) { texto, recorde ->
            runOnUiThread { hud.text = texto }
            prefs.edit().putInt("recorde", recorde).apply()
        }
        tela = GLSurfaceView(this).apply { setEGLContextClientVersion(2); setRenderer(jogo) }
        val raiz = FrameLayout(this)
        raiz.addView(tela)
        raiz.addView(hud)
        fun barra(lado: Int) = LinearLayout(this).also {
            raiz.addView(it, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or lado))
        }
        fun botao(pai: LinearLayout, nome: String, aoMudar: (Boolean) -> Unit) {
            val b = Button(this).apply { text = nome; alpha = 0.75f }
            b.setOnTouchListener { _: View, e: MotionEvent ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> aoMudar(true)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> aoMudar(false)
                }
                true
            }
            val d = resources.displayMetrics.density
            pai.addView(b, LinearLayout.LayoutParams((82 * d).toInt(), (76 * d).toInt()))
        }
        val esq = barra(Gravity.LEFT)
        botao(esq, "◀") { jogo.esquerda = it }
        botao(esq, "▶") { jogo.direita = it }
        val dir = barra(Gravity.RIGHT)
        botao(dir, "FREIO") { jogo.freio = it }
        botao(dir, "GRAU") { jogo.grau = it }
        botao(dir, "ACELERA") { jogo.acelera = it }
        val troca = Button(this).apply { text = "TROCAR MOTO"; setOnClickListener { jogo.trocar = true } }
        raiz.addView(troca, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.RIGHT))
        setContentView(raiz)
    }

    @Suppress("DEPRECATION")
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    override fun onResume() { super.onResume(); tela.onResume() }
    override fun onPause() { tela.onPause(); super.onPause() }
}

private fun buffer(v: FloatArray): FloatBuffer =
    ByteBuffer.allocateDirect(v.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        .apply { put(v); position(0) }

// cada vértice: posição (3) + normal (3)
private fun cubo(): FloatArray {
    val v = ArrayList<Float>()
    for (eixo in 0..2) for (s in listOf(-0.5f, 0.5f)) {
        for ((a, b) in listOf(-1 to -1, 1 to -1, 1 to 1, -1 to -1, 1 to 1, -1 to 1)) {
            val p = FloatArray(3); p[eixo] = s; p[(eixo + 1) % 3] = a * 0.5f; p[(eixo + 2) % 3] = b * 0.5f
            val n = FloatArray(3); n[eixo] = s * 2
            v.addAll(p.toList()); v.addAll(n.toList())
        }
    }
    return v.toFloatArray()
}

// cilindro deitado no eixo X (rodas)
private fun cilindro(lados: Int = 18): FloatArray {
    val v = ArrayList<Float>()
    fun add(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float) { v.addAll(listOf(x, y, z, nx, ny, nz)) }
    for (i in 0 until lados) {
        val a = (2 * PI * i / lados).toFloat(); val b = (2 * PI * (i + 1) / lados).toFloat()
        for ((t, x) in listOf(a to -0.5f, b to -0.5f, b to 0.5f, a to -0.5f, b to 0.5f, a to 0.5f))
            add(x, cos(t), sin(t), 0f, cos(t), sin(t))
        for (x in listOf(-0.5f, 0.5f)) {
            add(x, 0f, 0f, x * 2, 0f, 0f)
            add(x, cos(a), sin(a), x * 2, 0f, 0f)
            add(x, cos(b), sin(b), x * 2, 0f, 0f)
        }
    }
    return v.toFloatArray()
}

private class Predio(val x: Float, val z: Float, val l: Float, val h: Float, val cor: Int)

class Jogo(private var recorde: Int, private val aoAtualizar: (String, Int) -> Unit) : GLSurfaceView.Renderer {
    @Volatile var acelera = false
    @Volatile var freio = false
    @Volatile var grau = false
    @Volatile var esquerda = false
    @Volatile var direita = false
    @Volatile var trocar = false

    private var moto = 0
    private var x = 0f; private var z = 0f; private var rumo = 0f; private var v = 0f
    private var angulo = 0f; private var giro = 0f; private var roda = 0f; private var deitada = 0f
    private var pontos = 0; private var combo = 0f; private var queda = 0f
    private var antes = 0L; private var hudEm = 0L

    // quarteirões de 30 m, com ruas entre eles
    private val predios = (-4..3).flatMap { i -> (-4..3).map { j ->
        val n = abs(i * 31 + j * 17)
        Predio(i * 30f + 15f, j * 30f + 15f, 10f + n % 7, 3f + n % 9,
            listOf(0xD7A86E, 0xB0BEC5, 0xEF9A9A, 0xA5D6A7, 0xFFE082)[n % 5])
    } }

    private var prog = 0; private var uMvp = 0; private var uModelo = 0; private var uCor = 0
    private var aPos = 0; private var aNormal = 0
    private val malhaCubo = cubo(); private val malhaRoda = cilindro()
    private val bufCubo = buffer(malhaCubo); private val bufRoda = buffer(malhaRoda)
    private val vp = FloatArray(16); private val proj = FloatArray(16); private val visao = FloatArray(16)
    private val mvp = FloatArray(16)

    override fun onSurfaceCreated(g: GL10?, c: EGLConfig?) {
        fun shader(tipo: Int, src: String) = GL.glCreateShader(tipo).also { GL.glShaderSource(it, src); GL.glCompileShader(it) }
        prog = GL.glCreateProgram()
        GL.glAttachShader(prog, shader(GL.GL_VERTEX_SHADER,
            "uniform mat4 mvp,modelo; attribute vec3 pos,normal; varying float luz;" +
            "void main(){vec3 n=normalize(mat3(modelo[0].xyz,modelo[1].xyz,modelo[2].xyz)*normal);" +
            "luz=0.55+0.45*max(dot(n,normalize(vec3(0.4,0.9,-0.3))),0.0); gl_Position=mvp*vec4(pos,1.0);}"))
        GL.glAttachShader(prog, shader(GL.GL_FRAGMENT_SHADER,
            "precision mediump float; uniform vec3 cor; varying float luz; void main(){gl_FragColor=vec4(cor*luz,1.0);}"))
        GL.glLinkProgram(prog)
        uMvp = GL.glGetUniformLocation(prog, "mvp"); uModelo = GL.glGetUniformLocation(prog, "modelo")
        uCor = GL.glGetUniformLocation(prog, "cor")
        aPos = GL.glGetAttribLocation(prog, "pos"); aNormal = GL.glGetAttribLocation(prog, "normal")
        GL.glEnable(GL.GL_DEPTH_TEST)
        GL.glClearColor(0.45f, 0.75f, 0.95f, 1f)
    }

    override fun onSurfaceChanged(g: GL10?, w: Int, h: Int) {
        GL.glViewport(0, 0, w, h)
        Matrix.perspectiveM(proj, 0, 55f, w.toFloat() / h, 0.1f, 220f)
    }

    private fun simular(dt: Float) {
        val m = MOTOS[moto]
        if (queda > 0f) { queda -= dt; if (queda <= 0f) { angulo = 0f; giro = 0f; x = 0f; z = 0f; rumo = 0f }; return }
        v += (if (acelera) m.acel else -2f) * dt
        if (freio) v -= 18f * dt
        v = v.coerceIn(0f, m.max)

        val k = dt * 60f
        var torque = -0.18f
        if (grau && v > 1.5f) torque += m.puxada else if (acelera && v > 2f) torque += 0.14f
        if (freio && angulo > 5f) torque -= 0.65f
        giro = (giro + torque * k) * 0.90f.pow(k)
        angulo += giro * k

        if (angulo <= 0f) {
            angulo = 0f; giro = 0f
            if (combo > 0f) { pontos += combo.toInt(); combo = 0f; recorde = max(recorde, pontos) }
        }
        if (angulo in 15f..105f && v > 2f) combo += v * dt * (if (angulo > 65f) 12f else 6f)

        val curva = (if (esquerda) 1f else 0f) - (if (direita) 1f else 0f)
        rumo += curva * dt * (if (angulo > 10f) 0.8f else 1.6f) * min(v / 6f, 1f)
        deitada += (-curva * min(v, 20f) * 1.2f - deitada) * min(dt * 8f, 1f)
        x += sin(rumo) * v * dt; z += cos(rumo) * v * dt
        roda = (roda + v * dt / m.raio * 57.3f) % 360f

        val bateu = predios.any { abs(x - it.x) < it.l / 2 + 0.4f && abs(z - it.z) < it.l / 2 + 0.4f } ||
            abs(x) > 130f || abs(z) > 130f
        if (angulo > 108f || bateu) { queda = 2f; v = 0f; combo = 0f }
    }

    private fun peca(base: FloatArray, cor: Int, px: Float, py: Float, pz: Float,
                     sx: Float, sy: Float, sz: Float, rx: Float = 0f, ehRoda: Boolean = false) {
        val m = base.copyOf()
        Matrix.translateM(m, 0, px, py, pz)
        if (rx != 0f) Matrix.rotateM(m, 0, rx, 1f, 0f, 0f)
        Matrix.scaleM(m, 0, sx, sy, sz)
        Matrix.multiplyMM(mvp, 0, vp, 0, m, 0)
        GL.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GL.glUniformMatrix4fv(uModelo, 1, false, m, 0)
        GL.glUniform3f(uCor, (cor shr 16 and 255) / 255f, (cor shr 8 and 255) / 255f, (cor and 255) / 255f)
        val buf = if (ehRoda) bufRoda else bufCubo
        buf.position(0); GL.glVertexAttribPointer(aPos, 3, GL.GL_FLOAT, false, 24, buf)
        buf.position(3); GL.glVertexAttribPointer(aNormal, 3, GL.GL_FLOAT, false, 24, buf)
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, (if (ehRoda) malhaRoda else malhaCubo).size / 6)
    }

    private fun desenharMoto() {
        val m = MOTOS[moto]
        val r = m.raio; val a = m.altura
        val b = FloatArray(16); Matrix.setIdentityM(b, 0)
        Matrix.translateM(b, 0, x, 0f, z)
        Matrix.rotateM(b, 0, rumo * 57.2958f, 0f, 1f, 0f)
        Matrix.rotateM(b, 0, if (queda > 0f) 80f else deitada, 0f, 0f, 1f)
        // empina girando em torno do ponto de apoio da roda traseira
        Matrix.translateM(b, 0, 0f, 0f, -0.65f)
        Matrix.rotateM(b, 0, -angulo, 1f, 0f, 0f)
        Matrix.translateM(b, 0, 0f, 0f, 0.65f)

        for (pz in listOf(-0.65f, 0.65f)) {
            peca(b, 0x151515, 0f, r, pz, 0.14f, r, r, ehRoda = true)
            peca(b, 0x9E9E9E, 0f, r, pz, 0.16f, r * 0.62f, r * 0.62f, ehRoda = true)
            peca(b, 0x222222, 0f, r, pz, 0.17f, r * 1.1f, 0.05f, rx = roda)  // raio girando
        }
        peca(b, 0x424242, 0f, r + 0.08f + a, 0f, 0.24f, 0.24f, 0.55f)          // motor
        peca(b, m.cor, 0f, r + 0.33f + a, 0.18f, m.tanque, 0.24f, 0.48f)       // tanque
        peca(b, 0x111111, 0f, r + 0.33f + a, -0.3f, 0.22f, 0.10f, 0.62f)       // banco
        peca(b, m.cor, 0f, r + 0.28f + a, -0.7f, 0.20f, 0.14f, 0.34f, rx = 14f) // rabeta
        peca(b, 0xBDBDBD, 0.17f, r + 0.02f, -0.45f, 0.09f, 0.09f, 0.7f, rx = 6f) // escapamento
        peca(b, 0xB0B0B0, 0f, r + 0.32f + a / 2, 0.57f, 0.18f, 0.72f + a, 0.07f, rx = -20f) // garfo
        peca(b, 0x212121, 0f, r + 0.72f + a, 0.42f, 0.70f, 0.05f, 0.05f)       // guidão
        peca(b, m.cor, 0f, r + 0.58f + a, 0.56f, 0.26f, 0.22f, 0.16f)          // carenagem
        peca(b, 0xFFF59D, 0f, r + 0.58f + a, 0.65f, 0.15f, 0.11f, 0.03f)       // farol
        peca(b, m.cor, 0f, r * 2 + 0.05f + a, 0.67f, 0.18f, 0.05f, 0.42f)      // para-lama
        // piloto
        val y = r + 0.38f + a
        for (lado in listOf(-0.16f, 0.16f)) {
            peca(b, 0x283593, lado, y + 0.04f, -0.08f, 0.12f, 0.13f, 0.44f)
            peca(b, 0x283593, lado, y - 0.2f, 0.14f, 0.11f, 0.42f, 0.11f)
            peca(b, 0xC68642, lado * 1.6f, y + 0.42f, 0.18f, 0.08f, 0.08f, 0.5f, rx = 18f)
        }
        peca(b, 0x212121, 0f, y + 0.34f, -0.17f, 0.34f, 0.52f, 0.22f, rx = 18f)
        peca(b, m.cor, 0f, y + 0.76f, -0.04f, 0.29f, 0.27f, 0.30f)             // capacete
        peca(b, 0x101010, 0f, y + 0.76f, 0.12f, 0.24f, 0.10f, 0.03f)           // viseira
    }

    override fun onDrawFrame(g: GL10?) {
        val agora = SystemClock.elapsedRealtime()
        val dt = if (antes == 0L) 0f else min((agora - antes) / 1000f, 0.05f)
        antes = agora
        if (trocar) { trocar = false; moto = (moto + 1) % MOTOS.size; combo = 0f; angulo = 0f; giro = 0f; v = 0f }
        simular(dt)

        GL.glClear(GL.GL_COLOR_BUFFER_BIT or GL.GL_DEPTH_BUFFER_BIT)
        GL.glUseProgram(prog)
        GL.glEnableVertexAttribArray(aPos); GL.glEnableVertexAttribArray(aNormal)
        // câmera atrás e um pouco de lado, para dar para ver o grau
        val c = rumo + 0.55f
        Matrix.setLookAtM(visao, 0, x - sin(c) * 4.2f, 2.3f, z - cos(c) * 4.2f, x, 1f, z, 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, proj, 0, visao, 0)

        val id = FloatArray(16); Matrix.setIdentityM(id, 0)
        peca(id, 0x689F38, 0f, -0.1f, 0f, 262f, 0.1f, 262f)                    // chão
        for (i in -4..4) {
            val p = i * 30f
            peca(id, 0x555555, p, -0.045f, 0f, 8f, 0.02f, 248f)
            peca(id, 0x555555, 0f, -0.04f, p, 248f, 0.02f, 8f)
            for (j in -24..24) if (abs(j * 5f - z) < 60f && abs(p - x) < 40f)
                peca(id, 0xFFEB3B, p, -0.025f, j * 5f, 0.15f, 0.01f, 2f)
        }
        for (p in predios) {
            peca(id, p.cor, p.x, p.h / 2, p.z, p.l, p.h, p.l)
            peca(id, 0x8D4B32, p.x, p.h + 0.15f, p.z, p.l + 0.4f, 0.3f, p.l + 0.4f)
        }
        desenharMoto()

        if (agora - hudEm > 100) {
            hudEm = agora
            val aviso = if (queda > 0f) "\nCAIU!" else if (combo > 0f) "\nGRAU +${combo.toInt()}" else ""
            aoAtualizar("${MOTOS[moto].nome}  |  ${(v * 3.6f).toInt()} km/h\nPontos $pontos  |  Recorde $recorde$aviso", recorde)
        }
    }
}
