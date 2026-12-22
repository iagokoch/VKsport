# Publicação em um servidor

Precisa de Docker, das portas 80 e 443 livres e de um domínio apontando para o servidor.

## Primeira vez

Todos os comandos rodam dentro de `deploy/`.

1. `cp .env.example .env && chmod 600 .env` e preencha. Deixe `VKSPORT_DONO_EMAIL` e `VKSPORT_DONO_SENHA` em branco e gere o id do Espaço com `uuidgen`.
2. `docker compose up -d --build` e espere `docker compose logs backend` mostrar `Started BackendApplication`.
3. Crie o Espaço com o id do passo 1:

   ```sh
   docker compose exec postgres psql -U vksport -d vksport -c \
     "INSERT INTO espaco (id, nome, slug, fuso) VALUES ('<id>', '<nome>', '<slug>', 'America/Sao_Paulo')"
   ```

4. Preencha `VKSPORT_DONO_EMAIL` e `VKSPORT_DONO_SENHA` e rode `docker compose up -d` de novo.
5. Com a conta criada, apague o valor de `VKSPORT_DONO_SENHA` no `.env` e rode `docker compose up -d` outra vez. Em branco, ou com outra senha, a conta não muda.
6. Rode `docker compose restart backup` para gerar um dump já com o Espaço e a conta. O da primeira subida tem só o esquema.

## Atualizar

`git pull --ff-only && docker compose pull --ignore-buildable && docker compose build --pull && docker compose up -d`

## Backup e restauração

O serviço `backup` grava um dump por dia em `deploy/backups/` e guarda 14 dias. Os arquivos ficam no próprio servidor, são do root e têm dados pessoais: copie-os com `sudo` para fora dele, cifrados.

Para restaurar: `sh restaurar.sh vksport-AAAAMMDDTHHMMSSZ.dump`

O banco anterior continua no servidor como `vksport_antes_<data>`, com os dados pessoais. Depois de conferir a restauração, apague-o: `docker compose exec backup dropdb vksport_antes_<data>`.

## Aviso de queda

O serviço `vigia` confere a aplicação e o endereço público a cada minuto e avisa no webhook quando ela cai e quando volta. Ele não percebe a queda do servidor inteiro.
