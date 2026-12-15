#!/bin/sh
# Simulação local do despachar.sh com evento.sh e iniciar.sh trocados por stubs: sem GitHub, sem agente.
# Uso: sh scripts/agentes/testar-despacho.sh
set -u
AQUI=$(cd "$(dirname "$0")" && pwd)
TMP=$(mktemp -d)
trap 'rm -r "$TMP"' EXIT
TAB=$(printf '\t')
FALHAS=0

# Stub de evento.sh: devolve a vez gravada em $TMP/vez (papel, tipo, comentario, id, sha, fresco).
cat >"$TMP/evento.sh" <<'STUB'
#!/bin/sh
printf 'FLUXO\tx\n'
printf 'VEZ\t%s\n' "$(cat "$VEZ_ARQUIVO")"
STUB
# Stub de iniciar.sh: registra a chamada; STUB_STATUS é o código de saída; STUB_RESPONDE=1 faz o papel emitir resposta.
cat >"$TMP/iniciar.sh" <<'STUB'
#!/bin/sh
echo "$1 $2 $3 $4" >>"$CHAMADAS"
[ -z "${STUB_ESPERA:-}" ] || sleep "$STUB_ESPERA"
if [ "${STUB_RESPONDE:-}" = 1 ]; then
  printf 'humano\tAPPROVED\t9\tresposta%s\taaaa\t1\n' "$(wc -l <"$CHAMADAS")" >"$VEZ_ARQUIVO"
fi
exit "${STUB_STATUS:-0}"
STUB
export VKSPORT_EVENTO="$TMP/evento.sh" VKSPORT_INICIAR="$TMP/iniciar.sh" VKSPORT_MARCAS="$TMP/marcas"
export VKSPORT_SEM_AVISO=1 VKSPORT_IGNORAR_SESSOES_ABERTAS=1 VKSPORT_FORNECEDOR_REVIEWER=codex VKSPORT_FORNECEDOR_DEVELOPER=claude
export VEZ_ARQUIVO="$TMP/vez" CHAMADAS="$TMP/chamadas"

reiniciar() { rm -r "$TMP/marcas" 2>/dev/null; : >"$TMP/chamadas"; unset STUB_STATUS STUB_RESPONDE STUB_ESPERA; }
vez() { printf '%s\t%s\t5\t%s\taaaa\t%s\n' "$1" "$2" "$3" "$4" >"$VEZ_ARQUIVO"; }
chamadas() { wc -l <"$TMP/chamadas" | tr -d ' '; }
rodar() { sh "$AQUI/despachar.sh" "$@" 2>&1; }
verificar() { # nome  esperado_em_texto  obtido
  if printf '%s\n' "$3" | grep -Eq "$2"; then echo "ok   $1"; else echo "FALHA $1"; printf '%s\n' "$3" | sed 's/^/     /'; FALHAS=$((FALHAS + 1)); fi
}

reiniciar; vez nenhum NENHUM nenhum 0
verificar "sem eventos: nada a despachar" "nada a despachar" "$(rodar 7)"
verificar "sem eventos: ninguém é iniciado" "^0$" "$(chamadas)"

reiniciar; vez humano BLOCKED e1 1
verificar "BLOCKED: a vez é de um humano" "vez é de um humano" "$(rodar 7)"

reiniciar; vez reviewer READY_FOR_REVIEW e2 0
verificar "evento obsoleto espera evento novo" "obsoleto" "$(rodar 7)"
verificar "evento obsoleto não inicia ninguém" "^0$" "$(chamadas)"

reiniciar; vez reviewer READY_FOR_REVIEW e3 1
verificar "--status mostra o que faria e não inicia" "despacharia reviewer \(codex\)" "$(rodar --status 7)"
verificar "--status não inicia ninguém" "^0$" "$(chamadas)"

reiniciar; vez reviewer READY_FOR_REVIEW e4 1; STUB_RESPONDE=1; export STUB_RESPONDE
SAIDA=$(rodar 7)
verificar "caminho feliz: inicia o reviewer no fornecedor do papel" "reviewer codex --headless 7" "$(cat "$TMP/chamadas")"
verificar "caminho feliz: termina quando a vez passa a um humano" "vez é de um humano" "$SAIDA"
verificar "caminho feliz: marca como executado" "executado" "$(cat "$TMP/marcas/pr7-e4/resultado")"
unset STUB_RESPONDE
vez reviewer READY_FOR_REVIEW e4 1
verificar "evento já despachado não roda de novo" "já despachado" "$(rodar 7)"
verificar "evento já despachado: continua com 1 chamada" "^1$" "$(chamadas)"

reiniciar; vez developer CHANGES_REQUESTED e5 1; STUB_STATUS=3; export STUB_STATUS
verificar "papel ocupado (lease): evento fica pendente" "ocupado \(lease\)" "$(rodar 7)"
verificar "papel ocupado: a marca é desfeita" "^0$" "$(find "$TMP/marcas" -name 'pr7-*' | wc -l | tr -d ' ')"
STUB_STATUS=0; rodar 7 >/dev/null
verificar "papel ocupado: quando libera, tenta de novo (2 chamadas)" "^2$" "$(chamadas)"

reiniciar; vez reviewer READY_FOR_REVIEW e6 1; STUB_STATUS=1; export STUB_STATUS
verificar "falha 1: desfaz a marca e conta" "falha 1 de 2" "$(rodar 7)"
verificar "falha 2: atinge o teto e chama o Iago" "teto de falhas atingido" "$(rodar 7)"
verificar "depois do teto não inicia mais (2 chamadas)" "^2$" "$(chamadas)"
verificar "depois do teto responde que precisa do Iago" "já falhou 2 vezes" "$(rodar 7)"
verificar "depois do teto continua com 2 chamadas" "^2$" "$(chamadas)"

reiniciar; vez reviewer READY_FOR_REVIEW e7 1
verificar "terminou sem evento de resposta conta como falha" "sem emitir evento de resposta" "$(rodar 7)"

reiniciar; vez reviewer READY_FOR_REVIEW e8 1
mkdir -p "$TMP/marcas"; for n in 1 2 3 4 5 6; do mkdir "$TMP/marcas/pr7-antigo$n"; done
verificar "teto de despachos por PR" "limite de 6 despachos" "$(rodar 7)"
verificar "teto de despachos: ninguém é iniciado" "^0$" "$(chamadas)"

reiniciar; vez reviewer READY_FOR_REVIEW e9 1; STUB_ESPERA=2; export STUB_ESPERA
rodar 7 >/dev/null 2>&1 & rodar 7 >/dev/null 2>&1 & wait
verificar "corrida: dois despachos simultâneos iniciam o papel uma vez só" "^1$" "$(chamadas)"
unset STUB_ESPERA

reiniciar; vez reviewer READY_FOR_REVIEW e10 1
mkdir -p "$TMP/bin"; printf '#!/bin/sh\necho "[ { \\"name\\": \\"reviewer\\", \\"status\\": \\"idle\\" } ]"\n' >"$TMP/bin/claude"; chmod +x "$TMP/bin/claude"
SAIDA=$(PATH="$TMP/bin:$PATH" VKSPORT_IGNORAR_SESSOES_ABERTAS= rodar 7)
verificar "sessão aberta com o nome do papel: evento fica pendente" "tem sessão aberta" "$SAIDA"
verificar "sessão aberta: ninguém é iniciado" "^0$" "$(chamadas)"

reiniciar; vez reviewer READY_FOR_REVIEW e11 1
verificar "recursão: despacho dentro de despacho é recusado" "recusado" "$(VKSPORT_DESPACHO=1 rodar 7)"

reiniciar; vez reviewer READY_FOR_REVIEW e12 1
mkdir -p "$TMP/marcas/pr7-e12"; echo 99999999 >"$TMP/marcas/pr7-e12/pid"
SAIDA=$(rodar 7)
verificar "marca de despacho que morreu no meio conta como falha" "despacho anterior morreu" "$SAIDA"
verificar "marca velha: o evento é retentado" "^1$" "$(chamadas)"

echo
[ "$FALHAS" -eq 0 ] && echo "todos os cenários de despacho passaram" || { echo "$FALHAS cenário(s) falharam"; exit 1; }
