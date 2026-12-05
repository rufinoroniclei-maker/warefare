# Plano de experimentos

## Regras

- Somente LAN/servidor privado (sv_lanonly 1).
- Uma DVAR alterada por ensaio; não mudar simultaneamente limite de slots, timeout e voz.
- Repetir pelo menos três vezes por cenário.
- Anotar o SHA-256 do perfil e a versão/hash do executável IW4x.
- Distinguir mensagens de inicialização, valor aceito pelo parser e efeito observado no servidor.

## Baseline

Comece sem modificar os valores dos dois perfis. Confirme que Party Server e Match Server inicializam e que clientes LAN entram. Guarde o log e crie um relatório com New-RunReport.ps1.

## Variáveis iniciais

| Variável | Referência | Teste | Observação |
|---|---:|---|---|
| party_enable | Party 1 / Match 0 | Comparar os dois modos | A documentação os usa para separar lobby e servidor de partidas |
| sv_maxclients | 18 | Não exceder o limite suportado pela build | Observar slots efetivamente anunciados |
| party_maxplayers | 18 | Testar somente no Party Server | O sample cfg documenta valor igual a sv_maxclients |
| sv_timeout | 20 | Alterar isoladamente em LAN | Medir desconexões com interrupção controlada |
| sv_reconnectlimit | 3 | Alterar isoladamente em LAN | Medir tentativas de reconexão |
| sv_voice / sv_voicequality | 1 / 9 | Desativar/ativar em pares separados | Avaliar voz apenas com clientes de teste |

## Não incluir nos perfis

party_host e party_hostmigration não são tratados como comandos configuráveis: o código IW4x x64 restaura/manipula o primeiro como estado interno ROM e informa que o segundo foi compilado sem DVAR de controle no x64. Não importar endereços nem patches do IW4x para outro executável.
