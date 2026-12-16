# Inicia um agente no Windows pelo Git Bash, reaproveitando o iniciar.sh: a logica, os locks e os leases
# ficam la. Uso, a partir da raiz do repositorio:
#   .\scripts\agentes\iniciar.ps1 developer|reviewer claude|codex [--headless PR]
# Os argumentos seguem sem mudanca e o codigo de saida e o do iniciar.sh. Este script so acrescenta:
#   127 = Git Bash nao encontrado; 126 = encontrado, mas nao iniciou (nunca vira 0).
# VKSPORT_GIT_BASH aponta para outro bash.exe (instalacao fora do padrao ou teste). Nunca usa o bash do PATH,
# que pode ser o do WSL. Sem acentos de proposito: o Windows PowerShell 5.1 le .ps1 sem BOM como ANSI.

function Find-GitBash {
    if ($env:VKSPORT_GIT_BASH) {
        # Escolha explicita: se nao existe, nao ha troca silenciosa por outro bash.
        if (Test-Path $env:VKSPORT_GIT_BASH) { return $env:VKSPORT_GIT_BASH }
        return
    }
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
    [Console]::Error.WriteLine('Git Bash nao encontrado (bin\bash.exe). Instale o Git for Windows ou aponte VKSPORT_GIT_BASH.')
    exit 127
}
$iniciar = (Join-Path $PSScriptRoot 'iniciar.sh') -replace '\\', '/'
# Sem isto, um codigo de saida antigo da sessao poderia ser devolvido se o bash nem iniciasse.
$global:LASTEXITCODE = $null
try {
    & $bash $iniciar @args
} catch {
    [Console]::Error.WriteLine("Nao consegui iniciar o Git Bash ($bash): $($_.Exception.Message)")
    exit 126
}
if ($null -eq $LASTEXITCODE) {
    [Console]::Error.WriteLine("O Git Bash ($bash) nao devolveu codigo de saida.")
    exit 126
}
exit $LASTEXITCODE
