-- Catálogo de uma arena: Espaço, Ambientes e Horários (US-02, RN-02, RN-03).

-- Operador && e índice GiST para a lista de dias da semana de um Horário.
CREATE EXTENSION IF NOT EXISTS intarray;

-- O Postgres não traz intervalo de horas do dia; a RN-02 precisa dele para comparar Horários.
CREATE TYPE faixa_horaria AS RANGE (subtype = time);

CREATE TABLE espaco (
    id uuid PRIMARY KEY DEFAULT uuidv7(),
    nome text NOT NULL,
    slug text NOT NULL UNIQUE,
    fuso text NOT NULL,
    criado_em timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE ambiente (
    id uuid PRIMARY KEY DEFAULT uuidv7(),
    espaco_id uuid NOT NULL REFERENCES espaco (id),
    nome text NOT NULL,
    tipo text NOT NULL CHECK (tipo IN ('QUADRA', 'CHURRASQUEIRA', 'PISCINA', 'SALAO', 'OUTRO')),
    modalidade text CHECK (modalidade IN ('SOCIETY', 'FUTSAL', 'FUTEVOLEI')),
    criado_em timestamptz NOT NULL DEFAULT now(),
    -- A modalidade existe só para quadra, e toda quadra tem uma.
    CONSTRAINT ambiente_modalidade_so_para_quadra
        CHECK ((tipo = 'QUADRA') = (modalidade IS NOT NULL))
);

CREATE INDEX ambiente_espaco_idx ON ambiente (espaco_id);

CREATE TABLE horario (
    id uuid PRIMARY KEY DEFAULT uuidv7(),
    espaco_id uuid NOT NULL REFERENCES espaco (id),
    ambiente_id uuid NOT NULL REFERENCES ambiente (id),
    -- 1 = segunda ... 7 = domingo
    dias int[] NOT NULL,
    inicio time NOT NULL,
    fim time NOT NULL,
    preco numeric(10, 2) NOT NULL,
    ativo boolean NOT NULL DEFAULT true,
    criado_em timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT horario_fim_depois_do_inicio CHECK (fim > inicio),
    CONSTRAINT horario_preco_nao_negativo CHECK (preco >= 0),
    CONSTRAINT horario_dias_validos
        CHECK (cardinality(dias) > 0 AND dias <@ ARRAY[1, 2, 3, 4, 5, 6, 7]),
    -- RN-02: dois Horários ativos do mesmo Ambiente não dividem dia e hora.
    -- Com '[)', um Horário que termina às 19:30 não conflita com outro que começa às 19:30.
    CONSTRAINT horario_sem_sobreposicao EXCLUDE USING gist (
        ambiente_id WITH =,
        dias gist__int_ops WITH &&,
        faixa_horaria(inicio, fim, '[)') WITH &&
    ) WHERE (ativo)
);

CREATE INDEX horario_espaco_idx ON horario (espaco_id);
