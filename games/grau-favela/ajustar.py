"""Adapta o project.godot original para celular."""
import re, sys
p = sys.argv[1]
s = open(p).read()
s = s.replace('config/name="moto-player-controller"', 'config/name="Grau Favela"')
s = re.sub(r'run/main_scene=.*', 'run/main_scene="res://favela.tscn"', s)
s = s.replace('"Forward Plus"', '"GL Compatibility"')
s = s.replace('window/stretch/mode="canvas_items"', 'window/stretch/mode="canvas_items"\nwindow/stretch/aspect="expand"\nwindow/handheld/orientation=4')
s = s.replace('occlusion_culling/use_occlusion_culling=true', 'renderer/rendering_method="gl_compatibility"\nrenderer/rendering_method.mobile="gl_compatibility"\ntextures/vram_compression/import_etc2_astc=true')
s = s.replace('anti_aliasing/quality/screen_space_aa=1', '')
open(p, "w").write(s)
