#!/bin/sh
# Simulação local da exclusão mútua do iniciar.sh, com um ai-memory de mentira: sem agente, sem rede.
# Uso: sh scripts/agentes/testar-papeis.sh
set -u
AQUI=$(cd "$(dirname "$0")" && pwd)
TMP=$(mktemp -d)
trap 'rm -r "$TMP"' EXIT
FALHAS=0
mkdir -p "$TMP/bin"
# ai-memory de mentira: `workstreams` não lista nada; `run` demora STUB_ESPERA segundos e registra a chamada.
cat >"$TMP/bin/ai-memory" <<'STUB'
#!/bin/sh
case "$1" in
  workstreams) exit 0 ;;
  run) echo "run $*" >>"$CHAMADAS"; sleep "${STUB_ESPERA:-0}"; exit "${STUB_STATUS:-0}" ;;
esac
STUB
chmod +x "$TMP/bin/ai-memory"
export PATH="$TMP/bin:$PATH" CHAMADAS="$TMP/chamadas" VKSPORT_PAPEIS="$TMP/papeis"
: >"$CHAMADAS"
verificar() { if printf '%s\n' "$3" | grep -Eq "$2"; then echo "ok   $1"; else echo "FALHA $1"; printf '%s\n' "$3" | sed 's/^/     /'; FALHAS=$((FALHAS + 1)); fi; }
iniciar() { sh "$AQUI/iniciar.sh" "$@" 2>&1; }

STUB_ESPERA=0 iniciar developer claude >/dev/null
verificar "papel livre: inicia e libera o lock ao terminar" "^0$" "$(ls "$TMP/papeis" | wc -l | tr -d ' ')"

STUB_ESPERA=3 iniciar reviewer codex >/dev/null &
sleep 1
SAIDA=$(iniciar reviewer claude; echo "codigo=$?")
verificar "mesmo papel já em execução: recusado com código 3" "codigo=3" "$SAIDA"
verificar "mesmo papel ocupado: mensagem clara" "ocupado por outra execução" "$SAIDA"
SAIDA=$(STUB_ESPERA=0 iniciar developer claude; echo "codigo=$?")
verificar "outro papel livre não é afetado" "codigo=0" "$SAIDA"
wait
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

# ---------- Corrida no lock (issue #41). A barreira segura um lançador no ponto exato da janela e o teste roda o
# outro nesse instante, sem depender de timing. Os dois primeiros cenários falham no código antigo
# (mkdir e depois pid; lock sem PID tratado como de dono morto).
. "$AQUI/barreira-teste.sh"
rodar_preso() { ( PATH="$BARREIRA_BIN:$PATH"; sh "$AQUI/iniciar.sh" "$@" >"$TMP/saida-preso" 2>&1; echo "codigo=$?" >>"$TMP/saida-preso" ) & }
chegou() { esperar_barreira && echo sim || echo nao; }
execucoes() { grep -c '^run' "$CHAMADAS"; }
# Espera (até 10 s) o lock do papel ter um PID diferente de $1 (o de outro dono já gravou o seu).
esperar_dono_novo() { n=0; while [ "$(cat "$TMP/papeis/$2.lock/pid" 2>/dev/null)" = "$1" ] || [ ! -s "$TMP/papeis/$2.lock/pid" ]; do
    n=$((n + 1)); [ "$n" -lt 200 ] || return 1; sleep 0.05; done; }

# Dono ativo durante a inicialização do lock: A para no meio de obter o lock (depois do mkdir no código antigo,
# antes de publicar no novo); B começa nesse instante e segura o papel enquanto A é solto.
rm -r "$TMP/papeis" "$TMP/barreiras" 2>/dev/null; : >"$CHAMADAS"
armar_barreira "$TMP/barreiras" mv mkdir '*/developer.lock'
STUB_ESPERA=0 rodar_preso developer claude
verificar "janela do lock: o lançador chegou ao ponto da barreira" "^sim$" "$(chegou)"
STUB_ESPERA=3 iniciar developer codex >/dev/null &
esperar_dono_novo "" developer
soltar_barreira; wait
verificar "janela do lock: dois lançadores do mesmo papel iniciam uma execução só" "^1$" "$(execucoes)"
verificar "janela do lock: o lançador parado recusa com código 3" "codigo=3" "$(cat "$TMP/saida-preso")"
verificar "janela do lock: não sobra lock nem temporário" "^0$" "$(ls -A "$TMP/papeis" | wc -l | tr -d ' ')"

# Lock sem PID (resto de versão antiga ou de falha): dono desconhecido, nunca tratado como morto.
rm -r "$TMP/papeis"; mkdir -p "$TMP/papeis/developer.lock"; : >"$CHAMADAS"
verificar "lock sem PID: não é retomado" "codigo=3" "$(iniciar developer claude; echo "codigo=$?")"
verificar "lock sem PID: ninguém é iniciado" "^0$" "$(execucoes)"
verificar "lock sem PID: o lock continua" "^1$" "$(ls -d "$TMP/papeis/developer.lock" | wc -l | tr -d ' ')"

# Processo interrompido antes de publicar: a sobra privada não é lock e não bloqueia o papel.
rm -r "$TMP/papeis"; mkdir -p "$TMP/papeis/.novo-developer-abandonado"; echo "99999999 1" >"$TMP/papeis/.novo-developer-abandonado/pid"
verificar "interrompido antes de publicar: o papel inicia" "codigo=0" "$(iniciar developer claude; echo "codigo=$?")"

# Cinco lançadores recuperam ao mesmo tempo o lock de um dono morto: só um inicia, sem travar.
rm -r "$TMP/papeis"; mkdir -p "$TMP/papeis/developer.lock"; echo 99999999 >"$TMP/papeis/developer.lock/pid"; : >"$CHAMADAS"
for n in 1 2 3 4 5; do STUB_ESPERA=1 iniciar developer claude >/dev/null & done; wait
verificar "recuperação concorrente de lock morto: uma execução só" "^1$" "$(execucoes)"
verificar "recuperação concorrente de lock morto: o lock é liberado ao fim" "^0$" "$(ls "$TMP/papeis" | wc -l | tr -d ' ')"

# Recuperador atrasado (parado antes de recolher, com a leitura antiga) não pode apagar o lock novo do vencedor.
rm -r "$TMP/papeis" "$TMP/barreiras"; mkdir -p "$TMP/papeis/developer.lock"; echo 99999999 >"$TMP/papeis/developer.lock/pid"; : >"$CHAMADAS"
armar_barreira "$TMP/barreiras" mkdir '' '*/.recolhido-developer-*'
STUB_ESPERA=0 rodar_preso developer claude
verificar "recuperação atrasada: o lançador chegou à barreira" "^sim$" "$(chegou)"
STUB_ESPERA=3 iniciar developer codex >/dev/null &
esperar_dono_novo 99999999 developer
DONO_NOVO=$(cat "$TMP/papeis/developer.lock/pid")
soltar_barreira
n=0; while ! grep -q codigo "$TMP/saida-preso" && [ "$n" -lt 200 ]; do sleep 0.05; n=$((n + 1)); done
verificar "recuperação atrasada: o atrasado recusa com código 3" "codigo=3" "$(cat "$TMP/saida-preso")"
verificar "recuperação atrasada: o lock do vencedor continua com o PID dele" "^$DONO_NOVO$" "$(cat "$TMP/papeis/developer.lock/pid" 2>/dev/null)"
wait
verificar "recuperação atrasada: uma execução só" "^1$" "$(execucoes)"

verificar "recusa de despacho dentro de despacho" "codigo=4" "$(VKSPORT_DESPACHO=1 iniciar reviewer claude; echo "codigo=$?")"
verificar "argumento inválido" "codigo=2" "$(iniciar admin claude 2>&1; echo "codigo=$?")"
verificar "o ai-memory nunca recebe --force-unlock" "^0$" "$(grep -c -- '--force-unlock' "$CHAMADAS")"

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
headless() { (cd "$TMP/repo" && sh "$AQUI/iniciar.sh" developer claude --headless 7 2>&1; echo "codigo=$?"); }
SAIDA=$(headless)
verificar "worktree criado na branch do PR quando não há branch local" "codigo=0" "$SAIDA"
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
