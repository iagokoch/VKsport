#!/bin/sh
# Validações do job `scripts`: sintaxe de todos os .sh, a lógica do próprio CI e, quando existirem, as
# simulações dos scripts multiagente (scripts/agentes/testar-*.sh).
set -eu
# -z e xargs -0: nome de arquivo com espaço não pode virar falso positivo.
git ls-files -z '*.sh' | xargs -0 -n1 sh -n
sh .github/scripts/testar-ci.sh
for teste in scripts/agentes/testar-*.sh; do
  [ -e "$teste" ] || continue
  echo "== $teste"
  sh "$teste"
done
