[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$Path,
    [switch]$StrictUnknown
)

$ErrorActionPreference = 'Stop'

if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) {
    throw "Arquivo de configuração não encontrado: $Path"
}

# This is a conservative validator for the parameters documented in the
# pinned IW4x server config sample. Other DVARs may be valid in mods/builds.
$rules = @{
    'sv_hostname'       = @{ Type = 'String' }
    'sv_maxclients'     = @{ Type = 'Int'; Min = 1; Max = 18 }
    'party_maxplayers'  = @{ Type = 'Int'; Min = 1; Max = 18 }
    'sv_timeout'        = @{ Type = 'Int'; Min = 1; Max = 600 }
    'sv_reconnectlimit' = @{ Type = 'Int'; Min = 0; Max = 100 }
    'sv_replaceBots'    = @{ Type = 'Bool' }
    'sv_voice'          = @{ Type = 'Bool' }
    'sv_voicequality'   = @{ Type = 'Int'; Min = 0; Max = 9 }
    'party_enable'      = @{ Type = 'Bool' }
}

$seen = @{}
$errors = New-Object System.Collections.Generic.List[string]
$warnings = New-Object System.Collections.Generic.List[string]
$lineNumber = 0

foreach ($line in Get-Content -LiteralPath $Path) {
    $lineNumber++
    $trimmed = $line.Trim()
    if (-not $trimmed -or $trimmed.StartsWith('//') -or $trimmed.StartsWith('#')) { continue }

    if ($trimmed -notmatch '^set(?:a)?\s+([A-Za-z0-9_]+)\s+(.+?)\s*$') {
        $warnings.Add("Linha ${lineNumber}: sintaxe não reconhecida; ignorada: $trimmed")
        continue
    }

    $name = $Matches[1]
    $value = $Matches[2] -replace '\s+//.*$', ''
    $value = $value.Trim().Trim('"')
    $key = $name.ToLowerInvariant()

    if ($seen.ContainsKey($key)) {
        $errors.Add("DVAR duplicada '$name' nas linhas $($seen[$key]) e $lineNumber.")
    } else {
        $seen[$key] = $lineNumber
    }

    if (-not $rules.ContainsKey($key)) {
        $message = "DVAR '$name' não está no catálogo deste validador (linha $lineNumber); confirme na build/mod instalado."
        if ($StrictUnknown) { $errors.Add($message) } else { $warnings.Add($message) }
        continue
    }

    $rule = $rules[$key]
    switch ($rule.Type) {
        'Int' {
            $number = 0
            if (-not [int]::TryParse($value, [ref]$number)) {
                $errors.Add("'$name' precisa ser inteiro; valor '$value' na linha $lineNumber.")
            } elseif ($number -lt $rule.Min -or $number -gt $rule.Max) {
                $errors.Add("'$name' fora do intervalo $($rule.Min)..$($rule.Max): $number (linha $lineNumber).")
            }
        }
        'Bool' {
            if ($value -notin @('0', '1', 'true', 'false')) {
                $errors.Add("'$name' precisa ser 0/1 ou true/false; valor '$value' na linha $lineNumber.")
            }
        }
        'String' {
            if ([string]::IsNullOrWhiteSpace($value)) {
                $errors.Add("'$name' não pode estar vazio (linha $lineNumber).")
            }
        }
    }
}

Write-Host "Configuração: $((Resolve-Path -LiteralPath $Path).Path)"
Write-Host "DVARs reconhecidas: $(($seen.Keys | Where-Object { $rules.ContainsKey($_) }).Count)"

foreach ($warning in $warnings) { Write-Warning $warning }
if ($errors.Count -gt 0) {
    foreach ($errorText in $errors) { Write-Host "ERRO: $errorText" -ForegroundColor Red }
    throw "VALIDAÇÃO: FALHOU ($($errors.Count) erro(s), $($warnings.Count) aviso(s))."
}

Write-Host "VALIDAÇÃO: OK ($($warnings.Count) aviso(s))." -ForegroundColor Green
