# IW4x Parameter Lab

Laboratório independente para testar configurações documentadas do **IW4x x64** em servidor local/LAN ou ambiente privado.

> **Escopo:** arquivos `.cfg`, argumentos de inicialização, validação, comparação e registro de resultados. Este projeto não injeta DLLs, não instala hooks, não escreve na memória do jogo e não tenta interferir no matchmaking público do MW2 Steam.

## Estado

- Perfis iniciais `Party Server` e `Match Server`, ambos limitados a LAN por padrão.
- Validador PowerShell para parâmetros conhecidos, tipos, intervalos e duplicatas.
- Launcher que copia os arquivos para `userraw` com nomes próprios, sem sobrescrever `partyserver.cfg` ou `server.cfg` existentes.
- Gerador de relatório com SHA-256 do perfil e, opcionalmente, do log coletado.
- Matriz de parâmetros com origem e grau de confiança.

## Requisitos

1. Windows 10/11.
2. Uma instalação legítima e funcional do IW4x x64.
3. PowerShell 5.1 ou mais recente.
4. Para iniciar o servidor, os arquivos de jogo/fastfiles exigidos pela sua instalação IW4x.

Este laboratório não distribui executáveis do jogo, arquivos protegidos ou conteúdo do IW4x.

## Estrutura

```text
configs/
  partyserver-lan.cfg
  matchserver-lan.cfg
scripts/
  Validate-IW4xConfig.ps1
  Start-IW4x-LAN.ps1
  New-RunReport.ps1
  Publish-To-GitHub.ps1
data/
  iw4x-parameters.json
  test-matrix.csv
docs/
  parameter-matrix.md
reports/
```

## Publicar atualizações no GitHub

O projeto está em `rufinoroniclei-maker/warefare`. Para enviar atualizações usando sua própria autenticação GitHub, clone esse repositório, copie os arquivos do laboratório para a pasta clonada e execute:

```powershell
.\scripts\Publish-To-GitHub.ps1
```

O script usa Git for Windows e GitHub CLI (`gh`). Na primeira utilização, instale ambos e execute `gh auth login`. Ele configura `origin` para `https://github.com/rufinoroniclei-maker/warefare.git` e envia as alterações para `main`; não cria outro repositório.

## 1. Validar um perfil

Abra PowerShell na raiz do projeto:

```powershell
.\scripts\Validate-IW4xConfig.ps1 -Path .\configs\partyserver-lan.cfg
.\scripts\Validate-IW4xConfig.ps1 -Path .\configs\matchserver-lan.cfg
```

Parâmetros desconhecidos geram aviso, não são presumidos inválidos: mods e diferentes builds podem registrar DVARs adicionais. `-StrictUnknown` transforma esses avisos em erros.

## 2. Iniciar servidor dedicado LAN

O launcher exige o caminho da instalação do IW4x e valida o perfil antes de copiar qualquer coisa:

```powershell
.\scripts\Start-IW4x-LAN.ps1 -Mode Party -GameDir 'D:\Games\IW4x' -Port 28960
```

Para servidor tradicional de partidas:

```powershell
.\scripts\Start-IW4x-LAN.ps1 -Mode Match -GameDir 'D:\Games\IW4x' -Port 28961
```

O launcher usa `sv_lanonly 1`. A finalidade é manter os testes fora da listagem pública. Ele copia o perfil como `iw4x-parameter-lab-party.cfg` ou `iw4x-parameter-lab-match.cfg` para `userraw` e não altera os arquivos de configuração padrão do usuário.

**Atenção:** confira a saída do console e o log do servidor para confirmar que a build carregou o perfil. O script apenas valida sintaxe/valores conhecidos; ele não consegue provar que uma DVAR foi aceita ou teve efeito interno.

## 3. Registrar um resultado

```powershell
.\scripts\New-RunReport.ps1 `
  -Mode Party `
  -Label 'baseline-18-slots' `
  -ConfigPath .\configs\partyserver-lan.cfg `
  -Result 'Servidor iniciou; 2 clientes LAN conectaram; sem timeout observado.' `
  -GameLogPath 'D:\Games\IW4x\logs\console_mp.log'
```

O relatório é gravado em `reports/` e inclui SHA-256 do perfil, data UTC, modo, identificação do teste, resultado anotado e, quando fornecido, SHA-256 do log. Revise os logs antes de compartilhar: podem conter IPs, nomes de jogadores ou outros dados pessoais.

## 4. Método recomendado de teste

1. Use uma instalação/servidor de teste e mantenha `sv_lanonly 1`.
2. Registre uma linha de base sem alterar vários parâmetros ao mesmo tempo.
3. Altere **uma variável por execução**.
4. Registre perfil, hash, build do IW4x, porta, número de clientes, mensagens do console, estabilidade e resultado.
5. Repita cada teste pelo menos três vezes antes de atribuir causalidade.
6. Não trate um parâmetro reconhecido pelo parser como prova de que ele controla a eleição de host.

## Parâmetros de host e migração: cuidado especial

O código oficial do IW4x x64 documenta que:

- `party_host` é restaurada pelo IW4x como DVAR `DVAR_ROM` e atualizada internamente nos caminhos de início/fim de party e migração. Não é um toggle genérico para forçar a eleição inicial de host.
- `party_hostmigration` é compilada no x64 de referência como condição constante; não sobra a DVAR x86 que antigos tutoriais mandavam desligar.
- A implementação x64 trata timeout/migração alterando rotinas específicas do binário. Os endereços do código IW4x não são transferíveis para outra build do MW2.

Por isso, este repositório **não** coloca `party_host`, `party_hostmigration` nem offsets/hooks de memória nos perfis experimentais. O teste inicial se concentra nas configurações oficiais de servidor dedicado.

## Fontes de referência fixadas

- IW4x client, arquivo `Party.cpp`, commit `e6fbc4bfa65d128f6f6588b7e88036917579298f`: https://github.com/iw4x/iw4x-client/blob/e6fbc4bfa65d128f6f6588b7e88036917579298f/src/Components/Modules/Party.cpp
- IW4x client, arquivo `Dvar.cpp`, mesmo commit: https://github.com/iw4x/iw4x-client/blob/e6fbc4bfa65d128f6f6588b7e88036917579298f/src/Components/Modules/Dvar.cpp
- IW4x client, `Structs.hpp`, mesmo commit: https://github.com/iw4x/iw4x-client/blob/e6fbc4bfa65d128f6f6588b7e88036917579298f/src/Game/Structs.hpp
- Configurações comunitárias do servidor IW4x: https://github.com/iw4x/iw4-server-configs
- Launcher de Party Server: https://github.com/iw4x/iw4-server-configs/blob/main/DedicatedLobbyServer.bat
- Configuração de Party Server: https://github.com/iw4x/iw4-server-configs/blob/main/userraw/partyserver.cfg

Os arquivos de configuração da branch `main` podem mudar. Este laboratório registra os valores observados na consulta inicial, mas a compatibilidade deve ser conferida com a versão IW4x instalada.

## Licença

Código e scripts originais deste laboratório: MIT. Essa licença não se aplica ao IW4x, ao jogo, aos arquivos de jogo ou aos materiais de terceiros referenciados.
