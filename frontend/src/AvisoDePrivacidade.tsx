/** Modelo: o texto ainda passa por revisão jurídica. */
export function AvisoDePrivacidade({ nomeDaArena }: { nomeDaArena: string }) {
  const partes = [
    [
      "Quem usa seus dados",
      `A ${nomeDaArena}, que recebe a reserva, e o VK Sports, que fornece este sistema à arena.`,
    ],
    ["O que pedimos", "Seu nome e seu WhatsApp."],
    [
      "Para quê",
      "Fazer a reserva, falar com você sobre ela e manter o histórico de reservas da arena. Não usamos este aceite para enviar propaganda.",
    ],
    [
      "Quem vê",
      "A equipe da arena e, quando preciso para manter o sistema, o VK Sports. Quem abre a agenda vê só se o horário está livre ou ocupado.",
    ],
    ["Por quanto tempo", "Até você ou a arena pedir para apagar."],
    [
      "Seus direitos",
      "Você pode pedir à arena para ver, corrigir ou apagar seu nome e seu WhatsApp. As datas e os valores das reservas ficam, sem identificar você.",
    ],
  ];
  return (
    <details>
      <summary className="min-h-touch-min cursor-pointer rounded-vk-md py-space-3 text-ui underline outline-none focus-visible:shadow-vk-focus-light dark:focus-visible:shadow-vk-focus-dark">
        Ler o aviso
      </summary>
      <dl className="flex flex-col gap-space-2 text-ui font-normal">
        {partes.map(([titulo, texto]) => (
          <div key={titulo}>
            <dt className="font-bold">{titulo}</dt>
            <dd className="break-words">{texto}</dd>
          </div>
        ))}
      </dl>
    </details>
  );
}
