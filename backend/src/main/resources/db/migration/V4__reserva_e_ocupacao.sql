CREATE TABLE reserva (
    id uuid PRIMARY KEY DEFAULT uuidv7(),
    espaco_id uuid NOT NULL REFERENCES espaco (id),
    -- Data no fuso do Espaço.
    data date NOT NULL,
    nome text NOT NULL,
    whatsapp text NOT NULL,
    valor numeric(10, 2) NOT NULL CHECK (valor >= 0),
    status text NOT NULL DEFAULT 'AGUARDANDO_PAGAMENTO'
        CHECK (status IN ('AGUARDANDO_PAGAMENTO', 'PAGA', 'CANCELADA', 'EXPIRADA', 'NAO_REALIZADA')),
    criado_em timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX reserva_espaco_idx ON reserva (espaco_id);

-- Um item por Ambiente da reserva.
CREATE TABLE reserva_ambiente (
    id uuid PRIMARY KEY DEFAULT uuidv7(),
    reserva_id uuid NOT NULL REFERENCES reserva (id),
    ambiente_id uuid NOT NULL REFERENCES ambiente (id),
    valor numeric(10, 2) NOT NULL CHECK (valor >= 0),
    ativo boolean NOT NULL DEFAULT true
);

CREATE INDEX reserva_ambiente_reserva_idx ON reserva_ambiente (reserva_id);

-- Quais Horários cada item ocupa.
CREATE TABLE reserva_horario (
    reserva_ambiente_id uuid NOT NULL REFERENCES reserva_ambiente (id),
    horario_id uuid NOT NULL REFERENCES horario (id),
    PRIMARY KEY (reserva_ambiente_id, horario_id)
);

-- RN-06: reserva dupla é impossível. Dois intervalos ativos do mesmo Ambiente não se sobrepõem.
CREATE TABLE ocupacao (
    id uuid PRIMARY KEY DEFAULT uuidv7(),
    espaco_id uuid NOT NULL REFERENCES espaco (id),
    ambiente_id uuid NOT NULL REFERENCES ambiente (id),
    reserva_ambiente_id uuid NOT NULL REFERENCES reserva_ambiente (id),
    inicio timestamptz NOT NULL,
    fim timestamptz NOT NULL,
    ativa boolean NOT NULL DEFAULT true,
    CONSTRAINT ocupacao_fim_depois_do_inicio CHECK (fim > inicio),
    CONSTRAINT ocupacao_sem_sobreposicao EXCLUDE USING gist (
        ambiente_id WITH =,
        tstzrange(inicio, fim, '[)') WITH &&
    ) WHERE (ativa)
);
