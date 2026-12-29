package br.com.vksport.reserva.interno;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface ReservaRepository extends JpaRepository<Reserva, UUID> {

  /**
   * Trava a linha até o fim da transação: aprovar, ajustar e cancelar a mesma reserva se
   * enfileiram, e nenhum regrava colunas lidas antes da alteração do outro.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<Reserva> findByIdAndEspacoId(UUID id, UUID espacoId);

  Optional<Reserva> findByTokenDoLink(String tokenDoLink);
}
