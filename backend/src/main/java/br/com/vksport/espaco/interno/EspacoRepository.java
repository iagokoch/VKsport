package br.com.vksport.espaco.interno;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface EspacoRepository extends JpaRepository<Espaco, UUID> {

  Optional<Espaco> findBySlug(String slug);
}
