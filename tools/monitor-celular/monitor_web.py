"""Monitor local do adb logcat. Uso: python monitor_web.py  ->  http://localhost:8080"""
import atexit
import http.server
import itertools
import json
import os
import re
import shutil
import subprocess
import threading
import time
import webbrowser
from collections import deque
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

import inspetor

HOST = "127.0.0.1"  # só este computador acessa: os logs podem conter dados pessoais
PORT = 8080
MAX_LOGS = 300

logs = {"acoes": deque(maxlen=MAX_LOGS), "apps": deque(maxlen=MAX_LOGS)}
lock = threading.Lock()
estado = {"adb": "Iniciando..."}
ids = itertools.count(1)
detalhes = {}  # id -> cabeçalhos e corpo, buscados só ao expandir

PROXY = "8081"
VIVO = "/data/local/tmp/monitor_vivo"
# Roda no CELULAR: remove o proxy se o PC ficar 15 s sem dar sinal
VIGIA = ("nohup setsid sh -c 'while sleep 3; do "
         f"[ $(($(date +%s)-$(stat -c %Y {VIVO} 2>/dev/null || echo 0))) -gt 15 ] && break; "
         "done; settings put global http_proxy :0' >/dev/null 2>&1 &")
rede = {"proc": None, "erro": ""}
rede_lock = threading.RLock()
URL_RE = re.compile(r"https?://[^\s\"'<>{}]+")

HTML_PAGE = """<!DOCTYPE html>
<html lang="pt-BR">
<head>
<meta charset="UTF-8">
<title>Monitor Android</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body { background: #0d1117; color: #c9d1d9; font: 13px/1.5 Consolas, monospace;
         display: flex; flex-direction: column; height: 100vh; }
  header, .toolbar { padding: 10px 18px; display: flex; gap: 10px; align-items: center;
                     flex-wrap: wrap; border-bottom: 1px solid #30363d; }
  header { background: #161b22; justify-content: space-between; }
  .title { font-size: 16px; color: #58a6ff; font-weight: bold; }
  button, input[type=text] { background: #21262d; color: #c9d1d9; border: 1px solid #30363d;
                             padding: 6px 12px; border-radius: 6px; font: inherit; }
  button { cursor: pointer; }
  button.active { background: #1f6feb; color: #fff; }
  input[type=text] { flex: 1; max-width: 360px; }
  #status { margin-left: auto; color: #3fb950; }
  #logs { flex: 1; overflow-y: auto; padding: 12px 18px; background: #010409; }
  .row { border-bottom: 1px solid #161b22; padding: 4px 0; word-break: break-all; }
  summary { cursor: pointer; }
  pre { white-space: pre-wrap; background: #161b22; padding: 10px; margin: 6px 0; border-radius: 6px; }
  .time { color: #8b949e; margin-right: 8px; }
  .acao, .net, .link { font-weight: bold; margin-right: 8px; }
  .acao { color: #3fb950; } .net { color: #f0883e; } .link { color: #a371f7; }
</style>
</head>
<body>
  <header>
    <div class="title">📱 Monitor Android</div>
    <div>
      <button id="btn-acoes" class="active" onclick="setTab('acoes')">Ações em Tempo Real</button>
      <button id="btn-apps" onclick="setTab('apps')">Rede e Ações dos Apps</button>
      <button id="btn-eng" onclick="setTab('eng')">Engenharia Reversa</button>
    </div>
    <div>
      <button onclick="fetch('/api/tela', JSON_POST)">Espelhar tela</button>
      <button id="btn-rede" onclick="alternarRede()">Ligar captura de rede</button>
      <button onclick="clearLogs()">Limpar</button>
      <button id="btn-salvar" onclick="salvarRelatorio()" hidden>Salvar relatório</button>
    </div>
  </header>
  <div class="toolbar">
    <input type="text" id="filter" placeholder="Filtrar (ex: chrome, http)" oninput="render()">
    <label><input type="checkbox" id="autoscroll" checked> Rolar automaticamente</label>
    <span id="status"></span>
  </div>
  <div id="logs"></div>
<script>
  let tab = 'acoes';
  let data = { acoes: [], apps: [] };
  const abertos = new Map();  // id -> texto do detalhe
  const JSON_POST = { method: 'POST', headers: { 'Content-Type': 'application/json' }, keepalive: true };

  async function alternarRede() {
    const b = document.getElementById('btn-rede');
    b.disabled = true;
    await fetch('/api/rede/' + (data.rede ? 'desligar' : 'ligar'), JSON_POST);
    b.disabled = false;
    fetchLogs();
  }

  // fechar a aba desliga a captura
  addEventListener('pagehide', () => { if (data.rede) fetch('/api/rede/desligar', JSON_POST); });

  async function expandir(ev, id) {
    ev.preventDefault();
    if (abertos.has(id)) abertos.delete(id);
    else abertos.set(id, await (await fetch('/api/det?id=' + id)).text());
    render();
  }

  function linha(i) {
    const topo = `<span class="time">[${i.time}]</span><span class="${i.kind}">${escapeHtml(i.tag)}</span><span>${escapeHtml(i.msg)}</span>`;
    if (!i.det) return `<div class="row">${topo}</div>`;
    const corpo = abertos.has(i.id) ? `<pre>${escapeHtml(abertos.get(i.id))}</pre>` : '';
    return `<div class="row"><summary onclick="expandir(event, ${i.id})">▸ ${topo}</summary>${corpo}</div>`;
  }

  let listaApps = null, relatorio = null, alvo = '', pedido = 0;

  async function api(url) {
    const r = await fetch(url);
    if (!r.ok) throw new Error(await r.text());
    return r.json();
  }

  async function carregarApps() {
    try { listaApps = await api('/api/apps'); render(); }
    catch (e) { document.getElementById('logs').textContent = e.message; }
  }

  async function analisar(i) {
    const meu = ++pedido;
    alvo = listaApps[i].pacote;
    relatorio = ['Analisando ' + alvo + '... (apps grandes demoram)'];
    document.getElementById('filter').value = '';
    render();
    let novo;
    try { novo = await api('/api/analise?pkg=' + encodeURIComponent(alvo)); }
    catch (e) { novo = [e.message]; }
    if (meu === pedido) { relatorio = novo; render(); }
  }

  function renderEng(box, f) {
    document.getElementById('btn-salvar').hidden = !relatorio;
    if (relatorio) {
      const achados = relatorio.filter(l => l.toLowerCase().includes(f));
      const resto = achados.length > 3000 ? `\\n... mais ${achados.length - 3000} linhas: use o filtro ou salve` : '';
      box.innerHTML = `<pre>${escapeHtml(achados.slice(0, 3000).join('\\n') + resto)}</pre>`;
      return;
    }
    box.innerHTML = !listaApps ? 'Lendo os apps do celular...' : listaApps
      .map((a, i) => [a, i])
      .filter(([a]) => a.pacote.toLowerCase().includes(f))
      .map(([a, i]) => `<div class="row"><button onclick="analisar(${i})">Analisar</button> ${escapeHtml(a.pacote)}${a.sistema ? ' (sistema)' : ''}</div>`)
      .join('');
  }

  function salvarRelatorio() {
    const a = document.createElement('a');
    a.href = URL.createObjectURL(new Blob([relatorio.join('\\n')], { type: 'text/plain' }));
    a.download = alvo + '.txt';
    a.click();
    URL.revokeObjectURL(a.href);
  }

  function setTab(t) {
    tab = t;
    document.getElementById('btn-salvar').hidden = true;
    if (t === 'eng' && !listaApps) carregarApps();
    for (const id of ['acoes', 'apps', 'eng'])
      document.getElementById('btn-' + id).classList.toggle('active', id === t);
    render();
  }

  function escapeHtml(s) {
    return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
  }

  function render() {
    const box = document.getElementById('logs');
    const f = document.getElementById('filter').value.toLowerCase();
    if (tab === 'eng') return renderEng(box, f);
    box.innerHTML = data[tab]
      .filter(i => (i.tag + ' ' + i.msg).toLowerCase().includes(f))
      .map(linha)
      .join('') || 'Aguardando eventos do celular...';
    if (document.getElementById('autoscroll').checked) box.scrollTop = box.scrollHeight;
  }

  async function fetchLogs() {
    const status = document.getElementById('status');
    try {
      data = await (await fetch('/api/logs')).json();
      status.textContent = data.erro || data.adb;
      document.getElementById('btn-rede').textContent = data.rede ? 'Desligar captura de rede' : 'Ligar captura de rede';
      document.getElementById('btn-rede').classList.toggle('active', data.rede);
      if (tab !== 'eng') render();
    } catch (e) {
      status.textContent = 'Servidor parado';
    }
  }

  async function clearLogs() {
    if (tab === 'eng') { pedido++; relatorio = null; listaApps = null; render(); return carregarApps(); }
    await fetch('/api/clear?tab=' + tab, { method: 'POST' });
    fetchLogs();
  }

  setInterval(fetchLogs, 1000);
  fetchLogs();
</script>
</body>
</html>
"""


def add_log(aba, tag, msg, kind, det=""):
    with lock:
        item = {"id": next(ids), "time": time.strftime("%H:%M:%S"), "tag": tag,
                "msg": msg, "kind": kind, "det": bool(det)}
        if det:
            detalhes[item["id"]] = det
            while len(detalhes) > MAX_LOGS:
                del detalhes[next(iter(detalhes))]
        logs[aba].append(item)


def shell(adb, comando):
    subprocess.run([adb, "shell", comando], check=True, timeout=10, capture_output=True)


def ligar_rede():
    with rede_lock:
        if rede["proc"]:
            return
        rede["erro"] = ""
        try:
            adb = achar_adb()
            mitm = shutil.which("mitmdump") or r"C:\Program Files\mitmproxy\bin\mitmdump.exe"
            if not Path(mitm).exists():
                rede["erro"] = "mitmdump não encontrado"
                return
            ponte = str(Path(__file__).with_name("mitm_bridge.py"))
            rede["proc"] = subprocess.Popen(
                [mitm, "--listen-host", "127.0.0.1", "-p", PROXY, "-q", "-s", ponte])
            shell(adb, f"touch {VIVO}")
            shell(adb, VIGIA)  # a proteção entra ANTES do proxy
            subprocess.run([adb, "reverse", f"tcp:{PROXY}", f"tcp:{PROXY}"], check=True, timeout=10)
            shell(adb, f"settings put global http_proxy 127.0.0.1:{PROXY}")
        except (OSError, subprocess.SubprocessError):
            desligar_rede()
            rede["erro"] = "Falha ao ligar: confira o cabo e o 'adb devices'"


def desligar_rede():
    with rede_lock:
        proc, rede["proc"] = rede["proc"], None
        if not proc:
            return
        try:
            adb = achar_adb()
            shell(adb, f"settings put global http_proxy :0; rm -f {VIVO}")
            subprocess.run([adb, "reverse", "--remove", f"tcp:{PROXY}"], timeout=10, capture_output=True)
        except (OSError, subprocess.SubprocessError):
            rede["erro"] = "Sem cabo: o celular remove o proxy sozinho em cerca de 15 s"
        finally:
            proc.terminate()


def achar_scrcpy():
    if shutil.which("scrcpy"):
        return shutil.which("scrcpy")
    local = Path(os.environ.get("LOCALAPPDATA", Path.home()))
    for pasta, padrao in ((local / "Microsoft" / "WinGet" / "Packages", "Genymobile.scrcpy*/**/scrcpy.exe"),
                          (Path.home() / "Downloads" / "scrcpy", "**/scrcpy.exe")):
        for achado in pasta.glob(padrao):
            return str(achado)
    return None


tela = {"proc": None}


def abrir_tela():
    if tela["proc"] and tela["proc"].poll() is None:
        return
    exe = achar_scrcpy()
    if not exe:
        rede["erro"] = "scrcpy não instalado: winget install -e --id Genymobile.scrcpy"
        return
    try:
        # o mesmo adb do monitor: dois adb diferentes derrubam a captura
        ambiente = dict(os.environ, ADB=achar_adb())
        tela["proc"] = subprocess.Popen(
            [exe, "--max-size=1024", "--max-fps=60", "--video-bit-rate=4M", "--no-audio"], env=ambiente)
        rede["erro"] = ""
    except OSError:
        rede["erro"] = "Não foi possível abrir o scrcpy"


def manter_vivo():
    while True:
        time.sleep(3)
        with rede_lock:
            if not rede["proc"]:
                continue
            try:
                if rede["proc"].poll() is not None:
                    raise OSError("proxy encerrou")
                shell(achar_adb(), f"touch {VIVO}")
            except (OSError, subprocess.SubprocessError):
                desligar_rede()
                rede["erro"] = "Captura desligada: celular ou proxy desconectado"


def classificar(line):
    if any(k in line for k in ("ActivityTaskManager", "START u0", "Displayed ")):
        add_log("acoes", "TELA/APP", line, "acao")
    elif any(k in line for k in ("InputDispatcher", "MIUIInput")):
        add_log("acoes", "INPUT", line, "acao")

    urls = URL_RE.findall(line)
    if urls:
        add_log("apps", "LINK/URL", f"{' | '.join(urls)}  ({line[:90]})", "link")
    elif any(k in line for k in ("OkHttp", "HttpURLConnection", "Retrofit",
                                 "NetworkSecurity", "android.intent.action.VIEW")):
        add_log("apps", "REDE/INTENT", line, "net")


def achar_adb():
    import os
    import shutil
    from pathlib import Path
    if shutil.which("adb"):
        return shutil.which("adb")
    casa = Path.home()
    pastas = [casa, casa / "Downloads", casa / "Desktop", casa / "Documents",
              casa / "OneDrive" / "Desktop", Path(os.environ.get("LOCALAPPDATA", casa)) / "Android" / "Sdk",
              Path("C:/")]
    for pasta in pastas:
        for padrao in ("platform-tools*/adb.exe", "platform-tools*/platform-tools/adb.exe"):
            for achado in pasta.glob(padrao):
                return str(achado)
    raise FileNotFoundError


def ler_logcat():
    while True:
        try:
            estado["adb"] = "Aguardando o celular..."
            adb = achar_adb()
            subprocess.run([adb, "wait-for-device"], check=True)
            with rede_lock:
                if not rede["proc"]:
                    atual = subprocess.run([adb, "shell", "settings get global http_proxy"],
                                           capture_output=True, text=True).stdout.strip()
                    if atual == f"127.0.0.1:{PROXY}":
                        shell(adb, "settings put global http_proxy :0")
            subprocess.run([adb, "logcat", "-c"])
            proc = subprocess.Popen([adb, "logcat", "-v", "brief"], stdout=subprocess.PIPE,
                                    text=True, encoding="utf-8", errors="replace")
            estado["adb"] = "Celular conectado"
            for line in proc.stdout:
                if line.strip():
                    classificar(line.strip())
            proc.wait()
        except FileNotFoundError:
            estado["adb"] = "adb não encontrado: coloque a pasta platform-tools em Downloads"
        except subprocess.CalledProcessError:
            estado["adb"] = "Erro no adb: confira com 'adb devices'"
        time.sleep(3)


class Handler(http.server.BaseHTTPRequestHandler):
    def responder(self, code, tipo="text/plain", corpo=b""):
        self.send_response(code)
        self.send_header("Content-Type", tipo + "; charset=utf-8")
        self.end_headers()
        self.wfile.write(corpo)

    def host_local(self):
        return self.headers.get("Host") in (f"localhost:{PORT}", f"127.0.0.1:{PORT}")

    def do_GET(self):
        if not self.host_local():
            return self.responder(403)
        if self.path == "/":
            self.responder(200, "text/html", HTML_PAGE.encode("utf-8"))
        elif self.path == "/api/logs":
            with lock:
                dados = {k: list(v) for k, v in logs.items()}
            dados["adb"] = estado["adb"]
            dados["rede"] = bool(rede["proc"])
            dados["erro"] = rede["erro"]
            self.responder(200, "application/json", json.dumps(dados).encode("utf-8"))
        elif self.path == "/api/apps" or self.path.startswith("/api/analise?"):
            self.engenharia()
        elif self.path.startswith("/api/det?id="):
            det = detalhes.get(int(self.path.split("=")[1] or 0), "Detalhe não disponível")
            self.responder(200, "text/plain", det.encode("utf-8", "replace"))
        else:
            self.responder(404)

    def engenharia(self):
        try:
            url = urlsplit(self.path)
            if url.path == "/api/apps":
                dados = inspetor.listar(achar_adb())
            else:
                dados = inspetor.analisar(achar_adb(), parse_qs(url.query).get("pkg", [""])[0])
        except Exception as e:  # mostra a falha no painel em vez de derrubar o pedido
            return self.responder(500, corpo=f"Falha: {e}".encode("utf-8", "replace"))
        self.responder(200, "application/json", json.dumps(dados).encode("utf-8"))

    def do_POST(self):
        if not self.host_local():
            return self.responder(403)
        if self.path.startswith("/api/clear"):
            with lock:
                logs["apps" if "tab=apps" in self.path else "acoes"].clear()
            return self.responder(200)
        if self.path == "/api/tela":
            if self.headers.get("Content-Type") != "application/json":
                return self.responder(403)
            abrir_tela()
            return self.responder(200)
        if self.path in ("/api/rede/ligar", "/api/rede/desligar"):
            if self.headers.get("Content-Type") != "application/json":
                return self.responder(403)
            ligar_rede() if self.path.endswith("/ligar") else desligar_rede()
            return self.responder(200)
        # exigir JSON impede que páginas abertas no navegador injetem eventos
        if self.path != "/api/net" or self.headers.get("Content-Type") != "application/json":
            return self.responder(403)
        try:
            item = json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))))
            kind = "link" if item.get("kind") == "link" else "net"
            add_log("apps", str(item["tag"]), str(item["msg"]), kind, str(item.get("det", "")))
        except (ValueError, KeyError, AttributeError):
            return self.responder(400)
        self.responder(200)

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    servidor = http.server.ThreadingHTTPServer((HOST, PORT), Handler)
    atexit.register(desligar_rede)
    threading.Thread(target=ler_logcat, daemon=True).start()
    threading.Thread(target=manter_vivo, daemon=True).start()
    print(f"Monitor em http://localhost:{PORT} (feche esta janela para encerrar)")
    webbrowser.open(f"http://localhost:{PORT}")
    try:
        servidor.serve_forever()
    except KeyboardInterrupt:
        pass
