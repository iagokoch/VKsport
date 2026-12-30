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
    <section
      aria-label="Sua escolha"
      aria-live="polite"
      className="max-h-[50dvh] shrink-0 overflow-y-auto border-t [scrollbar-gutter:stable] border-vk-navy/20 bg-vk-navy/5 dark:border-vk-white/25 dark:bg-vk-white/10"
    >
      <div className="mx-auto flex max-w-3xl flex-col gap-space-2 px-space-4 py-space-3">
        {perdeuHorario && (
          <p className="text-ui font-bold">
            Sua lista mudou: um horário que você escolheu não está mais livre.
          </p>
        )}
        {itens.length === 0 ? (
          <p className="text-ui">Toque nos horários que você quer.</p>
        ) : (
          // Só opacidade e posição: a altura muda de uma vez, para a rolagem não errar a conta.
          <div className="flex flex-col gap-space-2 motion-safe:animate-[entrar_200ms_ease-out]">
            <ul className="flex flex-col gap-space-1">
              {itens.map((item) => (
                <li
                  key={item.ambiente.id}
                  className="flex justify-between gap-space-3 text-ui tabular-nums"
                >
                  <span>
                    {item.ambiente.nome}, {intervalo(item.horarios)}
                  </span>
                  <span className="shrink-0">
                    {reais.format(total([item]))}
                  </span>
                </li>
              ))}
            </ul>
            <p className="flex justify-between gap-space-3 text-body font-bold tabular-nums">
              <span>Total</span>
              <span>{reais.format(total(itens))}</span>
            </p>
            <p className="text-caption">
              Quer horários separados na mesma quadra? Faça uma reserva para
              cada um.
            </p>
          </div>
        )}
      </div>
    </section>
  );
}
