#!/bin/sh
# Testa o iniciar.ps1 com um iniciar.sh de mentira: o wrapper PowerShell repassa os argumentos e o código de
# saída do iniciar.sh e falha fechado (127: bash não achado; 126: achado e não iniciou). Usa pwsh (Linux, CI) ou
# powershell.exe (Windows); sem nenhum dos dois o teste FALHA, a menos que VKSPORT_PULAR_POWERSHELL esteja
# definido (um teste necessário ausente não conta como sucesso).
# Uso: sh scripts/agentes/testar-iniciar-ps1.sh
set -u
AQUI=$(cd "$(dirname "$0")" && pwd)
TMP=$(mktemp -d)
trap 'rm -r "$TMP"' EXIT
FALHAS=0
verificar() { if printf '%s\n' "$3" | grep -Eq "$2"; then echo "ok   $1"; else echo "FALHA $1"; printf '%s\n' "$3" | sed 's/^/     /'; FALHAS=$((FALHAS + 1)); fi; }

if command -v pwsh >/dev/null 2>&1; then
  ps() { pwsh -NoProfile -File "$@"; }
elif command -v powershell.exe >/dev/null 2>&1; then
  # Bypass vale só para este processo; não depende da política de execução do usuário nem a altera.
  ps() { powershell.exe -NoProfile -ExecutionPolicy Bypass -File "$@"; }
else
  if [ -n "${VKSPORT_PULAR_POWERSHELL:-}" ]; then echo "PULADO: sem pwsh nem powershell.exe (VKSPORT_PULAR_POWERSHELL definido)"; exit 0; fi
  echo "FALHA sem pwsh nem powershell.exe: o iniciar.ps1 não foi testado (defina VKSPORT_PULAR_POWERSHELL=1 para pular de propósito)"
  exit 1
fi
# powershell.exe precisa de caminho do Windows; no Linux o caminho já serve.
caminho() { if command -v cygpath >/dev/null 2>&1; then cygpath -w "$1"; else printf '%s' "$1"; fi; }

# O wrapper vive ao lado de um iniciar.sh de mentira (ele usa o $PSScriptRoot): registra os argumentos e sai com STUB_CODIGO.
mkdir -p "$TMP/w"
cp "$AQUI/iniciar.ps1" "$TMP/w/iniciar.ps1"
printf '#!/bin/sh\nprintf "%%s\\n" "$@" >"$ARGS_ARQUIVO"\nexit "${STUB_CODIGO:-0}"\n' >"$TMP/w/iniciar.sh"
export ARGS_ARQUIVO="$TMP/args"
# No Windows o wrapper acha o Git Bash sozinho (é o que se quer exercitar); no Linux aponta para o bash do sistema.
case "$(uname -s)" in
  MINGW* | MSYS* | CYGWIN*) ;;
  *) export VKSPORT_GIT_BASH=$(command -v bash) ;;
esac
# roda CODIGO_DO_STUB ARG... -> saída e "codigo=N"
roda() { codigo_stub=$1; shift; ( export STUB_CODIGO=$codigo_stub; ps "$(caminho "$TMP/w/iniciar.ps1")" "$@" 2>&1; echo "codigo=$?" ); }

SAIDA=$(roda 0 developer claude --headless 7)
verificar "sucesso: devolve 0" "codigo=0" "$SAIDA"
verificar "os argumentos chegam ao iniciar.sh sem mudar" "^developer claude --headless 7 $" "$(tr '\n' ' ' <"$TMP/args")"

verificar "código 3 do iniciar.sh (papel ocupado) passa sem mudar" "codigo=3" "$(roda 3 reviewer codex)"
verificar "código 42 do iniciar.sh passa sem mudar" "codigo=42" "$(roda 42 reviewer codex)"
verificar "argumento com espaço chega inteiro" "^reviewer codex a b $" "$(roda 0 reviewer codex "a b" >/dev/null; tr '\n' ' ' <"$TMP/args")"

# O bash escolhido não existe: 127 e diz por quê (nunca cai em outro bash em silêncio).
SAIDA=$(VKSPORT_GIT_BASH="$TMP/nao-existe.exe" roda 0 developer claude)
verificar "bash escolhido que não existe: 127" "codigo=127" "$SAIDA"
verificar "bash escolhido que não existe: a mensagem diz que não foi achado" "Git Bash nao encontrado" "$SAIDA"

# O bash existe mas não inicia: 126, nunca 0. O arquivo é executável, com um interpretador que não existe (no
# Windows o conteúdo não é um programa válido). Um arquivo SEM bit de execução não serve: o pwsh do Linux o trata
# como documento e chama o xdg-open, que abre programas na máquina de quem roda o teste.
printf '#!/interprete/que/nao/existe\n' >"$TMP/quebrado.exe"
chmod +x "$TMP/quebrado.exe"
SAIDA=$(VKSPORT_GIT_BASH=$(caminho "$TMP/quebrado.exe") roda 0 developer claude)
verificar "bash que existe mas não inicia: 126" "codigo=126" "$SAIDA"
# Duas formas de falhar fechado: o pwsh lança erro (Windows) ou volta sem código de saída (alguns Linux).
verificar "bash que existe mas não inicia: a mensagem diz isso" "Nao consegui iniciar o Git Bash|nao devolveu codigo de saida" "$SAIDA"
verificar "bash que não inicia: não aciona o xdg-open" "^0$" "$(printf '%s\n' "$SAIDA" | grep -c 'xdg-open')"
verificar "bash que não inicia nunca vira sucesso" "^0$" "$(printf '%s\n' "$SAIDA" | grep -c 'codigo=0')"

# A recusa do headless chega ao PowerShell. iniciar.sh e headless.sh são os reais, copiados sem o atomico.sh: se a
# recusa deixasse de existir, o iniciar.sh pararia na falta dele, antes de iniciar qualquer agente.
cp "$AQUI/iniciar.sh" "$AQUI/headless.sh" "$TMP/w/"
for papel in developer reviewer; do
  for fornecedor in claude codex; do
    SAIDA=$( (export VKSPORT_PAPEIS="$TMP/papeis"; ps "$(caminho "$TMP/w/iniciar.ps1")" "$papel" "$fornecedor" --headless 7 2>&1; echo "codigo=$?") )
    verificar "headless $papel/$fornecedor pelo PowerShell: sai com código 7" "codigo=7" "$SAIDA"
    SAIDA=$( (export VKSPORT_PAPEIS="$TMP/papeis"; ps "$(caminho "$TMP/w/iniciar.ps1")" "$papel" "$fornecedor" 2>&1; echo "codigo=$?") )
    verificar "sem terminal $papel/$fornecedor pelo PowerShell: sai com código 7" "codigo=7" "$SAIDA"
  done
done

# A recusa por proteção inválida também chega ao PowerShell, de um caminho com espaço. Terminal presente, sem
# .claude/ e sem atomico.sh: se a conferência deixasse de existir, o iniciar.sh pararia antes de qualquer agente.
E="$TMP/com espaço/scripts/agentes"
mkdir -p "$E"
cp "$AQUI/iniciar.ps1" "$AQUI/iniciar.sh" "$AQUI/validar-protecao.js" "$E/"
printf 'headless_liberado() { return 1; }\nterminal_presente() { return 0; }\n' >"$E/headless.sh"
SAIDA=$( (export VKSPORT_PAPEIS="$TMP/papeis" CLAUDE_CONFIG_DIR="$TMP/usuario"; ps "$(caminho "$E/iniciar.ps1")" developer claude 2>&1; echo "codigo=$?") )
verificar "proteção ausente pelo PowerShell: sai com código 8" "codigo=8" "$SAIDA"

echo
[ "$FALHAS" -eq 0 ] && echo "todos os cenários do iniciar.ps1 passaram" || { echo "$FALHAS cenário(s) falharam"; exit 1; }
