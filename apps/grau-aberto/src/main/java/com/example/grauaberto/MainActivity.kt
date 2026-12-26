package com.example.grauaberto

import android.app.Activity
import android.content.Context
import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.opengl.GLUtils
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

/** Modelos CC0: moto de Duhgless, piloto da Quaternius e cidade da KayKit. */
class Moto(val nome: String, val cor: Int, val max: Float, val acel: Float, val puxada: Float)

val MOTOS = listOf(
    Moto("Popular 110", 0xE53935, 24f, 6f, 0.42f),
    Moto("Rua 160", 0x1E88E5, 31f, 8f, 0.48f),
    Moto("Trilha 160", 0xFFFFFF, 29f, 8f, 0.54f),
    Moto("Naked 250", 0xFDD835, 38f, 11f, 0.50f),
)

private class Parte(val buf: FloatBuffer, val vertices: Int, val textura: Int)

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
        jogo = Jogo(assets, prefs.getInt("recorde", 0)) { texto, recorde ->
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

private class Obstaculo(val x: Float, val z: Float, val mx: Float, val mz: Float)

class Jogo(private val arquivos: AssetManager, private var recorde: Int, private val aoAtualizar: (String, Int) -> Unit) : GLSurfaceView.Renderer {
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

    // um quarteirão a cada 30 m: quatro prédios e, em alguns, um carro parado
    private val centros = (-4..3).flatMap { i -> (-4..3).map { j -> i to j } }
    private val carros = listOf("car_sedan", "car_taxi", "car_hatchback")
    private val obstaculos = centros.flatMap { (i, j) ->
        val quarteirao = Obstaculo(i * 30f + 15f, j * 30f + 15f, 11.2f, 11.2f)
        if (abs(i * 7 + j * 3) % 4 == 1) listOf(quarteirao, Obstaculo(i * 30f + 2.9f, j * 30f + 15f, 1.1f, 2.1f))
        else listOf(quarteirao)
    }

    private var prog = 0; private var uMvp = 0; private var uModelo = 0; private var uCor = 0
    private var aPos = 0; private var aNormal = 0
    private val malhaCubo = cubo(); private val bufCubo = buffer(malhaCubo)
    private val texturas = HashMap<String, Int>()
    private var aUv = 0; private var uTextura = 0
    private var partes = mapOf<String, Parte>()
    private val vp = FloatArray(16); private val proj = FloatArray(16); private val visao = FloatArray(16)
    private val mvp = FloatArray(16)

    override fun onSurfaceCreated(g: GL10?, c: EGLConfig?) {
        fun shader(tipo: Int, src: String) = GL.glCreateShader(tipo).also { GL.glShaderSource(it, src); GL.glCompileShader(it) }
        prog = GL.glCreateProgram()
        GL.glAttachShader(prog, shader(GL.GL_VERTEX_SHADER,
            "uniform mat4 mvp,modelo; attribute vec3 pos,normal; attribute vec2 uv; varying float luz, longe; varying vec2 t;" +
            "void main(){t=uv; vec3 n=normalize(mat3(modelo[0].xyz,modelo[1].xyz,modelo[2].xyz)*normal);" +
            "luz=0.55+0.45*max(dot(n,normalize(vec3(0.4,0.9,-0.3))),0.0); gl_Position=mvp*vec4(pos,1.0); longe=clamp((gl_Position.w-45.0)/65.0,0.0,1.0);}"))
        GL.glAttachShader(prog, shader(GL.GL_FRAGMENT_SHADER,
            "precision mediump float; uniform vec3 cor; uniform float usa; uniform sampler2D tex;" +
            "varying float luz, longe; varying vec2 t; void main(){ vec3 c=cor; if(usa>0.5){ vec4 p=texture2D(tex,t);" +
            "if(p.a<0.5) discard; c=mix(p.rgb,p.rgb*cor,smoothstep(0.62,0.78,min(p.r,min(p.g,p.b))));}" +
            "gl_FragColor=vec4(mix(c*luz,vec3(0.45,0.75,0.95),longe),1.0);}"))
        GL.glLinkProgram(prog)
        uMvp = GL.glGetUniformLocation(prog, "mvp"); uModelo = GL.glGetUniformLocation(prog, "modelo")
        uCor = GL.glGetUniformLocation(prog, "cor")
        aPos = GL.glGetAttribLocation(prog, "pos"); aNormal = GL.glGetAttribLocation(prog, "normal")
        aUv = GL.glGetAttribLocation(prog, "uv"); uTextura = GL.glGetUniformLocation(prog, "usa")
        texturas.clear()
        val lista = HashMap<String, Parte>()
        for (n in listOf("quadro", "garfo", "roda_frente", "roda_tras")) lista[n] = carregar("moto/$n", "moto/$n.png")
        for (n in listOf("Skin", "Shirt", "Pants", "Belt", "Face", "Hair")) lista[n] = carregar("piloto/$n", null)
        for (n in ('A'..'H').map { "building_$it" } + carros + listOf("road_straight", "road_junction", "streetlight", "bush"))
            lista[n] = carregar("cidade/$n", "cidade/atlas.png")
        partes = lista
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
        roda = (roda + v * dt / 0.3f * 57.3f) % 360f

        val bateu = obstaculos.any { abs(x - it.x) < it.mx && abs(z - it.z) < it.mz } ||
            abs(x) > 130f || abs(z) > 130f
        if (angulo > 108f || bateu) { queda = 2f; v = 0f; combo = 0f }
    }

    private fun preparar(m: FloatArray, cor: Int) {
        Matrix.multiplyMM(mvp, 0, vp, 0, m, 0)
        GL.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GL.glUniformMatrix4fv(uModelo, 1, false, m, 0)
        GL.glUniform3f(uCor, (cor shr 16 and 255) / 255f, (cor shr 8 and 255) / 255f, (cor and 255) / 255f)
    }

    private fun peca(base: FloatArray, cor: Int, px: Float, py: Float, pz: Float,
                     sx: Float, sy: Float, sz: Float) {
        val m = base.copyOf()
        Matrix.translateM(m, 0, px, py, pz)
        Matrix.scaleM(m, 0, sx, sy, sz)
        preparar(m, cor)
        GL.glUniform1f(uTextura, 0f)
        GL.glDisableVertexAttribArray(aUv)
        bufCubo.position(0); GL.glVertexAttribPointer(aPos, 3, GL.GL_FLOAT, false, 24, bufCubo)
        bufCubo.position(3); GL.glVertexAttribPointer(aNormal, 3, GL.GL_FLOAT, false, 24, bufCubo)
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, malhaCubo.size / 6)
    }

    // cada vértice do arquivo: posição (3) + normal (3) + textura (2)
    private fun carregar(nome: String, imagem: String?): Parte {
        val bytes = arquivos.open("$nome.bin").use { it.readBytes() }
        val dados = FloatArray(bytes.size / 4)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(dados)
        val textura = if (imagem == null) 0 else texturas.getOrPut(imagem) { textura(imagem) }
        return Parte(buffer(dados), dados.size / 8, textura)
    }

    private fun textura(arquivo: String): Int {
        val id = IntArray(1)
        GL.glGenTextures(1, id, 0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, id[0])
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_NEAREST)
        val bitmap = arquivos.open(arquivo).use { BitmapFactory.decodeStream(it) }
        GLUtils.texImage2D(GL.GL_TEXTURE_2D, 0, bitmap, 0)
        bitmap.recycle()
        return id[0]
    }

    private fun modelo(base: FloatArray, nome: String, cor: Int, y: Float = 0f, z: Float = 0f, giroRoda: Float = 0f) {
        val parte = partes.getValue(nome)
        val m = base.copyOf()
        Matrix.translateM(m, 0, 0f, y, z)
        Matrix.rotateM(m, 0, giroRoda, 1f, 0f, 0f)
        preparar(m, cor)
        GL.glUniform1f(uTextura, if (parte.textura != 0) 1f else 0f)
        GL.glBindTexture(GL.GL_TEXTURE_2D, parte.textura)
        GL.glEnableVertexAttribArray(aUv)
        parte.buf.position(0); GL.glVertexAttribPointer(aPos, 3, GL.GL_FLOAT, false, 32, parte.buf)
        parte.buf.position(3); GL.glVertexAttribPointer(aNormal, 3, GL.GL_FLOAT, false, 32, parte.buf)
        parte.buf.position(6); GL.glVertexAttribPointer(aUv, 2, GL.GL_FLOAT, false, 32, parte.buf)
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, parte.vertices)
    }

private fun desenharMoto() {
        val m = MOTOS[moto]
        val b = FloatArray(16); Matrix.setIdentityM(b, 0)
        Matrix.translateM(b, 0, x, 0f, z)
        Matrix.rotateM(b, 0, rumo * 57.2958f, 0f, 1f, 0f)
        Matrix.rotateM(b, 0, if (queda > 0f) 80f else deitada, 0f, 0f, 1f)
        // empina girando em torno do ponto de apoio da roda traseira
        Matrix.translateM(b, 0, 0f, 0f, -0.65f)
        Matrix.rotateM(b, 0, -angulo, 1f, 0f, 0f)
        Matrix.translateM(b, 0, 0f, 0f, 0.65f)

        modelo(b, "quadro", m.cor)
        modelo(b, "garfo", 0xFFFFFF)
        modelo(b, "roda_frente", 0xFFFFFF, 0.305f, 0.648f, roda)
        modelo(b, "roda_tras", 0xFFFFFF, 0.288f, -0.653f, roda)
        // piloto já posado; a camisa usa a cor da moto
        for ((nome, cor) in listOf("Skin" to 0x9C6644, "Shirt" to m.cor, "Pants" to 0x2B4C7E,
                "Belt" to 0x222222, "Face" to 0xFFFFF7, "Hair" to 0x2A1B10)) modelo(b, nome, cor)
    }

    private fun objeto(nome: String, px: Float, py: Float, pz: Float, sx: Float, sy: Float, sz: Float, graus: Float = 0f) {
        val m = FloatArray(16); Matrix.setIdentityM(m, 0)
        Matrix.translateM(m, 0, px, py, pz)
        Matrix.rotateM(m, 0, graus, 0f, 1f, 0f)
        Matrix.scaleM(m, 0, sx, sy, sz)
        modelo(m, nome, 0xFFFFFF)
    }

    // desenha só o que está perto e à frente
    private fun visivel(px: Float, pz: Float): Boolean {
        val dx = px - x; val dz = pz - z
        return dx * dx + dz * dz < 100f * 100f && dx * sin(rumo) + dz * cos(rumo) > -25f
    }

    private fun desenharCidade() {
        for (i in -4..4) for (j in -4..4) {
            val px = i * 30f; val pz = j * 30f
            if (!visivel(px, pz)) continue
            objeto("road_junction", px, -0.1f, pz, 4f, 1f, 4f)
            if (j < 4) objeto("road_straight", px, -0.1f, pz + 15f, 4f, 1f, 11f)
            if (i < 4) objeto("road_straight", px + 15f, -0.1f, pz, 4f, 1f, 11f, 90f)
        }
        for ((i, j) in centros) {
            val px = i * 30f + 15f; val pz = j * 30f + 15f
            if (!visivel(px, pz)) continue
            var k = 0
            for (dx in listOf(-5.5f, 5.5f)) for (dz in listOf(-5.5f, 5.5f)) {
                val letra = 'A' + abs(i * 5 + j * 3 + k++) % 8
                objeto("building_$letra", px + dx, -0.45f, pz + dz, 5.5f, 5.5f, 5.5f, if (dz < 0) 180f else 0f)
            }
            objeto("streetlight", px - 10.7f, 0f, pz - 10.7f, 5f, 5f, 5f)
            objeto("streetlight", px + 10.7f, 0f, pz + 10.7f, 5f, 5f, 5f, 180f)
            objeto("bush", px - 10.7f, 0f, pz, 4f, 4f, 4f)
            if (abs(i * 7 + j * 3) % 4 == 1) objeto(carros[abs(i + j) % 3], i * 30f + 2.9f, 0.24f, pz, 4f, 4f, 4f)
        }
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
        peca(id, 0x689F38, 0f, -0.2f, 0f, 262f, 0.1f, 262f)                    // chão
        desenharCidade()
        desenharMoto()

        if (agora - hudEm > 100) {
            hudEm = agora
            val aviso = if (queda > 0f) "\nCAIU!" else if (combo > 0f) "\nGRAU +${combo.toInt()}" else ""
            aoAtualizar("${MOTOS[moto].nome}  |  ${(v * 3.6f).toInt()} km/h\nPontos $pontos  |  Recorde $recorde$aviso", recorde)
        }
    }
}
