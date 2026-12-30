export interface Dia {
  data: string;
  rotulo: string;
}

/** Os próximos dias a partir de hoje no fuso da arena, que pode não ser o do aparelho. */
export function proximosDias(
  fuso: string,
  agora: Date,
  quantos: number,
): Dia[] {
  // O formato en-CA é AAAA-MM-DD, o mesmo que a API recebe.
  const hoje = new Date(
    new Intl.DateTimeFormat("en-CA", { timeZone: fuso }).format(agora),
  );
  return Array.from({ length: quantos }, (_, i) => {
    const dia = new Date(hoje);
    dia.setUTCDate(hoje.getUTCDate() + i);
    const semana = dia.toLocaleDateString("pt-BR", {
      weekday: "short",
      timeZone: "UTC",
    });
    return {
      data: dia.toISOString().slice(0, 10),
      rotulo:
        i === 0
          ? "Hoje"
          : `${semana[0].toUpperCase()}${semana.slice(1).replace(".", "")} ${dia.getUTCDate()}`,
    };
  });
}
