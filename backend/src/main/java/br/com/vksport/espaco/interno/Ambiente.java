package br.com.vksport.espaco.interno;

import br.com.vksport.espaco.Modalidade;
import br.com.vksport.espaco.TipoDeAmbiente;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

@Entity
class Ambiente {

  @Id
  @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
  private UUID id;

  private UUID espacoId;
  private String nome;

  @Enumerated(EnumType.STRING)
  private TipoDeAmbiente tipo;

  @Enumerated(EnumType.STRING)
  private Modalidade modalidade;

  protected Ambiente() {}

  Ambiente(UUID espacoId, String nome, TipoDeAmbiente tipo, Modalidade modalidade) {
    this.espacoId = espacoId;
    this.nome = nome;
    this.tipo = tipo;
    this.modalidade = modalidade;
  }

  UUID getId() {
    return id;
  }

  String getNome() {
    return nome;
  }

  TipoDeAmbiente getTipo() {
    return tipo;
  }

  Modalidade getModalidade() {
    return modalidade;
  }
}
