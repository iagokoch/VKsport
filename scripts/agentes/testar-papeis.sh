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
