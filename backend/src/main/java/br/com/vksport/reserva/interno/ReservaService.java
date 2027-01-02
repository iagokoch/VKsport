package br.com.vksport.reserva.interno;

import br.com.vksport.compartilhado.ErroDeNegocio;
import br.com.vksport.espaco.AmbienteConsultado;
import br.com.vksport.espaco.ConsultaDoCatalogo;
import br.com.vksport.espaco.EspacoConsultado;
import br.com.vksport.espaco.HorarioConsultado;
import br.com.vksport.espaco.RequisitoConsultado;
import br.com.vksport.espaco.TipoDeAmbiente;
import br.com.vksport.reserva.interno.NovaReserva.ItemDaReserva;
import br.com.vksport.reserva.interno.ReservaCriada.ItemCriado;
import br.com.vksport.reserva.interno.ReservaDoJogador.ItemDoJogador;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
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

  /** O pedido do link público sempre nasce aguardando pagamento. */
  @Transactional
  ReservaCriada criar(String slug, NovaReserva nova) {
    EspacoConsultado espaco = exigirEspaco(catalogo.buscarEspaco(slug));
    if (!Boolean.TRUE.equals(nova.aceitouAvisoDePrivacidade())) {
      throw ErroDeNegocio.regraViolada("Para reservar, é preciso aceitar o aviso de privacidade.");
    }
    return registrar(
        espaco,
        nova,
        StatusDaReserva.AGUARDANDO_PAGAMENTO,
        OrigemDaReserva.LINK_PUBLICO,
        relogio.instant());
  }

  /** O balcão segue as mesmas regras do link público, no Espaço da conta. */
  @Transactional
  ReservaCriada lancarNoBalcao(UUID espacoId, NovaReservaDoBalcao lancamento) {
    return registrar(
        exigirEspaco(catalogo.buscarEspaco(espacoId)),
        lancamento.pedido(),
        lancamento.status(),
        OrigemDaReserva.PAINEL,
        null);
  }

  private EspacoConsultado exigirEspaco(Optional<EspacoConsultado> espaco) {
    return espaco.orElseThrow(() -> ErroDeNegocio.naoEncontrado("Espaço não encontrado."));
  }

  /** Tudo ou nada: se um item falha, a transação desfaz a reserva inteira. */
  private ReservaCriada registrar(
      EspacoConsultado espaco,
      NovaReserva nova,
      StatusDaReserva status,
      OrigemDaReserva origem,
      Instant avisoAceitoEm) {
    exigirHorariosSemRepeticao(nova.itens());
    List<AmbienteConsultado> ambientes =
        nova.itens().stream().map(item -> buscarAmbiente(espaco.id(), item.ambienteId())).toList();
    List<ItemValidado> validados = new ArrayList<>();
    List<ReservaAmbiente> itens = new ArrayList<>();
    for (int i = 0; i < nova.itens().size(); i++) {
      ItemDaReserva item = nova.itens().get(i);
      AmbienteConsultado ambiente = ambientes.get(i);
      AmbienteConsultado incluida = buscarQuadraIncluida(espaco, item, ambiente);
      exigirDependencias(ambiente, incluida, ambientes);
      ItemValidado validado = validarItem(espaco, nova.data(), item, ambiente, incluida);
      validados.add(validado);
      itens.add(new ReservaAmbiente(ambiente.id(), validado.criado().valor(), item.horarioIds()));
    }
    List<ItemCriado> criados = validados.stream().map(ItemValidado::criado).toList();
    BigDecimal valor =
        criados.stream().map(ItemCriado::valor).reduce(BigDecimal.ZERO, BigDecimal::add);
    Reserva reserva =
        new Reserva(
            espaco.id(), nova.data(), nova.nome(), nova.whatsapp(), valor, status, origem, itens);
    TokenDoLink token = TokenDoLink.novo();
    reserva.usarLink(token);
    reserva.registrarAceite(avisoAceitoEm);
    reservas.saveAndFlush(reserva);
    registrarOcupacoes(espaco, nova.data(), reserva, validados);
    List<ItemCriado> comIds =
        IntStream.range(0, criados.size())
            .mapToObj(i -> criados.get(i).comId(reserva.getItens().get(i).getId()))
            .toList();
    return new ReservaCriada(reserva.getId(), valor, reserva.getStatus(), comIds, token);
  }

  /** Sem isto, o banco recusa o segundo e o erro diz que outra pessoa reservou. */
  private void exigirHorariosSemRepeticao(List<ItemDaReserva> itens) {
    List<UUID> horarioIds = itens.stream().flatMap(item -> item.horarioIds().stream()).toList();
    if (horarioIds.stream().distinct().count() != horarioIds.size()) {
      throw ErroDeNegocio.regraViolada("O mesmo Horário aparece mais de uma vez no pedido.");
    }
  }

  @Transactional(readOnly = true)
  ReservaDoJogador consultarPeloLink(String token) {
    Reserva reserva =
        reservas
            .findByTokenDoLink(token)
            .orElseThrow(() -> ErroDeNegocio.naoEncontrado("Reserva não encontrada."));
    EspacoConsultado espaco = exigirEspaco(catalogo.buscarEspaco(reserva.getEspacoId()));
    // O salão tem duas ocupações por item, a dele e a da quadra, no mesmo intervalo.
    Map<UUID, Ocupacao> intervalos =
        ocupacoes
            .findByReservaAmbienteIdIn(
                reserva.getItens().stream().map(ReservaAmbiente::getId).toList())
            .stream()
            .collect(
                Collectors.toMap(
                    Ocupacao::getReservaAmbienteId, Function.identity(), (uma, outra) -> uma));
    List<ItemDoJogador> itens =
        reserva.getItens().stream()
            .map(item -> itemDoJogador(espaco.id(), item, intervalos.get(item.getId())))
            .sorted(Comparator.comparing(ItemDoJogador::inicio))
            .toList();
    return new ReservaDoJogador(
        espaco.nome(),
        espaco.slug(),
        reserva.getData(),
        espaco.fuso().getId(),
        reserva.getStatus(),
        reserva.getValor(),
        itens);
  }

  private ItemDoJogador itemDoJogador(UUID espacoId, ReservaAmbiente item, Ocupacao intervalo) {
    return new ItemDoJogador(
        buscarAmbiente(espacoId, item.getAmbienteId()).nome(),
        intervalo.getInicio(),
        intervalo.getFim(),
        !item.isAtivo());
  }

  @Transactional
  TokenDoLink gerarLink(UUID espacoId, UUID reservaId) {
    Reserva reserva = buscarReserva(espacoId, reservaId);
    TokenDoLink token = TokenDoLink.novo();
    reserva.usarLink(token);
    return token;
  }

  @Transactional
  void ajustarValor(UUID espacoId, UUID reservaId, BigDecimal novoValor) {
    Reserva reserva = buscarReserva(espacoId, reservaId);
    if (reserva.getOrigem() != OrigemDaReserva.PAINEL) {
      throw ErroDeNegocio.regraViolada(
          "Só uma reserva lançada no painel pode ter o valor ajustado.");
    }
    if (reserva.getStatus() != StatusDaReserva.AGUARDANDO_PAGAMENTO) {
      throw ErroDeNegocio.regraViolada(
          "Só uma reserva aguardando pagamento pode ter o valor ajustado.");
    }
    reserva.ajustarValor(novoValor);
  }

  @Transactional
  void aprovar(UUID espacoId, UUID reservaId) {
    Reserva reserva = buscarReserva(espacoId, reservaId);
    if (reserva.getStatus() != StatusDaReserva.AGUARDANDO_PAGAMENTO) {
      throw ErroDeNegocio.regraViolada("Só uma reserva aguardando pagamento pode ser aprovada.");
    }
    reserva.aprovar();
  }

  /**
   * Sem {@code itensDoCancelamento}, cancela a reserva inteira; com ele, só esses itens. Os que
   * sobram precisam continuar atendendo às dependências. Enquanto ela não foi paga, o valor perde o
   * preço dos itens cancelados; depois de paga, a diferença seria um reembolso.
   */
  @Transactional
  void cancelar(UUID espacoId, UUID reservaId, Set<UUID> itensDoCancelamento) {
    Reserva reserva = buscarReserva(espacoId, reservaId);
    if (reserva.getStatus() == StatusDaReserva.CANCELADA) {
      throw ErroDeNegocio.regraViolada("Essa reserva já foi cancelada.");
    }
    List<ReservaAmbiente> ativos =
        reserva.getItens().stream().filter(ReservaAmbiente::isAtivo).toList();
    List<ReservaAmbiente> cancelados =
        itensDoCancelamento == null
            ? ativos
            : ativos.stream().filter(item -> itensDoCancelamento.contains(item.getId())).toList();
    if (itensDoCancelamento != null && cancelados.size() != itensDoCancelamento.size()) {
      throw ErroDeNegocio.regraViolada(
          "Algum item não pertence a essa reserva ou já foi cancelado.");
    }
    List<ReservaAmbiente> restantes =
        ativos.stream().filter(item -> !cancelados.contains(item)).toList();
    exigirDependenciasDosRestantes(espacoId, restantes);
    cancelados.forEach(ReservaAmbiente::cancelar);
    ocupacoes.desativarDosItens(cancelados.stream().map(ReservaAmbiente::getId).toList());
    if (restantes.isEmpty()) {
      reserva.cancelar();
    } else if (reserva.getStatus() == StatusDaReserva.AGUARDANDO_PAGAMENTO) {
      reserva.descontar(
          cancelados.stream()
              .map(ReservaAmbiente::getValor)
              .reduce(BigDecimal.ZERO, BigDecimal::add));
    }
  }

  private Reserva buscarReserva(UUID espacoId, UUID reservaId) {
    return reservas
        .findByIdAndEspacoId(reservaId, espacoId)
        .orElseThrow(() -> ErroDeNegocio.naoEncontrado("Reserva não encontrada."));
  }

  /**
   * O salão depende da própria quadra incluída, que sai junto com ele; os demais, de outros itens.
   */
  private void exigirDependenciasDosRestantes(UUID espacoId, List<ReservaAmbiente> restantes) {
    List<AmbienteConsultado> ambientes =
        restantes.stream().map(item -> buscarAmbiente(espacoId, item.getAmbienteId())).toList();
    ambientes.stream()
        .filter(ambiente -> ambiente.tipo() != TipoDeAmbiente.SALAO)
        .forEach(ambiente -> exigirDependencias(ambiente, null, ambientes));
  }

  private AmbienteConsultado buscarAmbiente(UUID espacoId, UUID ambienteId) {
    return catalogo
        .buscarAmbiente(espacoId, ambienteId)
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
    AmbienteConsultado quadra = buscarAmbiente(espaco.id(), item.quadraIncluidaId());
    if (quadra.tipo() != TipoDeAmbiente.QUADRA) {
      throw ErroDeNegocio.regraViolada("A quadra incluída precisa ser uma quadra.");
    }
    return quadra;
  }

  /**
   * Satisfaz o requisito: a quadra incluída, se o item for um salão; senão, outro item da reserva.
   */
  private void exigirDependencias(
      AmbienteConsultado ambiente, AmbienteConsultado incluida, List<AmbienteConsultado> todos) {
    if (ambiente.requisitos().isEmpty()) {
      return;
    }
    boolean atendido =
        (incluida != null
                ? Stream.of(incluida)
                : todos.stream().filter(outro -> !outro.id().equals(ambiente.id())))
            .anyMatch(candidato ->
                ambiente.requisitos().stream()
                    .anyMatch(requisito -> requisito.atendidoPor(candidato)));
    if (!atendido) {
      String exigido =
          ambiente.requisitos().stream()
              .map(RequisitoConsultado::descricao)
              .collect(Collectors.joining(" ou "));
      throw ErroDeNegocio.regraViolada(
          "Esse Ambiente só pode ser reservado junto com " + exigido + ".");
    }
  }

  /** O item aceito, com o que ele trava: os Ambientes e, em ordem, os Horários. */
  private record ItemValidado(
      ItemCriado criado, List<AmbienteConsultado> travados, List<HorarioConsultado> horarios) {}

  private ItemValidado validarItem(
      EspacoConsultado espaco,
      LocalDate data,
      ItemDaReserva item,
      AmbienteConsultado ambiente,
      AmbienteConsultado incluida) {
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
    Instant inicio = instante(espaco, data, horarios.getFirst().inicio());
    Instant fim = instante(espaco, data, horarios.getLast().fim());
    if (inicio.isBefore(relogio.instant())) {
      throw ErroDeNegocio.regraViolada("Não é possível reservar um horário que já passou.");
    }
    BigDecimal valor =
        horarios.stream()
            .map(horario -> preco(horario, incluida))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    ItemCriado criado =
        new ItemCriado(
            null, ambiente.id(), incluida == null ? null : incluida.id(), valor, inicio, fim);
    List<AmbienteConsultado> travados =
        incluida == null ? List.of(ambiente) : List.of(ambiente, incluida);
    return new ItemValidado(criado, travados, horarios);
  }

  private Instant instante(EspacoConsultado espaco, LocalDate data, LocalTime hora) {
    return data.atTime(hora).atZone(espaco.fuso()).toInstant();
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

  private void registrarOcupacoes(
      EspacoConsultado espaco, LocalDate data, Reserva reserva, List<ItemValidado> validados) {
    ocupacoes.enfileirarCriacoes(espaco.id());
    for (int i = 0; i < validados.size(); i++) {
      UUID itemId = reserva.getItens().get(i).getId();
      ItemValidado validado = validados.get(i);
      for (AmbienteConsultado ambiente : validado.travados()) {
        ocupar(espaco, data, itemId, ambiente, validado.horarios());
      }
    }
  }

  /**
   * Uma ocupação por Ambiente do item, estendida um Horário por vez: assim o banco recusa
   * exatamente o Horário em conflito, sem consultar antes.
   */
  private void ocupar(
      EspacoConsultado espaco,
      LocalDate data,
      UUID itemId,
      AmbienteConsultado ambiente,
      List<HorarioConsultado> horarios) {
    HorarioConsultado primeiro = horarios.getFirst();
    Ocupacao ocupacao =
        new Ocupacao(
            espaco.id(),
            ambiente.id(),
            itemId,
            instante(espaco, data, primeiro.inicio()),
            instante(espaco, data, primeiro.fim()));
    for (HorarioConsultado horario : horarios) {
      ocupacao.estenderAte(instante(espaco, data, horario.fim()));
      gravar(ocupacao, ambiente, horario);
    }
  }

  /** O banco recusa a sobreposição; aqui só traduzimos a recusa. */
  private void gravar(Ocupacao ocupacao, AmbienteConsultado ambiente, HorarioConsultado horario) {
    try {
      ocupacoes.saveAndFlush(ocupacao);
    } catch (DataIntegrityViolationException erro) {
      String causa = NestedExceptionUtils.getMostSpecificCause(erro).getMessage();
      if (causa == null || !causa.contains(RESTRICAO_DE_SOBREPOSICAO)) {
        throw erro;
      }
      throw horarioJaReservado(ambiente, horario);
    }
  }

  private ErroDeNegocio horarioJaReservado(AmbienteConsultado ambiente, HorarioConsultado horario) {
    return ErroDeNegocio.conflito(
        "%s, das %s às %s: esse horário acabou de ser reservado por outra pessoa."
            .formatted(ambiente.nome(), horario.inicio(), horario.fim()));
  }
}
