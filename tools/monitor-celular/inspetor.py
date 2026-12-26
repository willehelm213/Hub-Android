"""Engenharia reversa estática: puxa o APK pelo adb e lê o que há dentro."""
import hashlib
import re
import struct
import subprocess
import tempfile
import zipfile
from pathlib import Path

PACOTE = re.compile(r"[A-Za-z0-9_.]+")
URL = re.compile(r"(?:https?|wss?)://[^\s\"'<>]+")


def rodar(adb, *args, prazo=60):
    r = subprocess.run([adb, *args], capture_output=True, text=True, encoding="utf-8",
                       errors="replace", timeout=prazo, check=True)
    return r.stdout


def listar(adb):
    """Apps instalados por você primeiro, depois os do sistema."""
    def pacotes(opcao):
        saida = rodar(adb, "shell", f"pm list packages {opcao}")
        return sorted(l[8:].strip() for l in saida.splitlines() if l.startswith("package:"))
    return ([{"pacote": p, "sistema": False} for p in pacotes("-3")]
            + [{"pacote": p, "sistema": True} for p in pacotes("-s")])


def pool(d, ini):
    """Tabela de textos do XML binário do Android."""
    cab, = struct.unpack_from("<H", d, ini + 2)
    total, _, flags, base = struct.unpack_from("<IIII", d, ini + 8)
    textos = []
    for i in range(total):
        p = ini + base + struct.unpack_from("<I", d, ini + cab + i * 4)[0]
        if flags & 0x100:  # UTF-8: tamanho em caracteres e depois em bytes
            p += 2 if d[p] & 0x80 else 1
            n = d[p]
            if n & 0x80:
                n, p = ((n & 0x7F) << 8) | d[p + 1], p + 1
            textos.append(d[p + 1:p + 1 + n].decode("utf-8", "replace"))
        else:
            n, = struct.unpack_from("<H", d, p)
            if n & 0x8000:
                n, p = ((n & 0x7FFF) << 16) | struct.unpack_from("<H", d, p + 2)[0], p + 2
            textos.append(d[p + 2:p + 2 + n * 2].decode("utf-16-le", "replace"))
    return textos


def manifesto(d):
    pos, textos, linhas, nivel = 8, [], [], 0
    while pos + 8 <= len(d):
        tipo, cab, tam = struct.unpack_from("<HHI", d, pos)
        if tam < 8:
            break
        if tipo == 0x0001:
            textos = pool(d, pos)
        elif tipo == 0x0102:
            ext = pos + cab
            _, nome, inicio, passo, qtd = struct.unpack_from("<iiHHH", d, ext)
            atributos = []
            for i in range(qtd):
                _, chave, _, _, _, t, v = struct.unpack_from("<iiiHBBI", d, ext + inicio + i * passo)
                if t == 3:
                    valor = textos[v]
                elif t == 0x12:
                    valor = "true" if v else "false"
                elif t == 0x10:
                    valor = str(v)
                else:
                    valor = f"@0x{v:08x}" if t == 1 else f"0x{v:x}"
                atributos.append(f'{textos[chave] or "attr"}="{valor}"')
            marca = "[EXPORTADO] " if 'exported="true"' in atributos else ""
            linhas.append("  " * nivel + f"{marca}<{textos[nome]} {' '.join(atributos)}>")
            nivel += 1
        elif tipo == 0x0103:
            nivel -= 1
        pos += tam
    return linhas


def ler_dex(d, classes, textos):
    def u(p):
        return struct.unpack_from("<I", d, p)[0]
    lidos = []
    for i in range(u(0x38)):
        p = u(u(0x3C) + i * 4)
        while d[p] & 0x80:
            p += 1
        p += 1
        lidos.append(d[p:d.index(0, p)].decode("utf-8", "replace"))
    textos.update(dict.fromkeys(lidos))
    for i in range(u(0x60)):
        tipo = u(u(0x64) + i * 32)
        classes.add(lidos[u(u(0x44) + tipo * 4)][1:-1].replace("/", "."))


def assinatura(apk):
    """SHA-256 do certificado no bloco de assinatura v2/v3."""
    d = Path(apk).read_bytes()
    fim = d.rfind(b"PK\x05\x06")
    central, = struct.unpack_from("<I", d, fim + 16)
    if d[central - 16:central] != b"APK Sig Block 42":
        return "(só assinatura antiga v1, não lida)"
    tam, = struct.unpack_from("<Q", d, central - 24)
    p = central - tam  # primeiro par do bloco
    while p < central - 24:
        n, ident = struct.unpack_from("<QI", d, p)
        if ident in (0x7109871A, 0xF05368C0):
            q = p + 12 + 12  # signers, signer, signed data
            q += 4 + struct.unpack_from("<I", d, q)[0]  # pula os digests
            tam_cert, = struct.unpack_from("<I", d, q + 4)
            return hashlib.sha256(d[q + 8:q + 8 + tam_cert]).hexdigest()
        p += 8 + n
    return "(não encontrada)"


def analisar(adb, pacote):
    if not PACOTE.fullmatch(pacote):
        raise ValueError("pacote inválido")
    info = rodar(adb, "shell", f"dumpsys package {pacote}")
    geral = [l.strip() for l in info.splitlines()
             if re.search(r"versionName|versionCode|userId=|flags=\[|dataDir|granted=", l)]
    r = ["=== GERAL E PERMISSÕES ===", pacote, *dict.fromkeys(geral)]
    remotos = [l[8:].strip() for l in rodar(adb, "shell", f"pm path {pacote}").splitlines()
               if l.startswith("package:")]
    classes, textos = set(), {}
    with tempfile.TemporaryDirectory() as pasta:
        for n, remoto in enumerate(remotos):
            local = str(Path(pasta) / f"{n}.apk")
            rodar(adb, "pull", remoto, local, prazo=600)
            with zipfile.ZipFile(local) as z:
                if n == 0:
                    r += ["=== ASSINATURA (SHA-256) ===", assinatura(local),
                          "=== ANDROIDMANIFEST.XML ===", *manifesto(z.read("AndroidManifest.xml"))]
                r += [f"=== ARQUIVOS: {remoto} ==="]
                for e in z.infolist():
                    r.append(f"{e.filename}  ({e.file_size} bytes)")
                    if re.fullmatch(r"classes\d*\.dex", e.filename):
                        ler_dex(z.read(e), classes, textos)
    urls = dict.fromkeys(u for t in textos for u in URL.findall(t))
    r += ["=== URLs NO CÓDIGO ===", *urls, f"=== CLASSES ({len(classes)}) ===", *sorted(classes),
          "=== TEXTOS DO CÓDIGO ===", *[t for t in textos if 6 <= len(t) <= 200][:30000]]
    return r
