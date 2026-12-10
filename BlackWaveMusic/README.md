# BlackWave Music

Player Android nativo com interface AMOLED preta e destaque roxo.

## Funcionalidades
- Biblioteca local de áudio via MediaStore.
- Reprodução em segundo plano com Media3 MediaSessionService.
- Controles, busca na faixa, shuffle e repetição.
- Playlists locais persistidas no dispositivo.
- Equalizador do Android (conforme suporte do aparelho).
- Stem Studio com separação local de seis fontes: vocal, bateria, baixo, guitarra, piano e outros instrumentos.
- Dois perfis de processamento local: Rápido (paralelismo adaptativo conforme RAM livre e temperatura) e Econômico (um segmento por vez).
- Mix instrumental sem vocal reconstruída a partir das fontes separadas.
- Exportação dos WAVs para Música/BlackWave Stems.

## Separação offline
O motor usa Demucs Android Engine em C++/JNI com o modelo HTDemucs 6-source. O modelo (aprox. 55 MB) é baixado no primeiro uso, verificado por SHA-256 e mantido no armazenamento privado do app. Depois do download, a separação ocorre no aparelho e não envia a música para servidores.

O processamento exige Android 10 ou superior e ABI arm64-v8a. O perfil Rápido usa 1, 2 ou 3 segmentos em paralelo conforme a memória realmente disponível (aprox. 0,6 GB por segmento) e reduz automaticamente para 1 segmento quando o aparelho informa aquecimento moderado. O perfil Econômico mantém um segmento por vez para reduzir o pico de memória. A aceleração Vulkan é tentada automaticamente pelo motor, com fallback para CPU. O tempo ainda depende da duração da música e do hardware. A aceleração Vulkan depende da GPU; o motor possui fallback de CPU.

## Dependências e licenças
- Demucs Android Engine: MIT, copyright Jeroen Paauwe; código-base demucs.cpp MIT, copyright Sevag H.
- Demucs / pesos HTDemucs 6-source: MIT, copyright Meta Platforms.
- Eigen: MPL-2.0.
- Media3 e AndroidX: licenças de seus respectivos projetos.

Consulte `THIRD_PARTY_NOTICES.md` para os avisos de terceiros.

## Compilar
O workflow do GitHub Actions baixa a revisão fixada do motor nativo e seus submódulos, instala Android NDK r27 e CMake 3.22.1 e executa:

```bash
gradle :app:assembleDebug
```

O APK debug é publicado como artifact `BlackWave-Music-debug`.

## Compatibilidade
- minSdk 29 (Android 10)
- targetSdk 34
- ABI: arm64-v8a
- Java 17 / Kotlin
