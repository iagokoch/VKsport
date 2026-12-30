#!/bin/sh
# Confere o que era necessário contra o que rodou. Um job pulado só é aceito quando `mudancas` disse que
# ele não era necessário; sem a saída de `mudancas`, nada é tratado como "não necessário".
# Ambiente: MUDANCAS, PRECISA_BACKEND, RESULTADO_BACKEND, PRECISA_SCRIPTS, RESULTADO_SCRIPTS,
# PRECISA_FRONTEND, RESULTADO_FRONTEND.
set -u
falhas=0
tabela=$(mktemp)
trap 'rm -f "$tabela"' EXIT

conferir() { # nome precisa resultado
  case "$2:$3" in
    true:success) situacao="validado" ;;
    false:skipped) situacao="não necessário" ;;
    *) situacao="PROBLEMA"; falhas=$((falhas + 1)) ;;
  esac
  echo "| $1 | ${2:-vazio} | ${3:-vazio} | $situacao |" >>"$tabela"
}

if [ "${MUDANCAS:-}" != success ]; then
  echo "mudancas terminou com '${MUDANCAS:-vazio}': não dá para saber o que validar" >&2
  falhas=$((falhas + 1))
fi
conferir backend "${PRECISA_BACKEND:-}" "${RESULTADO_BACKEND:-}"
conferir scripts "${PRECISA_SCRIPTS:-}" "${RESULTADO_SCRIPTS:-}"
conferir frontend "${PRECISA_FRONTEND:-}" "${RESULTADO_FRONTEND:-}"

{
  echo "### Resultado do CI"
  echo "| job | necessário | resultado | situação |"
  echo "| --- | --- | --- | --- |"
  cat "$tabela"
} | tee -a "${GITHUB_STEP_SUMMARY:-/dev/null}"
[ "$falhas" -eq 0 ]
