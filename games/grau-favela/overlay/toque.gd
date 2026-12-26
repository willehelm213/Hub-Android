extends CanvasLayer
## Botões de toque que acionam as mesmas ações do teclado/controle.

func _ready() -> void:
	layer = 10
	_botao("◀", Vector2(40, -260), false, ["steer_left"])
	_botao("▶", Vector2(280, -260), false, ["steer_right"])
	_botao("ACELERA", Vector2(-260, -260), true, ["throttle_pct"])
	_botao("GRAU", Vector2(-500, -260), true, ["throttle_pct", "lean_back"])
	_botao("FREIO", Vector2(-260, -500), true, ["brake_front_pct", "brake_rear"])
	_botao("DESCE", Vector2(-500, -500), true, ["lean_forward"])

func _botao(nome: String, pos: Vector2, direita: bool, acoes: Array) -> void:
	var b := TouchScreenButton.new()
	var forma := RectangleShape2D.new()
	forma.size = Vector2(220, 220)
	b.shape = forma
	var fundo := ColorRect.new()
	fundo.color = Color(0, 0, 0, 0.35)
	fundo.size = Vector2(220, 220)
	fundo.mouse_filter = Control.MOUSE_FILTER_IGNORE
	b.add_child(fundo)
	var t := Label.new()
	t.text = nome
	t.size = fundo.size
	t.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	t.vertical_alignment = VERTICAL_ALIGNMENT_CENTER
	t.add_theme_font_size_override("font_size", 40)
	b.add_child(t)
	var colocar := func():
		var v := get_viewport().get_visible_rect().size
		b.position = Vector2((v.x if direita else 0.0) + pos.x, v.y + pos.y)
	colocar.call()
	get_viewport().size_changed.connect(colocar)
	# o botão segura várias ações; soltar um não solta a ação que outro ainda segura
	b.pressed.connect(func(): _mudar(acoes, 1))
	b.released.connect(func(): _mudar(acoes, -1))
	add_child(b)

var seguras := {}

func _mudar(acoes: Array, d: int) -> void:
	for a in acoes:
		seguras[a] = max(seguras.get(a, 0) + d, 0)
		if seguras[a] > 0:
			Input.action_press(a)
		else:
			Input.action_release(a)
