#!/bin/sh
# Só para os testes (testar-*.sh), não é um teste. Transforma uma janela de corrida em um estado
# determinístico, sem sleep no código testado: cria mkdir, mv e rm que seguram o PRIMEIRO processo que
# usar um caminho escolhido, até o teste liberar. Quem chega depois passa direto.
#
#   . scripts/agentes/barreira-teste.sh
#   armar_barreira DIR "mv" "mkdir" "*/pr7-e1"   # DIR, comandos que param ANTES, comandos que param DEPOIS, padrões
#   ( PATH="$BARREIRA_BIN:$PATH"; rodar_o_que_vai_parar ) &   # só quem recebe o PATH é segurado
#   esperar_barreira                              # o processo chegou e está parado
#   ...roda o outro processo, sem o PATH...
#   soltar_barreira                               # o segurado continua
set -u
REAL_MKDIR=$(command -v mkdir) REAL_MV=$(command -v mv) REAL_RM=$(command -v rm)
export REAL_MKDIR REAL_MV REAL_RM

armar_barreira() {
  BARREIRA_DIR=$1 BARREIRA_ANTES=$2 BARREIRA_DEPOIS=$3 BARREIRA_ALVO=$4
  BARREIRA_BIN="$BARREIRA_DIR/bin"
  "$REAL_MKDIR" -p "$BARREIRA_BIN"
  cat >"$BARREIRA_BIN/mkdir" <<'STUB'
#!/bin/sh
set -f
nome=${0##*/}
casou=0
for argumento in "$@"; do
  for padrao in $BARREIRA_ALVO; do
    case "$argumento" in $padrao) casou=1 ;; esac
  done
done
# O primeiro a chegar fica preso (criar o diretório é atômico); o limite evita travar o teste para sempre.
esperar() {
  "$REAL_MKDIR" "$BARREIRA_DIR/ocupada" 2>/dev/null || return 0
  : >"$BARREIRA_DIR/chegou"
  tentativas=0
  while [ ! -e "$BARREIRA_DIR/liberar" ] && [ "$tentativas" -lt 400 ]; do sleep 0.05; tentativas=$((tentativas + 1)); done
}
em() { case " $1 " in *" $nome "*) return 0 ;; esac; return 1; }
[ "$casou" = 1 ] && em "$BARREIRA_ANTES" && esperar
case "$nome" in mkdir) "$REAL_MKDIR" "$@" ;; mv) "$REAL_MV" "$@" ;; rm) "$REAL_RM" "$@" ;; esac
status=$?
[ "$casou" = 1 ] && em "$BARREIRA_DEPOIS" && esperar
exit "$status"
STUB
  cp "$BARREIRA_BIN/mkdir" "$BARREIRA_BIN/mv"
  cp "$BARREIRA_BIN/mkdir" "$BARREIRA_BIN/rm"
  chmod +x "$BARREIRA_BIN/mkdir" "$BARREIRA_BIN/mv" "$BARREIRA_BIN/rm"
  export BARREIRA_DIR BARREIRA_ANTES BARREIRA_DEPOIS BARREIRA_ALVO BARREIRA_BIN
}

# O processo segurado chegou à barreira? Devolve falha se não chegou no tempo (o teste então falha).
esperar_barreira() {
  tentativas=0
  while [ ! -e "$BARREIRA_DIR/chegou" ] && [ "$tentativas" -lt 400 ]; do sleep 0.05; tentativas=$((tentativas + 1)); done
  [ -e "$BARREIRA_DIR/chegou" ]
}
soltar_barreira() { : >"$BARREIRA_DIR/liberar"; }

# Espera até o comando $1 dar certo (no máximo ~$2 consultas de 50 ms; padrão 400, ~20 s). É espera por uma
# CONDIÇÃO, não por uma duração: o teste só segue quando o estado que ele precisa existe, e o limite apenas
# impede um teste quebrado de travar para sempre (aí a verificação seguinte falha, e alto).
esperar_ate() {
  tentativas=0
  until eval "$1"; do
    tentativas=$((tentativas + 1))
    [ "$tentativas" -lt "${2:-400}" ] || return 1
    sleep 0.05
  done
}
