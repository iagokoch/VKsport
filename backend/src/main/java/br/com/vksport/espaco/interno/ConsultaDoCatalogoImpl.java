package br.com.vksport.espaco.interno;

import br.com.vksport.espaco.AmbienteConsultado;
import br.com.vksport.espaco.ConsultaDoCatalogo;
import br.com.vksport.espaco.EspacoConsultado;
import br.com.vksport.espaco.HorarioConsultado;
import br.com.vksport.espaco.RequisitoConsultado;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
class ConsultaDoCatalogoImpl implements ConsultaDoCatalogo {

  private final EspacoRepository espacos;
  private final AmbienteRepository ambientes;
  private final AmbienteRequisitoRepository requisitos;
  private final HorarioRepository horarios;

  ConsultaDoCatalogoImpl(
      EspacoRepository espacos,
      AmbienteRepository ambientes,
      AmbienteRequisitoRepository requisitos,
      HorarioRepository horarios) {
    this.espacos = espacos;
    this.ambientes = ambientes;
    this.requisitos = requisitos;
    this.horarios = horarios;
  }

  @Override
  public Optional<EspacoConsultado> buscarEspaco(String slug) {
    return espacos.findBySlug(slug).map(this::consultado);
  }

  @Override
  public Optional<AmbienteConsultado> buscarAmbiente(UUID espacoId, UUID ambienteId) {
    return ambientes
        .findByIdAndEspacoId(ambienteId, espacoId)
        .map(ambiente ->
            new AmbienteConsultado(
                ambiente.getId(),
                ambiente.getNome(),
                ambiente.getTipo(),
                ambiente.getModalidade(),
                requisitos.findByAmbienteId(ambiente.getId()).stream()
                    .map(requisito ->
                        new RequisitoConsultado(
                            requisito.getRequerAmbienteId(),
                            requisito.getRequerTipo(),
                            descrever(requisito)))
                    .toList()));
  }

  @Override
  public List<HorarioConsultado> buscarHorariosAtivos(
      UUID espacoId, UUID ambienteId, Collection<UUID> horarioIds) {
    return horarios
        .findByEspacoIdAndAmbienteIdAndAtivoTrueAndIdIn(espacoId, ambienteId, horarioIds)
        .stream()
        .map(horario ->
            new HorarioConsultado(
                horario.getId(),
                List.of(horario.getDias()),
                horario.getInicio(),
                horario.getFim(),
                horario.getPreco(),
                Map.copyOf(horario.getPrecosPorModalidade())))
        .toList();
  }

  private EspacoConsultado consultado(Espaco espaco) {
    return new EspacoConsultado(
        espaco.getId(), espaco.getNome(), espaco.getSlug(), ZoneId.of(espaco.getFuso()));
  }

  private String descrever(AmbienteRequisito requisito) {
    return requisito.getRequerTipo() != null
        ? requisito.getRequerTipo().descricao()
        : ambientes
            .findById(requisito.getRequerAmbienteId())
            .map(requerido -> "o Ambiente \"" + requerido.getNome() + "\"")
            .orElse("outro Ambiente");
  }

  @Override
  public Optional<EspacoConsultado> buscarEspaco(UUID id) {
    return espacos.findById(id).map(this::consultado);
  }

  @Override
  public List<AmbienteConsultado> listarAmbientes(UUID espacoId) {
    var lista = ambientes.findByEspacoIdOrderByNomeAscIdAsc(espacoId);
    var nomes =
        lista.stream()
            .collect(java.util.stream.Collectors.toMap(Ambiente::getId, Ambiente::getNome));
    var porAmbiente =
        requisitos.findByAmbienteIdIn(nomes.keySet()).stream()
            .collect(java.util.stream.Collectors.groupingBy(AmbienteRequisito::getAmbienteId));
    return lista.stream()
        .map(a ->
            new AmbienteConsultado(
                a.getId(),
                a.getNome(),
                a.getTipo(),
                a.getModalidade(),
                porAmbiente.getOrDefault(a.getId(), List.of()).stream()
                    .map(r ->
                        new RequisitoConsultado(
                            r.getRequerAmbienteId(),
                            r.getRequerTipo(),
                            r.getRequerTipo() != null
                                ? r.getRequerTipo().descricao()
                                : nomes.get(r.getRequerAmbienteId())))
                    .toList()))
        .toList();
  }

  @Override
  public Map<UUID, List<HorarioConsultado>> listarHorariosAtivos(UUID espacoId) {
    return horarios.listarAtivos(espacoId).stream()
        .collect(
            java.util.stream.Collectors.groupingBy(
                Horario::getAmbienteId,
                java.util.stream.Collectors.mapping(
                    h ->
                        new HorarioConsultado(
                            h.getId(),
                            List.of(h.getDias()),
                            h.getInicio(),
                            h.getFim(),
                            h.getPreco(),
                            Map.copyOf(h.getPrecosPorModalidade())),
                    java.util.stream.Collectors.toList())));
  }
}
