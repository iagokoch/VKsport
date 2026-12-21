package br.com.vksport.espaco.interno;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface HorarioRepository extends JpaRepository<Horario, UUID> {

  @org.springframework.data.jpa.repository.Query(
      "select distinct h from Horario h left join fetch h.precosPorModalidade where h.espacoId = :espacoId and h.ativo = true order by h.inicio, h.fim, h.id")
  List<Horario> listarAtivos(UUID espacoId);

  Optional<Horario> findByIdAndEspacoId(UUID id, UUID espacoId);

  List<Horario> findByEspacoIdAndAmbienteIdAndAtivoTrueAndIdIn(
      UUID espacoId, UUID ambienteId, Collection<UUID> ids);
}
