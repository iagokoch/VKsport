package br.com.vksport.reserva.interno;

import br.com.vksport.compartilhado.ErroDeNegocio;
import br.com.vksport.espaco.ConsultaDoCatalogo;
import br.com.vksport.espaco.EspacoConsultado;
import br.com.vksport.espaco.HorarioConsultado;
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
    List<ItemCriado> criados = new ArrayList<>();
    List<ReservaAmbiente> itens = new ArrayList<>();
    for (ItemDaReserva item : nova.itens()) {
      ItemCriado criado = validarItem(espaco, nova.data(), item);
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

  private ItemCriado validarItem(EspacoConsultado espaco, LocalDate data, ItemDaReserva item) {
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
    if (horarios.stream().anyMatch(horario -> horario.preco() == null)) {
      throw ErroDeNegocio.regraViolada("O preço desse Horário depende da quadra escolhida.");
    }
    Instant inicio = data.atTime(horarios.getFirst().inicio()).atZone(espaco.fuso()).toInstant();
    Instant fim = data.atTime(horarios.getLast().fim()).atZone(espaco.fuso()).toInstant();
    if (inicio.isBefore(relogio.instant())) {
      throw ErroDeNegocio.regraViolada("Não é possível reservar um horário que já passou.");
    }
    BigDecimal valor =
        horarios.stream().map(HorarioConsultado::preco).reduce(BigDecimal.ZERO, BigDecimal::add);
    return new ItemCriado(item.ambienteId(), valor, inicio, fim);
  }

  /** O banco recusa a sobreposição; aqui só traduzimos a recusa, sem consultar antes. */
  private void registrarOcupacoes(UUID espacoId, Reserva reserva, List<ItemCriado> criados) {
    List<Ocupacao> novas = new ArrayList<>();
    for (int i = 0; i < criados.size(); i++) {
      ItemCriado criado = criados.get(i);
      UUID itemId = reserva.getItens().get(i).getId();
      novas.add(new Ocupacao(espacoId, criado.ambienteId(), itemId, criado.inicio(), criado.fim()));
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
