package br.com.vksport.espaco;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** O que os outros módulos podem perguntar ao catálogo da arena. */
public interface ConsultaDoCatalogo {

  Optional<EspacoConsultado> buscarEspaco(String slug);

  Optional<AmbienteConsultado> buscarAmbiente(UUID espacoId, UUID ambienteId);

  /** Só devolve Horários ativos do Ambiente informado, no Espaço informado. */
  List<HorarioConsultado> buscarHorariosAtivos(
      UUID espacoId, UUID ambienteId, Collection<UUID> horarioIds);
}
