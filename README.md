# Meu Terminal Android

Aplicativo Android desenvolvido em **Kotlin (Jetpack Compose)** para execução de comandos shell e personalização do sistema via **Shizuku / ADB**, compilado 100% na nuvem através do **GitHub Actions** (sem precisar do Android Studio instalado).

---

## 🛠️ Tecnologias Utilizadas
* **Linguagem:** Kotlin 1.9.24
* **UI:** Jetpack Compose + Material 3
* **Build:** Gradle 8.7 / AGP 8.5.0 / JDK 17
* **SDK:** `minSdk 24` | `compileSdk 34` | `targetSdk 34`
* **Permissões elevadas (sem Root):** Shizuku (`dev.rikka.shizuku:api` & `provider` `13.1.5`)
* **CI/CD (Compilação na nuvem):** GitHub Actions (`ubuntu-latest`)

---

## 📁 Estrutura do Projeto

```text
MeuTerminalAndroid/
├── .github/
│   └── workflows/
│       └── build.yml           # Automação para compilar e gerar o APK no GitHub
├── app/
│   ├── build.gradle.kts        # Dependências do módulo app (Compose, Shizuku)
│   └── src/
│       └── main/
│           ├── AndroidManifest.xml
│           └── java/com/example/meuterminal/
│               └── MainActivity.kt   # Interface e lógica do terminal
├── build.gradle.kts            # Plugins raiz (Android e Kotlin)
├── gradle.properties           # Configurações de memória e AndroidX
└── settings.gradle.kts         # Repositórios e nome do projeto
