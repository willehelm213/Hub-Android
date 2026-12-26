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


def enviar(tag, msg, kind, det=""):
    dados = {"tag": tag, "msg": msg, "kind": kind, "det": det}
    fila.submit(_post, json.dumps(dados).encode("utf-8"))


def bloco(m):
    cabecalhos = "\n".join(f"{k}: {v}" for k, v in m.headers.items(multi=True))
    texto = m.get_text(strict=False) or ""
    if "\0" in texto:
        texto = f"(conteúdo binário, {len(m.raw_content or b'')} bytes)"
    elif "json" in m.headers.get("content-type", "").lower():
        try:  # indenta o JSON para facilitar a leitura
            texto = json.dumps(json.loads(texto), indent=2, ensure_ascii=False)
        except (ValueError, RecursionError):
            pass  # JSON inválido: mostra como veio
    if len(texto) > 100_000:
        texto = texto[:100_000] + "\n... (cortado em 100 mil caracteres)"
    return f"{cabecalhos}\n\n{texto}"


def http_connect(flow):
    enviar("CONNECT", f"{flow.request.host}:{flow.request.port}", "net")


def response(flow):
    req, res = flow.request, flow.response
    tipo = res.headers.get("content-type", "?").split(";")[0]
    tamanho = len(res.raw_content or b"")
    det = (f"=== REQUISIÇÃO ===\n{req.method} {req.pretty_url}\n{bloco(req)}\n\n"
           f"=== RESPOSTA {res.status_code} ===\n{bloco(res)}")
    url = SENSIVEL.sub(r"\1***", req.pretty_url)
    enviar("HTTP", f"{req.method} [{res.status_code}] {url} | {tipo} ({tamanho} bytes)", "link", det)
