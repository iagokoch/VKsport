import type { Agenda, Ambiente, Horario } from "./api";

function vago(horario: Horario) {
  return !horario.ocupado && !horario.encerrado;
}

/**
 * A API diz se o Horário está livre, mas a churrasqueira só é reservada junto com a quadra dela: sem
 * vaga na quadra o dia todo, não há como reservá-la. No salão, a API já faz essa conta.
 */
function requisitoTemVaga(
  ambiente: Ambiente,
  ambientes: Ambiente[],
  agenda: Agenda,
) {
  if (ambiente.tipo === "SALAO" || ambiente.requisitos.length === 0) {
    return true;
  }
  return ambientes.some(
    (outro) =>
      outro.id !== ambiente.id &&
      ambiente.requisitos.some(
        (requisito) =>
          requisito.requerAmbienteId === outro.id ||
          requisito.requerTipo === outro.tipo,
      ) &&
      horariosDe(outro, agenda).some(vago),
  );
}

function horariosDe(ambiente: Ambiente, agenda: Agenda) {
  return agenda.ambientes.find(({ id }) => id === ambiente.id)?.horarios ?? [];
}

const reais = new Intl.NumberFormat("pt-BR", {
  style: "currency",
  currency: "BRL",
  trailingZeroDisplay: "stripIfInteger",
});

function preco(horario: Horario) {
  if (horario.preco !== null) {
    return reais.format(horario.preco);
  }
  const precos = horario.quadrasDisponiveis.map((quadra) => quadra.preco);
  return `a partir de ${reais.format(Math.min(...precos))}`;
}

function minutos(hora: string) {
  const [horas, resto] = hora.split(":").map(Number);
  return horas * 60 + resto;
}

function ItemDaGrade({
  horario,
  liberado,
}: {
  horario: Horario;
  liberado: boolean;
}) {
  const inicio = horario.inicio.slice(0, 5);
  const fim = horario.fim.slice(0, 5);
  // Um turno longo (churrasqueira, salão) ocupa a linha inteira e mostra até quando vai.
  const turno = minutos(horario.fim) - minutos(horario.inicio) > 60;
  const disponivel = vago(horario) && liberado;
  const situacao = horario.encerrado
    ? "Encerrado"
    : horario.ocupado
      ? "Ocupado"
      : "Indisponível";
  return (
    <li
      className={`flex min-h-space-7 flex-col items-center justify-center rounded-vk-full border border-vk-navy/20 px-space-1 tabular-nums dark:border-vk-white/25 ${turno ? "col-span-full" : ""} ${disponivel ? "" : "bg-vk-navy/5 text-vk-navy/75 dark:bg-vk-white/10 dark:text-vk-white/75"}`}
    >
      <span className="text-ui font-bold">
        {turno ? `${inicio} às ${fim}` : inicio}
      </span>
      <span className="text-caption">
        {disponivel ? preco(horario) : situacao}
      </span>
    </li>
  );
}

export function GradeDoDia({
  ambientes,
  agenda,
}: {
  ambientes: Ambiente[];
  agenda: Agenda;
}) {
  // As quadras primeiro: os outros Ambientes dependem delas.
  const quadrasPrimeiro = ambientes.toSorted(
    (a, b) => Number(b.tipo === "QUADRA") - Number(a.tipo === "QUADRA"),
  );
  return quadrasPrimeiro.map((ambiente) => {
    const horarios = horariosDe(ambiente, agenda);
    const liberado = requisitoTemVaga(ambiente, ambientes, agenda);
    return (
      <section key={ambiente.id} aria-labelledby={ambiente.id}>
        <div className="mb-space-2 flex justify-between gap-space-2">
          <h2 id={ambiente.id} className="text-ui">
            {ambiente.nome}
          </h2>
          {ambiente.requisitos.length > 0 && (
            <p className="text-right text-caption text-vk-navy/75 dark:text-vk-white/75">
              junto com{" "}
              {ambiente.requisitos
                .map(({ descricao }) => descricao)
                .join(" ou ")}
            </p>
          )}
        </div>
        {horarios.length === 0 ? (
          <p className="text-caption">Sem horários neste dia.</p>
        ) : (
          <ul className="grid grid-cols-3 gap-space-2 sm:grid-cols-4 lg:grid-cols-6">
            {horarios.map((horario) => (
              <ItemDaGrade
                key={horario.id}
                horario={horario}
                liberado={liberado}
              />
            ))}
          </ul>
        )}
      </section>
    );
  });
}
