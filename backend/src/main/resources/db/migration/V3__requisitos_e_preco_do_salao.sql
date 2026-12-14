-- Um Ambiente pode exigir outro na mesma reserva: um específico (a quadra da churrasqueira)
-- ou qualquer um de um tipo (qualquer quadra para o salão). Várias linhas valem como alternativas.
CREATE TABLE ambiente_requisito (
    id uuid PRIMARY KEY DEFAULT uuidv7(),
    ambiente_id uuid NOT NULL REFERENCES ambiente (id),
    requer_ambiente_id uuid REFERENCES ambiente (id),
    requer_tipo text CHECK (requer_tipo IN ('QUADRA', 'CHURRASQUEIRA', 'PISCINA', 'SALAO', 'OUTRO')),
    CONSTRAINT requisito_um_so_alvo CHECK ((requer_ambiente_id IS NULL) <> (requer_tipo IS NULL)),
    CONSTRAINT requisito_nao_exige_a_si_mesmo CHECK (requer_ambiente_id IS DISTINCT FROM ambiente_id)
);

CREATE INDEX ambiente_requisito_ambiente_idx ON ambiente_requisito (ambiente_id);

-- Preço fechado do salão por modalidade da quadra incluída.
CREATE TABLE horario_preco_modalidade (
    horario_id uuid NOT NULL REFERENCES horario (id),
    modalidade text NOT NULL CHECK (modalidade IN ('SOCIETY', 'FUTSAL', 'FUTEVOLEI')),
    preco numeric(10, 2) NOT NULL CHECK (preco >= 0),
    PRIMARY KEY (horario_id, modalidade)
);

-- O Horário do salão não tem preço único; quem garante "um ou outro" é o CatalogoService.
ALTER TABLE horario ALTER COLUMN preco DROP NOT NULL;
