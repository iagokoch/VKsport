package br.com.vksport.reserva.interno;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface OcupacaoRepository extends JpaRepository<Ocupacao, UUID> {}
