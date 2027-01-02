package br.com.vksport.reserva.interno;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** O que o link pessoal mostra: nada de nome nem WhatsApp (RN-31). Os instantes saem em UTC. */
record ReservaDoJogador(
    String espaco,
    String slug,
    LocalDate data,
    String fuso,
    StatusDaReserva status,
    BigDecimal valor,
    List<ItemDoJogador> itens) {

  record ItemDoJogador(String ambiente, Instant inicio, Instant fim, boolean cancelado) {}
}
