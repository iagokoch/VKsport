// tailwind.config.js:  presets: [require('./brand/tokens/tailwind.preset.cjs')]
// Gerado de tokens.json. Os nomes levam prefixo para não mudar o que o Tailwind já tem:
//   cores  bg-vk-navy, text-vk-lime      espaço  p-space-5, min-h-touch-min
//   raio   rounded-vk-md, rounded-vk-lg  sombra  shadow-vk-sm, shadow-vk-md, shadow-vk-focus-dark
//   texto  text-title-xl, text-body, text-ui (tamanho + altura de linha + peso)
//   fonte  font-sans = Inter, font-display = Orbitron, font-mono = JetBrains Mono
module.exports = {
  theme: {
    extend: {
      colors: { vk: {
        "navy": "#27333F",
        "forest": "#0D6231",
        "leaf": "#4A9935",
        "green": "#5FA41B",
        "lime": "#97CE21",
        "white": "#FFFFFF"
} },
      fontFamily: {
        "sans": [
                "\"Inter\", system-ui, -apple-system, \"Segoe UI\", sans-serif"
        ],
        "display": [
                "\"Orbitron\", \"Inter\", system-ui, sans-serif"
        ],
        "mono": [
                "\"JetBrains Mono\", ui-monospace, monospace"
        ]
},
      fontSize: {
        "title-xl": [
                "48px",
                {
                        "lineHeight": "52px",
                        "fontWeight": "700",
                        "letterSpacing": "-0.02em"
                }
        ],
        "title-lg": [
                "30px",
                {
                        "lineHeight": "36px",
                        "fontWeight": "700",
                        "letterSpacing": "-0.02em"
                }
        ],
        "title-md": [
                "24px",
                {
                        "lineHeight": "32px",
                        "fontWeight": "700"
                }
        ],
        "title-sm": [
                "20px",
                {
                        "lineHeight": "28px",
                        "fontWeight": "600"
                }
        ],
        "body": [
                "16px",
                {
                        "lineHeight": "24px",
                        "fontWeight": "400"
                }
        ],
        "ui": [
                "14px",
                {
                        "lineHeight": "20px",
                        "fontWeight": "500"
                }
        ],
        "caption": [
                "12px",
                {
                        "lineHeight": "16px",
                        "fontWeight": "400"
                }
        ],
        "brand": [
                "64px",
                {
                        "lineHeight": "64px",
                        "fontWeight": "700"
                }
        ],
        "label": [
                "12px",
                {
                        "lineHeight": "16px",
                        "fontWeight": "400",
                        "letterSpacing": "0.08em"
                }
        ]
},
      spacing: {
        "space-1": "4px",
        "space-2": "8px",
        "space-3": "12px",
        "space-4": "16px",
        "space-5": "24px",
        "space-6": "32px",
        "space-7": "48px",
        "space-8": "64px",
        "touch-min": "44px"
},
      borderRadius: {
        "vk-sm": "4px",
        "vk-md": "8px",
        "vk-lg": "16px",
        "vk-full": "999px"
},
      boxShadow: {
        "vk-sm": "0 1px 2px rgba(39, 51, 63, 0.08)",
        "vk-md": "0 4px 20px rgba(39, 51, 63, 0.08)",
        "vk-focus-light": "0 0 0 2px #ffffff, 0 0 0 4px #0d6231",
        "vk-focus-dark": "0 0 0 2px #27333f, 0 0 0 4px #97ce21"
},
    },
  },
};
