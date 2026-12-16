#!/bin/sh
# Simulação local da exclusão mútua do iniciar.sh, com um ai-memory de mentira: sem agente, sem rede.
# Uso: sh scripts/agentes/testar-papeis.sh
set -u
# O teste não herda o ambiente git do shell: um GIT_DIR (ou parecido) sobrando fazia todo cenário de git falhar
# com "fatal: not a git repository" (reproduzido: exatamente os 5 cenários de worktree).
unset GIT_DIR GIT_WORK_TREE GIT_INDEX_FILE GIT_OBJECT_DIRECTORY GIT_ALTERNATE_OBJECT_DIRECTORIES GIT_COMMON_DIR GIT_NAMESPACE GIT_PREFIX
# Nem a conversão de caminhos desligada (Git Bash): com MSYS_NO_PATHCONV ou MSYS2_ARG_CONV_EXCL o git nativo do
# Windows cria os repositórios de teste em outro /tmp que o do sh. Vale só para este processo e os filhos dele.
unset MSYS_NO_PATHCONV MSYS2_ARG_CONV_EXCL
AQUI=$(cd "$(dirname "$0")" && pwd)
TMP=$(mktemp -d)
trap 'rm -r "$TMP"' EXIT
FALHAS=0
mkdir -p "$TMP/bin"
# ai-memory de mentira: `workstreams` não lista nada; `run` registra a chamada e, enquanto o arquivo STUB_SEGURA
# existir, "continua rodando": o teste o apaga quando quiser, então a sobreposição entre lançadores é garantida
# e não esperada. O limite só impede um teste quebrado de travar para sempre.
cat >"$TMP/bin/ai-memory" <<'STUB'
#!/bin/sh
case "$1" in
  workstreams) echo "workstreams" >>"$CHAMADAS"; exit 0 ;;
  run)
    echo "run $*" >>"$CHAMADAS"
    if [ -n "${STUB_SEGURA:-}" ]; then n=0; while [ -e "$STUB_SEGURA" ] && [ "$n" -lt 600 ]; do sleep 0.05; n=$((n + 1)); done; fi
    exit "${STUB_STATUS:-0}" ;;
esac
STUB
chmod +x "$TMP/bin/ai-memory"
export PATH="$TMP/bin:$PATH" CHAMADAS="$TMP/chamadas" VKSPORT_PAPEIS="$TMP/papeis"
: >"$CHAMADAS"
verificar() { if printf '%s\n' "$3" | grep -Eq "$2"; then echo "ok   $1"; else echo "FALHA $1"; printf '%s\n' "$3" | sed 's/^/     /'; FALHAS=$((FALHAS + 1)); fi; }
# Aqui a saída dos scripts é sempre capturada, e sem terminal o iniciar.sh recusa. As sessões interativas rodam numa
# cópia em que o terminal está presente; a recusa é testada com o script real.
# Cada cópia é uma raiz de repositório: o iniciar.sh confere a proteção em .claude/ (testar-protecao.sh).
export CLAUDE_CONFIG_DIR="$TMP/usuario"
montar() {
  mkdir -p "$TMP/$1/scripts/agentes" "$TMP/$1/.claude"
  cp "$AQUI"/*.sh "$AQUI/validar-protecao.js" "$TMP/$1/scripts/agentes/"
  cp "$AQUI/../../.claude/settings.json" "$TMP/$1/.claude/"
}
montar terminal; TERMINAL="$TMP/terminal/scripts/agentes"
printf 'headless_liberado() { return 1; }\nterminal_presente() { return 0; }\n' >"$TERMINAL/headless.sh"
iniciar() { sh "$TERMINAL/iniciar.sh" "$@" 2>&1; }
. "$AQUI/barreira-teste.sh"

iniciar developer claude >/dev/null
verificar "papel livre: inicia e libera o lock ao terminar" "^0$" "$(ls "$TMP/papeis" | wc -l | tr -d ' ')"

# O dono (reviewer) fica "rodando" até o teste soltar: o segundo lançador chega com o lock garantidamente ocupado.
: >"$TMP/segura"
( STUB_SEGURA="$TMP/segura" iniciar reviewer codex >/dev/null ) &
esperar_ate '[ -s "$TMP/papeis/reviewer.lock/pid" ]'
SAIDA=$(iniciar reviewer claude; echo "codigo=$?")
verificar "mesmo papel já em execução: recusado com código 3" "codigo=3" "$SAIDA"
verificar "mesmo papel ocupado: mensagem clara" "ocupado por outra execução" "$SAIDA"
SAIDA=$(iniciar developer claude; echo "codigo=$?")
verificar "outro papel livre não é afetado" "codigo=0" "$SAIDA"
rm "$TMP/segura"; wait
verificar "depois que o dono termina o papel volta a ficar livre" "codigo=0" "$(iniciar reviewer claude; echo "codigo=$?")"

# Lock deixado por um dono que morreu (PID que não existe) é retomado; nunca por --force-unlock.
mkdir -p "$TMP/papeis/developer.lock"; echo 99999999 >"$TMP/papeis/developer.lock/pid"
SAIDA=$(iniciar developer codex; echo "codigo=$?")
verificar "lock de dono morto é retomado" "codigo=0" "$SAIDA"

# Lock de dono vivo (este processo) bloqueia.
mkdir -p "$TMP/papeis/reviewer.lock"; echo $$ >"$TMP/papeis/reviewer.lock/pid"
SAIDA=$(iniciar reviewer codex; echo "codigo=$?")
verificar "lock de dono vivo bloqueia" "codigo=3" "$SAIDA"
rm -r "$TMP/papeis/reviewer.lock"

# ---------- Corrida no lock (issues #41 e #43). A barreira segura um lançador no ponto exato da janela e o teste
# roda o outro nesse instante; o dono vencedor fica "rodando" (STUB_SEGURA) até o teste soltar. Nada depende de
# quanto tempo as coisas demoram, só de condições que o teste espera existirem (esperar_ate, com limite).
rodar_preso() { ( PATH="$BARREIRA_BIN:$PATH"; sh "$TERMINAL/iniciar.sh" "$@" >"$TMP/saida-preso" 2>&1; echo "codigo=$?" >>"$TMP/saida-preso" ) & }
chegou() { esperar_barreira && echo sim || echo nao; }
execucoes() { grep -c '^run' "$CHAMADAS"; }
preso_terminou() { esperar_ate 'grep -q codigo "$TMP/saida-preso"'; }
# Lê o lock do papel $2; se a identidade for não vazia e diferente de $1 (quem venceu já gravou a sua), guarda em
# DONO_NOVO, numa leitura só. Leitura que falha ou vem vazia não conta como "novo dono": entre o [ -s ] e o cat
# o vencedor pode mover o lock morto (foi o erro do teste antigo, que então seguia com o valor vazio).
dono_novo() {
  lido=$(cat "$TMP/papeis/$2.lock/pid" 2>/dev/null) || return 1
  [ -n "$lido" ] && [ "$lido" != "$1" ] && DONO_NOVO=$lido
}

# Dono ativo durante a inicialização do lock: A para no meio de obter o lock (depois do mkdir no código antigo,
# antes de publicar no novo); B começa nesse instante e segura o papel até A ser solto e recusar.
rm -r "$TMP/papeis" "$TMP/barreiras" 2>/dev/null; : >"$CHAMADAS"; : >"$TMP/segura"
armar_barreira "$TMP/barreiras" mv mkdir '*/developer.lock'
rodar_preso developer claude
verificar "janela do lock: o lançador chegou ao ponto da barreira" "^sim$" "$(chegou)"
( STUB_SEGURA="$TMP/segura" iniciar developer codex >/dev/null ) &
esperar_ate '[ -s "$TMP/papeis/developer.lock/pid" ]'
soltar_barreira; preso_terminou
verificar "janela do lock: o lançador parado recusa com código 3" "codigo=3" "$(cat "$TMP/saida-preso")"
rm "$TMP/segura"; wait
verificar "janela do lock: dois lançadores do mesmo papel iniciam uma execução só" "^1$" "$(execucoes)"
verificar "janela do lock: não sobra lock nem temporário" "^0$" "$(ls -A "$TMP/papeis" | wc -l | tr -d ' ')"

# Lock sem PID (resto de versão antiga ou de falha): dono desconhecido, nunca tratado como morto.
rm -r "$TMP/papeis"; mkdir -p "$TMP/papeis/developer.lock"; : >"$CHAMADAS"
verificar "lock sem PID: não é retomado" "codigo=3" "$(iniciar developer claude; echo "codigo=$?")"
verificar "lock sem PID: ninguém é iniciado" "^0$" "$(execucoes)"
verificar "lock sem PID: o lock continua" "^1$" "$(ls -d "$TMP/papeis/developer.lock" | wc -l | tr -d ' ')"

# Processo interrompido antes de publicar: a sobra privada não é lock e não bloqueia o papel.
rm -r "$TMP/papeis"; mkdir -p "$TMP/papeis/.novo-developer-abandonado"; echo "99999999 1" >"$TMP/papeis/.novo-developer-abandonado/pid"
verificar "interrompido antes de publicar: o papel inicia" "codigo=0" "$(iniciar developer claude; echo "codigo=$?")"

# Lock de dono morto recolhido por um único mv: a identidade dele vai para o registro .recolhido-*.
rm -r "$TMP/papeis"; mkdir -p "$TMP/papeis/developer.lock"; echo 99999999 >"$TMP/papeis/developer.lock/pid"; : >"$CHAMADAS"
verificar "lock de dono morto: é recolhido e o papel inicia" "codigo=0" "$(iniciar developer claude; echo "codigo=$?")"
verificar "lock de dono morto: o registro guarda o PID do dono morto" "^99999999$" "$(cat "$TMP"/papeis/.recolhido-developer-*/pid)"

# O recuperador morreu logo depois do mv (o lock já saiu do lugar, só o registro ficou): o papel não fica preso.
rm -r "$TMP/papeis"; mkdir -p "$TMP/papeis/.recolhido-developer-99999999"; echo 99999999 >"$TMP/papeis/.recolhido-developer-99999999/pid"
verificar "recuperador que morreu depois do mv: o papel inicia, não fica preso" "codigo=0" "$(iniciar developer claude; echo "codigo=$?")"

# Lock de dono morto que não consegue ser recolhido (o destino da identidade já existe): para com uma mensagem
# que diz o que fazer, sem fingir que "outro recolheu".
rm -r "$TMP/papeis"; mkdir -p "$TMP/papeis/developer.lock" "$TMP/papeis/.recolhido-developer-99999999"
echo 99999999 >"$TMP/papeis/developer.lock/pid"; echo 99999999 >"$TMP/papeis/.recolhido-developer-99999999/pid"
SAIDA=$(iniciar developer claude; echo "codigo=$?")
verificar "recolhimento impossível: a mensagem diz que não consegui e o que apagar" "não consegui recolher o lock.*apague-o" "$SAIDA"
verificar "recolhimento impossível: recusa com código 3 (fail closed)" "codigo=3" "$SAIDA"

# Cinco lançadores recuperam ao mesmo tempo o lock de um dono morto. O vencedor fica "rodando" até os outros
# quatro terem recuado: só um inicia, sem travar.
rm -r "$TMP/papeis"; mkdir -p "$TMP/papeis/developer.lock"; echo 99999999 >"$TMP/papeis/developer.lock/pid"; : >"$CHAMADAS"; : >"$TMP/segura"
for n in 1 2 3 4 5; do ( STUB_SEGURA="$TMP/segura" iniciar developer claude >"$TMP/lanc-$n" 2>&1 ) & done
verificar "recuperação concorrente de lock morto: os outros quatro recuam" "^sim$" \
  "$(esperar_ate 'test "$(cat "$TMP"/lanc-* | grep -c "ocupado por outra execução")" -ge 4' && echo sim || echo nao)"
rm "$TMP/segura"; wait
verificar "recuperação concorrente de lock morto: uma execução só" "^1$" "$(execucoes)"
verificar "recuperação concorrente de lock morto: o lock é liberado ao fim" "^0$" "$(ls "$TMP/papeis" | wc -l | tr -d ' ')"

# Recuperador atrasado (parado antes do mv, com a leitura antiga) não pode mover o lock novo do vencedor. O
# vencedor continua "rodando" até as verificações terminarem.
rm -r "$TMP/papeis" "$TMP/barreiras"; mkdir -p "$TMP/papeis/developer.lock"; echo 99999999 >"$TMP/papeis/developer.lock/pid"; : >"$CHAMADAS"; : >"$TMP/segura"
armar_barreira "$TMP/barreiras" mv '' '*/.recolhido-developer-*'
rodar_preso developer claude
verificar "recuperação atrasada: o lançador chegou à barreira" "^sim$" "$(chegou)"
( STUB_SEGURA="$TMP/segura" iniciar developer codex >/dev/null ) &
DONO_NOVO=; esperar_ate 'dono_novo 99999999 developer'
verificar "recuperação atrasada: o vencedor publicou o lock dele" "^sim$" "$([ -n "$DONO_NOVO" ] && echo sim || echo nao)"
soltar_barreira; preso_terminou
verificar "recuperação atrasada: o atrasado recusa com código 3" "codigo=3" "$(cat "$TMP/saida-preso")"
verificar "recuperação atrasada: o lock do vencedor continua com a identidade dele (esperada: $DONO_NOVO)" "^$DONO_NOVO$" "$(cat "$TMP/papeis/developer.lock/pid" 2>/dev/null)"
rm "$TMP/segura"; wait
verificar "recuperação atrasada: uma execução só" "^1$" "$(execucoes)"

# Sem o mv -T do GNU (por exemplo no macOS) o lançador para antes de mexer em qualquer lock, dizendo por quê.
rm -r "$TMP/papeis"; : >"$CHAMADAS"
mkdir -p "$TMP/semmvt"; printf '#!/bin/sh\nfor a in "$@"; do [ "$a" = "-T" ] && { echo "mv: opção inválida -- T" >&2; exit 64; }; done\nexec "$REAL_MV" "$@"\n' >"$TMP/semmvt/mv"; chmod +x "$TMP/semmvt/mv"
SAIDA=$(PATH="$TMP/semmvt:$PATH" iniciar developer claude; echo "codigo=$?")
verificar "sem mv -T: a mensagem diz que falta o mv -T do GNU" "não tem o mv -T do GNU coreutils" "$SAIDA"
verificar "sem mv -T: sai com 127 (comando indisponível)" "codigo=127" "$SAIDA"
verificar "sem mv -T: ninguém é iniciado" "^0$" "$(execucoes)"
verificar "sem mv -T: nenhum lock nem sobra é criado" "^0$" "$(ls -A "$TMP/papeis" | wc -l | tr -d ' ')"

verificar "recusa de despacho dentro de despacho" "codigo=4" "$(VKSPORT_DESPACHO=1 iniciar reviewer claude; echo "codigo=$?")"
verificar "argumento inválido" "codigo=2" "$(iniciar admin claude 2>&1; echo "codigo=$?")"
verificar "o ai-memory nunca recebe --force-unlock" "^0$" "$(grep -c -- '--force-unlock' "$CHAMADAS")"

# ---------- Execução headless suspensa: recusa com código 7 antes de qualquer lock, lease, gh ou worktree.
printf '#!/bin/sh\necho "$*" >>"%s"\n' "$TMP/gh-chamadas" >"$TMP/gh-registra.sh"; chmod +x "$TMP/gh-registra.sh"
recusa() { (VKSPORT_PAPEIS="$TMP/papeis-suspenso" VKSPORT_GH="$TMP/gh-registra.sh" sh "${SCRIPTS:-$AQUI}/iniciar.sh" "$@" 2>&1; echo "codigo=$?"); }
for papel in developer reviewer; do
  for fornecedor in claude codex; do
    : >"$CHAMADAS"; : >"$TMP/gh-chamadas"
    SAIDA=$(recusa "$papel" "$fornecedor" --headless 7)
    verificar "headless $papel/$fornecedor: sai com código 7" "codigo=7" "$SAIDA"
    verificar "headless $papel/$fornecedor: diz que está suspensa" "execução headless está suspensa" "$SAIDA"
    verificar "headless $papel/$fornecedor: não toca no ai-memory (nem lease nem sessão)" "^0$" "$(wc -l <"$CHAMADAS" | tr -d ' ')"
    verificar "headless $papel/$fornecedor: não chama o gh" "^0$" "$(wc -l <"$TMP/gh-chamadas" | tr -d ' ')"
    verificar "headless $papel/$fornecedor: nem cria a pasta de locks" "^nao$" "$([ -e "$TMP/papeis-suspenso" ] && echo sim || echo nao)"
  done
done
verificar "headless sem número de PR: recusado do mesmo jeito" "codigo=7" "$(recusa developer claude --headless)"
mkdir -p "$TMP/papeis-suspenso/reviewer.lock"; echo $$ >"$TMP/papeis-suspenso/reviewer.lock/pid"
verificar "headless com o papel ocupado: a recusa vem antes do lock (7, não 3)" "codigo=7" "$(recusa reviewer claude --headless 7)"
rm -r "$TMP/papeis-suspenso"
for papel in developer reviewer; do
  for fornecedor in claude codex; do
    : >"$CHAMADAS"
    verificar "interativo $papel/$fornecedor continua permitido" "codigo=0" "$(iniciar "$papel" "$fornecedor"; echo "codigo=$?")"
    verificar "interativo $papel/$fornecedor: a CLI é iniciada sob o lease" "^run run --require-server .* $fornecedor " "$(cat "$CHAMADAS")"
  done
done

# Sem --headless e sem terminal na saída (capturada, em pipe ou redirecionada): recusado do mesmo jeito.
for papel in developer reviewer; do
  for fornecedor in claude codex; do
    : >"$CHAMADAS"
    SAIDA=$(recusa "$papel" "$fornecedor")
    verificar "sem terminal $papel/$fornecedor: sai com código 7" "codigo=7" "$SAIDA"
    verificar "sem terminal $papel/$fornecedor: não toca no ai-memory" "^0$" "$(wc -l <"$CHAMADAS" | tr -d ' ')"
    verificar "sem terminal $papel/$fornecedor: nem cria a pasta de locks" "^nao$" "$([ -e "$TMP/papeis-suspenso" ] && echo sim || echo nao)"
  done
done
: >"$CHAMADAS"; codigo=0; sh "$AQUI/iniciar.sh" developer claude >"$TMP/redirecionada" 2>&1 || codigo=$?
verificar "saída redirecionada para arquivo: recusado" "^7 0$" "$codigo $(wc -l <"$CHAMADAS" | tr -d ' ')"

# Fail-closed: sem as funções, ou sem o arquivo, nada é iniciado.
montar copia; COPIA="$TMP/copia/scripts/agentes"
: >"$COPIA/headless.sh"; : >"$CHAMADAS"
verificar "headless.sh sem as funções: o headless é recusado" "codigo=7" "$(SCRIPTS="$COPIA" recusa developer claude --headless 7)"
verificar "headless.sh sem as funções: o interativo também" "codigo=7" "$(SCRIPTS="$COPIA" recusa developer claude)"
rm "$COPIA/headless.sh"
verificar "sem o headless.sh: o headless falha" "codigo=[1-9]" "$(SCRIPTS="$COPIA" recusa developer claude --headless 7)"
verificar "sem o headless.sh: o interativo falha" "codigo=[1-9]" "$(SCRIPTS="$COPIA" recusa developer claude)"
verificar "sem as funções ou o arquivo: nada é iniciado" "^0$" "$(wc -l <"$CHAMADAS" | tr -d ' ')"

# Worktree do developer headless: nunca reseta uma branch local com trabalho não enviado.
git init -q --bare "$TMP/origem.git"
git clone -q "$TMP/origem.git" "$TMP/repo" 2>/dev/null
git -C "$TMP/repo" config user.email t@t; git -C "$TMP/repo" config user.name t
echo base >"$TMP/repo/a.txt"; git -C "$TMP/repo" add a.txt; git -C "$TMP/repo" commit -q -m base
git -C "$TMP/repo" branch -M main; git -C "$TMP/repo" push -q origin main 2>/dev/null
git -C "$TMP/repo" checkout -q -b feat; echo um >"$TMP/repo/b.txt"; git -C "$TMP/repo" add b.txt; git -C "$TMP/repo" commit -q -m um
git -C "$TMP/repo" push -q origin feat 2>/dev/null; git -C "$TMP/repo" checkout -q main; git -C "$TMP/repo" branch -D feat -q
printf '#!/bin/sh\necho feat\n' >"$TMP/gh.sh"; printf '#!/bin/sh\nprintf "VEZ\\tdeveloper\\tCHANGES_REQUESTED\\t5\\te1\\taaaa\\t1\\n"\n' >"$TMP/evento.sh"
chmod +x "$TMP/gh.sh"  # o iniciar.sh executa o gh diretamente; em Linux o bit de execução é obrigatório
export VKSPORT_GH="$TMP/gh.sh" VKSPORT_EVENTO="$TMP/evento.sh"
for fornecedor in claude codex; do (cd "$TMP/repo" && sh "$AQUI/iniciar.sh" developer "$fornecedor" --headless 7 >/dev/null 2>&1); done
verificar "headless suspenso: nenhum worktree é criado" "^nao$" "$([ -e "$TMP/repo-worktrees" ] && echo sim || echo nao)"
# O código de worktree continua no repositório para ser religado: é exercitado numa cópia com a suspensão retirada.
montar liberado; printf 'headless_liberado() { return 0; }\n' >"$TMP/liberado/scripts/agentes/headless.sh"
headless() { (cd "$TMP/repo" && sh "$TMP/liberado/scripts/agentes/iniciar.sh" developer claude --headless 7 2>&1; echo "codigo=$?"); }
SAIDA=$(headless)
verificar "worktree criado na branch do PR quando não há branch local" "codigo=0" "$SAIDA"
verificar "o headless liberado também recebe a proteção" " --settings [^ ]*/\.claude/settings\.json " "$(cat "$CHAMADAS")"
verificar "o worktree está na branch do PR" "^feat$" "$(git -C "$TMP/repo-worktrees/pr7" branch --show-current)"
# a origem avança; o worktree existente é atualizado só por fast-forward
git clone -q "$TMP/origem.git" "$TMP/outro" 2>/dev/null; git -C "$TMP/outro" config user.email t@t; git -C "$TMP/outro" config user.name t
git -C "$TMP/outro" checkout -q feat; echo dois >"$TMP/outro/c.txt"; git -C "$TMP/outro" add c.txt; git -C "$TMP/outro" commit -q -m dois; git -C "$TMP/outro" push -q origin feat 2>/dev/null
SAIDA=$(headless)
verificar "worktree existente avança em fast-forward" "^dois$" "$(git -C "$TMP/repo-worktrees/pr7" log -1 --format=%s)"
# trabalho local não enviado na branch local: recusa e não perde nada
git -C "$TMP/repo" worktree remove --force "$TMP/repo-worktrees/pr7"
git -C "$TMP/repo" fetch -q origin feat; git -C "$TMP/repo" branch -q feat origin/feat
git -C "$TMP/repo" checkout -q feat; echo local >"$TMP/repo/d.txt"; git -C "$TMP/repo" add d.txt; git -C "$TMP/repo" commit -q -m "so local"; git -C "$TMP/repo" checkout -q main
ANTES=$(git -C "$TMP/repo" rev-parse feat)
SAIDA=$(headless)
verificar "branch local com commit não enviado: recusado com código 6" "codigo=6" "$SAIDA"
verificar "branch local com commit não enviado: mensagem clara" "difere de origin/feat" "$SAIDA"
verificar "o commit local continua na branch (nada foi resetado)" "^$ANTES$" "$(git -C "$TMP/repo" rev-parse feat)"

echo
[ "$FALHAS" -eq 0 ] && echo "todos os cenários de exclusão passaram" || { echo "$FALHAS cenário(s) falharam"; exit 1; }
