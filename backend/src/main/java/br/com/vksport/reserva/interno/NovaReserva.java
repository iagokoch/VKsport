package br.com.vksport.reserva.interno;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

record NovaReserva(
    @NotNull LocalDate data,
    @NotBlank @Size(max = MAXIMO_DO_NOME) String nome,
    @NotBlank @Size(max = MAXIMO_DO_WHATSAPP) String whatsapp,
    @NotEmpty @Size(max = MAXIMO_DE_ITENS) List<@NotNull @Valid ItemDaReserva> itens,
    Boolean aceitouAvisoDePrivacidade) {

  static final int MAXIMO_DO_NOME = 100;
  static final int MAXIMO_DO_WHATSAPP = 30;
  static final int MAXIMO_DE_ITENS = 20;

  /** {@code quadraIncluidaId} é só do salão: a quadra que fica travada junto com ele. */
  record ItemDaReserva(
      @NotNull UUID ambienteId, @NotEmpty Set<UUID> horarioIds, UUID quadraIncluidaId) {}
}
