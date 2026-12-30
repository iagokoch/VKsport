import { QueryClientProvider } from "@tanstack/react-query";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import "../../brand/fonts/fonts.css";
import { criarClienteDeConsultas } from "./api";
import { App } from "./App";
import "./estilos.css";

createRoot(document.getElementById("raiz")!).render(
  <StrictMode>
    <QueryClientProvider client={criarClienteDeConsultas()}>
      <App />
    </QueryClientProvider>
  </StrictMode>,
);
