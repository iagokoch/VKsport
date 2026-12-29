package br.com.vksport.reserva.interno;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface OcupacaoRepository extends JpaRepository<Ocupacao, UUID> {

  /**
   * Enfileira até o fim da transação as criações de um Espaço. Sem a fila, duas esperam uma pela
   * outra, o banco aborta uma por deadlock e a recusa pode citar um Horário que fica livre.
   */
  @Query(
      value = "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(CAST(:espacoId AS text), 0))",
      nativeQuery = true)
  int enfileirarCriacoes(UUID espacoId);

  /** Inclui as inativas: o item cancelado continua mostrando quando seria. */
  List<Ocupacao> findByReservaAmbienteIdIn(Collection<UUID> itemIds);

  /** Libera os intervalos dos itens: o salão e a quadra incluída pertencem ao mesmo item. */
  @Modifying
  @Query("update Ocupacao o set o.ativa = false where o.reservaAmbienteId in :itemIds")
  void desativarDosItens(Collection<UUID> itemIds);
}
