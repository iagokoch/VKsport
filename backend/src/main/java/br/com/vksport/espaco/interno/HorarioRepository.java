package br.com.vksport.espaco.interno;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface HorarioRepository extends JpaRepository<Horario, UUID> {

  Optional<Horario> findByIdAndEspacoId(UUID id, UUID espacoId);
}
