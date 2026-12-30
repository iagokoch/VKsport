#!/bin/sh
# Decide o que validar a partir dos arquivos alterados entre BASE e HEAD. Imprime backend, scripts e
# frontend, cada um com true|false. Na dúvida (base desconhecida, diff vazio, erro do git, caminho desconhecido) valida.
#   classificar.sh BASE HEAD
set -u
BASE=${1:-}
HEAD_REF=${2:-HEAD}
backend=false
scripts=false
frontend=false

validar_tudo() {
  echo "classificar: $1; validando tudo" >&2
  echo "backend=true"
  echo "scripts=true"
  echo "frontend=true"
  exit 0
}

case "$BASE" in '' | *[!0-9a-f]* | 0000000000000000000000000000000000000000) validar_tudo "base desconhecida" ;; esac
git cat-file -e "$BASE^{commit}" 2>/dev/null || validar_tudo "base fora do histórico"
# --no-renames: mover backend/x para fora do backend ainda conta o caminho antigo.
arquivos=$(git diff --name-only --no-renames -z "$BASE" "$HEAD_REF" | tr '\0' '\n') || validar_tudo "falha no git diff"
[ -n "$arquivos" ] || validar_tudo "diff vazio"

while IFS= read -r arquivo; do
  case "$arquivo" in
    .github/*) backend=true; scripts=true; frontend=true ;;
    # Um .sh dentro do backend também precisa de sh -n (job scripts), além da validação do backend.
    backend/*.sh) backend=true; scripts=true ;;
    backend/*) backend=true ;;
    # Antes de *.sh e *.md: o Prettier do front confere também os .md dele.
    frontend/*.sh) frontend=true; scripts=true ;;
    frontend/*) frontend=true ;;
    scripts/*) scripts=true ;;
    # .gitattributes pode mudar o fim de linha dos scripts e do front; um .sh fora de scripts/ tem lugar desconhecido.
    .gitattributes) scripts=true; frontend=true ;;
    *.sh) backend=true; scripts=true ;;
    # Só documentação e instruções dos agentes: nada a validar.
    *.md | LICENSE | agents/*) ;;
    # O front usa os tokens, as fontes e os logos da marca.
    brand/*) frontend=true ;;
    # Configuração ou caminho desconhecido: valida o backend.
    *) backend=true ;;
  esac
done <<EOF2
$arquivos
EOF2
echo "backend=$backend"
echo "scripts=$scripts"
echo "frontend=$frontend"
