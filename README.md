# Central de Jogos

Game Space estilo RedMagic para Android, feito em Kotlin: tela de inicialização
animada, biblioteca com os jogos instalados no aparelho, cronômetro de sessão
com pausar/continuar/encerrar, 4 modos de jogo (Turbo, Equilibrado, Economia e
Foco total), estatísticas de tempo jogado e histórico de sessões. Interface
toda em português.

## Como abrir no Android Studio

1. Clone este repositório (ou baixe o ZIP).
2. Abra o Android Studio e escolha **Open** (ou **Get from Version Control**,
   colando a URL do repositório).
3. Espere o Gradle sincronizar e aperte o ▶️ para compilar e instalar no
   celular ligado no USB (ou gere o APK em **Build > Build App Bundle(s) /
   APK(s) > Build APK(s)**).

Requisitos: Android Studio recente, JDK 17, `minSdk 26` (Android 8.0),
`targetSdk 34` (Android 14).

## Estado atual

O app compila e instala. Bug conhecido, visto num Realme C67: ao tocar para
abrir um jogo, o app parece ficar escaneando jogos sem parar e o jogo não
abre. O escaneamento fica em `GameScanner.kt` e a tela principal em
`MainActivity.kt`.

## Estrutura

- `app/src/main/java/br/com/jhonatan/centraldejogos/` — código Kotlin
  (`MainActivity`, `GameScanner`, `SessionService`, `GameAdapter`, `Store`)
- `app/src/main/res/` — layouts, cores, temas e ícones
- `app/src/main/AndroidManifest.xml` — permissões e activity principal
