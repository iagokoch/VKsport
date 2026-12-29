# Publicação em um servidor

Precisa de Docker, das portas 80 e 443 livres e de um domínio apontando para o servidor.

## Primeira vez

Todos os comandos rodam dentro de `deploy/`.

1. `cp .env.example .env && chmod 600 .env` e preencha, inclusive `VKSPORT_DONO_EMAIL` e `VKSPORT_DONO_SENHA`. Gere o id do Espaço com `uuidgen`.
2. `cp espaco.exemplo.json espaco.json` e descreva o Espaço: nome, `slug` do link público, fuso, Ambientes, Horários, preços (o salão tem um por modalidade) e requisitos (`ambiente`, pelo nome, ou `tipo`). O Git ignora o arquivo.
3. Carregue o Espaço e a conta do dono. O contêiner não roda como root, então o arquivo precisa ser legível por outros usuários (`chmod 644 espaco.json`).

   ```sh
   docker compose run --rm --build -v "$PWD/espaco.json:/dados/espaco.json:ro" \
     backend --vksport.espaco.arquivo=/dados/espaco.json
   ```

   O comando termina sozinho. Se recusar o arquivo, aponta o item e o motivo e não grava nada. A carga é só a inicial: repetida, não altera o Espaço que já existe.
4. `docker compose up -d --build` e espere `docker compose logs backend` mostrar `Started BackendApplication`.
5. Apague o valor de `VKSPORT_DONO_SENHA` no `.env` e rode `docker compose up -d` outra vez. Em branco, ou com outra senha, a conta não muda.
6. Rode `docker compose restart backup` para gerar um dump já com o Espaço e a conta. O da primeira subida tem só o esquema.

## Atualizar

`git pull --ff-only && docker compose pull --ignore-buildable && docker compose build --pull && docker compose up -d`

## Backup e restauração

O serviço `backup` grava um dump por dia em `deploy/backups/` e guarda 14 dias. Os arquivos ficam no próprio servidor, são do root e têm dados pessoais: copie-os com `sudo` para fora dele, cifrados.

Para restaurar: `sh restaurar.sh vksport-AAAAMMDDTHHMMSSZ.dump`

O banco anterior continua no servidor como `vksport_antes_<data>`, com os dados pessoais. Depois de conferir a restauração, apague-o: `docker compose exec backup dropdb vksport_antes_<data>`.

## Aviso de queda

O serviço `vigia` confere a aplicação e o endereço público a cada minuto e avisa no webhook quando ela cai e quando volta. Ele não percebe a queda do servidor inteiro.
