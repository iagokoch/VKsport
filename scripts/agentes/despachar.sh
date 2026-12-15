#!/bin/sh
# Encaminha o trabalho ao papel que está com a vez num PR (agents/protocolo.md, seção 4).
# A vez vem só dos eventos no GitHub (evento.sh, linha VEZ), nunca de cursor nem de memória.
#
#   despachar.sh PR            executa o papel com a vez, em primeiro plano, até a vez passar a um humano
#   despachar.sh --fundo PR    o mesmo, em segundo plano, com log (é o que `evento.sh emitir` usa)
#   despachar.sh --status PR   só mostra o que faria
#
# Contra duplicação e laço: uma marca por evento (mkdir atômico, em .git), teto de despachos por PR,
# teto de falhas por evento, lease do papel (iniciar.sh) e recusa de despacho dentro de um despacho.
# Para refazer à mão um evento já marcado: rm -r .git/vksport-despachos/pr<PR>-<ID do evento>.
# Ambiente de teste: VKSPORT_EVENTO, VKSPORT_INICIAR, VKSPORT_MARCAS, VKSPORT_SEM_AVISO.
set -eu
AQUI=$(cd "$(dirname "$0")" && pwd)
TAB=$(printf '\t')
EVENTO=${VKSPORT_EVENTO:-$AQUI/evento.sh}
INICIAR=${VKSPORT_INICIAR:-$AQUI/iniciar.sh}
MAXIMO=${VKSPORT_MAX_DESPACHOS:-6}
MAXIMO_FALHAS=${VKSPORT_MAX_FALHAS:-2}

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

MARCAS=${VKSPORT_MARCAS:-$(cd "$(git rev-parse --git-common-dir)" && pwd)/vksport-despachos}
mkdir -p "$MARCAS"
registrar() { echo "$(date -u +%FT%TZ) pr$PR: $*"; }

if [ "$MODO" = fundo ]; then
  nohup sh "$0" "$PR" >>"$MARCAS/pr$PR.log" 2>&1 &
  echo "despacho do PR $PR em segundo plano; log em $MARCAS/pr$PR.log"
  exit 0
fi

# Avisa no PR (comentário comum, não é evento) que o despacho parou e precisa do Iago, uma vez por motivo.
avisar_pr() {
  [ -z "${VKSPORT_SEM_AVISO:-}" ] || return 0
  [ ! -e "$MARCAS/aviso-pr$PR-$1" ] || return 0
  : >"$MARCAS/aviso-pr$PR-$1"
  gh pr comment "$PR" --body "Despacho automático parado: $2. Precisa do Iago." >/dev/null 2>&1 || true
}

# Fornecedor do papel: variável de ambiente, senão o do último checkpoint do papel, senão claude.
fornecedor_do_papel() {
  maiusculo=$(printf '%s' "$1" | tr 'a-z' 'A-Z')
  eval "valor=\${VKSPORT_FORNECEDOR_$maiusculo:-}"
  if [ -z "$valor" ]; then
    # shellcheck disable=SC2086
    valor=$(ai-memory read-page ${VKSPORT_PROJETO:+--project $VKSPORT_PROJETO} --path "agents/$1/checkpoint.md" 2>/dev/null |
      sed -nE 's/^fornecedor: *(claude|codex).*/\1/p' | head -n 1) || true
  fi
  echo "${valor:-claude}"
}

# Sessão interativa do Claude já aberta com o nome do papel: o evento fica pendente para ela
# (SendMessage). Sessões do Codex abertas fora do iniciar.sh não são detectáveis.
sessao_aberta() {
  [ -n "${VKSPORT_IGNORAR_SESSOES_ABERTAS:-}" ] && return 1
  claude agents --json 2>/dev/null | grep -Eq "\"name\": *\"$1\""
}

falhas_do_evento() { cat "$MARCAS/falhas-pr$PR-$1" 2>/dev/null || echo 0; }

# Lê a vez: define papel, tipo, id e fresco.
ler_vez() {
  saida=$(sh "$EVENTO" pendentes "$PR")
  linha=$(printf '%s\n' "$saida" | grep '^VEZ')
  IFS=$TAB read -r _ papel tipo _ id _ fresco <<EOF
$linha
EOF
}

# Falha de uma execução (erro, tempo esgotado ou nenhuma resposta): desfaz a marca para permitir
# nova tentativa, até o teto de falhas.
falhou() {
  rm -r "$MARCAS/pr$PR-$id"
  total=$(( $(falhas_do_evento "$id") + 1 ))
  echo "$total" >"$MARCAS/falhas-pr$PR-$id"
  registrar "$1 (falha $total de $MAXIMO_FALHAS no evento $id)"
  if [ "$total" -ge "$MAXIMO_FALHAS" ]; then
    registrar "teto de falhas atingido: precisa do Iago"
    avisar_pr "falhas-$id" "o evento $tipo falhou $total vezes"
  fi
}

while :; do
  ler_vez
  case "$papel" in
    developer | reviewer) ;;
    humano) registrar "a vez é de um humano (último evento: $tipo)"; exit 0 ;;
    *) registrar "nada a despachar (último evento: $tipo)"; exit 0 ;;
  esac
  [ "$fresco" = 1 ] || { registrar "último evento ($tipo) está obsoleto: espera um evento novo"; exit 0; }

  marca="$MARCAS/pr$PR-$id"
  # Marca sem resultado cujo dono (PID) morreu é velha: o despacho caiu no meio; conta como falha.
  if [ -d "$marca" ] && [ ! -e "$marca/resultado" ]; then
    dono=$(cat "$marca/pid" 2>/dev/null || true)
    if [ -z "$dono" ] || ! kill -0 "$dono" 2>/dev/null; then
      falhou "despacho anterior morreu sem terminar"
      continue
    fi
  fi
  if [ -d "$marca" ]; then
    registrar "evento $id ($tipo) já despachado a $papel em $(cat "$marca/quando"): $(cat "$marca/resultado" 2>/dev/null || echo 'em andamento')"
    exit 0
  fi
  if [ "$(falhas_do_evento "$id")" -ge "$MAXIMO_FALHAS" ]; then
    registrar "evento $id ($tipo) já falhou $(falhas_do_evento "$id") vezes: precisa do Iago"
    exit 5
  fi
  despachados=$(find "$MARCAS" -maxdepth 1 -name "pr$PR-*" | wc -l)
  if [ "$despachados" -ge "$MAXIMO" ]; then
    registrar "limite de $MAXIMO despachos neste PR atingido: precisa do Iago"
    avisar_pr teto "limite de $MAXIMO despachos atingido"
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
  echo $$ >"$marca/pid"
  registrar "despachando $papel ($alvo) para o evento $id ($tipo)"
  status=0
  sh "$INICIAR" "$papel" "$alvo" --headless "$PR" || status=$?
  case "$status" in
    0) ;;
    3) rm -r "$marca"; registrar "papel $papel ocupado (lease): evento $id pendente, tente de novo quando o papel estiver livre"; exit 0 ;;
    *) falhou "execução de $papel falhou (código $status)"; exit "$status" ;;
  esac
  # Terminou sem erro: só conta como processado se surgiu um evento de resposta.
  anterior=$id
  ler_vez
  if [ "$id" = "$anterior" ]; then
    id=$anterior
    falhou "execução de $papel terminou sem emitir evento de resposta"
    exit 6
  fi
  echo "executado" >"$MARCAS/pr$PR-$anterior/resultado"
done
