# BlackWave Music

Player de música local para Android, com interface AMOLED preta e destaque roxo.

## Etapa 1
- Leitura da biblioteca de áudio local (permissão do Android).
- Reprodução em segundo plano com Media3 MediaSessionService.
- Lista de músicas, play/pause, faixa anterior/próxima e barra de progresso.
- Controles de mídia do sistema/notificação.

## Compilar
Abra a pasta `BlackWaveMusic` no Android Studio ou execute:

```bash
gradle :app:assembleDebug
```

O APK de depuração fica em `app/build/outputs/apk/debug/app-debug.apk`.

Este projeto está em desenvolvimento; equalizador, playlists e separação por IA ficam para etapas posteriores.
