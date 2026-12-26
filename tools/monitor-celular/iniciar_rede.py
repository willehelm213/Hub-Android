"""Liga a captura de rede pelo cabo USB. Ctrl+C encerra e remove o proxy do celular.

Se a janela for fechada ou o cabo sair antes disso, reconecte e rode:
    python iniciar_rede.py --parar
"""
import shutil
import subprocess
import sys
from pathlib import Path

from monitor_web import achar_adb

PORTA = "8081"


def parar(adb):
    r = subprocess.run([adb, "shell", "settings", "put", "global", "http_proxy", ":0"])
    subprocess.run([adb, "reverse", "--remove", f"tcp:{PORTA}"], stderr=subprocess.DEVNULL)
    if r.returncode == 0:
        print("Proxy removido do celular.")
    else:
        print("ATENÇÃO: o proxy NÃO foi removido. Reconecte o cabo e rode com --parar.")


def main():
    try:
        adb = achar_adb()
    except FileNotFoundError:
        sys.exit("adb não encontrado: coloque a pasta platform-tools em Downloads")
    if "--parar" in sys.argv:
        return parar(adb)

    mitm = shutil.which("mitmdump") or r"C:\Program Files\mitmproxy\bin\mitmdump.exe"
    if not Path(mitm).exists():
        sys.exit("mitmdump não encontrado: winget install -e --id mitmproxy.mitmproxy")

    ponte = str(Path(__file__).with_name("mitm_bridge.py"))
    try:
        subprocess.run([adb, "reverse", f"tcp:{PORTA}", f"tcp:{PORTA}"], check=True)
        subprocess.run([adb, "shell", "settings", "put", "global", "http_proxy", f"127.0.0.1:{PORTA}"], check=True)
        print("Captura ligada. Veja http://localhost:8080 (Ctrl+C para encerrar)")
        subprocess.run([mitm, "--listen-host", "127.0.0.1", "-p", PORTA, "-q", "-s", ponte])
    except KeyboardInterrupt:
        pass
    except subprocess.CalledProcessError:
        print("Falha no adb: confira o cabo e o 'adb devices'.")
    finally:
        parar(adb)


if __name__ == "__main__":
    main()
