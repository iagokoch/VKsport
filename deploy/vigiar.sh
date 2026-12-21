#!/bin/sh
# Avisa no webhook quando a aplicação para de responder e quando volta. Se o servidor inteiro cair,
# este aviso cai junto: para isso é preciso um monitor de fora.
set -u
avisado=ok

while true; do
  sleep 60
  # O segundo pedido passa pelo proxy e confere o certificado; qualquer resposta HTTP serve.
  if curl -fsS -m 10 -o /dev/null http://backend:8080/actuator/health &&
    curl -sS -m 10 -o /dev/null "$VKSPORT_URL_PUBLICA"; then
    estado=ok
  else
    estado=fora
  fi
  [ "$estado" = "$avisado" ] && continue
  # "text" é o campo do Slack e "content" o do Discord.
  mensagem="VKsport: aplicação $estado"
  if curl -fsS -m 10 -o /dev/null -H 'Content-Type: application/json' \
    -d "{\"text\": \"$mensagem\", \"content\": \"$mensagem\"}" "$VKSPORT_ALERTA_URL"; then
    avisado=$estado
  else
    echo "vigia: não consegui avisar que a aplicação está $estado" >&2
  fi
done
