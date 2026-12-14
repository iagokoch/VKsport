package br.com.vksport.espaco.interno;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface HorarioRepository extends JpaRepository<Horario, UUID> {

  Optional<Horario> findByIdAndEspacoId(UUID id, UUID espacoId);

  List<Horario> findByEspacoIdAndAmbienteIdAndAtivoTrueAndIdIn(
      UUID espacoId, UUID ambienteId, Collection<UUID> ids);
}
