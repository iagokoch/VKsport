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

echo
[ "$FALHAS" -eq 0 ] && echo "todos os cenários de exclusão passaram" || { echo "$FALHAS cenário(s) falharam"; exit 1; }
