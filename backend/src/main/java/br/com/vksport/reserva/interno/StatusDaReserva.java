package br.com.vksport.reserva.interno;

/** Os demais estados da spec (expirada, não realizada) chegam com as fatias deles. */
enum StatusDaReserva {
  AGUARDANDO_PAGAMENTO,
  PAGA,
  CANCELADA
}
