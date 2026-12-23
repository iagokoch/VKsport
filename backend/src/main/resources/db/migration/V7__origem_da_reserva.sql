-- RN-05: o valor só é ajustado na reserva lançada no painel. Até aqui só existia o link público, e o
-- padrão fica: a versão anterior da aplicação, que não conhece a coluna, só cria reserva do link.
ALTER TABLE reserva ADD COLUMN origem text NOT NULL DEFAULT 'LINK_PUBLICO'
    CHECK (origem IN ('LINK_PUBLICO', 'PAINEL'));
