package br.com.vksport.reserva.interno;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

record NovaReserva(
    @NotNull LocalDate data,
    @NotBlank String nome,
    @NotBlank String whatsapp,
    @NotEmpty @Valid List<ItemDaReserva> itens) {

  record ItemDaReserva(@NotNull UUID ambienteId, @NotEmpty Set<UUID> horarioIds) {}
}
