[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('Party', 'Match')]
    [string]$Mode,

    [Parameter(Mandatory = $true)]
    [string]$GameDir,

    [ValidateRange(1, 65535)]
    [int]$Port = 28960
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$exe = Join-Path $GameDir 'iw4x.exe'
if (-not (Test-Path -LiteralPath $exe -PathType Leaf)) {
    throw "iw4x.exe não encontrado em '$GameDir'."
}

if ($Mode -eq 'Party') {
    $sourceConfig = Join-Path $projectRoot 'configs\partyserver-lan.cfg'
    $targetConfigName = 'iw4x-parameter-lab-party.cfg'
    $partyEnable = '1'
} else {
    $sourceConfig = Join-Path $projectRoot 'configs\matchserver-lan.cfg'
    $targetConfigName = 'iw4x-parameter-lab-match.cfg'
    $partyEnable = '0'
}

$validator = Join-Path $PSScriptRoot 'Validate-IW4xConfig.ps1'
& $validator -Path $sourceConfig
# The validator throws on failure; reaching this line means validation passed.

$userraw = Join-Path $GameDir 'userraw'
if (-not (Test-Path -LiteralPath $userraw -PathType Container)) {
    New-Item -ItemType Directory -Path $userraw | Out-Null
}
$targetConfig = Join-Path $userraw $targetConfigName
Copy-Item -LiteralPath $sourceConfig -Destination $targetConfig -Force

$arguments = @(
    '-dedicated',
    '+set', 'sv_lanonly', '1',
    '+set', 'net_port', "$Port",
    '+exec', $targetConfigName,
    '+set', 'logfile', '1',
    '+set', 'party_enable', $partyEnable
)

if ($Mode -eq 'Party') {
    $arguments += @('+set', 'playlistFilename', 'myplaylists.info', '+playlist', '1')
} else {
    $arguments += '+map_rotate'
}

Write-Host "Modo: $Mode"
Write-Host 'Rede: LAN somente (sv_lanonly 1)'
Write-Host "Porta: $Port"
Write-Host "Perfil copiado para: $targetConfig"
Write-Host 'O script não modifica a memória do jogo nem os arquivos padrão server.cfg/partyserver.cfg.'

Start-Process -FilePath $exe -ArgumentList ($arguments -join ' ') -WorkingDirectory $GameDir
