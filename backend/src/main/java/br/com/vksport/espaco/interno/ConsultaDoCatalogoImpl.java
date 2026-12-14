package br.com.vksport.espaco.interno;

import br.com.vksport.espaco.ConsultaDoCatalogo;
import br.com.vksport.espaco.EspacoConsultado;
import br.com.vksport.espaco.HorarioConsultado;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
class ConsultaDoCatalogoImpl implements ConsultaDoCatalogo {

  private final EspacoRepository espacos;
  private final HorarioRepository horarios;

  ConsultaDoCatalogoImpl(EspacoRepository espacos, HorarioRepository horarios) {
    this.espacos = espacos;
    this.horarios = horarios;
  }

  @Override
  public Optional<EspacoConsultado> buscarEspaco(String slug) {
    return espacos
        .findBySlug(slug)
        .map(espaco -> new EspacoConsultado(espaco.getId(), ZoneId.of(espaco.getFuso())));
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
                horario.getPreco()))
        .toList();
  }
}
