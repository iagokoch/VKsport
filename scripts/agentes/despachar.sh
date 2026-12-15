#!/bin/sh
# Encaminha o trabalho ao papel que está com a vez num PR (agents/protocolo.md, seção 4).
# A vez vem só dos eventos no GitHub (evento.sh, linha VEZ), nunca de cursor nem de memória.
#
#   despachar.sh PR            executa o papel com a vez, em primeiro plano, até a vez passar a um humano
#   despachar.sh --fundo PR    o mesmo, em segundo plano, com log (é o que `evento.sh emitir` usa)
#   despachar.sh --status PR   só mostra o que faria
#
# Contra duplicação e laço: uma marca por evento (mkdir atômico, em .git), teto de despachos por PR,
# lease do papel (iniciar.sh) e recusa de despacho dentro de um despacho.
set -eu
AQUI=$(cd "$(dirname "$0")" && pwd)
TAB=$(printf '\t')
MAXIMO=${VKSPORT_MAX_DESPACHOS:-6}

if [ -n "${VKSPORT_DESPACHO:-}" ]; then
  echo "recusado: já estamos dentro de um despacho" >&2
  exit 4
fi

MODO=executar
case "${1:-}" in
  --fundo) MODO=fundo; shift ;;
  --status) MODO=status; shift ;;
esac
PR=${1:-}
case "$PR" in '' | *[!0-9]*) echo "uso: despachar.sh [--fundo|--status] PR" >&2; exit 2 ;; esac

MARCAS=$(cd "$(git rev-parse --git-common-dir)" && pwd)/vksport-despachos
mkdir -p "$MARCAS"
registrar() { echo "$(date -u +%FT%TZ) pr$PR: $*"; }

if [ "$MODO" = fundo ]; then
  nohup sh "$0" "$PR" >>"$MARCAS/pr$PR.log" 2>&1 &
  echo "despacho do PR $PR em segundo plano; log em $MARCAS/pr$PR.log"
  exit 0
fi

# Fornecedor do papel: variável de ambiente, senão o do último checkpoint do papel, senão claude.
fornecedor_do_papel() {
  maiusculo=$(printf '%s' "$1" | tr 'a-z' 'A-Z')
  eval "valor=\${VKSPORT_FORNECEDOR_$maiusculo:-}"
  if [ -z "$valor" ]; then
    # shellcheck disable=SC2086
    valor=$(ai-memory read-page ${VKSPORT_PROJETO:+--project $VKSPORT_PROJETO} --path "agents/$1/checkpoint.md" 2>/dev/null |
      sed -n 's/^fornecedor: *\(claude\|codex\).*/\1/p' | head -n 1) || true
  fi
  echo "${valor:-claude}"
}

# Sessão interativa do Claude já aberta com o nome do papel: o evento fica pendente para ela
# (SendMessage). Sessões do Codex abertas fora do iniciar.sh não são detectáveis.
sessao_aberta() {
  [ -n "${VKSPORT_IGNORAR_SESSOES_ABERTAS:-}" ] && return 1
  claude agents --json 2>/dev/null | grep -q "\"name\": \"$1\""
}

while :; do
  saida=$(sh "$AQUI/evento.sh" pendentes "$PR")
  linha=$(printf '%s\n' "$saida" | grep '^VEZ')
  IFS=$TAB read -r _ papel tipo _ id _ fresco <<EOF
$linha
EOF
  case "$papel" in
    developer | reviewer) ;;
    humano) registrar "BLOCKED: a vez é do Iago"; exit 0 ;;
    *) registrar "nada a despachar (último evento: $tipo)"; exit 0 ;;
  esac
  [ "$fresco" = 1 ] || { registrar "último evento ($tipo) está obsoleto: espera um evento novo"; exit 0; }

  marca="$MARCAS/pr$PR-$id"
  if [ -d "$marca" ]; then
    registrar "evento $id ($tipo) já despachado a $papel em $(cat "$marca/quando"): $(cat "$marca/resultado" 2>/dev/null || echo 'sem resultado'); sem evento de resposta, não houve processamento"
    exit 0
  fi
  despachados=$(find "$MARCAS" -maxdepth 1 -name "pr$PR-*" | wc -l)
  if [ "$despachados" -ge "$MAXIMO" ]; then
    registrar "limite de $MAXIMO despachos neste PR atingido: precisa do Iago"
    exit 5
  fi
  alvo=$(fornecedor_do_papel "$papel")
  if [ "$MODO" = status ]; then
    registrar "despacharia $papel ($alvo) para o evento $id ($tipo)"
    exit 0
  fi
  if sessao_aberta "$papel"; then
    registrar "$papel tem sessão aberta: evento $id ($tipo) pendente para ela, nada iniciado"
    exit 0
  fi

  mkdir "$marca" 2>/dev/null || { registrar "outro despacho já pegou o evento $id"; exit 0; }
  date -u +%FT%TZ >"$marca/quando"
  registrar "despachando $papel ($alvo) para o evento $id ($tipo)"
  status=0
  sh "$AQUI/iniciar.sh" "$papel" "$alvo" --headless "$PR" || status=$?
  case "$status" in
    0) echo "executado" >"$marca/resultado" ;;
    3) rm -r "$marca"; registrar "papel $papel ocupado (lease): evento $id pendente, tente de novo quando o papel estiver livre"; exit 0 ;;
    *) echo "falhou com código $status" >"$marca/resultado"; registrar "execução de $papel falhou (código $status)"; exit "$status" ;;
  esac
done
