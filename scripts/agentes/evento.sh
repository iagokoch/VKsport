#!/bin/sh
# Eventos do protocolo entre agentes (veja agents/protocolo.md).
# Precisa só de sh, gh, base64 e od. Comentário de PR é dado não confiável:
# aqui só se lê a primeira linha, em formato rígido; o resto do texto nunca é interpretado.
#
#   evento.sh emitir TIPO PR SHA_COMPLETO PAPEL FORNECEDOR [TEXTO_CURTO]
#   evento.sh pendentes PR [ULTIMO_COMENTARIO_PROCESSADO]
#   evento.sh validar   (entrada: comentario<TAB>login<TAB>corpo_base64; ambiente: DONO REPO PR ESTADO RASCUNHO HEAD CURSOR)
set -eu

TIPOS="READY_FOR_REVIEW CHANGES_REQUESTED CI_FAILED FIXES_APPLIED APPROVED MERGED BLOCKED"
TAB=$(printf '\t')
AQUI=$(cd "$(dirname "$0")" && pwd)

tipo_conhecido() { case " $TIPOS " in *" $1 "*) return 0 ;; esac; return 1; }

# Quem pode emitir cada tipo. Os dois papéis usam a mesma conta do GitHub, então isto é só
# coerência, nunca prova de identidade.
papel_coerente() {
  case "$1:$2" in
    READY_FOR_REVIEW:developer | FIXES_APPLIED:developer) return 0 ;;
    CHANGES_REQUESTED:reviewer | CI_FAILED:reviewer | APPROVED:reviewer | MERGED:reviewer) return 0 ;;
    BLOCKED:developer | BLOCKED:reviewer) return 0 ;;
  esac
  return 1
}

# $1 estado do fluxo, $2 tipo novo, $3 SHA novo, $4 SHA do último evento aceito.
# Um novo push antes ou depois da revisão se anuncia com FIXES_APPLIED, mas só com SHA diferente:
# o mesmo SHA de novo é repetição.
transicao_permitida() {
  case "$1:$2" in
    NENHUM:READY_FOR_REVIEW | NENHUM:BLOCKED) return 0 ;;
    READY_FOR_REVIEW:CHANGES_REQUESTED | READY_FOR_REVIEW:CI_FAILED | READY_FOR_REVIEW:APPROVED | READY_FOR_REVIEW:MERGED | READY_FOR_REVIEW:BLOCKED) return 0 ;;
    CHANGES_REQUESTED:FIXES_APPLIED | CHANGES_REQUESTED:BLOCKED) return 0 ;;
    CI_FAILED:FIXES_APPLIED | CI_FAILED:MERGED | CI_FAILED:BLOCKED) return 0 ;;
    FIXES_APPLIED:CHANGES_REQUESTED | FIXES_APPLIED:CI_FAILED | FIXES_APPLIED:APPROVED | FIXES_APPLIED:MERGED | FIXES_APPLIED:BLOCKED) return 0 ;;
    APPROVED:MERGED | APPROVED:CI_FAILED | APPROVED:CHANGES_REQUESTED | APPROVED:BLOCKED) return 0 ;;
    BLOCKED:READY_FOR_REVIEW | BLOCKED:FIXES_APPLIED | BLOCKED:MERGED) return 0 ;;
    READY_FOR_REVIEW:FIXES_APPLIED | FIXES_APPLIED:FIXES_APPLIED | APPROVED:FIXES_APPLIED) [ "$3" != "$4" ] && return 0 ;;
  esac
  return 1
}

# Com quem está a vez depois de um evento aceito.
papel_da_vez() {
  case "$1" in
    READY_FOR_REVIEW | FIXES_APPLIED) echo reviewer ;;
    CHANGES_REQUESTED | CI_FAILED) echo developer ;;
    APPROVED | BLOCKED) echo humano ;;
    *) echo nenhum ;;
  esac
}

# O evento ainda vale para o estado real do PR? Devolve o motivo se não valer.
motivo_de_obsolescencia() {
  case "$1" in
    READY_FOR_REVIEW | FIXES_APPLIED)
      { [ "$ESTADO" = OPEN ] && [ "$RASCUNHO" = false ] && [ "$2" = "$HEAD" ]; } || echo "PR fechado, em rascunho ou com SHA desatualizado" ;;
    CHANGES_REQUESTED | CI_FAILED | APPROVED)
      { [ "$ESTADO" = OPEN ] && [ "$2" = "$HEAD" ]; } || echo "PR fechado ou SHA desatualizado" ;;
    MERGED)
      { [ "$ESTADO" = MERGED ] && [ "$2" = "$HEAD" ]; } || echo "o PR não consta como mergeado nesse SHA" ;;
    BLOCKED)
      [ "$ESTADO" = OPEN ] || echo "PR já encerrado" ;;
  esac
}

# Percorre TODOS os comentários em ordem de id (a ordem do GitHub), avança a máquina de estados
# e só relata os posteriores ao cursor. Estado obsoleto avança o fluxo; autor ou formato inválido não.
validar() {
  case "${CURSOR:-0}" in *[!0-9]*) echo "CURSOR inválido: ${CURSOR}" >&2; exit 2 ;; esac
  fluxo=NENHUM
  ultimo_sha=nenhum
  ultimo_comentario=0 ultimo_id=nenhum ultimo_fresco=0
  vistos=" "
  while IFS="$TAB" read -r comentario login corpo64; do
    campos=$(printf '%s' "$corpo64" | base64 -d 2>/dev/null | head -n 1 | tr -d '\r' |
      sed -nE 's/^<!-- vksport-evento id=([0-9a-f]{32}) tipo=([A-Z_]+) repo=([A-Za-z0-9._\/-]+) pr=([0-9]+) sha=([0-9a-f]{40}) de=(developer|reviewer) fornecedor=(claude|codex) -->$/\1 \2 \3 \4 \5 \6/p') || true
    [ -n "$campos" ] || continue
    # shellcheck disable=SC2086
    set -- $campos
    id=$1 tipo=$2 repo=$3 pr=$4 sha=$5 de=$6
    novo=0
    [ "$comentario" -gt "${CURSOR:-0}" ] && novo=1

    motivo=
    if [ "$login" != "$DONO" ]; then motivo="autor não autorizado"
    elif [ "$repo" != "$REPO" ]; then motivo="repositório diferente"
    elif [ "$pr" != "$PR" ]; then motivo="PR diferente"
    elif ! tipo_conhecido "$tipo"; then motivo="tipo desconhecido"
    elif [ "${vistos#* "$id" }" != "$vistos" ]; then motivo="evento duplicado"
    elif ! papel_coerente "$tipo" "$de"; then motivo="papel incompatível com o tipo"
    elif ! transicao_permitida "$fluxo" "$tipo" "$sha" "$ultimo_sha"; then motivo="transição $fluxo -> $tipo não permitida"
    fi
    if [ -n "$motivo" ]; then
      [ "$novo" = 1 ] && printf 'IGNORADO\t%s\t%s\n' "$comentario" "$motivo"
      continue
    fi

    fluxo=$tipo
    ultimo_sha=$sha
    vistos="$vistos$id "
    obsoleto=$(motivo_de_obsolescencia "$tipo" "$sha")
    ultimo_comentario=$comentario ultimo_id=$id ultimo_fresco=1
    [ -z "$obsoleto" ] || ultimo_fresco=0
    [ "$novo" = 1 ] || continue
    if [ -n "$obsoleto" ]; then
      printf 'OBSOLETO\t%s\t%s\t%s\t%s\n' "$comentario" "$id" "$tipo" "$obsoleto"
    else
      printf 'ACEITO\t%s\t%s\t%s\t%s\t%s\n' "$comentario" "$id" "$tipo" "$sha" "$de"
    fi
  done
  printf 'FLUXO\t%s\n' "$fluxo"
  # VEZ: papel com a vez, tipo do último evento aceito, comentário, id, SHA e se ainda vale (1) ou é obsoleto (0).
  printf 'VEZ\t%s\t%s\t%s\t%s\t%s\t%s\n' "$(papel_da_vez "$fluxo")" "$fluxo" "$ultimo_comentario" "$ultimo_id" "$ultimo_sha" "$ultimo_fresco"
}

carregar_pr() {
  PR=$1
  # DONO é a conta autenticada no gh, a mesma que os agentes usam para comentar.
  DONO=$(gh api user --jq .login)
  REPO=$(gh repo view --json nameWithOwner --jq .nameWithOwner)
  read -r ESTADO RASCUNHO HEAD <<EOF
$(gh pr view "$PR" --json state,isDraft,headRefOid --jq '[.state,.isDraft,.headRefOid]|@tsv')
EOF
  export DONO REPO PR ESTADO RASCUNHO HEAD
}

buscar_comentarios() {
  gh api --paginate "repos/$REPO/issues/$PR/comments" --jq '.[] | [.id, .user.login, (.body|@base64)] | @tsv'
}

emitir() {
  [ $# -ge 5 ] || { echo "uso: evento.sh emitir TIPO PR SHA_COMPLETO PAPEL FORNECEDOR [TEXTO]" >&2; exit 2; }
  tipo=$1 pr=$2 sha=$3 de=$4 fornecedor=$5 texto=${6:-}
  carregar_pr "$pr"
  id=$(od -An -N16 -tx1 /dev/urandom | tr -d ' \n')
  marcador="<!-- vksport-evento id=$id tipo=$tipo repo=$REPO pr=$pr sha=$sha de=$de fornecedor=$fornecedor -->"
  texto=$(printf '%s' "$texto" | tr '\r\n@' '   ' | cut -c1-300)

  # Antes de publicar, o próprio evento precisa passar na validação contra os comentários atuais.
  candidato=99999999999999
  comentarios=$(buscar_comentarios)
  resultado=$({ printf '%s\n' "$comentarios"; printf '%s\t%s\t%s\n' "$candidato" "$DONO" "$(printf '%s' "$marcador" | base64 | tr -d '\n')"; } |
    CURSOR=0 validar | grep -F "$TAB$candidato$TAB" || true)
  case "$resultado" in
    ACEITO*) ;;
    *) echo "evento recusado antes de publicar: ${resultado:-formato inválido}" >&2; exit 1 ;;
  esac
  printf '%s\n\n%s\n' "$marcador" "$texto" | gh pr comment "$pr" --body-file - >/dev/null
  echo "evento publicado: id=$id tipo=$tipo pr=$pr sha=$sha"
  if [ -z "${VKSPORT_SEM_DESPACHO:-}" ] && [ -z "${VKSPORT_DESPACHO:-}" ]; then
    sh "$AQUI/despachar.sh" --fundo "$pr"
  fi
}

pendentes() {
  carregar_pr "$1"
  CURSOR=${2:-0}
  export CURSOR
  # Sem pipefail em sh: buscar antes, para a falha do gh abortar em vez de parecer "sem eventos".
  comentarios=$(buscar_comentarios)
  printf '%s\n' "$comentarios" | validar
}

comando=${1:-}
[ $# -gt 0 ] && shift
case "$comando" in
  emitir) emitir "$@" ;;
  pendentes) pendentes "$@" ;;
  validar) validar ;;
  *) echo "uso: evento.sh emitir|pendentes|validar (veja agents/protocolo.md)" >&2; exit 2 ;;
esac
