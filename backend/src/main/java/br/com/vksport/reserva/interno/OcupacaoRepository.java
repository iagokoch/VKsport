package br.com.vksport.reserva.interno;

import java.util.Collection;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface OcupacaoRepository extends JpaRepository<Ocupacao, UUID> {

  /** Libera os intervalos dos itens: o salão e a quadra incluída pertencem ao mesmo item. */
  @Modifying
  @Query("update Ocupacao o set o.ativa = false where o.reservaAmbienteId in :itemIds")
  void desativarDosItens(Collection<UUID> itemIds);
}
