-- Quem entra no painel, sempre ligado a um Espaço (RN-31).
CREATE TABLE conta (
    id uuid PRIMARY KEY DEFAULT uuidv7(),
    espaco_id uuid NOT NULL REFERENCES espaco (id),
    email text NOT NULL UNIQUE CHECK (email = lower(email)),
    senha_hash text NOT NULL,
    criado_em timestamptz NOT NULL DEFAULT now()
);
