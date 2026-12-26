extends Node3D
## Favela gerada em módulos: becos, casas de tijolo, lajes, zinco, caixas d'água e fiação.

const BLOCO := 22.0      # distância entre ruas
const N := 4             # quarteirões para cada lado do centro

var rng := RandomNumberGenerator.new()
var lotes := {}          # material -> [mesh, [transforms]]
var corpo := StaticBody3D.new()
var mats := {}

func _ready() -> void:
	rng.seed = 2026
	add_child(corpo)
	_materiais()
	_ambiente()
	_chao()
	for i in range(-N, N):
		for j in range(-N, N):
			_quarteirao(Vector3((i + 0.5) * BLOCO, 0, (j + 0.5) * BLOCO))
	_morro()
	_postes()
	_muro()
	_publicar()
	var player = load("res://scenes/bike/player_controller.tscn").instantiate()
	player.position = Vector3(0, 0.5, 0)
	add_child(player)
	add_child(load("res://toque.gd").new())
	_limpar_hud.call_deferred(player)

func _ruido(a: Color, b: Color, freq: float) -> NoiseTexture2D:
	var n := FastNoiseLite.new()
	n.frequency = freq
	var g := Gradient.new()
	g.set_color(0, a)
	g.set_color(1, b)
	var t := NoiseTexture2D.new()
	t.width = 256
	t.height = 256
	t.seamless = true
	t.noise = n
	t.color_ramp = g
	return t

func _tijolo() -> ImageTexture:
	var img := Image.create(128, 128, false, Image.FORMAT_RGB8)
	img.fill(Color(0.55, 0.52, 0.48))
	for linha in 8:
		var desl := 16 if linha % 2 else 0
		for col in 5:
			var cor := Color(0.62, 0.27, 0.16).lightened(rng.randf() * 0.18).darkened(rng.randf() * 0.15)
			var r := Rect2i(col * 32 - desl + 1, linha * 16 + 1, 30, 14)
			img.fill_rect(r.intersection(Rect2i(0, 0, 128, 128)), cor)
	img.generate_mipmaps()
	return ImageTexture.create_from_image(img)

func _mat(tex: Texture2D, cor := Color.WHITE, escala := 0.5, rugoso := 0.95) -> StandardMaterial3D:
	var m := StandardMaterial3D.new()
	m.albedo_texture = tex
	m.albedo_color = cor
	m.roughness = rugoso
	m.uv1_triplanar = true
	m.uv1_world_triplanar = true
	m.uv1_scale = Vector3.ONE * escala
	return m

func _materiais() -> void:
	var reboco := _ruido(Color(0.78, 0.78, 0.78), Color(1, 1, 1), 0.04)
	mats.tijolo = _mat(_tijolo(), Color.WHITE, 0.8)
	var i := 0
	for c in [Color("c9b79c"), Color("7fa8a0"), Color("d9a441"), Color("b5675a"), Color("8d8d88")]:
		mats["reboco%d" % i] = _mat(reboco, c, 0.35)
		i += 1
	mats.laje = _mat(reboco, Color("77736d"), 0.3)
	mats.zinco = _mat(_ruido(Color("5d6063"), Color("a7a29a"), 0.08), Color.WHITE, 0.4, 0.45)
	mats.zinco.metallic = 0.6
	mats.caixa = _mat(reboco, Color("1f62b5"), 0.5, 0.5)
	mats.vidro = _mat(reboco, Color("1c2630"), 0.5, 0.2)
	mats.madeira = _mat(_ruido(Color("3b2618"), Color("6a4a30"), 0.02), Color.WHITE, 0.8)
	mats.concreto = _mat(reboco, Color("9a968d"), 0.3)
	mats.asfalto = _mat(_ruido(Color("26262a"), Color("45433f"), 0.12), Color.WHITE, 0.25)
	mats.fio = _mat(reboco, Color("111111"), 1.0)

## Agrupa peças iguais em MultiMesh para o celular aguentar.
func _peca(mat: String, pos: Vector3, tam: Vector3, rot := Vector3.ZERO, solido := false, cilindro := false) -> void:
	var chave := "%s_%s_%d_%d" % [mat, cilindro, floori(pos.x / 44.0), floori(pos.z / 44.0)]
	if not lotes.has(chave):
		var mesh: Mesh
		if cilindro:
			var c := CylinderMesh.new()
			c.top_radius = 0.5
			c.bottom_radius = 0.5
			c.height = 1.0
			c.radial_segments = 10
			c.rings = 0
			mesh = c
		else:
			mesh = BoxMesh.new()
		mesh.surface_set_material(0, mats[mat]) if mesh is ArrayMesh else mesh.set("material", mats[mat])
		lotes[chave] = [mesh, []]
	var b := Basis.from_euler(rot) * Basis.from_scale(tam)
	lotes[chave][1].append(Transform3D(b, pos))
	if solido:
		var col := CollisionShape3D.new()
		var forma := BoxShape3D.new()
		forma.size = tam
		col.shape = forma
		col.position = pos
		col.rotation = rot
		corpo.add_child(col)

func _publicar() -> void:
	for chave in lotes:
		var mm := MultiMesh.new()
		mm.transform_format = MultiMesh.TRANSFORM_3D
		mm.mesh = lotes[chave][0]
		var ts: Array = lotes[chave][1]
		mm.instance_count = ts.size()
		for k in ts.size():
			mm.set_instance_transform(k, ts[k])
		var no := MultiMeshInstance3D.new()
		no.multimesh = mm
		add_child(no)

func _casa(p: Vector3, larg: float, fundo: float, andares: int, solido: bool, frente: float) -> void:
	var y := p.y
	for a in andares:
		var alt := rng.randf_range(2.6, 3.0)
		var mat := "tijolo" if rng.randf() < 0.55 else "reboco%d" % rng.randi_range(0, 4)
		var recuo := 0.0 if a == 0 else rng.randf_range(0.0, 0.7)
		var l := larg - recuo
		var f := fundo - recuo
		_peca(mat, Vector3(p.x, y + alt / 2, p.z), Vector3(l, alt, f), Vector3.ZERO, solido and a == 0)
		# laje saliente entre os andares
		_peca("laje", Vector3(p.x, y + alt, p.z), Vector3(l + 0.3, 0.16, f + 0.3))
		var face := p.z + frente * (f / 2 + 0.03)
		if a == 0:
			_peca("madeira", Vector3(p.x - l * 0.25, y + 1.05, face), Vector3(0.95, 2.1, 0.06))
		_peca("vidro", Vector3(p.x + l * 0.2, y + 1.55, face), Vector3(1.1, 0.9, 0.06))
		for barra in [-0.3, 0.0, 0.3]:
			_peca("fio", Vector3(p.x + l * 0.2 + barra, y + 1.55, face + frente * 0.05), Vector3(0.04, 0.9, 0.03))
		y += alt
	if rng.randf() < 0.35:
		_peca("zinco", Vector3(p.x, y + 0.7, p.z), Vector3(larg + 0.5, 0.07, fundo + 0.5), Vector3(rng.randf_range(-0.12, 0.12), 0, 0))
		for sx in [-1.0, 1.0]:
			_peca("madeira", Vector3(p.x + sx * larg * 0.45, y + 0.35, p.z), Vector3(0.12, 0.7, 0.12))
	elif rng.randf() < 0.75:
		var cx := p.x + rng.randf_range(-1.0, 1.0)
		_peca("caixa", Vector3(cx, y + 0.65, p.z), Vector3(1.3, 1.1, 1.3), Vector3.ZERO, false, true)
		_peca("caixa", Vector3(cx, y + 1.26, p.z), Vector3(1.4, 0.14, 1.4), Vector3.ZERO, false, true)

func _quarteirao(c: Vector3) -> void:
	for sx in [-1.0, 1.0]:
		for sz in [-1.0, 1.0]:
			var larg := rng.randf_range(6.4, 7.6)
			var fundo := rng.randf_range(6.4, 7.6)
			var p := c + Vector3(sx * 4.0, 0, sz * 4.0)
			_casa(p, larg, fundo, rng.randi_range(1, 3), true, sz)
	# entulho e rampa de madeira em alguns becos
	if rng.randf() < 0.3:
		_peca("madeira", c + Vector3(-BLOCO / 2 + 1.6, 0.35, 0), Vector3(1.8, 0.12, 3.6), Vector3(-0.2, 0, 0), true)

func _chao() -> void:
	var lado := N * BLOCO * 2 + 160.0
	_peca("asfalto", Vector3(0, -0.5, 0), Vector3(lado, 1, lado), Vector3.ZERO, true)
	for i in range(-N, N + 1):
		for k in 24:
			# remendos e lombadas
			if rng.randf() < 0.25:
				_peca("concreto", Vector3(i * BLOCO + rng.randf_range(-1.5, 1.5), 0.005, -N * BLOCO + k * 7.3), Vector3(rng.randf_range(1, 3), 0.02, rng.randf_range(1, 4)))

## Casas empilhadas em degraus ao redor: dá a silhueta de morro no horizonte.
func _morro() -> void:
	var borda := N * BLOCO + 8.0
	for degrau in 6:
		var d := borda + degrau * 9.0
		var y := degrau * 4.2
		var x := -d
		while x <= d:
			for lado in 4:
				var p := Vector3(x, y, d).rotated(Vector3.UP, lado * PI / 2)
				p.y = y
				if degrau > 0:
					_peca("concreto", Vector3(p.x, y / 2, p.z), Vector3(7.5, y, 7.5))
				_casa(p, rng.randf_range(5.5, 7.5), rng.randf_range(5.5, 7.5), rng.randi_range(1, 2), false, -signf(p.z))
			x += 8.0

func _muro() -> void:
	var d := N * BLOCO + 3.0
	for s in [-1.0, 1.0]:
		_peca("concreto", Vector3(0, 1.2, s * d), Vector3(d * 2, 2.4, 0.5), Vector3.ZERO, true)
		_peca("concreto", Vector3(s * d, 1.2, 0), Vector3(0.5, 2.4, d * 2), Vector3.ZERO, true)

func _postes() -> void:
	for i in range(-N, N + 1):
		var x := i * BLOCO + 2.6
		for j in range(-N, N):
			var z := j * BLOCO + 3.0
			_peca("concreto", Vector3(x, 3.5, z), Vector3(0.28, 7, 0.28), Vector3.ZERO, true, false)
			_peca("madeira", Vector3(x, 6.6, z), Vector3(1.4, 0.12, 0.12))
			for fio in 4:
				var dx := rng.randf_range(-0.6, 0.6)
				_peca("fio", Vector3(x + dx, 6.6 - fio * 0.18, z + BLOCO / 2), Vector3(0.025, 0.025, BLOCO), Vector3(0, rng.randf_range(-0.03, 0.03), 0))

func _ambiente() -> void:
	var ceu := ProceduralSkyMaterial.new()
	ceu.sky_top_color = Color("39598c")
	ceu.sky_horizon_color = Color("e8a66b")
	ceu.ground_horizon_color = Color("8a6650")
	ceu.ground_bottom_color = Color("2b2420")
	var env := Environment.new()
	env.background_mode = Environment.BG_SKY
	env.sky = Sky.new()
	env.sky.sky_material = ceu
	env.ambient_light_source = Environment.AMBIENT_SOURCE_SKY
	env.ambient_light_energy = 0.8
	env.tonemap_mode = Environment.TONE_MAPPER_FILMIC
	env.fog_enabled = true
	env.fog_light_color = Color("c9906a")
	env.fog_density = 0.004
	env.fog_sky_affect = 0.2
	var we := WorldEnvironment.new()
	we.environment = env
	add_child(we)
	var sol := DirectionalLight3D.new()
	sol.rotation_degrees = Vector3(-32, 40, 0)
	sol.light_color = Color("ffd2a1")
	sol.light_energy = 1.4
	sol.shadow_enabled = true
	sol.directional_shadow_max_distance = 60.0
	add_child(sol)

## Tira rodinhas, texto de depuração e medidores que ficavam embaixo dos botões.
func _limpar_hud(player: Node) -> void:
	var rodinhas := player.get_node("%TrainingWheels")
	rodinhas.visible = false
	rodinhas.process_mode = Node.PROCESS_MODE_DISABLED
	player.get_node("%DBGPlayerState").get_parent().visible = false
	for nome in ["%ThrottleBar", "%RPMBar", "%BrakeDangerBar", "%ClutchBar"]:
		player.get_node(nome).get_parent().visible = false
	for nome in ["%DifficultyLabel", "%BoostLabel"]:
		player.get_node(nome).visible = false
	var caixa: Control = player.get_node("%SpeedLabel").get_parent()
	caixa.size_flags_vertical = Control.SIZE_SHRINK_BEGIN
