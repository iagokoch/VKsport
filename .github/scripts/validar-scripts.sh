#!/bin/sh
# Validações do job `scripts`: sintaxe de todos os .sh, a lógica do próprio CI e, quando existirem, as
# simulações dos scripts multiagente (scripts/agentes/testar-*.sh).
set -eu
for arquivo in $(git ls-files '*.sh'); do
  sh -n "$arquivo"
done
sh .github/scripts/testar-ci.sh
for teste in scripts/agentes/testar-*.sh; do
  [ -e "$teste" ] || continue
  echo "== $teste"
  sh "$teste"
done
