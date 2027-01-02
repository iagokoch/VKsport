package br.com.vksport.reserva.interno;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/** Um Ambiente da reserva, com os Horários que ele ocupa. */
@Entity
class ReservaAmbiente {

  @Id
  @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
  private UUID id;

  private UUID ambienteId;
  private BigDecimal valor;
  private boolean ativo = true;

  @ElementCollection(fetch = FetchType.EAGER)
  @CollectionTable(
      name = "reserva_horario",
      joinColumns = @JoinColumn(name = "reserva_ambiente_id"))
  @Column(name = "horario_id")
  private Set<UUID> horarioIds;

  protected ReservaAmbiente() {}

  ReservaAmbiente(UUID ambienteId, BigDecimal valor, Set<UUID> horarioIds) {
    this.ambienteId = ambienteId;
    this.valor = valor;
    this.horarioIds = horarioIds;
  }

  UUID getId() {
    return id;
  }

  UUID getAmbienteId() {
    return ambienteId;
  }

  BigDecimal getValor() {
    return valor;
  }

  boolean isAtivo() {
    return ativo;
  }

  void cancelar() {
    this.ativo = false;
  }
}
