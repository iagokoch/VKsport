import { flushSync } from "react-dom";
import type { Agenda, Ambiente, Horario } from "./api";
import {
  horariosDe,
  idsDosHorarios,
  type ItemEscolhido,
  requisitoAtendido,
  vago,
} from "./escolha";
import { intervalo, reais } from "./formato";

/**
 * A API diz se o Horário está livre, mas a churrasqueira só é reservada junto com a quadra dela: sem
 * vaga na quadra o dia todo, não há como reservá-la. No salão, a API já faz essa conta.
 */
function requisitoTemVaga(
  ambiente: Ambiente,
  ambientes: Ambiente[],
  agenda: Agenda,
) {
  return (
    ambiente.tipo === "SALAO" ||
    requisitoAtendido(
      ambiente,
      ambientes.filter((outro) => horariosDe(outro, agenda).some(vago)),
    )
  );
}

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

const FORMA =
  "flex min-h-space-7 w-full flex-col items-center justify-center rounded-vk-full border border-vk-navy/20 px-space-1 tabular-nums dark:border-vk-white/25";
const APAGADO =
  "bg-vk-navy/5 text-vk-navy/75 dark:bg-vk-white/10 dark:text-vk-white/75";
const TOCAVEL =
  "scroll-my-space-2 outline-none focus-visible:shadow-vk-focus-light aria-pressed:border-vk-lime aria-pressed:bg-vk-lime aria-pressed:text-vk-navy dark:focus-visible:shadow-vk-focus-dark";

interface ItemDaGradeProps {
  horario: Horario;
  /** Falso quando nem escolhendo outro Ambiente dá para reservar este. */
  temVaga: boolean;
  /** O id do texto que diz o que escolher antes, se faltar. */
  faltaEscolher: string | undefined;
  tocavel: boolean;
  escolhido: boolean;
  aoTocar: () => void;
}

function ItemDaGrade({
  horario,
  temVaga,
  faltaEscolher,
  tocavel,
  escolhido,
  aoTocar,
}: ItemDaGradeProps) {
  // Um turno longo (churrasqueira, salão) ocupa a linha inteira e mostra até quando vai.
  const turno = minutos(horario.fim) - minutos(horario.inicio) > 60;
  const disponivel = vago(horario) && temVaga;
  const situacao = horario.encerrado
    ? "Encerrado"
    : horario.ocupado
      ? "Ocupado"
      : "Indisponível";
  const conteudo = (
    <>
      <span className="text-ui font-bold">
        {turno ? intervalo([horario]) : horario.inicio.slice(0, 5)}
      </span>
      <span className="text-caption">
        {disponivel ? preco(horario) : situacao}
      </span>
    </>
  );
  return (
    <li className={turno ? "col-span-full" : ""}>
      {disponivel && tocavel ? (
        <button
          type="button"
          aria-pressed={escolhido}
          // Sem o disabled, que tiraria o botão do Tab: o motivo precisa ser ouvido.
          aria-disabled={faltaEscolher !== undefined}
          aria-describedby={faltaEscolher}
          onClick={({ currentTarget: botao }) => {
            if (faltaEscolher) {
              return;
            }
            // O rodapé cresce com a escolha; só depois disso dá para saber se ele tirou o botão da vista.
            flushSync(aoTocar);
            botao.scrollIntoView({ block: "nearest" });
          }}
          className={`${FORMA} ${TOCAVEL} ${faltaEscolher ? APAGADO : ""}`}
        >
          {conteudo}
        </button>
      ) : (
        <div className={`${FORMA} ${disponivel ? "" : APAGADO}`}>
          {conteudo}
        </div>
      )}
    </li>
  );
}

export function GradeDoDia({
  ambientes,
  agenda,
  itens,
  aoTocar,
}: {
  ambientes: Ambiente[];
  agenda: Agenda;
  itens: ItemEscolhido[];
  aoTocar: (horarioId: string) => void;
}) {
  const escolhidos = idsDosHorarios(itens);
  const ambientesEscolhidos = itens.map(({ ambiente }) => ambiente);
  return ambientes.map((ambiente) => {
    const horarios = horariosDe(ambiente, agenda);
    const temVaga = requisitoTemVaga(ambiente, ambientes, agenda);
    const idDoRequisito = `${ambiente.id}-requisito`;
    return (
      <section key={ambiente.id} aria-labelledby={ambiente.id}>
        <div className="mb-space-2 flex justify-between gap-space-2">
          <h2 id={ambiente.id} className="min-w-0 break-words text-ui">
            {ambiente.nome}
          </h2>
          {ambiente.requisitos.length > 0 && (
            <p
              id={idDoRequisito}
              className="min-w-0 break-words text-right text-caption text-vk-navy/75 dark:text-vk-white/75"
            >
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
                temVaga={temVaga}
                faltaEscolher={
                  requisitoAtendido(ambiente, ambientesEscolhidos)
                    ? undefined
                    : idDoRequisito
                }
                // O salão ainda não tem como escolher a quadra que vai com ele.
                tocavel={ambiente.tipo !== "SALAO"}
                escolhido={escolhidos.includes(horario.id)}
                aoTocar={() => aoTocar(horario.id)}
              />
            ))}
          </ul>
        )}
      </section>
    );
  });
}
