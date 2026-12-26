"""Addon do mitmproxy: envia um resumo de cada requisição ao monitor_web.py."""
import json
import re
import urllib.request
from concurrent.futures import ThreadPoolExecutor

MONITOR_URL = "http://127.0.0.1:8080/api/net"
SENSIVEL = re.compile(r"([?&][^=&]*(?:token|key|auth|pass|secret|session|sig)[^=&]*=)[^&]+", re.I)

# envia em segundo plano, sem passar pelo proxy do Windows
abridor = urllib.request.build_opener(urllib.request.ProxyHandler({}))
fila = ThreadPoolExecutor(max_workers=1)


def _post(dados):
    req = urllib.request.Request(MONITOR_URL, data=dados, headers={"Content-Type": "application/json"})
    try:
        abridor.open(req, timeout=1).close()
    except OSError:
        pass  # monitor fechado


def enviar(tag, msg, kind):
    fila.submit(_post, json.dumps({"tag": tag, "msg": msg, "kind": kind}).encode("utf-8"))


def http_connect(flow):
    enviar("CONNECT", f"{flow.request.host}:{flow.request.port}", "net")


def response(flow):
    req, res = flow.request, flow.response
    tipo = res.headers.get("content-type", "?").split(";")[0]
    tamanho = len(res.raw_content or b"")
    auth = [k for k in req.headers.keys()
            if any(p in k.lower() for p in ("auth", "token", "cookie", "api-key"))]
    extra = f" | Cabeçalhos de autenticação: {', '.join(auth)}" if auth else ""
    url = SENSIVEL.sub(r"\1***", req.pretty_url)
    enviar("HTTP", f"{req.method} [{res.status_code}] {url} | {tipo} ({tamanho} bytes){extra}", "link")
