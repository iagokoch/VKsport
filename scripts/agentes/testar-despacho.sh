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
# Enquanto o arquivo STUB_SEGURA existir o papel "continua rodando": o teste o apaga quando quiser, então a
# sobreposição entre despachos é garantida e não esperada. O limite só impede um teste quebrado de travar.
if [ -n "${STUB_SEGURA:-}" ]; then n=0; while [ -e "$STUB_SEGURA" ] && [ "$n" -lt 600 ]; do sleep 0.05; n=$((n + 1)); done; fi
if [ "${STUB_RESPONDE:-}" = 1 ]; then
  printf 'humano\tAPPROVED\t9\tresposta%s\taaaa\t1\n' "$(wc -l <"$CHAMADAS")" >"$VEZ_ARQUIVO"
fi
exit "${STUB_STATUS:-0}"
STUB
export VKSPORT_EVENTO="$TMP/evento.sh" VKSPORT_INICIAR="$TMP/iniciar.sh" VKSPORT_MARCAS="$TMP/marcas"
export VKSPORT_SEM_AVISO=1 VKSPORT_IGNORAR_SESSOES_ABERTAS=1 VKSPORT_FORNECEDOR_REVIEWER=codex VKSPORT_FORNECEDOR_DEVELOPER=claude
export VEZ_ARQUIVO="$TMP/vez" CHAMADAS="$TMP/chamadas"

# O headless está suspenso no repositório (headless.sh). Os cenários de marca, falha e corrida rodam numa cópia com
# a suspensão retirada; os de suspensão, no fim, usam o script real.
mkdir "$TMP/liberado"; cp "$AQUI/despachar.sh" "$AQUI/atomico.sh" "$TMP/liberado/"
printf 'headless_liberado() { return 0; }\n' >"$TMP/liberado/headless.sh"
DESPACHAR="$TMP/liberado/despachar.sh"

. "$AQUI/barreira-teste.sh"
reiniciar() { rm -r "$TMP/marcas" "$TMP/segura" 2>/dev/null; : >"$TMP/chamadas"; unset STUB_STATUS STUB_RESPONDE STUB_SEGURA; }
vez() { printf '%s\t%s\t5\t%s\taaaa\t%s\n' "$1" "$2" "$3" "$4" >"$VEZ_ARQUIVO"; }
chamadas() { wc -l <"$TMP/chamadas" | tr -d ' '; }
rodar() { sh "$DESPACHAR" "$@" 2>&1; }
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

# Seis despachos do mesmo evento. O papel do vencedor fica "rodando" (STUB_SEGURA) até os outros cinco terem
# visto a marca dele e recuado, então a sobreposição é garantida, não esperada.
reiniciar; vez reviewer READY_FOR_REVIEW e9 1; STUB_SEGURA="$TMP/segura"; export STUB_SEGURA; : >"$STUB_SEGURA"
for n in 1 2 3 4 5 6; do rodar 7 >"$TMP/desp-$n" 2>&1 & done
verificar "corrida: os outros cinco despachos veem a marca do vencedor e recuam" "^sim$" \
  "$(esperar_ate 'test "$(cat "$TMP"/desp-* | grep -E -c "já despachado|já pegou")" -ge 5' && echo sim || echo nao)"
rm "$STUB_SEGURA"; wait
verificar "corrida: seis despachos simultâneos do mesmo evento iniciam o papel uma vez só" "^1$" "$(chamadas)"
unset STUB_SEGURA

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
rodar_preso() { ( PATH="$BARREIRA_BIN:$PATH"; sh "$DESPACHAR" "$@" >"$TMP/saida-preso" 2>&1 ) & }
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
verificar "marca abandonada: a marca do dono morto vai para o registro da recuperação" "^1$" "$(sobras '\.recolhida-pr7-e16-')"
verificar "marca abandonada: o registro guarda o pid do dono morto" "^99999999$" "$(cat "$TMP"/marcas/.recolhida-pr7-e16-*/pid)"

# O recuperador morreu logo depois do mv (a marca já saiu do lugar, só o registro ficou): o evento não fica
# preso. Antes, com o registro criado antes da remoção, a marca e o registro ficavam e ninguém mais recolhia.
reiniciar; vez reviewer READY_FOR_REVIEW e21 1; STUB_RESPONDE=1; export STUB_RESPONDE
mkdir -p "$TMP/marcas/.recolhida-pr7-e21-99999999"; echo 99999999 >"$TMP/marcas/.recolhida-pr7-e21-99999999/pid"
rodar 7 >/dev/null
verificar "recuperador que morreu depois do mv: o evento é despachado, não fica preso" "^1$" "$(chamadas)"
verificar "recuperador que morreu depois do mv: termina executado" "executado" "$(cat "$TMP/marcas/pr7-e21/resultado" 2>/dev/null)"

# Marca abandonada que não consegue ser recolhida (o destino da identidade já existe, por exemplo uma sobra de
# versão antiga com o mesmo pid): para com uma mensagem que diz o que fazer, sem tratar como "outro recolheu".
reiniciar; vez reviewer READY_FOR_REVIEW e17 1
mkdir -p "$TMP/marcas/pr7-e17"; echo 99999999 >"$TMP/marcas/pr7-e17/pid"
mkdir -p "$TMP/marcas/.recolhida-pr7-e17-99999999"; echo 99999999 >"$TMP/marcas/.recolhida-pr7-e17-99999999/pid"
SAIDA=$(rodar 7; echo "codigo=$?")
verificar "recolhimento impossível: a mensagem diz que não consegui e o que apagar" "não consegui recolher a marca abandonada.*apague-a" "$SAIDA"
verificar "recolhimento impossível: sai com erro" "codigo=1" "$SAIDA"
verificar "recolhimento impossível: ninguém é iniciado" "^0$" "$(chamadas)"
verificar "recolhimento impossível: a marca fica" "^1$" "$(ls -d "$TMP/marcas/pr7-e17" | wc -l | tr -d ' ')"
verificar "recolhimento impossível: nenhuma falha é contada" "^0$" "$(sobras falhas-)"

# Dois recuperadores da mesma marca abandonada: o atrasado (parado na barreira, com a leitura antiga) não pode
# mover a marca nova do recuperador que venceu.
reiniciar; vez reviewer READY_FOR_REVIEW e18 1; STUB_RESPONDE=1; export STUB_RESPONDE
mkdir -p "$TMP/marcas/pr7-e18"; echo 99999999 >"$TMP/marcas/pr7-e18/pid"; echo T >"$TMP/marcas/pr7-e18/quando"
preparar mv '' '*/.recolhida-pr7-e18-*'
rodar_preso 7
verificar "recuperação concorrente: o recuperador atrasado chegou à barreira" "^sim$" "$(chegou)"
rodar 7 >/dev/null
soltar_barreira; wait
verificar "recuperação concorrente: a marca do despacho que venceu continua e termina executada" "executado" "$(cat "$TMP/marcas/pr7-e18/resultado" 2>/dev/null)"
verificar "recuperação concorrente: a falha do dono morto é contada uma vez" "^1$" "$(cat "$TMP/marcas/falhas-pr7-e18" 2>/dev/null)"
verificar "recuperação concorrente: o recuperador atrasado recua" "já recolheu a marca abandonada" "$(cat "$TMP/saida-preso")"
verificar "recuperação concorrente: o papel é iniciado uma vez só" "^1$" "$(chamadas)"

# Dono ativo: a marca de um processo vivo nunca é tomada nem recuperada.
reiniciar; vez reviewer READY_FOR_REVIEW e19 1
mkdir -p "$TMP/marcas/pr7-e19"; echo "$$ 1" >"$TMP/marcas/pr7-e19/pid"; echo T >"$TMP/marcas/pr7-e19/quando"
verificar "dono vivo: o evento conta como já despachado" "já despachado" "$(rodar 7)"
verificar "dono vivo: ninguém é iniciado" "^0$" "$(chamadas)"
verificar "dono vivo: a marca fica" "^1$" "$(ls -d "$TMP/marcas/pr7-e19" | wc -l | tr -d ' ')"

# Eventos diferentes (aqui, o mesmo evento em dois PRs) não se bloqueiam. Os dois papéis ficam "rodando" ao
# mesmo tempo (STUB_SEGURA): é a sobreposição garantida que prova que cada um tem a sua marca.
reiniciar; vez reviewer READY_FOR_REVIEW e20 1; STUB_RESPONDE=1; STUB_SEGURA="$TMP/segura"; export STUB_RESPONDE STUB_SEGURA; : >"$STUB_SEGURA"
rodar 7 >/dev/null 2>&1 & rodar 8 >/dev/null 2>&1 &
verificar "eventos diferentes: os dois chegam ao papel ao mesmo tempo" "^sim$" "$(esperar_ate 'test "$(chamadas)" -eq 2' && echo sim || echo nao)"
verificar "eventos diferentes: com os dois em andamento, cada um tem a sua marca" "^2$" "$(sobras 'pr[78]-e20')"
rm "$STUB_SEGURA"; wait
verificar "eventos diferentes: os dois terminam executados" "^2$" "$(cat "$TMP"/marcas/pr[78]-e20/resultado | grep -c executado)"
unset STUB_RESPONDE STUB_SEGURA

# Sem o mv -T do GNU (por exemplo no macOS) o despacho para antes de mexer em qualquer marca, dizendo por quê.
reiniciar; vez reviewer READY_FOR_REVIEW e22 1
mkdir -p "$TMP/semmvt"; printf '#!/bin/sh\nfor a in "$@"; do [ "$a" = "-T" ] && { echo "mv: opção inválida -- T" >&2; exit 64; }; done\nexec "$REAL_MV" "$@"\n' >"$TMP/semmvt/mv"; chmod +x "$TMP/semmvt/mv"
SAIDA=$(PATH="$TMP/semmvt:$PATH" rodar 7; echo "codigo=$?")
verificar "sem mv -T: a mensagem diz que falta o mv -T do GNU" "não tem o mv -T do GNU coreutils" "$SAIDA"
verificar "sem mv -T: sai com 127 (comando indisponível)" "codigo=127" "$SAIDA"
verificar "sem mv -T: ninguém é iniciado" "^0$" "$(chamadas)"
verificar "sem mv -T: nenhuma marca nem sobra é criada" "^0$" "$(ls -A "$TMP/marcas" | wc -l | tr -d ' ')"

# ---------- Execução headless suspensa: o script real não inicia ninguém, não marca e não conta falha.
# (O reviewer está configurado com codex e o developer com claude.)
DESPACHAR="$AQUI/despachar.sh"
for caso in "reviewer READY_FOR_REVIEW" "developer CHANGES_REQUESTED"; do
  papel=${caso% *} tipo=${caso#* }
  reiniciar; vez "$papel" "$tipo" e23 1
  SAIDA=$(rodar 7; echo "codigo=$?")
  verificar "suspenso ($papel): o evento fica pendente e precisa do Iago" "execução headless suspensa: evento e23 \($tipo\) pendente, precisa do Iago" "$SAIDA"
  verificar "suspenso ($papel): sai com código 7 (não é sucesso)" "codigo=7" "$SAIDA"
  verificar "suspenso ($papel): repetir continua 7, sem esgotar o teto de falhas" "codigo=7" "$(rodar 7 >/dev/null; rodar 7; echo "codigo=$?")"
  verificar "suspenso ($papel): ninguém é iniciado" "^0$" "$(chamadas)"
  verificar "suspenso ($papel): não fica marca nem resultado" "^0$" "$(sobras 'pr7-')"
  verificar "suspenso ($papel): nenhuma falha é contada" "^0$" "$(sobras falhas-)"
done
STUB_RESPONDE=1; export STUB_RESPONDE
sh "$TMP/liberado/despachar.sh" 7 >/dev/null 2>&1
verificar "suspenso: o evento segue pendente e é processado quando liberado" "^developer claude --headless 7$" "$(cat "$TMP/chamadas")"
verificar "suspenso: depois de liberado termina executado" "executado" "$(cat "$TMP/marcas/pr7-e23/resultado" 2>/dev/null)"

reiniciar; vez reviewer READY_FOR_REVIEW e24 1
SAIDA=$(rodar --status 7; echo "codigo=$?")
verificar "--status suspenso: informa a suspensão" "execução headless suspensa" "$SAIDA"
verificar "--status suspenso: mostra a vez pendente" "reviewer \(codex\).*evento e24.*pendente" "$SAIDA"
verificar "--status suspenso: não diz que despacharia" "^0$" "$(printf '%s\n' "$SAIDA" | grep -c despacharia)"
verificar "--status suspenso: é consulta, sai com 0" "codigo=0" "$SAIDA"
verificar "--status suspenso: não inicia nem marca" "^0 0$" "$(chamadas) $(sobras 'pr7-')"
vez humano APPROVED e25 1
verificar "--status suspenso: informa também quando a vez é de um humano" "execução headless suspensa" "$(rodar --status 7)"

reiniciar; vez reviewer READY_FOR_REVIEW e26 1
mkdir -p "$TMP/bin-gh"; printf '#!/bin/sh\necho "$*" >>"%s"\n' "$TMP/avisos" >"$TMP/bin-gh/gh"; chmod +x "$TMP/bin-gh/gh"
: >"$TMP/avisos"
(PATH="$TMP/bin-gh:$PATH" VKSPORT_SEM_AVISO= rodar --status 7 >/dev/null)
verificar "suspenso: --status não comenta no PR" "^0$" "$(wc -l <"$TMP/avisos" | tr -d ' ')"
for n in 1 2; do (PATH="$TMP/bin-gh:$PATH" VKSPORT_SEM_AVISO= rodar 7 >/dev/null); done
verificar "suspenso: avisa no PR uma vez só" "^1$" "$(wc -l <"$TMP/avisos" | tr -d ' ')"
verificar "suspenso: o aviso é um comentário comum que pede o Iago" "^pr comment 7 .*headless está suspensa.*Precisa do Iago" "$(cat "$TMP/avisos")"

# Sessão interativa aberta: o evento fica para ela, sem comentário no PR.
: >"$TMP/avisos"; rm -r "$TMP/marcas"
SAIDA=$(PATH="$TMP/bin:$TMP/bin-gh:$PATH" VKSPORT_IGNORAR_SESSOES_ABERTAS= VKSPORT_SEM_AVISO= rodar 7; echo "codigo=$?")
verificar "suspenso com sessão aberta: o evento fica para ela" "tem sessão aberta" "$SAIDA"
verificar "suspenso com sessão aberta: sai com 0" "codigo=0" "$SAIDA"
verificar "suspenso com sessão aberta: não comenta no PR" "^0$" "$(wc -l <"$TMP/avisos" | tr -d ' ')"

DESPACHAR="$TMP/liberado/despachar.sh"
reiniciar; vez reviewer READY_FOR_REVIEW e27 1; STUB_STATUS=7; export STUB_STATUS
verificar "liberado: um código 7 do agente é falha comum" "falha 1 de 2" "$(rodar 7)"
unset STUB_STATUS

echo
[ "$FALHAS" -eq 0 ] && echo "todos os cenários de despacho passaram" || { echo "$FALHAS cenário(s) falharam"; exit 1; }
