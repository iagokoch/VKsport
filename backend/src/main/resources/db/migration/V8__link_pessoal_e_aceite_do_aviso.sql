-- US-11 e US-13. Anuláveis: a reserva antiga não tem link, e o balcão não registra aceite.
ALTER TABLE reserva
    ADD COLUMN token_do_link text UNIQUE,
    ADD COLUMN aviso_aceito_em timestamptz;
