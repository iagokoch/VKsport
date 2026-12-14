package br.com.vksport.espaco.interno;

import br.com.vksport.espaco.Modalidade;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.MapKeyEnumerated;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.Map;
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

  /** Vazio no salão, que tem um preço por modalidade da quadra. */
  private BigDecimal preco;

  @ElementCollection(fetch = FetchType.EAGER)
  @CollectionTable(
      name = "horario_preco_modalidade",
      joinColumns = @JoinColumn(name = "horario_id"))
  @MapKeyColumn(name = "modalidade")
  @MapKeyEnumerated(EnumType.STRING)
  @Column(name = "preco")
  private Map<Modalidade, BigDecimal> precosPorModalidade = new HashMap<>();

  private boolean ativo = true;

  protected Horario() {}

  Horario(
      UUID espacoId,
      UUID ambienteId,
      Integer[] dias,
      LocalTime inicio,
      LocalTime fim,
      BigDecimal preco,
      Map<Modalidade, BigDecimal> precosPorModalidade) {
    this.espacoId = espacoId;
    this.ambienteId = ambienteId;
    this.dias = dias;
    this.inicio = inicio;
    this.fim = fim;
    this.preco = preco;
    if (precosPorModalidade != null) {
      this.precosPorModalidade.putAll(precosPorModalidade);
    }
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

  Map<Modalidade, BigDecimal> getPrecosPorModalidade() {
    return precosPorModalidade;
  }

  void desativar() {
    this.ativo = false;
  }
}
