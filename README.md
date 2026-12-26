# Hub-Android (Hub de Projetos Android)

Repositório central (monorepo) para meus aplicativos Android em **Kotlin (Jetpack Compose)** e ferramentas auxiliares no PC, com compilação 100% na nuvem via **GitHub Actions** (sem precisar do Android Studio).

---

## 📱 Dispositivo de Teste Principal

| Propriedade | Valor |
| :--- | :--- |
| **Modelo** | Redmi Note 8 Pro |
| **Codinome (`ro.product.device`)** | `begonia` |
| **Arquitetura CPU (`ro.product.cpu.abi`)** | `arm64-v8a` |
| **Android / API Level** | Android 10 (API 29) |
| **Sistema (MIUI)** | `V12` |
| **Patch de segurança** | `2021-02-01` |
| **Resolução física** | `1080x2340` |
| **Densidade física (DPI)** | `440` |
| **Memória RAM** | `5498 MB` |
| **Swap** | `3023 MB` |

---

## 📁 Estrutura do Repositório

```text
Hub-Android/
├── .github/workflows/build.yml     # Compila os apps e gera o artifact "apks"
├── .gitignore                      # Ignora chaves e arquivos de build
├── build.gradle.kts                # Plugins e assinatura fixa
├── gradle.properties
├── settings.gradle.kts             # Detecta os apps em apps/
├── README.md
├── apps/
│   ├── meu-terminal/               # Terminal com Shizuku
│   └── grau-aberto/                # Jogo 2D de empinar moto
└── tools/
    └── monitor-celular/
        └── monitor_web.py          # Painel web local via ADB
```

---

## 📦 Projetos

### Meu Terminal Android (`apps/meu-terminal`)
Executor de comandos shell com suporte a **Shizuku** para personalizar o sistema sem root.

* **Pacote:** `com.example.meuterminal`
* **Versão:** `1.0` (`versionCode=1`)
* **SDK:** `minSdk 24` | `targetSdk 34` | `compileSdk 34`
* **Permissão:** `moe.shizuku.manager.permission.API_V23`

### Grau Aberto (`apps/grau-aberto`)
Jogo 2D de empinar moto em mapa aberto, com pontuação, combo e tela deitada.

* **Pacote:** `com.example.grauaberto`
* **Versão:** `1.0` (`versionCode=1`)
* **SDK:** `minSdk 24` | `targetSdk 34` | `compileSdk 34`

---

## 🛠️ Stack e Build na Nuvem

* **Linguagem:** Kotlin `1.9.24` (Compose Compiler `1.5.14`)
* **UI:** Jetpack Compose + Material 3
* **Build:** Gradle `8.7` / AGP `8.5.0` / JDK `17`
* **Shizuku:** `dev.rikka.shizuku:api` e `provider` `13.1.5`
* **Runner:** `ubuntu-latest`

### Como gerar os APKs
1. Um push na branch `main` dispara o workflow **Build APK** na aba **Actions**.
2. Quando ficar verde, abra a execução e baixe o artifact **`apks`**.
3. Extraia o `.zip` e instale o APK desejado (`meu-terminal-debug.apk` ou `grau-aberto-debug.apk`).

> **Importante:** não use `android-actions/setup-android@v3` no `ubuntu-latest`, pois o Android SDK já vem instalado.

### Como adicionar um app
Crie `apps/nome-do-app/` com `build.gradle.kts`, `src/main/` e um `applicationId` exclusivo. O Gradle detecta a pasta sozinho. Um erro em um app falha o build de todos.

---

## 🔑 Assinatura Fixa (atualizar sem desinstalar)

1. No PowerShell, **fora** da pasta do repositório (troque `SUA_SENHA`):
   ```powershell
   keytool -genkeypair -keystore debug.keystore -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -storepass SUA_SENHA -keypass SUA_SENHA -dname "CN=Hub Android"
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\debug.keystore")) | Set-Clipboard
   ```
2. No GitHub, em **Settings → Secrets and variables → Actions**, crie:
   * `DEBUG_KEYSTORE_BASE64`: o conteúdo copiado
   * `DEBUG_KEYSTORE_PASSWORD`: a senha escolhida
3. Rode o workflow, desinstale o app antigo uma única vez e instale o novo APK.

Guarde uma cópia do `debug.keystore` e nunca o envie ao repositório.

---

## 🖥️ Monitor do Celular

Painel web local que lê o `adb logcat` e tem duas abas:

* **Ações em Tempo Real:** trocas de tela e apps, além dos eventos de toque que o sistema registrar.
* **Rede e Ações dos Apps:** links, requisições e intents que aparecerem no log. Não é uma captura completa de rede.

O servidor escuta apenas em `127.0.0.1` e valida o cabeçalho `Host`, pois os logs podem conter dados pessoais.

### Como usar
Requer **Python 3**, **Depuração USB** ativa e o `adb` no PATH ou em uma pasta `platform-tools` em Downloads, Área de Trabalho, Documentos ou `C:\`.

```powershell
cd $HOME\Hub-Android
git pull
python tools\monitor-celular\monitor_web.py
```

Abra `http://localhost:8080`. Para encerrar, pressione `Ctrl+C`.

---

## 🔌 Shizuku via PC (Android 10 / MIUI V12)

O Android 10 não tem depuração sem fio nativa, então o Shizuku precisa ser iniciado via USB **a cada reinicialização**:

1. Ative as **Opções do desenvolvedor** (7 toques em *Versão do MIUI*).
2. Ative **Depuração USB** e **Depuração USB (Configurações de segurança)**.
3. Conecte no PC e mude o modo USB para **Transferência de arquivos (MTP)**.
4. No CMD (dentro de `platform-tools`), rode:
   ```cmd
   adb devices
   ```
5. Aceite o aviso de depuração no celular.
6. No app **Shizuku**, toque em **Ver comando**, copie e execute no CMD.

---

## 💻 Comandos Úteis

```cmd
adb shell getprop ro.product.model
adb shell getprop ro.product.device
adb shell getprop ro.build.version.release
adb shell getprop ro.build.version.sdk
adb shell getprop ro.miui.ui.version.name
adb shell getprop ro.build.version.security_patch
adb shell getprop ro.product.cpu.abi
adb shell wm size
adb shell wm density
adb shell free -m
adb shell dumpsys package com.example.meuterminal | findstr "versionName versionCode granted=true"
```

Via Shizuku ou `adb shell`:

```sh
wm density                    # Ver DPI atual (padrão: 440)
wm density reset              # Restaurar DPI padrão
settings put global window_animation_scale 0.5
settings put global transition_animation_scale 0.5
settings put global animator_duration_scale 0.5
pm list packages              # Listar pacotes instalados
```

---

## 🌐 Monitor e captura de rede
Dê **dois cliques em `Monitor.bat`**. Na página, use **Ligar captura de rede** e clique em uma requisição para ver cabeçalhos e corpo.

* Instalação única: `winget install -e --id mitmproxy.mitmproxy`
* Desligar o botão, fechar a aba ou fechar a janela remove o proxy. Se o PC ou o cabo falhar, um vigia no celular remove em cerca de 15 s.
* Se o celular reiniciar durante a captura, abra o monitor com o cabo conectado, ou rode `settings put global http_proxy :0` via Shizuku.
* HTTPS só é legível com o certificado de `http://mitm.it` instalado e em apps que o aceitam.

---

## 📺 Espelhar a tela (scrcpy)
Instale uma vez: `winget install -e --id Genymobile.scrcpy`. Depois use o botão **Espelhar tela** no monitor.

Atalhos: botão direito = Voltar, botão do meio = Início, `Alt+F` = tela cheia, `Alt+O` = apaga a tela do celular, `Alt+N` = notificações.

