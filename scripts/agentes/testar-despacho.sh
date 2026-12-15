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

reiniciar; vez reviewer READY_FOR_REVIEW e9 1; STUB_ESPERA=1; export STUB_ESPERA
for n in 1 2 3 4 5 6; do rodar 7 >/dev/null 2>&1 & done; wait
verificar "corrida: seis despachos simultâneos do mesmo evento iniciam o papel uma vez só" "^1$" "$(chamadas)"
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

# ---------- Corrida na marca (issue #41). A barreira segura um despacho no ponto exato da janela e o teste roda o
# outro nesse instante, então estes cenários não dependem de timing. Os de janela e de recuperação falham no
# código antigo (mkdir e depois pid; rm -r sem eleição do recuperador).
. "$AQUI/barreira-teste.sh"
rodar_preso() { ( PATH="$BARREIRA_BIN:$PATH"; sh "$AQUI/despachar.sh" "$@" >"$TMP/saida-preso" 2>&1 ) & }
preparar() { rm -r "$TMP/barreiras" 2>/dev/null; armar_barreira "$TMP/barreiras" "$1" "$2" "$3"; }
chegou() { esperar_barreira && echo sim || echo nao; }
sobras() { ls -A "$TMP/marcas" | grep -c "^$1"; }

# Dono ativo durante a inicialização da marca: A para no meio de obter a marca (depois do mkdir no código
# antigo, antes de publicar no novo) e B roda nesse instante.
reiniciar; vez reviewer READY_FOR_REVIEW e13 1; STUB_RESPONDE=1; export STUB_RESPONDE
preparar mv mkdir '*/pr7-e13'
rodar_preso 7
verificar "janela: o despacho chegou ao ponto da barreira" "^sim$" "$(chegou)"
rodar 7 >/dev/null
soltar_barreira; wait
verificar "janela: dois despachos do mesmo evento iniciam o papel uma vez só" "^1$" "$(chamadas)"
verificar "janela: o despacho parado recua sem apagar a marca do outro" "já pegou o evento" "$(cat "$TMP/saida-preso")"
verificar "janela: a marca do despacho ativo termina executada" "executado" "$(cat "$TMP/marcas/pr7-e13/resultado" 2>/dev/null)"
verificar "janela: não sobra marca temporária" "^0$" "$(sobras '\.novo')"

# Marca sem PID (resto de uma versão antiga ou de falha): dono desconhecido, nunca tratado como morto.
reiniciar; vez reviewer READY_FOR_REVIEW e14 1
mkdir -p "$TMP/marcas/pr7-e14"
verificar "marca sem PID: o dono é desconhecido, não morto" "não tem o PID de um dono" "$(rodar 7)"
verificar "marca sem PID: ninguém é iniciado" "^0$" "$(chamadas)"
verificar "marca sem PID: a marca continua lá" "^1$" "$(ls -d "$TMP/marcas/pr7-e14" | wc -l | tr -d ' ')"
verificar "marca sem PID: nenhuma falha é contada" "^0$" "$(sobras falhas-)"

# Processo interrompido antes de publicar: a sobra privada não é uma marca e não bloqueia o evento.
reiniciar; vez reviewer READY_FOR_REVIEW e15 1; STUB_RESPONDE=1; export STUB_RESPONDE
mkdir -p "$TMP/marcas/.novo-abandonado"; echo "99999999 1" >"$TMP/marcas/.novo-abandonado/pid"
rodar 7 >/dev/null
verificar "interrompido antes de publicar: o evento é despachado" "^1$" "$(chamadas)"

# Marca abandonada (dono morto, já publicada): recuperada por um só despacho, que conta a falha uma vez.
reiniciar; vez reviewer READY_FOR_REVIEW e16 1; STUB_RESPONDE=1; export STUB_RESPONDE
mkdir -p "$TMP/marcas/pr7-e16"; echo 99999999 >"$TMP/marcas/pr7-e16/pid"; echo T >"$TMP/marcas/pr7-e16/quando"
rodar 7 >/dev/null
verificar "marca abandonada: recuperada e o evento é despachado" "^1$" "$(chamadas)"
verificar "marca abandonada: a falha do dono morto é contada uma vez" "^1$" "$(cat "$TMP/marcas/falhas-pr7-e16")"
verificar "marca abandonada: fica o registro da recuperação" "^1$" "$(sobras '\.recolhida-pr7-e16-')"

# Outro despacho já está recolhendo a mesma marca abandonada: este recua sem mexer em nada.
reiniciar; vez reviewer READY_FOR_REVIEW e17 1
mkdir -p "$TMP/marcas/pr7-e17"; echo 99999999 >"$TMP/marcas/pr7-e17/pid"
mkdir -p "$TMP/marcas/.recolhida-pr7-e17-99999999"
verificar "recuperação em curso por outro despacho: recua" "já recolhe a marca abandonada" "$(rodar 7)"
verificar "recuperação em curso por outro despacho: ninguém é iniciado" "^0$" "$(chamadas)"
verificar "recuperação em curso por outro despacho: a marca fica" "^1$" "$(ls -d "$TMP/marcas/pr7-e17" | wc -l | tr -d ' ')"
verificar "recuperação em curso por outro despacho: nenhuma falha é contada" "^0$" "$(sobras falhas-)"

# Dois recuperadores da mesma marca abandonada: o atrasado (parado na barreira, com a leitura antiga) não pode
# apagar a marca nova do recuperador que venceu.
reiniciar; vez reviewer READY_FOR_REVIEW e18 1; STUB_RESPONDE=1; export STUB_RESPONDE
mkdir -p "$TMP/marcas/pr7-e18"; echo 99999999 >"$TMP/marcas/pr7-e18/pid"; echo T >"$TMP/marcas/pr7-e18/quando"
preparar 'mkdir rm' '' '*/.recolhida-pr7-e18-* */pr7-e18'
rodar_preso 7
verificar "recuperação concorrente: o recuperador atrasado chegou à barreira" "^sim$" "$(chegou)"
rodar 7 >/dev/null
soltar_barreira; wait
verificar "recuperação concorrente: a marca do despacho que venceu continua e termina executada" "executado" "$(cat "$TMP/marcas/pr7-e18/resultado" 2>/dev/null)"
verificar "recuperação concorrente: a falha do dono morto é contada uma vez" "^1$" "$(cat "$TMP/marcas/falhas-pr7-e18" 2>/dev/null)"
verificar "recuperação concorrente: o papel é iniciado uma vez só" "^1$" "$(chamadas)"

# Dono ativo: a marca de um processo vivo nunca é tomada nem recuperada.
reiniciar; vez reviewer READY_FOR_REVIEW e19 1
mkdir -p "$TMP/marcas/pr7-e19"; echo "$$ 1" >"$TMP/marcas/pr7-e19/pid"; echo T >"$TMP/marcas/pr7-e19/quando"
verificar "dono vivo: o evento conta como já despachado" "já despachado" "$(rodar 7)"
verificar "dono vivo: ninguém é iniciado" "^0$" "$(chamadas)"
verificar "dono vivo: a marca fica" "^1$" "$(ls -d "$TMP/marcas/pr7-e19" | wc -l | tr -d ' ')"

# Eventos diferentes (aqui, o mesmo evento em dois PRs) não se bloqueiam: cada um tem a sua marca.
reiniciar; vez reviewer READY_FOR_REVIEW e20 1; STUB_ESPERA=1; STUB_RESPONDE=1; export STUB_ESPERA STUB_RESPONDE
rodar 7 >/dev/null 2>&1 & rodar 8 >/dev/null 2>&1 & wait
verificar "eventos diferentes: os dois são despachados" "^2$" "$(chamadas)"
verificar "eventos diferentes: cada um tem a sua marca" "^2$" "$(sobras 'pr[78]-e20')"
unset STUB_ESPERA STUB_RESPONDE

echo
[ "$FALHAS" -eq 0 ] && echo "todos os cenários de despacho passaram" || { echo "$FALHAS cenário(s) falharam"; exit 1; }
