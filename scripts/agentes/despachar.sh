#!/bin/sh
# Encaminha o trabalho ao papel que está com a vez num PR (agents/protocolo.md, seção 4).
# A vez vem só dos eventos no GitHub (evento.sh, linha VEZ), nunca de cursor nem de memória.
#
#   despachar.sh PR            executa o papel com a vez, em primeiro plano, até a vez passar a um humano
#   despachar.sh --fundo PR    o mesmo, em segundo plano, com log (é o que `evento.sh emitir` usa)
#   despachar.sh --status PR   só mostra o que faria
#
# Contra duplicação e laço: uma marca por evento (em .git), teto de despachos por PR, teto de falhas por
# evento, lease do papel (iniciar.sh) e recusa de despacho dentro de um despacho.
# A marca só fica visível completa, com o pid do dono dentro (publicar_marca: mv -T, GNU, atômico). A de um
# dono morto é recolhida por um único mv -T para .recolhida-*, que é ao mesmo tempo a eleição e a remoção
# (ver o laço); sem mv -T o script para antes de mexer em qualquer marca (atomico.sh).
# Com a execução headless suspensa (headless.sh) nada é iniciado nem marcado: o evento fica pendente e o script
# sai com código 7.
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
. "$AQUI/atomico.sh"
. "$AQUI/headless.sh"
exigir_mv_t "$MARCAS"
registrar() { echo "$(date -u +%FT%TZ) pr$PR: $*"; }

if [ "$MODO" = fundo ]; then
  nohup sh "$0" "$PR" >>"$MARCAS/pr$PR.log" 2>&1 &
  echo "despacho do PR $PR em segundo plano; log em $MARCAS/pr$PR.log"
  exit 0
fi

[ "$MODO" != status ] || headless_liberado || registrar "execução headless suspensa: nada é despachado"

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

# Conta uma falha do evento e, no teto de falhas, chama o Iago.
registrar_falha() {
  total=$(( $(falhas_do_evento "$id") + 1 ))
  echo "$total" >"$MARCAS/falhas-pr$PR-$id"
  registrar "$1 (falha $total de $MAXIMO_FALHAS no evento $id)"
  if [ "$total" -ge "$MAXIMO_FALHAS" ]; then
    registrar "teto de falhas atingido: precisa do Iago"
    avisar_pr "falhas-$id" "o evento $tipo falhou $total vezes"
  fi
}

# Falha da execução que este despacho mesmo iniciou: ele desfaz a própria marca para permitir nova tentativa,
# até o teto de falhas.
falhou() {
  rm -r "$MARCAS/pr$PR-$id"
  registrar_falha "$1"
}

# Publica a marca do evento já completa (pid e hora do dono). Criar o diretório e gravar o pid depois deixaria
# uma janela em que outro despacho lê a marca sem pid e a toma por abandonada. O mv -T de um diretório é
# atômico e falha se a marca já existe com conteúdo; as sobras de quem morreu antes do mv (.novo-*) não
# são marcas e ninguém as lê.
publicar_marca() {
  # O mv -T substitui um diretório vazio (rename), e uma marca vazia é a de uma versão antiga: não a tome.
  [ ! -e "$marca" ] || return 1
  novo=$(mktemp -d "$MARCAS/.novo-XXXXXX") || return 1
  echo "$$ $(date +%s)" >"$novo/pid"
  date -u +%FT%TZ >"$novo/quando"
  mv -T "$novo" "$marca" 2>/dev/null && return 0
  rm -r "$novo"
  return 1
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
  # Marca sem resultado cujo dono (PID) morreu é velha: o despacho caiu no meio; conta como falha. Sem PID não
  # há como saber quem é o dono (a marca publicada sempre o tem): não é tratada como morta.
  if [ -d "$marca" ] && [ ! -e "$marca/resultado" ]; then
    identidade=$(cat "$marca/pid" 2>/dev/null || true)
    dono=${identidade%% *}
    case "$dono" in
      '' | *[!0-9]*)
        registrar "evento $id ($tipo): a marca não tem o PID de um dono; nada iniciado (se for resto de uma falha: rm -r $marca)"
        exit 0 ;;
    esac
    if ! kill -0 "$dono" 2>/dev/null; then
      # Só um despacho recolhe uma marca abandonada: um único mv -T a leva para um nome derivado da identidade do
      # dono morto (pid e hora, lidos da própria marca numa leitura só), e esse rename é ao mesmo tempo a
      # eleição e a remoção. Não há passo intermediário que, se o recuperador morrer, deixe a marca presa. Depois
      # do primeiro mv o destino dessa identidade existe, então um recuperador atrasado falha e recua: nunca move
      # a marca nova de quem venceu, e a falha do dono morto é contada uma vez.
      recolhida="$MARCAS/.recolhida-pr$PR-$id-$(nome_da_identidade "$identidade")"
      if ! mv -T "$marca" "$recolhida" 2>/dev/null; then
        # A identidade ainda na marca é a mesma: o mv falhou por outro motivo, e não porque alguém recolheu.
        if [ "$(cat "$marca/pid" 2>/dev/null || true)" = "$identidade" ]; then
          registrar "evento $id ($tipo): não consegui recolher a marca abandonada (o mv falhou; se $recolhida for sobra, apague-a); nada iniciado"
          exit 1
        fi
        registrar "evento $id ($tipo): outro despacho já recolheu a marca abandonada; nada iniciado"
        exit 0
      fi
      registrar_falha "despacho anterior morreu sem terminar"
      continue
    fi
  fi
  if [ -d "$marca" ]; then
    registrar "evento $id ($tipo) já despachado a $papel em $(cat "$marca/quando" 2>/dev/null || echo '?'): $(cat "$marca/resultado" 2>/dev/null || echo 'em andamento')"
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
    if headless_liberado; then
      registrar "despacharia $papel ($alvo) para o evento $id ($tipo)"
    else
      registrar "a vez é de $papel ($alvo): evento $id ($tipo) pendente"
    fi
    exit 0
  fi
  if sessao_aberta "$papel"; then
    registrar "$papel tem sessão aberta: evento $id ($tipo) pendente para ela, nada iniciado"
    exit 0
  fi

  # Sem marca e sem falha contada: não é sucesso nem falha do evento, que continua pendente.
  if ! headless_liberado; then
    registrar "execução headless suspensa: evento $id ($tipo) pendente, precisa do Iago"
    avisar_pr suspenso "a execução headless está suspensa e o evento $tipo continua pendente"
    exit 7
  fi

  if ! publicar_marca; then
    [ -d "$marca" ] || { registrar "não consegui publicar a marca do evento $id"; exit 1; }
    registrar "outro despacho já pegou o evento $id"
    exit 0
  fi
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
