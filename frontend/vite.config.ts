import react from "@vitejs/plugin-react";
import autoprefixer from "autoprefixer";
import tailwindcss from "tailwindcss";
import { defineConfig } from "vitest/config";

export default defineConfig({
  plugins: [react()],
  css: { postcss: { plugins: [tailwindcss(), autoprefixer()] } },
  // A marca fica fora desta pasta; o resto do repositório não é servido em desenvolvimento.
  server: {
    fs: { allow: [".", "../brand"] },
    proxy: { "/api": "http://localhost:8080" },
  },
  // Com os globais, a Testing Library limpa a tela entre um teste e outro.
  test: { environment: "jsdom", globals: true },
});
