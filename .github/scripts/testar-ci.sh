#!/bin/sh
# Testes da lógica do CI: classificar.sh (o que validar) e resultado.sh (o que conta como sucesso).
# Uso: sh .github/scripts/testar-ci.sh
set -u
# O teste não herda o ambiente git do shell: um GIT_DIR (ou parecido) sobrando fazia todo cenário de git falhar
# com "fatal: not a git repository" (reproduzido: exatamente 11 cenários).
unset GIT_DIR GIT_WORK_TREE GIT_INDEX_FILE GIT_OBJECT_DIRECTORY GIT_ALTERNATE_OBJECT_DIRECTORIES GIT_COMMON_DIR GIT_NAMESPACE GIT_PREFIX
# Nem a conversão de caminhos desligada (Git Bash): com MSYS_NO_PATHCONV ou MSYS2_ARG_CONV_EXCL o git nativo do
# Windows cria o repositório de teste em outro /tmp que o do sh. Vale só para este processo e os filhos dele.
unset MSYS_NO_PATHCONV MSYS2_ARG_CONV_EXCL
AQUI=$(cd "$(dirname "$0")" && pwd)
TMP=$(mktemp -d)
trap 'rm -r "$TMP"' EXIT
FALHAS=0
verificar() { # nome esperado obtido
  if [ "$2" = "$3" ]; then echo "ok   $1"; else echo "FALHA $1 (esperado '$2', obtido '$3')"; FALHAS=$((FALHAS + 1)); fi
}

# ---------- classificar.sh num repositório de teste
git init -q "$TMP/repo"
git -C "$TMP/repo" config user.email t@t
git -C "$TMP/repo" config user.name t
mkdir -p "$TMP/repo/backend" "$TMP/repo/scripts"
echo a >"$TMP/repo/backend/existente.txt"
echo a >"$TMP/repo/leia.md"
git -C "$TMP/repo" add -A
git -C "$TMP/repo" commit -q -m base
BASE=$(git -C "$TMP/repo" rev-parse HEAD)
# Sem o repositório de teste nenhum cenário de classificação vale: para dizendo por quê, em vez de falhar um a um.
[ -n "$BASE" ] || { echo "FALHA o git não criou o repositório de teste: $(git --version 2>&1); GIT_*=$(env | grep '^GIT_' | tr '\n' ' ')"; exit 1; }

# classificar "descrição" "esperado" comandos...  (aplica no repositório e volta à base)
classificar() {
  nome=$1; esperado=$2; shift 2
  # Se o git falhar ao preparar o cenário, o resultado seria de outro estado: mostra o erro em vez de comparar.
  if ! (cd "$TMP/repo" && git reset -q --hard "$BASE" && git clean -qfd && eval "$@" && git add -A && git commit -q --allow-empty -m mudanca) 2>"$TMP/erro-preparo"; then
    echo "FALHA $nome (a preparação do repositório de teste falhou)"; sed 's/^/     /' "$TMP/erro-preparo"; FALHAS=$((FALHAS + 1))
    return
  fi
  obtido=$(cd "$TMP/repo" && sh "$AQUI/classificar.sh" "$BASE" HEAD 2>/dev/null | tr '\n' ' ')
  verificar "$nome" "$esperado" "$obtido"
}
classificar "só backend" "backend=true scripts=false frontend=false " 'echo b >backend/novo.txt'
classificar "só documentação (md na raiz)" "backend=false scripts=false frontend=false " 'echo b >>leia.md'
classificar "só marca, licença e instruções" "backend=false scripts=false frontend=true " 'mkdir -p brand agents && echo x >brand/a.svg && echo x >LICENSE && echo x >agents/papel.md'
classificar ".gitattributes pode mudar o fim de linha dos scripts e do front" "backend=false scripts=true frontend=true " 'echo x >.gitattributes'
classificar "script fora de scripts/ valida backend e scripts" "backend=true scripts=true frontend=false " 'mkdir -p tools && echo x >tools/x.sh'
classificar "script dentro de brand/ ou agents/ também valida" "backend=true scripts=true frontend=false " 'mkdir -p brand agents && echo x >brand/run.sh && echo x >agents/x.sh'
classificar "só scripts" "backend=false scripts=true frontend=false " 'mkdir -p scripts && echo x >scripts/a.sh'
classificar "script dentro do backend valida o backend e a sintaxe do script" "backend=true scripts=true frontend=false " 'echo x >backend/run.sh'
classificar "só front" "backend=false scripts=false frontend=true " 'mkdir -p frontend/src && echo x >frontend/src/a.tsx'
classificar "documentação do front também passa pelo Prettier" "backend=false scripts=false frontend=true " 'mkdir -p frontend && echo x >frontend/README.md'
classificar "script dentro do front valida o front e a sintaxe do script" "backend=false scripts=true frontend=true " 'mkdir -p frontend && echo x >frontend/a.sh'
classificar "script em subpasta do backend também" "backend=true scripts=true frontend=false " 'mkdir -p backend/src/bin && echo x >backend/src/bin/run.sh'
classificar "só configuração (compose.yaml)" "backend=true scripts=false frontend=false " 'echo x >compose.yaml'
classificar "só configuração (.env.example)" "backend=true scripts=false frontend=false " 'echo x >.env.example'
classificar "workflow ou script do CI valida tudo" "backend=true scripts=true frontend=true " 'mkdir -p .github/workflows && echo x >.github/workflows/ci.yml'
classificar "caminho desconhecido valida o backend" "backend=true scripts=false frontend=false " 'echo x >foo.txt'
classificar "alteração mista" "backend=true scripts=true frontend=false " 'mkdir -p scripts && echo x >leia.md && echo x >scripts/a.sh && echo x >backend/novo.txt'
classificar "só exclusão no backend" "backend=true scripts=false frontend=false " 'git rm -q backend/existente.txt'
classificar "mover do backend para documentação ainda valida o backend" "backend=true scripts=false frontend=false " 'mkdir -p docs && git mv backend/existente.txt docs/existente.md'
classificar "nome com espaço" "backend=true scripts=false frontend=false " 'echo x >"backend/a b.txt"'
classificar "diff vazio valida tudo" "backend=true scripts=true frontend=true " 'true'
verificar "base vazia valida tudo" "backend=true scripts=true frontend=true " "$(cd "$TMP/repo" && sh "$AQUI/classificar.sh" "" HEAD 2>/dev/null | tr '\n' ' ')"
verificar "base zerada (push novo) valida tudo" "backend=true scripts=true frontend=true " "$(cd "$TMP/repo" && sh "$AQUI/classificar.sh" 0000000000000000000000000000000000000000 HEAD 2>/dev/null | tr '\n' ' ')"
verificar "base fora do histórico valida tudo" "backend=true scripts=true frontend=true " "$(cd "$TMP/repo" && sh "$AQUI/classificar.sh" 1111111111111111111111111111111111111111 HEAD 2>/dev/null | tr '\n' ' ')"

# ---------- resultado.sh: matriz do que era necessário contra o que rodou
# resultado MUDANCAS PRECISA_B RES_B PRECISA_S RES_S PRECISA_F RES_F  -> "passa" ou "falha"
resultado() {
  if MUDANCAS=$1 PRECISA_BACKEND=$2 RESULTADO_BACKEND=$3 PRECISA_SCRIPTS=$4 RESULTADO_SCRIPTS=$5 PRECISA_FRONTEND=$6 RESULTADO_FRONTEND=$7 sh "$AQUI/resultado.sh" >/dev/null 2>&1; then echo passa; else echo falha; fi
}
verificar "tudo necessário e validado" passa "$(resultado success true success true success true success)"
verificar "só documentação: nada necessário e tudo pulado" passa "$(resultado success false skipped false skipped false skipped)"
verificar "só backend necessário e validado" passa "$(resultado success true success false skipped false skipped)"
verificar "só scripts necessário e validado" passa "$(resultado success false skipped true success false skipped)"
verificar "backend com falha" falha "$(resultado success true failure false skipped false skipped)"
verificar "scripts com falha" falha "$(resultado success false skipped true failure false skipped)"
verificar "backend necessário mas pulado" falha "$(resultado success true skipped false skipped false skipped)"
verificar "scripts necessário mas pulado" falha "$(resultado success false skipped true skipped false skipped)"
verificar "só front necessário e validado" passa "$(resultado success false skipped false skipped true success)"
verificar "front com falha" falha "$(resultado success false skipped false skipped true failure)"
verificar "front necessário mas pulado" falha "$(resultado success false skipped false skipped true skipped)"
verificar "backend cancelado" falha "$(resultado success true cancelled false skipped false skipped)"
verificar "scripts cancelado" falha "$(resultado success false skipped true cancelled false skipped)"
verificar "mudancas falhou" falha "$(resultado failure '' skipped '' skipped '' skipped)"
verificar "mudancas cancelado" falha "$(resultado cancelled '' skipped '' skipped '' skipped)"
verificar "mudancas sem saída: nada é tratado como não necessário" falha "$(resultado success '' skipped '' skipped '' skipped)"
verificar "job rodou sem ser necessário" falha "$(resultado success false success false skipped false skipped)"
verificar "resultado vazio com job necessário" falha "$(resultado success true '' false skipped false skipped)"

# ---------- ci.yml: o grupo de concorrência de um push na main não pode ser compartilhado. Com um grupo
# comum, o GitHub cancela a execução pendente quando entra outra (mesmo com cancel-in-progress falso) e
# um commit da main ficaria sem `resultado`. O de PR continua um por PR.
grupo=$(sed -n 's/^  group: *//p' "$AQUI/../workflows/ci.yml")
verificar "concorrência: o grupo de push é por commit" sim "$(case "$grupo" in *github.sha*) echo sim ;; *) echo nao ;; esac)"
verificar "concorrência: o grupo não usa a ref compartilhada" nao "$(case "$grupo" in *github.ref*) echo sim ;; *) echo nao ;; esac)"
verificar "concorrência: o grupo de PR continua por número do PR" sim "$(case "$grupo" in *pull_request.number*) echo sim ;; *) echo nao ;; esac)"

echo
[ "$FALHAS" -eq 0 ] && echo "todos os cenários do CI passaram" || { echo "$FALHAS cenário(s) falharam"; exit 1; }
