[CmdletBinding()]
param(
    [string]$Owner = 'rufinoroniclei-maker',
    [string]$Repository = 'warefare',
    [string]$Branch = 'main'
)

$ErrorActionPreference = 'Stop'

if (-not (Get-Command git -ErrorAction SilentlyContinue)) {
    throw 'Git não encontrado. Instale Git for Windows: https://git-scm.com/download/win'
}
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) {
    throw 'GitHub CLI não encontrado. Instale: https://cli.github.com/ e autentique com gh auth login.'
}

& gh auth status
if ($LASTEXITCODE -ne 0) { throw 'GitHub CLI não está autenticado. Execute gh auth login.' }
& gh auth setup-git
if ($LASTEXITCODE -ne 0) { throw 'Não foi possível configurar a autenticação Git pelo GitHub CLI.' }

$fullName = "$Owner/$Repository"
$repoUrl = "https://github.com/$fullName.git"

if (-not (Test-Path -LiteralPath (Join-Path (Get-Location) '.git'))) {
    & git init -b $Branch
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao inicializar o Git.' }
}

$remoteUrl = & git remote get-url origin 2>$null
if ($LASTEXITCODE -ne 0) {
    & git remote add origin $repoUrl
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao configurar o remote origin.' }
} elseif ($remoteUrl.TrimEnd('/') -ne $repoUrl.TrimEnd('/')) {
    & git remote set-url origin $repoUrl
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao atualizar o remote origin.' }
}

& git add --all
if ($LASTEXITCODE -ne 0) { throw 'Falha ao adicionar os arquivos ao Git.' }

& git diff --cached --quiet
$diffExit = $LASTEXITCODE
if ($diffExit -eq 1) {
    & git commit -m 'Update IW4x parameter lab'
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao criar o commit.' }
} elseif ($diffExit -gt 1) {
    throw 'Falha ao verificar alterações staged.'
}

& git push -u origin $Branch
if ($LASTEXITCODE -ne 0) {
    throw "Não foi possível enviar para $fullName/$Branch. Confira a branch remota e suas permissões."
}

Write-Host "Projeto atualizado: https://github.com/$fullName/tree/$Branch" -ForegroundColor Green
