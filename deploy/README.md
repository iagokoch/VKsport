# Publicação em um servidor

Precisa de Docker, das portas 80 e 443 livres e de um domínio apontando para o servidor. Publique só depois de o login do painel (#53) estar na `main`.

## Primeira vez

1. `cp .env.example .env` e preencha. Deixe `VKSPORT_DONO_EMAIL` e `VKSPORT_DONO_SENHA` em branco e gere o id do Espaço com `uuidgen`.
2. `docker compose up -d --build`
3. Crie o Espaço com o id do passo 1:

   ```sh
   docker compose exec postgres psql -U vksport -d vksport -c \
     "INSERT INTO espaco (id, nome, slug, fuso) VALUES ('<id>', '<nome>', '<slug>', 'America/Sao_Paulo')"
   ```

4. Preencha `VKSPORT_DONO_EMAIL` e `VKSPORT_DONO_SENHA` e rode `docker compose up -d` de novo.

## Atualizar

`git pull --ff-only && docker compose up -d --build`

## Backup e restauração

O serviço `backup` grava um dump por dia em `deploy/backups/` e guarda 14 dias. Os arquivos ficam no próprio servidor: copie-os para fora dele.

Para restaurar: `sh restaurar.sh vksport-AAAAMMDDTHHMMSSZ.dump`

## Aviso de queda

O serviço `vigia` confere a aplicação a cada minuto e avisa no webhook quando ela cai e quando volta. Ele não percebe a queda do servidor inteiro.
