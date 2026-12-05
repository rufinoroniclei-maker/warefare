[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('Party', 'Match')]
    [string]$Mode,

    [Parameter(Mandatory = $true)]
    [string]$Label,

    [Parameter(Mandatory = $true)]
    [string]$ConfigPath,

    [Parameter(Mandatory = $true)]
    [string]$Result,

    [string]$GameLogPath,
    [string]$OutputDirectory
)

$ErrorActionPreference = 'Stop'
if (-not (Test-Path -LiteralPath $ConfigPath -PathType Leaf)) {
    throw "Configuração não encontrada: $ConfigPath"
}

$projectRoot = Split-Path -Parent $PSScriptRoot
if (-not $OutputDirectory) { $OutputDirectory = Join-Path $projectRoot 'reports' }
if (-not (Test-Path -LiteralPath $OutputDirectory)) {
    New-Item -ItemType Directory -Path $OutputDirectory | Out-Null
}

$configResolved = (Resolve-Path -LiteralPath $ConfigPath).Path
$configHash = (Get-FileHash -LiteralPath $configResolved -Algorithm SHA256).Hash
$logHash = $null
if ($GameLogPath) {
    if (-not (Test-Path -LiteralPath $GameLogPath -PathType Leaf)) {
        throw "Log não encontrado: $GameLogPath"
    }
    $logHash = (Get-FileHash -LiteralPath $GameLogPath -Algorithm SHA256).Hash
}

$safeLabel = ($Label -replace '[^A-Za-z0-9_-]', '_')
$timestamp = (Get-Date).ToUniversalTime().ToString('yyyyMMdd-HHmmssZ')
$report = [ordered]@{
    schema_version = 1
    timestamp_utc = (Get-Date).ToUniversalTime().ToString('o')
    mode = $Mode
    label = $Label
    config_file = [IO.Path]::GetFileName($configResolved)
    config_sha256 = $configHash
    game_log_sha256 = $logHash
    result = $Result
    note = 'Build/version do IW4x e topologia de teste devem ser anotadas no campo result; revisar logs antes de compartilhar.'
}

$outputPath = Join-Path $OutputDirectory "$timestamp-$safeLabel.json"
$report | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath $outputPath -Encoding UTF8
Write-Host "Relatório criado: $outputPath"
