package br.com.vksport.espaco.interno;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface AmbienteRequisitoRepository extends JpaRepository<AmbienteRequisito, UUID> {

  List<AmbienteRequisito> findByAmbienteIdIn(java.util.Collection<UUID> ids);

  List<AmbienteRequisito> findByAmbienteId(UUID ambienteId);
}
