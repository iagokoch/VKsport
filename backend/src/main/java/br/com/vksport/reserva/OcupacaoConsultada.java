package br.com.vksport.reserva;

import java.time.Instant;
import java.util.UUID;

public record OcupacaoConsultada(
    UUID ambienteId, Instant inicio, Instant fim, UUID reservaId, String nome, String status) {}
