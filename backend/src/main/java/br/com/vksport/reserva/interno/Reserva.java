package br.com.vksport.reserva.interno;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

@Entity
class Reserva {

  @Id
  @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
  private UUID id;

  private UUID espacoId;
  private LocalDate data;
  private String nome;
  private String whatsapp;
  private BigDecimal valor;
  private BigDecimal valorCalculado;
  private String tokenDoLink;
  private Instant avisoAceitoEm;

  @Enumerated(EnumType.STRING)
  private StatusDaReserva status;

  @Enumerated(EnumType.STRING)
  private OrigemDaReserva origem;

  @OneToMany(cascade = CascadeType.ALL)
  @JoinColumn(name = "reserva_id", nullable = false)
  private List<ReservaAmbiente> itens;

  protected Reserva() {}

  Reserva(
      UUID espacoId,
      LocalDate data,
      String nome,
      String whatsapp,
      BigDecimal valor,
      StatusDaReserva status,
      OrigemDaReserva origem,
      List<ReservaAmbiente> itens) {
    this.espacoId = espacoId;
    this.data = data;
    this.nome = nome;
    this.whatsapp = whatsapp;
    this.valor = valor;
    this.valorCalculado = valor;
    this.status = status;
    this.origem = origem;
    this.itens = itens;
  }

  UUID getId() {
    return id;
  }

  UUID getEspacoId() {
    return espacoId;
  }

  LocalDate getData() {
    return data;
  }

  BigDecimal getValor() {
    return valor;
  }

  StatusDaReserva getStatus() {
    return status;
  }

  OrigemDaReserva getOrigem() {
    return origem;
  }

  List<ReservaAmbiente> getItens() {
    return itens;
  }

  /** O link anterior, se havia, deixa de funcionar. */
  void usarLink(TokenDoLink token) {
    this.tokenDoLink = token.valor();
  }

  void registrarAceite(Instant momento) {
    this.avisoAceitoEm = momento;
  }

  void ajustarValor(BigDecimal novoValor) {
    this.valor = novoValor;
  }

  /** RN-05: o ajuste feito no balcão pode valer menos que o item, e o valor não fica negativo. */
  void descontar(BigDecimal desconto) {
    this.valor = valor.subtract(desconto).max(BigDecimal.ZERO);
  }

  void aprovar() {
    this.status = StatusDaReserva.PAGA;
  }

  void cancelar() {
    this.status = StatusDaReserva.CANCELADA;
  }
}
