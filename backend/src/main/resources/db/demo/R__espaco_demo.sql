-- Espaço de demonstração, só para desenvolvimento (perfil "demo"). Roda de novo se este arquivo mudar.
INSERT INTO espaco (id, nome, slug, fuso)
VALUES ('0198f0a0-0000-7000-8000-000000000001', 'Arena Demo', 'arena-demo', 'America/Sao_Paulo')
ON CONFLICT (id) DO NOTHING;
