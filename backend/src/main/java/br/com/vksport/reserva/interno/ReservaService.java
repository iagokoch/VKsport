package br.com.vksport.reserva.interno;

import br.com.vksport.compartilhado.ErroDeNegocio;
import br.com.vksport.espaco.AmbienteConsultado;
import br.com.vksport.espaco.ConsultaDoCatalogo;
import br.com.vksport.espaco.EspacoConsultado;
import br.com.vksport.espaco.HorarioConsultado;
import br.com.vksport.espaco.TipoDeAmbiente;
import br.com.vksport.reserva.interno.NovaReserva.ItemDaReserva;
import br.com.vksport.reserva.interno.ReservaCriada.ItemCriado;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ReservaService {

  private static final String RESTRICAO_DE_SOBREPOSICAO = "ocupacao_sem_sobreposicao";

  private final ConsultaDoCatalogo catalogo;
  private final ReservaRepository reservas;
  private final OcupacaoRepository ocupacoes;
  private final Clock relogio;

  ReservaService(
      ConsultaDoCatalogo catalogo,
      ReservaRepository reservas,
      OcupacaoRepository ocupacoes,
      Clock relogio) {
    this.catalogo = catalogo;
    this.reservas = reservas;
    this.ocupacoes = ocupacoes;
    this.relogio = relogio;
  }

  /** Tudo ou nada: se um item falha, a transação desfaz a reserva inteira. */
  @Transactional
  ReservaCriada criar(String slug, NovaReserva nova) {
    EspacoConsultado espaco =
        catalogo
            .buscarEspaco(slug)
            .orElseThrow(() -> ErroDeNegocio.naoEncontrado("Espaço não encontrado."));
    List<AmbienteConsultado> ambientes =
        nova.itens().stream().map(item -> buscarAmbiente(espaco, item.ambienteId())).toList();
    List<ItemCriado> criados = new ArrayList<>();
    List<ReservaAmbiente> itens = new ArrayList<>();
    for (int i = 0; i < nova.itens().size(); i++) {
      ItemDaReserva item = nova.itens().get(i);
      AmbienteConsultado ambiente = ambientes.get(i);
      AmbienteConsultado incluida = buscarQuadraIncluida(espaco, item, ambiente);
      exigirDependencias(ambiente, incluida, ambientes);
      ItemCriado criado = validarItem(espaco, nova.data(), item, incluida);
      criados.add(criado);
      itens.add(new ReservaAmbiente(criado.ambienteId(), criado.valor(), item.horarioIds()));
    }
    BigDecimal valor =
        criados.stream().map(ItemCriado::valor).reduce(BigDecimal.ZERO, BigDecimal::add);
    Reserva reserva =
        reservas.saveAndFlush(
            new Reserva(espaco.id(), nova.data(), nova.nome(), nova.whatsapp(), valor, itens));
    registrarOcupacoes(espaco.id(), reserva, criados);
    return new ReservaCriada(reserva.getId(), valor, reserva.getStatus(), criados);
  }

  @Transactional
  void aprovar(UUID espacoId, UUID reservaId) {
    Reserva reserva =
        reservas
            .findByIdAndEspacoId(reservaId, espacoId)
            .orElseThrow(() -> ErroDeNegocio.naoEncontrado("Reserva não encontrada."));
    if (reserva.getStatus() != StatusDaReserva.AGUARDANDO_PAGAMENTO) {
      throw ErroDeNegocio.regraViolada("Só uma reserva aguardando pagamento pode ser aprovada.");
    }
    reserva.aprovar();
  }

  private AmbienteConsultado buscarAmbiente(EspacoConsultado espaco, UUID ambienteId) {
    return catalogo
        .buscarAmbiente(espaco.id(), ambienteId)
        .orElseThrow(() -> ErroDeNegocio.regraViolada("Ambiente inexistente nesse Espaço."));
  }

  /** O salão traz a quadra que fica travada junto com ele; os demais Ambientes não. */
  private AmbienteConsultado buscarQuadraIncluida(
      EspacoConsultado espaco, ItemDaReserva item, AmbienteConsultado ambiente) {
    boolean ehSalao = ambiente.tipo() == TipoDeAmbiente.SALAO;
    if (ehSalao != (item.quadraIncluidaId() != null)) {
      throw ErroDeNegocio.regraViolada(
          ehSalao ? "O salão precisa de uma quadra incluída." : "Só o salão inclui uma quadra.");
    }
    if (!ehSalao) {
      return null;
    }
    AmbienteConsultado quadra = buscarAmbiente(espaco, item.quadraIncluidaId());
    if (quadra.tipo() != TipoDeAmbiente.QUADRA) {
      throw ErroDeNegocio.regraViolada("A quadra incluída precisa ser uma quadra.");
    }
    return quadra;
  }

  /**
   * Quem satisfaz o requisito é outro item da mesma reserva ou a quadra incluída do próprio item.
   */
  private void exigirDependencias(
      AmbienteConsultado ambiente, AmbienteConsultado incluida, List<AmbienteConsultado> todos) {
    if (ambiente.requisitos().isEmpty()) {
      return;
    }
    boolean atendido =
        Stream.concat(
                todos.stream().filter(outro -> !outro.id().equals(ambiente.id())),
                Stream.ofNullable(incluida))
            .anyMatch(candidato ->
                ambiente.requisitos().stream()
                    .anyMatch(requisito -> requisito.atendidoPor(candidato)));
    if (!atendido) {
      throw ErroDeNegocio.regraViolada(
          "Esse Ambiente só pode ser reservado junto com o Ambiente que ele exige.");
    }
  }

  private ItemCriado validarItem(
      EspacoConsultado espaco, LocalDate data, ItemDaReserva item, AmbienteConsultado incluida) {
    List<HorarioConsultado> horarios =
        catalogo.buscarHorariosAtivos(espaco.id(), item.ambienteId(), item.horarioIds()).stream()
            .sorted(Comparator.comparing(HorarioConsultado::inicio))
            .toList();
    if (horarios.size() != item.horarioIds().size()) {
      throw ErroDeNegocio.regraViolada("Horário inexistente, inativo ou de outro Ambiente.");
    }
    int diaDaSemana = data.getDayOfWeek().getValue();
    if (horarios.stream().anyMatch(horario -> !horario.dias().contains(diaDaSemana))) {
      throw ErroDeNegocio.regraViolada("Algum Horário não vale para esse dia da semana.");
    }
    for (int i = 1; i < horarios.size(); i++) {
      if (!horarios.get(i - 1).fim().equals(horarios.get(i).inicio())) {
        throw ErroDeNegocio.regraViolada("Os Horários de um Ambiente precisam ser seguidos.");
      }
    }
    Instant inicio = data.atTime(horarios.getFirst().inicio()).atZone(espaco.fuso()).toInstant();
    Instant fim = data.atTime(horarios.getLast().fim()).atZone(espaco.fuso()).toInstant();
    if (inicio.isBefore(relogio.instant())) {
      throw ErroDeNegocio.regraViolada("Não é possível reservar um horário que já passou.");
    }
    BigDecimal valor =
        horarios.stream()
            .map(horario -> preco(horario, incluida))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    return new ItemCriado(
        item.ambienteId(), incluida == null ? null : incluida.id(), valor, inicio, fim);
  }

  /**
   * O salão cobra o preço fechado da modalidade da quadra incluída; os demais, o preço do Horário.
   */
  private BigDecimal preco(HorarioConsultado horario, AmbienteConsultado incluida) {
    BigDecimal preco =
        incluida == null
            ? horario.preco()
            : horario.precosPorModalidade().get(incluida.modalidade());
    if (preco == null) {
      throw ErroDeNegocio.regraViolada("Esse Horário não tem preço cadastrado para esta reserva.");
    }
    return preco;
  }

  /** O banco recusa a sobreposição; aqui só traduzimos a recusa, sem consultar antes. */
  private void registrarOcupacoes(UUID espacoId, Reserva reserva, List<ItemCriado> criados) {
    List<Ocupacao> novas = new ArrayList<>();
    for (int i = 0; i < criados.size(); i++) {
      ItemCriado criado = criados.get(i);
      UUID itemId = reserva.getItens().get(i).getId();
      novas.add(new Ocupacao(espacoId, criado.ambienteId(), itemId, criado.inicio(), criado.fim()));
      if (criado.quadraIncluidaId() != null) {
        novas.add(
            new Ocupacao(
                espacoId, criado.quadraIncluidaId(), itemId, criado.inicio(), criado.fim()));
      }
    }
    try {
      ocupacoes.saveAllAndFlush(novas);
    } catch (DataIntegrityViolationException erro) {
      String causa = NestedExceptionUtils.getMostSpecificCause(erro).getMessage();
      if (causa == null || !causa.contains(RESTRICAO_DE_SOBREPOSICAO)) {
        throw erro;
      }
      throw ErroDeNegocio.conflito("Esse horário acabou de ser reservado por outra pessoa.");
    }
  }
}
