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

/** Como em "quinta-feira, 31 de dezembro". */
export function dataPorExtenso(data: string) {
  return new Date(data).toLocaleDateString("pt-BR", {
    weekday: "long",
    day: "numeric",
    month: "long",
    timeZone: "UTC",
  });
}
