# BlackWave Music

Player de música local para Android, com interface AMOLED preta e destaque roxo.

## Funcionalidades implementadas
- Biblioteca local de áudio via MediaStore.
- Reprodução em segundo plano com Media3 MediaSessionService.
- Controles de reprodução, busca na faixa, shuffle e repetição.
- Playlists locais persistidas no dispositivo: criar, excluir, adicionar e remover faixas.
- Equalizador do Android com bandas, presets disponíveis no dispositivo, reforço de graves e efeito espacial (quando suportados pelo aparelho).
- Tela Stem Studio com destinos de separação planejados.

## Limitação atual — separação por IA
A separação real de voz/instrumentos ainda não está ativa. A tela Stem Studio é apenas a interface inicial; a função exige integrar e distribuir um modelo de separação compatível com Android ou conectar a um serviço de processamento. Nenhum áudio é enviado ou separado nesta versão.

## Compilar
Abra a pasta `BlackWaveMusic` no Android Studio ou execute:

```bash
gradle :app:assembleDebug
```

O APK de depuração fica em `app/build/outputs/apk/debug/app-debug.apk`.

## Compatibilidade
- minSdk 26
- targetSdk 34
- Java 17
