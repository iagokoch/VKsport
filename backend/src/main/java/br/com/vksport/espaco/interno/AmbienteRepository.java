package br.com.vksport.espaco.interno;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface AmbienteRepository extends JpaRepository<Ambiente, UUID> {

  Optional<Ambiente> findByIdAndEspacoId(UUID id, UUID espacoId);
}
