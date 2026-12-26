"""Monitor local do adb logcat. Uso: python monitor_web.py  ->  http://localhost:8080"""
import http.server
import json
import re
import subprocess
import threading
import time
from collections import deque

HOST = "127.0.0.1"  # só este computador acessa: os logs podem conter dados pessoais
PORT = 8080
MAX_LOGS = 300

logs = {"acoes": deque(maxlen=MAX_LOGS), "apps": deque(maxlen=MAX_LOGS)}
lock = threading.Lock()
estado = {"adb": "Iniciando..."}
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
    </div>
    <button onclick="clearLogs()">Limpar</button>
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

  function setTab(t) {
    tab = t;
    for (const id of ['acoes', 'apps'])
      document.getElementById('btn-' + id).classList.toggle('active', id === t);
    render();
  }

  function escapeHtml(s) {
    return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
  }

  function render() {
    const box = document.getElementById('logs');
    const f = document.getElementById('filter').value.toLowerCase();
    box.innerHTML = data[tab]
      .filter(i => (i.tag + ' ' + i.msg).toLowerCase().includes(f))
      .map(i => `<div class="row"><span class="time">[${i.time}]</span><span class="${i.kind}">${escapeHtml(i.tag)}</span><span>${escapeHtml(i.msg)}</span></div>`)
      .join('') || 'Aguardando eventos do celular...';
    if (document.getElementById('autoscroll').checked) box.scrollTop = box.scrollHeight;
  }

  async function fetchLogs() {
    const status = document.getElementById('status');
    try {
      data = await (await fetch('/api/logs')).json();
      status.textContent = data.adb;
      render();
    } catch (e) {
      status.textContent = 'Servidor parado';
    }
  }

  async function clearLogs() {
    await fetch('/api/clear?tab=' + tab, { method: 'POST' });
    fetchLogs();
  }

  setInterval(fetchLogs, 1000);
  fetchLogs();
</script>
</body>
</html>
"""


def add_log(aba, tag, msg, kind):
    with lock:
        logs[aba].append({"time": time.strftime("%H:%M:%S"), "tag": tag, "msg": msg, "kind": kind})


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
            self.responder(200, "application/json", json.dumps(dados).encode("utf-8"))
        else:
            self.responder(404)

    def do_POST(self):
        if not self.host_local():
            return self.responder(403)
        if self.path.startswith("/api/clear"):
            with lock:
                logs["apps" if "tab=apps" in self.path else "acoes"].clear()
            return self.responder(200)
        # exigir JSON impede que páginas abertas no navegador injetem eventos
        if self.path != "/api/net" or self.headers.get("Content-Type") != "application/json":
            return self.responder(403)
        try:
            item = json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))))
            kind = "link" if item.get("kind") == "link" else "net"
            add_log("apps", str(item["tag"]), str(item["msg"]), kind)
        except (ValueError, KeyError, AttributeError):
            return self.responder(400)
        self.responder(200)

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    threading.Thread(target=ler_logcat, daemon=True).start()
    print(f"Abra http://localhost:{PORT} no navegador (Ctrl+C para encerrar)")
    try:
        http.server.ThreadingHTTPServer((HOST, PORT), Handler).serve_forever()
    except KeyboardInterrupt:
        pass
