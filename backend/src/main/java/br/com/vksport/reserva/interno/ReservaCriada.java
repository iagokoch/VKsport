package br.com.vksport.reserva.interno;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Resposta do pedido de reserva. Os instantes saem em UTC. */
record ReservaCriada(UUID id, BigDecimal valor, StatusDaReserva status, List<ItemCriado> itens) {

  record ItemCriado(
      UUID ambienteId, UUID quadraIncluidaId, BigDecimal valor, Instant inicio, Instant fim) {}
}
