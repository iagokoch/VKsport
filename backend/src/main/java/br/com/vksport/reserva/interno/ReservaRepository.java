package br.com.vksport.reserva.interno;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ReservaRepository extends JpaRepository<Reserva, UUID> {

  Optional<Reserva> findByIdAndEspacoId(UUID id, UUID espacoId);
}
