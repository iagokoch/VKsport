import { type ItemEscolhido, total } from "./escolha";
import { intervalo, reais } from "./formato";

export function ResumoDaEscolha({
  itens,
  perdeuHorario,
}: {
  itens: ItemEscolhido[];
  perdeuHorario: boolean;
}) {
  return (
    <section aria-label="Sua escolha" aria-live="polite">
      {perdeuHorario && (
        <p className="text-ui">
          Um horário que você escolheu não está mais livre e saiu da lista.
        </p>
      )}
      {itens.length === 0 ? (
        <p className="text-ui">Toque nos horários que você quer.</p>
      ) : (
        <>
          <ul>
            {itens.map((item) => (
              <li
                key={item.ambiente.id}
                className="flex justify-between gap-space-3 text-ui tabular-nums"
              >
                <span>
                  {item.ambiente.nome}, {intervalo(item.horarios)}
                </span>
                <span className="shrink-0">{reais.format(total([item]))}</span>
              </li>
            ))}
          </ul>
          <p className="flex justify-between gap-space-3 text-body font-bold tabular-nums">
            <span>Total</span>
            <span>{reais.format(total(itens))}</span>
          </p>
          <p className="text-caption">
            Quer horários separados na mesma quadra? Faça uma reserva para cada
            um.
          </p>
        </>
      )}
    </section>
  );
}
