package br.com.vksport.agenda.interno;

import br.com.vksport.compartilhado.ErroDeNegocio;
import br.com.vksport.espaco.AmbienteConsultado;
import br.com.vksport.espaco.ConsultaDoCatalogo;
import br.com.vksport.espaco.EspacoConsultado;
import br.com.vksport.espaco.HorarioConsultado;
import br.com.vksport.espaco.TipoDeAmbiente;
import br.com.vksport.reserva.ConsultaDeOcupacoes;
import br.com.vksport.reserva.OcupacaoConsultada;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class AgendaService {
  private final ConsultaDoCatalogo catalogo;
  private final ConsultaDeOcupacoes ocupacoes;
  private final Clock relogio;

  AgendaService(ConsultaDoCatalogo catalogo, ConsultaDeOcupacoes ocupacoes, Clock relogio) {
    this.catalogo = catalogo;
    this.ocupacoes = ocupacoes;
    this.relogio = relogio;
  }

  AgendaPublica publica(String slug, LocalDate data) {
    EspacoConsultado espaco =
        catalogo
            .buscarEspaco(slug)
            .orElseThrow(() -> ErroDeNegocio.naoEncontrado("Espaço não encontrado."));
    var ambientes = catalogo.listarAmbientes(espaco.id());
    var horarios = catalogo.listarHorariosAtivos(espaco.id());
    var ocupadas = ocupacoesDoDia(espaco, data);
    return new AgendaPublica(
        data,
        ambientes.stream()
            .map(a ->
                new AgendaPublica.Ambiente(
                    a.id(),
                    a.nome(),
                    a.tipo(),
                    a.modalidade(),
                    horariosDoDia(horarios, a.id(), data).stream()
                        .map(h -> horarioPublico(espaco, data, a, h, ambientes, ocupadas))
                        .toList()))
            .toList());
  }

  AgendaDoPainel painel(UUID espacoId, LocalDate data) {
    EspacoConsultado espaco =
        catalogo
            .buscarEspaco(espacoId)
            .orElseThrow(() -> ErroDeNegocio.naoEncontrado("Espaço não encontrado."));
    var ambientes = catalogo.listarAmbientes(espacoId);
    var horarios = catalogo.listarHorariosAtivos(espacoId);
    var ocupadas = ocupacoesDoDia(espaco, data);
    return new AgendaDoPainel(
        data,
        espaco.slug(),
        ambientes.stream()
            .map(a ->
                new AgendaDoPainel.Ambiente(
                    a.id(),
                    a.nome(),
                    a.tipo(),
                    a.modalidade(),
                    horariosDoDia(horarios, a.id(), data).stream()
                        .map(h -> {
                          var publico = horarioPublico(espaco, data, a, h, ambientes, ocupadas);
                          return new AgendaDoPainel.Horario(
                              h.id(),
                              h.inicio(),
                              h.fim(),
                              publico.ocupado(),
                              publico.preco(),
                              publico.quadrasDisponiveis());
                        })
                        .toList(),
                    ocupadas.stream()
                        .filter(o -> o.ambienteId().equals(a.id()))
                        .map(o ->
                            new AgendaDoPainel.Ocupacao(
                                o.reservaId(), o.inicio(), o.fim(), o.nome(), o.status()))
                        .toList()))
            .toList());
  }

  private List<OcupacaoConsultada> ocupacoesDoDia(EspacoConsultado espaco, LocalDate data) {
    return ocupacoes.buscarAtivas(
        espaco.id(),
        data.atStartOfDay(espaco.fuso()).toInstant(),
        data.plusDays(1).atStartOfDay(espaco.fuso()).toInstant());
  }

  private List<HorarioConsultado> horariosDoDia(
      Map<UUID, List<HorarioConsultado>> horarios, UUID ambiente, LocalDate data) {
    return horarios.getOrDefault(ambiente, List.of()).stream()
        .filter(h -> h.dias().contains(data.getDayOfWeek().getValue()))
        .toList();
  }

  private AgendaPublica.Horario horarioPublico(
      EspacoConsultado espaco,
      LocalDate data,
      AmbienteConsultado ambiente,
      HorarioConsultado horario,
      List<AmbienteConsultado> ambientes,
      List<OcupacaoConsultada> ocupadas) {
    Instant inicio = data.atTime(horario.inicio()).atZone(espaco.fuso()).toInstant();
    Instant fim = data.atTime(horario.fim()).atZone(espaco.fuso()).toInstant();
    boolean ocupado = ocupado(ambiente.id(), inicio, fim, ocupadas);
    List<AgendaPublica.Quadra> quadras = List.of();
    if (ambiente.tipo() == TipoDeAmbiente.SALAO) {
      quadras =
          ambientes.stream()
              .filter(a -> a.tipo() == TipoDeAmbiente.QUADRA)
              .filter(a ->
                  ambiente.requisitos().isEmpty()
                      || ambiente.requisitos().stream().anyMatch(r -> r.atendidoPor(a)))
              .filter(a -> !ocupado(a.id(), inicio, fim, ocupadas))
              .map(a ->
                  new AgendaPublica.Quadra(
                      a.id(),
                      a.nome(),
                      a.modalidade(),
                      horario.precosPorModalidade().get(a.modalidade())))
              .toList();
      ocupado = ocupado || quadras.isEmpty();
    }
    return new AgendaPublica.Horario(
        horario.id(),
        horario.inicio(),
        horario.fim(),
        ocupado,
        inicio.isBefore(relogio.instant()),
        horario.preco(),
        quadras);
  }

  private boolean ocupado(
      UUID ambiente, Instant inicio, Instant fim, List<OcupacaoConsultada> ocupadas) {
    return ocupadas.stream()
        .anyMatch(o ->
            o.ambienteId().equals(ambiente) && o.inicio().isBefore(fim) && o.fim().isAfter(inicio));
  }
}
