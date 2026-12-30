# VK Sports: pacote de marca

Logos, ícones, fontes e tokens (cores, tipografia, espaçamento, raio e sombras) para usar no código. Regras de uso em `DESIGN.md`.

## Conteúdo

- `DESIGN.md`: guia de marca para ler antes de criar telas (serve para o Claude Code).
- `tokens/tokens.json`: fonte da verdade dos tokens.
- `tokens/tokens.css`: os mesmos tokens como variáveis CSS e classes de texto.
- `tokens/tailwind.preset.cjs`: os mesmos tokens para o Tailwind 3.
- `fonts/`: Inter (400, 500, 600, 700), Orbitron 700 e JetBrains Mono 400 em woff2, com `fonts.css` e a licença (`OFL.txt`).
- `logos/svg` e `logos/png`: logos vertical e horizontal (texto branco e navy), ícone e imagem para redes sociais (`og-image-1200x630.png`). Todos com fundo transparente, menos a imagem de redes.
- `favicon/`: favicon (ico, svg, 16, 32, 48), apple-touch-icon, android-chrome 192 e 512 e ícone maskable.

## Como colocar no projeto

O `frontend/` já faz isto, importando tudo desta pasta, sem cópia:

1. As fontes entram uma vez, no ponto de entrada (`frontend/src/main.tsx`):

```ts
import "../../brand/fonts/fonts.css";
```

2. As logos são importadas onde aparecem, como em `frontend/src/PaginaInicial.tsx`.
3. No Tailwind 3, o preset está em `frontend/tailwind.config.js`.

Classes do preset: `bg-vk-navy`, `text-vk-lime`, `p-space-5`, `min-h-touch-min`, `rounded-vk-md`, `rounded-vk-lg`, `shadow-vk-md`, `text-title-xl`, `text-body`, `text-ui`, `font-display`.

4. Favicon, ícone da Apple e `theme-color` estão em `frontend/index.html`.

## Observações

- As logos em SVG foram refeitas a partir da imagem da logo, não do arquivo vetorial original. Servem para o sistema; para impressão em grande formato, peça o vetor original ao designer.
- O texto "VK SPORTS" nas logos está em curvas, então não depende de fonte.
- Os tokens existem também no artefato "VK Sport" do Claude. Se mudar um lado, atualize o outro.
