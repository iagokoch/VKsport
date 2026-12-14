package br.com.vksport.espaco.interno;

import br.com.vksport.espaco.TipoDeAmbiente;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/** Reservar {@code ambienteId} exige um Ambiente específico ou qualquer Ambiente de um tipo. */
@Entity
class AmbienteRequisito {

  @Id
  @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
  private UUID id;

  private UUID ambienteId;
  private UUID requerAmbienteId;

  @Enumerated(EnumType.STRING)
  private TipoDeAmbiente requerTipo;

  protected AmbienteRequisito() {}

  AmbienteRequisito(UUID ambienteId, UUID requerAmbienteId, TipoDeAmbiente requerTipo) {
    this.ambienteId = ambienteId;
    this.requerAmbienteId = requerAmbienteId;
    this.requerTipo = requerTipo;
  }

  UUID getId() {
    return id;
  }

  UUID getAmbienteId() {
    return ambienteId;
  }

  UUID getRequerAmbienteId() {
    return requerAmbienteId;
  }

  TipoDeAmbiente getRequerTipo() {
    return requerTipo;
  }
}
