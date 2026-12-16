#!/bin/sh
# Funções comuns de despachar.sh e iniciar.sh para a marca de despacho e o lock de papel. É carregado com `.`,
# não é executado. Veja agents/protocolo.md, seção 9.

# Marca e lock são publicados e recolhidos por `mv -T`, que é do GNU coreutils (Git Bash e Linux; não macOS).
# Sem ele a publicação falharia como se a marca já existisse: o erro enganaria. Por isso testa uma vez, numa
# pasta de teste dentro de $1 (gravável), e para antes de mexer em marca ou lock.
exigir_mv_t() {
  teste=$(mktemp -d "$1/.teste-mv-XXXXXX") || { echo "não consegui criar uma pasta temporária em $1" >&2; exit 1; }
  # O `|| estado=1` é necessário: com set -e, o && que falha no último comando encerraria o script aqui.
  estado=0
  { mkdir "$teste/a" && mv -T "$teste/a" "$teste/b"; } 2>/dev/null || estado=1
  rm -r "$teste"
  if [ "$estado" -ne 0 ]; then
    echo "este sistema não tem o mv -T do GNU coreutils, que a marca de despacho e o lock de papel exigem: use o Git Bash (Windows) ou Linux; nada foi iniciado" >&2
    exit 127
  fi
}

# Nome de arquivo seguro para a identidade de um dono ("pid hora"): só letras minúsculas e dígitos.
nome_da_identidade() { printf '%s' "$1" | tr -c '0-9a-z' '-'; }
