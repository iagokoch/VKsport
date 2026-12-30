import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import "../../brand/fonts/fonts.css";
import "./estilos.css";
import { PaginaInicial } from "./PaginaInicial";

createRoot(document.getElementById("raiz")!).render(
  <StrictMode>
    <PaginaInicial />
  </StrictMode>,
);
