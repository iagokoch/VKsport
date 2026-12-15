# Inicia um agente no Windows pelo Git Bash, reaproveitando o iniciar.sh: a logica, os locks e os leases
# ficam la. Uso, a partir da raiz do repositorio:
#   .\scripts\agentes\iniciar.ps1 developer|reviewer claude|codex [--headless PR]
# Os argumentos seguem sem mudanca e o codigo de saida e o do iniciar.sh (3 = papel ocupado).
# Sai com 127 se nao achar o Git Bash. Nunca usa o bash do PATH, que pode ser o do WSL.
# Sem acentos de proposito: o Windows PowerShell 5.1 le .ps1 sem BOM como ANSI.

function Find-GitBash {
    $raizes = @()
    foreach ($chave in 'HKCU:\SOFTWARE\GitForWindows', 'HKLM:\SOFTWARE\GitForWindows') {
        $instalacao = (Get-ItemProperty -Path $chave -ErrorAction SilentlyContinue).InstallPath
        if ($instalacao) { $raizes += $instalacao }
    }
    foreach ($pasta in $env:ProgramFiles, ${env:ProgramFiles(x86)}, $env:LOCALAPPDATA) {
        if ($pasta) { $raizes += (Join-Path $pasta 'Git'), (Join-Path $pasta 'Programs\Git') }
    }
    # Instalacao em outro lugar: sobe a partir do git.exe (cmd\, bin\ ou ucrt64\bin\) ate achar bin\bash.exe.
    $git = Get-Command git -ErrorAction SilentlyContinue
    if ($git) {
        $pasta = Split-Path $git.Source
        for ($nivel = 0; $nivel -lt 3 -and $pasta; $nivel++) {
            $pasta = Split-Path $pasta
            $raizes += $pasta
        }
    }
    foreach ($raiz in $raizes) {
        $bash = Join-Path $raiz 'bin\bash.exe'
        if (Test-Path $bash) { return $bash }
    }
}

$bash = Find-GitBash
if (-not $bash) {
    [Console]::Error.WriteLine('Git Bash nao encontrado (bin\bash.exe). Instale o Git for Windows.')
    exit 127
}
$iniciar = (Join-Path $PSScriptRoot 'iniciar.sh') -replace '\\', '/'
& $bash $iniciar @args
exit $LASTEXITCODE
