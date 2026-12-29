package br.com.vksport.reserva.interno;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Resposta do pedido de reserva. Os instantes saem em UTC. */
record ReservaCriada(
    UUID id, BigDecimal valor, StatusDaReserva status, List<ItemCriado> itens, TokenDoLink token) {

  record ItemCriado(
      UUID id,
      UUID ambienteId,
      UUID quadraIncluidaId,
      BigDecimal valor,
      Instant inicio,
      Instant fim) {

    ItemCriado comId(UUID idDoItem) {
      return new ItemCriado(idDoItem, ambienteId, quadraIncluidaId, valor, inicio, fim);
    }
  }
}
