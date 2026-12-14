package br.com.vksport.espaco.interno;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface AmbienteRequisitoRepository extends JpaRepository<AmbienteRequisito, UUID> {}
