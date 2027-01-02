<picture>
  <source media="(prefers-color-scheme: dark)" srcset="brand/logos/svg/vk-sports-logo-horizontal-white-text.svg">
  <img alt="VK Sports" src="brand/logos/svg/vk-sports-logo-horizontal-navy-text.svg" height="56">
</picture>

[![ci](https://github.com/iagokoch/VKsport/actions/workflows/ci.yml/badge.svg)](https://github.com/iagokoch/VKsport/actions/workflows/ci.yml)

Sistema de reservas para arenas esportivas que alugam ambientes por horário: quadras de society, futsal e futevôlei, churrasqueiras e salão. A meta é que o horário só fique reservado depois de pago, com o dinheiro caindo direto na conta do dono da arena.

> **Em construção.** Há uma API de reservas; o front já mostra a agenda do link público, reserva, menos o salão, e acompanha a reserva pelo link pessoal. O balcão ainda não tem tela, e não há pagamento. Não está pronto para uso em produção.

## O que o sistema resolve

Hoje, boa parte das arenas toma reservas por WhatsApp e ligação, com agenda em caderno ou planilha. Isso gera reserva em duplicidade, horário bloqueado sem pagamento e nenhum cadastro de clientes. O VK Sports troca isso por:

- **Agenda única** para o balcão (dono e funcionário), pensada primeiro para o celular.
- **Link público** em que o jogador vê o que está livre ou ocupado e reserva.
- **Reserva com vários ambientes**: a churrasqueira ou o salão são reservados junto com uma quadra, num só pagamento.
- **Pacote de mensalista**, pago adiantado.
- **Vários fusos**: cada arena usa o seu (`America/Boa_Vista`, `America/Sao_Paulo`...).

## O que já funciona

Tudo pela API:

- **Link público:** dados do Espaço, agenda livre/ocupado, reserva com aceite do aviso de privacidade e link pessoal para o jogador acompanhá-la.
- **Balcão:** agenda, lançar reserva, marcar como paga, ajustar o valor, cancelar (inteira ou em parte) e gerar um link pessoal novo.
- **Cadastro:** Ambientes, Horários e requisitos pelo painel; carga inicial do Espaço por [arquivo JSON](deploy/espaco.exemplo.json).
- **Acesso:** login do dono, painel isolado por Espaço e limite de pedidos por IP.
- **Publicação:** configuração de um servidor com HTTPS, backup diário e aviso de queda, em [`deploy/`](deploy/README.md).

## Decisões de engenharia

| Decisão | Por quê |
| --- | --- |
| **Reserva dupla impossível no banco**: restrição `EXCLUDE` (com `btree_gist`) sobre o intervalo de cada ambiente | Verificar no código não resiste a duas requisições simultâneas. O banco recusa, e a API traduz a recusa em `409` |
| **Monólito modular** (Spring Modulith) | Um só processo para operar, com fronteiras entre módulos verificadas por teste. Se uma fronteira for violada, o build quebra |
| **Testes contra Postgres real** (Testcontainers) | Constraint de exclusão, `uuidv7()` e fuso se comportam diferente em bancos em memória |
| **Instantes em UTC, fuso por arena** | Os horários são gravados em `timestamptz` e interpretados no fuso do espaço, com `Clock` injetável para testar |
| **Esquema só por migração** (Flyway) | O Hibernate apenas valida o esquema, nunca o cria |
| **Dinheiro em `numeric(10,2)` / `BigDecimal`** | Sem ponto flutuante; o valor da reserva é gravado na criação |
| **Erros em Problem Details (RFC 9457)** | Formato padrão, com mensagens em português |
| **Agenda pública sem dados pessoais** | A agenda mostra só livre ou ocupado; nenhum endpoint público devolve nome ou WhatsApp |

## Stack

- **Backend:** Java 21, Spring Boot 4.2, Spring Data JPA, Spring Modulith, Flyway
- **Banco:** PostgreSQL 18
- **Testes:** JUnit, Testcontainers
- **Qualidade:** Spotless (formatação) e verificação das fronteiras entre módulos, ambas no `verify`
- **CI:** GitHub Actions
- **Frontend:** React, TypeScript, Vite, Tailwind; ESLint, Prettier e Vitest

## Estrutura

```
backend/    API em Spring Boot, em módulos: acesso, espaco, reserva, agenda, compartilhado
frontend/   telas em React (por enquanto, a agenda do link público)
deploy/     publicação em um servidor (Docker Compose e Caddy)
brand/      identidade visual (logos, ícones, fontes, tokens de cor e tipografia)
compose.yaml  Postgres 18 para desenvolvimento
```

Os módulos ficam em `backend/src/main/java/br/com/vksport/`. Cada um expõe uma interface pública pequena e guarda o resto em pacotes internos.

## Rodando localmente

Pré-requisitos: JDK 21 e Docker; Node 24 para o front.

```sh
cp .env.example .env        # troque a senha do banco
docker compose up -d        # Postgres na porta 5433
cd backend
sh ./mvnw verify            # formatação, fronteiras e testes
```

Para formatar o código: `sh ./mvnw spotless:apply`.

Para subir a aplicação com um Espaço de demonstração (`arena-demo`), na porta 8080:

```sh
sh ./mvnw spring-boot:test-run -Dspring-boot.run.profiles=demo
```

Para entrar no painel, defina antes `VKSPORT_DONO_EMAIL` e `VKSPORT_DONO_SENHA` no ambiente.

Para abrir o front:

```sh
cd frontend
npm ci --ignore-scripts
npm run dev
```

Com a aplicação de demonstração no ar, a agenda da arena fica em `/arena-demo`.

Para conferi-lo: `npm run lint`, `npm test` e `npm run build`.

## Roteiro

1. Estrutura do projeto, banco e testes automáticos — **pronto**
2. Módulo `espaco`: ambientes, modalidades, horários, preços, fuso — **pronto**
3. Reserva com vários ambientes e a restrição contra reserva dupla — **pronto**
4. Agenda pública e do balcão — **pronto** na API
5. Frontend (React + TypeScript) — base e agenda do link público **prontas**; seguem reservar pelo link e o balcão
6. Pagamento por Pix e pacote de mensalista

## Licença e marca

Ver o arquivo `LICENSE`. O nome VK Sports e os arquivos em `brand/` não estão cobertos pela licença do código. As fontes em `brand/fonts/` são de terceiros, sob a licença `OFL.txt` da mesma pasta.
