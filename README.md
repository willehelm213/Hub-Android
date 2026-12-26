# Hub-Android (Hub de Projetos Android)

Repositório central para meus aplicativos Android em **Kotlin (Jetpack Compose)**, compilados 100% na nuvem via **GitHub Actions** (sem necessidade do Android Studio).

---

## 📱 Dispositivo de Teste Principal

Informações coletadas diretamente via ADB:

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
| **Memória RAM (total / usada / livre)** | `5498 MB` / `5291 MB` / `207 MB` *(buffers: 81 MB)* |
| **Swap (total / usada / livre)** | `3023 MB` / `1198 MB` / `1824 MB` |

---

## 📦 Projetos no Repositório

### 1. Meu Terminal Android (`com.example.meuterminal`)
Aplicativo executor de comandos shell com suporte a **Shizuku** para personalização do sistema sem root.
* **Versão atual:** `1.0` (`versionCode=1`)
* **SDK:** `minSdk 24` | `targetSdk 34` | `compileSdk 34`
* **Permissões concedidas:**
  * `moe.shizuku.manager.permission.API_V23` (`granted=true`)
  * `com.example.meuterminal.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (`granted=true`)

---

## 🛠️ Stack e Ambiente de Build (GitHub Actions)
* **Linguagem:** Kotlin 1.9.24
* **UI:** Jetpack Compose + Material 3
* **Build:** Gradle 8.7 / AGP 8.5.0 / JDK 17
* **Permissões elevadas (sem Root):** Shizuku (`dev.rikka.shizuku:api` & `provider` `13.1.5`)
* **Runner:** `ubuntu-latest`

### Como gerar o `.apk` na nuvem
1. Qualquer alteração enviada para a branch `main` dispara o workflow **Build APK** automaticamente na aba **Actions**.
2. Quando o ícone ficar verde, abra a execução, role até **Artifacts** e baixe `app-debug`.
3. Extraia o `.zip`, toque em `app-debug.apk` e instale no celular.

> **Importante (`build.yml`):** não utilize `android-actions/setup-android@v3` no `ubuntu-latest`, pois o Android SDK já vem pré-instalado. Use apenas `actions/setup-java@v5` (JDK 17), `gradle wrapper --gradle-version 8.7` e `./gradlew assembleDebug`.

---

## 🔌 Como iniciar o Shizuku via PC (Android 10 / MIUI V12)
Como o Android 10 não possui Depuração sem fio nativa, o Shizuku precisa ser iniciado via cabo USB **uma vez a cada reinicialização** do aparelho:

1. No celular, ative **Opções do desenvolvedor** (7 toques em *Versão do MIUI*).
2. Ative **Depuração USB** e **Depuração USB (Configurações de segurança)**.
3. Conecte no PC e mude o modo USB para **Transferência de arquivos (MTP)**.
4. No CMD (dentro de `platform-tools`), rode:
   ```cmd
   adb devices
