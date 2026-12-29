package br.com.vksport.reserva.interno;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/** Intervalo em que um Ambiente está ocupado. O banco impede dois ativos sobrepostos. */
@Entity
class Ocupacao {

  @Id
  @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
  private UUID id;

  private UUID espacoId;
  private UUID ambienteId;
  private UUID reservaAmbienteId;
  private Instant inicio;
  private Instant fim;
  private boolean ativa = true;

  protected Ocupacao() {}

  Ocupacao(UUID espacoId, UUID ambienteId, UUID reservaAmbienteId, Instant inicio, Instant fim) {
    this.espacoId = espacoId;
    this.ambienteId = ambienteId;
    this.reservaAmbienteId = reservaAmbienteId;
    this.inicio = inicio;
    this.fim = fim;
  }

  UUID getReservaAmbienteId() {
    return reservaAmbienteId;
  }

  Instant getInicio() {
    return inicio;
  }

  Instant getFim() {
    return fim;
  }

  void estenderAte(Instant novoFim) {
    this.fim = novoFim;
  }
}
