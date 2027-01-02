import type { Horario } from "./api";

export const reais = new Intl.NumberFormat("pt-BR", {
  style: "currency",
  currency: "BRL",
  trailingZeroDisplay: "stripIfInteger",
});

/** Do começo do primeiro ao fim do último, como em "19:00 às 21:00". */
export function intervalo(horarios: Horario[]) {
  const inicio = horarios[0].inicio.slice(0, 5);
  const fim = horarios[horarios.length - 1].fim.slice(0, 5);
  return `${inicio} às ${fim}`;
}

/** A hora de um instante no relógio da arena, que pode não ser o do aparelho. */
export function horaNaArena(instante: string, fuso: string) {
  return new Date(instante).toLocaleTimeString("pt-BR", {
    hour: "2-digit",
    minute: "2-digit",
    timeZone: fuso,
  });
}

/** Como em "quinta-feira, 31 de dezembro". */
export function dataPorExtenso(data: string) {
  return new Date(data).toLocaleDateString("pt-BR", {
    weekday: "long",
    day: "numeric",
    month: "long",
    timeZone: "UTC",
  });
}
