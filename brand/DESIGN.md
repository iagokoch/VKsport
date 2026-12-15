# VK Sports: guia de marca

Leia este arquivo antes de criar ou mudar qualquer tela. Os valores vivem em `tokens/tokens.json`; não escreva cor, tamanho, raio ou sombra fora dos tokens.

## Marca

O monograma "VK" em fitas verdes sobre fundo `navy`, com o nome em branco; o `lime` é a cor de destaque. O nome "VK SPORTS" da logo não é uma fonte instalável: use sempre o arquivo da logo, nunca digite o nome para imitá-la.

| Versão | Arquivo | Quando usar |
| --- | --- | --- |
| Vertical, texto branco | `logos/svg/vk-sports-logo-full-white-text.svg` | Fundo escuro: login, splash, capa |
| Vertical, texto navy | `logos/svg/vk-sports-logo-full-navy-text.svg` | Fundo claro: documentos, e-mail, impressão |
| Horizontal | `logos/svg/vk-sports-logo-horizontal-*.svg` | Navbar e cabeçalho do sistema |
| Ícone "VK" | `logos/svg/vk-sports-icon.svg` | Avatar, botão, redes sociais |
| Favicon e app icons | `favicon/` | Aba do navegador, PWA, tela inicial |

## Cores

`navy` #27333F, `forest` #0D6231, `leaf` #4A9935, `green` #5FA41B, `lime` #97CE21, `white` #FFFFFF. Degradê da marca: `--brand-gradient`, de `green` para `lime`.

- Fundo escuro: `navy`, texto em `white`.
- Destaque: `lime`. Botão principal em `lime` com texto `navy`; nunca `white` sobre `lime`.
- Texto sobre `navy`: `white` ou `lime`. `green` só a partir de 24 px; `leaf` e `forest` não servem de texto.
- `lime` sobre branco tem só 1,9:1: não use como texto nem como anel de foco em fundo claro.

## Tipografia

Inter em toda a interface: títulos em 700, interface em 500, texto corrido em 400. Escala: 12, 14, 16, 20, 24, 30 e 48 px.

- Títulos: `title-xl` (48) e `title-lg` (30) em 700, com espaçamento levemente negativo; depois `title-md` e `title-sm`.
- Interface: `ui` (14, peso 500) em botões, campos e tabelas; texto corrido em `body` (16); legendas em `caption` (12).
- Horários e preços: `font-variant-numeric: tabular-nums`.
- Orbitron só na capa e no marketing (`brand`), nunca na interface. JetBrains Mono é opcional, só em rótulos pequenos (`label`).

## Espaçamento

Base de 4 px: `space-1` a `space-8` (4, 8, 12, 16, 24, 32, 48, 64). Padding de card de `space-4` a `space-5`; entre seções `space-6`. Alvo de toque no mínimo `touch-min` (44 px).

## Raio

`radius-md` (8) em botões e campos; `radius-lg` (16) em cards e modais; `radius-full` (pílula) em chips de horário, tags e avatares; `radius-sm` (4) só em selos pequenos. Evite 20 px ou mais: briga com as fitas angulares da logo.

## Sombras

Duas, tingidas de navy a 8%: `shadow-sm` (`0 1px 2px`) e `shadow-md` (`0 4px 20px`, para modal e popover). Na interface, prefira borda. Em fundo navy a sombra quase não aparece: use borda ou uma superfície mais clara. Foco: `focus-dark` (anel lime) no fundo navy, `focus-light` (anel forest) no claro.
