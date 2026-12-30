import { type ReactNode, useEffect, useRef } from "react";
import { type ItemEscolhido, total } from "./escolha";
import { dataPorExtenso, intervalo, reais } from "./formato";

export function ResumoDaEscolha({
  data,
  itens,
  avisos,
  aberto,
  children,
}: {
  data: string;
  itens: ItemEscolhido[];
  avisos: string[];
  /** Com o formulário aberto, o rodapé cresce e mostra o dia, que pode ter saído da vista. */
  aberto: boolean;
  children: ReactNode;
}) {
  const primeiroAviso = useRef<HTMLParagraphElement>(null);
  const texto = avisos.join();
  // Quem confirma está no fim do formulário, e os avisos aparecem no começo.
  useEffect(() => {
    if (texto) {
      primeiroAviso.current?.scrollIntoView({ block: "nearest" });
    }
  }, [texto]);
  return (
    <section
      aria-label="Sua escolha"
      className={`shrink-0 overflow-y-auto border-t border-vk-navy/20 bg-vk-navy/5 [scrollbar-gutter:stable] dark:border-vk-white/25 dark:bg-vk-white/10 ${aberto ? "max-h-[80dvh]" : "max-h-[60dvh]"}`}
    >
      <div className="mx-auto flex max-w-3xl flex-col gap-space-2 px-space-4 py-space-3">
        <div
          aria-live="polite"
          aria-atomic="true"
          className="flex flex-col gap-space-2"
        >
          {avisos.map((aviso, i) => (
            <p
              key={aviso}
              ref={i === 0 ? primeiroAviso : undefined}
              className="text-ui font-bold"
            >
              {aviso}
            </p>
          ))}
          {aberto && <p className="text-ui">{dataPorExtenso(data)}</p>}
          {itens.length === 0 ? (
            <p className="text-ui">Toque nos horários que você quer.</p>
          ) : (
            <Itens itens={itens} />
          )}
        </div>
        {itens.length > 0 && children}
      </div>
    </section>
  );
}

/** Com muitos Ambientes, a lista rola sozinha e o total fica à vista. */
function Itens({ itens }: { itens: ItemEscolhido[] }) {
  return (
    // Só opacidade e posição: a altura muda de uma vez, para a rolagem não errar a conta.
    <div className="flex flex-col gap-space-2 motion-safe:animate-[entrar_200ms_ease-out]">
      <ul className="flex max-h-[20dvh] flex-col gap-space-1 overflow-y-auto">
        {itens.map((item) => (
          <li
            key={item.ambiente.id}
            className="flex shrink-0 justify-between gap-space-3 text-ui tabular-nums"
          >
            <span className="min-w-0 break-words">
              {item.ambiente.nome}, {intervalo(item.horarios)}
            </span>
            <span className="shrink-0">{reais.format(total([item]))}</span>
          </li>
        ))}
      </ul>
      <p className="flex shrink-0 justify-between gap-space-3 text-body font-bold tabular-nums">
        <span>Total</span>
        <span>{reais.format(total(itens))}</span>
      </p>
    </div>
  );
}
