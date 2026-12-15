#!/bin/sh
# Publica o evento que uma execução não interativa pediu na própria saída (veja agents/protocolo.md, seção 4).
# O agente não recebe credencial do GitHub: ele termina a resposta com UMA linha
#   VKSPORT_EVENTO tipo=<TIPO> sha=<SHA completo> texto=<até 200 caracteres>
# e, para um bloqueio, linhas VKSPORT_DETALHE <texto> IMEDIATAMENTE antes dela. Vale a ÚLTIMA linha de pedido
# (conteúdo não confiável que o agente tenha citado antes dela perde) e só o bloco de detalhe colado nela. Quem publica é este script, no processo pai,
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
linha=$(printf '%s\n' "$saida" | grep -E '^VKSPORT_EVENTO tipo=[A-Z_]+ sha=[0-9a-f]{40}( texto=.*)?$' | tail -n 1 || true)
if [ -z "$linha" ]; then
  echo "sem pedido de evento na saída"
  exit 0
fi
tipo=$(printf '%s' "$linha" | sed -E 's/^VKSPORT_EVENTO tipo=([A-Z_]+) sha=.*/\1/')
sha=$(printf '%s' "$linha" | sed -E 's/^VKSPORT_EVENTO tipo=[A-Z_]+ sha=([0-9a-f]{40}).*/\1/')
texto=$(printf '%s' "$linha" | sed -nE 's/^VKSPORT_EVENTO tipo=[A-Z_]+ sha=[0-9a-f]{40} texto=(.*)$/\1/p' | tr '\r@' '  ' | cut -c1-200)

# Em execução não interativa nunca há merge; cada papel só pede os eventos dele.
case "$PAPEL:$tipo" in
  developer:READY_FOR_REVIEW | developer:FIXES_APPLIED | developer:BLOCKED) ;;
  reviewer:CHANGES_REQUESTED | reviewer:CI_FAILED | reviewer:APPROVED | reviewer:BLOCKED) ;;
  *) echo "pedido recusado: $PAPEL não pode pedir $tipo em execução não interativa"; exit 0 ;;
esac

detalhe=$(printf '%s\n' "$saida" | awk -v alvo="$linha" '{ l[NR] = $0 } END { fim = 0; for (i = NR; i >= 1; i--) if (l[i] == alvo) { fim = i; break } out = ""; for (i = fim - 1; i >= 1 && l[i] ~ /^VKSPORT_DETALHE /; i--) out = substr(l[i], 17) " " out; print out }' | tr '\r\n@' '   ' | cut -c1-1500)
if [ -n "$detalhe" ] && { [ "$tipo" = CHANGES_REQUESTED ] || [ "$tipo" = CI_FAILED ]; }; then
  "$GH" pr comment "$PR" --body "Detalhe do pedido $tipo (SHA $sha), de $PAPEL ($FORNECEDOR): $detalhe" >/dev/null
fi
VKSPORT_SEM_DESPACHO=1 sh "$EVENTO" emitir "$tipo" "$PR" "$sha" "$PAPEL" "$FORNECEDOR" "$texto"
