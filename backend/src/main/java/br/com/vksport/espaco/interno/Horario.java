package br.com.vksport.espaco.interno;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

@Entity
class Horario {

  @Id
  @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
  private UUID id;

  private UUID espacoId;
  private UUID ambienteId;

  /** 1 = segunda ... 7 = domingo. */
  private Integer[] dias;

  private LocalTime inicio;
  private LocalTime fim;
  private BigDecimal preco;
  private boolean ativo = true;

  protected Horario() {}

  Horario(
      UUID espacoId,
      UUID ambienteId,
      Integer[] dias,
      LocalTime inicio,
      LocalTime fim,
      BigDecimal preco) {
    this.espacoId = espacoId;
    this.ambienteId = ambienteId;
    this.dias = dias;
    this.inicio = inicio;
    this.fim = fim;
    this.preco = preco;
  }

  UUID getId() {
    return id;
  }

  UUID getAmbienteId() {
    return ambienteId;
  }

  Integer[] getDias() {
    return dias;
  }

  LocalTime getInicio() {
    return inicio;
  }

  LocalTime getFim() {
    return fim;
  }

  BigDecimal getPreco() {
    return preco;
  }

  void desativar() {
    this.ativo = false;
  }
}
