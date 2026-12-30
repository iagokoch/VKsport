import { render, screen } from "@testing-library/react";
import { expect, test } from "vitest";
import { PaginaInicial } from "./PaginaInicial";

test("mostra a marca e diz como chegar à reserva", () => {
  render(<PaginaInicial />);

  const titulo = screen.getByRole("heading", { level: 1, name: "VK Sports" });
  expect(titulo.querySelector("img")?.getAttribute("src")).toContain(
    "vk-sports-logo-full-navy-text",
  );
  const temaEscuro = titulo.querySelector(
    'source[media="(prefers-color-scheme: dark)"]',
  );
  expect(temaEscuro?.getAttribute("srcset")).toContain(
    "vk-sports-logo-full-white-text",
  );
  expect(
    screen.getByText("Para reservar, abra o link da sua arena."),
  ).toBeDefined();
});
