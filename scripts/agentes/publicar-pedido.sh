#!/bin/sh
# Publica o evento que uma execução não interativa pediu na própria saída (veja agents/protocolo.md, seção 4).
# O agente não recebe credencial do GitHub: ele termina a resposta com UMA linha
#   VKSPORT_EVENTO nonce=<nonce da execução> tipo=<TIPO> sha=<SHA completo> texto=<até 200 caracteres>
# e, para um bloqueio, linhas VKSPORT_DETALHE <texto> IMEDIATAMENTE antes dela. Só vale se for a ÚLTIMA linha
# não vazia da resposta e trouxer o nonce da execução, e só o bloco de detalhe colado nela entra. Quem publica é este script, no processo pai,
# e o evento.sh ainda valida tudo contra o estado real do PR. A saída do agente é dado não confiável.
#
#   publicar-pedido.sh PAPEL FORNECEDOR PR < saida_do_agente
set -eu
AQUI=$(cd "$(dirname "$0")" && pwd)
EVENTO=${VKSPORT_EVENTO:-$AQUI/evento.sh}
GH=${VKSPORT_GH:-gh}
[ $# -eq 3 ] || { echo "uso: publicar-pedido.sh PAPEL FORNECEDOR PR < saida" >&2; exit 2; }
PAPEL=$1 FORNECEDOR=$2 PR=$3

saida=$(cat)
# O nonce muda a cada execução e só o agente o viu no pedido: conteúdo de terceiros citado na resposta não
# pode conhecê-lo. Além dele, só vale a ÚLTIMA linha não vazia da resposta (nada citado depois do pedido).
if [ -z "${VKSPORT_NONCE:-}" ]; then
  echo "sem nonce da execução: nenhum pedido é aceito"
  exit 0
fi
ultima=$(printf '%s\n' "$saida" | grep -v '^[[:space:]]*$' | tail -n 1 || true)
linha=$(printf '%s\n' "$ultima" | grep -E "^VKSPORT_EVENTO nonce=$VKSPORT_NONCE tipo=[A-Z_]+ sha=[0-9a-f]{40}( texto=.*)?$" || true)
if [ -z "$linha" ]; then
  echo "sem pedido de evento válido na última linha da resposta"
  exit 0
fi
tipo=$(printf '%s' "$linha" | sed -E 's/^VKSPORT_EVENTO nonce=[0-9a-f]+ tipo=([A-Z_]+) sha=.*/\1/')
sha=$(printf '%s' "$linha" | sed -E 's/^VKSPORT_EVENTO nonce=[0-9a-f]+ tipo=[A-Z_]+ sha=([0-9a-f]{40}).*/\1/')
texto=$(printf '%s' "$linha" | sed -nE 's/^VKSPORT_EVENTO nonce=[0-9a-f]+ tipo=[A-Z_]+ sha=[0-9a-f]{40} texto=(.*)$/\1/p' | tr '\r@' '  ' | cut -c1-200)

# Texto livre do agente vira comentário público do dono: se parecer conter segredo, não é publicado. O filtro
# reduz o risco, não o elimina.
parece_segredo() { printf '%s' "$1" | grep -Eq 'AKIA[0-9A-Z]{16}|gh[pousr]_[A-Za-z0-9]{36}|-----BEGIN|sk-[A-Za-z0-9]{20,}|[Pp]assword *[=:]'; }
if parece_segredo "$texto"; then texto="(texto descartado: parece conter segredo)"; fi

# Em execução não interativa nunca há merge; cada papel só pede os eventos dele.
case "$PAPEL:$tipo" in
  developer:READY_FOR_REVIEW | developer:FIXES_APPLIED | developer:BLOCKED) ;;
  reviewer:CHANGES_REQUESTED | reviewer:CI_FAILED | reviewer:APPROVED | reviewer:BLOCKED) ;;
  *) echo "pedido recusado: $PAPEL não pode pedir $tipo em execução não interativa"; exit 0 ;;
esac

# Detalhe: só o bloco de VKSPORT_DETALHE colado imediatamente antes da linha do pedido. A linha chega por
# ENVIRON (o awk -v interpretaria as barras invertidas).
detalhe=$(printf '%s\n' "$saida" | ALVO="$linha" awk '{ l[NR] = $0 } END { fim = 0; for (i = NR; i >= 1; i--) if (l[i] == ENVIRON["ALVO"]) { fim = i; break } out = ""; for (i = fim - 1; i >= 1 && l[i] ~ /^VKSPORT_DETALHE /; i--) out = substr(l[i], 17) " " out; if (out != "") print out }' | tr '\r\n@' '   ' | cut -c1-1500)
# O comentário de detalhe é opcional: se falhar, o evento ainda é emitido.
if parece_segredo "$detalhe"; then
  echo "aviso: detalhe descartado (parece conter segredo)" >&2
  detalhe=
fi
if [ -n "$(printf '%s' "$detalhe" | tr -d ' ')" ] && { [ "$tipo" = CHANGES_REQUESTED ] || [ "$tipo" = CI_FAILED ]; }; then
  "$GH" pr comment "$PR" --body "Detalhe do pedido $tipo (SHA $sha), de $PAPEL ($FORNECEDOR): $detalhe" >/dev/null ||
    echo "aviso: o detalhe não foi publicado" >&2
fi
VKSPORT_SEM_DESPACHO=1 sh "$EVENTO" emitir "$tipo" "$PR" "$sha" "$PAPEL" "$FORNECEDOR" "$texto"
