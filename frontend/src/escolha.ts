import type { Agenda, Ambiente, Horario } from "./api";

export interface ItemEscolhido {
  ambiente: Ambiente;
  horarios: Horario[];
}

export function vago(horario: Horario) {
  return !horario.ocupado && !horario.encerrado;
}

export function horariosDe(ambiente: Ambiente, agenda: Agenda) {
  return agenda.ambientes.find(({ id }) => id === ambiente.id)?.horarios ?? [];
}

/** As quadras primeiro: os outros Ambientes dependem delas. */
export function quadrasPrimeiro(ambientes: Ambiente[]) {
  return ambientes.toSorted(
    (a, b) => Number(b.tipo === "QUADRA") - Number(a.tipo === "QUADRA"),
  );
}

/** Verdadeiro se algum dos outros Ambientes atende ao requisito, ou se não há requisito. */
export function requisitoAtendido(ambiente: Ambiente, outros: Ambiente[]) {
  return (
    ambiente.requisitos.length === 0 ||
    outros.some(
      (outro) =>
        outro.id !== ambiente.id &&
        ambiente.requisitos.some(
          (requisito) =>
            requisito.requerAmbienteId === outro.id ||
            requisito.requerTipo === outro.tipo,
        ),
    )
  );
}

function seguidos(anterior: Horario, proximo: Horario) {
  return anterior.fim === proximo.inicio;
}

/** O primeiro bloco sem buraco: um Horário do meio pode ter sido reservado por outra pessoa. */
function primeiroBloco(horarios: Horario[]) {
  const buraco = horarios.findIndex(
    (horario, i) => i > 0 && !seguidos(horarios[i - 1], horario),
  );
  return buraco === -1 ? horarios : horarios.slice(0, buraco);
}

/** Repete porque quem sai pode ser o requisito de outro que ficou. */
function comRequisitoAtendido(itens: ItemEscolhido[]): ItemEscolhido[] {
  const escolhidos = itens.map(({ ambiente }) => ambiente);
  const ficam = itens.filter(({ ambiente }) =>
    requisitoAtendido(ambiente, escolhidos),
  );
  return ficam.length === itens.length ? itens : comRequisitoAtendido(ficam);
}

/** O que ainda pode ser reservado do que a pessoa tocou, com a agenda de agora. */
export function itensEscolhidos(
  ids: string[],
  ambientes: Ambiente[],
  agenda: Agenda,
): ItemEscolhido[] {
  const itens = ambientes
    .map((ambiente) => ({
      ambiente,
      horarios: primeiroBloco(
        horariosDe(ambiente, agenda).filter(
          (horario) => ids.includes(horario.id) && vago(horario),
        ),
      ),
    }))
    .filter(({ horarios }) => horarios.length > 0);
  return comRequisitoAtendido(itens);
}

export function idsDosHorarios(itens: ItemEscolhido[]) {
  return itens.flatMap(({ horarios }) => horarios.map(({ id }) => id));
}

function tocarNoBloco(bloco: Horario[], tocado: Horario) {
  const posicao = bloco.findIndex(({ id }) => id === tocado.id);
  if (posicao === 0) {
    return bloco.slice(1);
  }
  if (posicao > 0) {
    return bloco.slice(0, posicao);
  }
  const encosta =
    bloco.length > 0 &&
    (seguidos(tocado, bloco[0]) || seguidos(bloco[bloco.length - 1], tocado));
  return encosta ? [...bloco, tocado] : [tocado];
}

/** Os ids escolhidos depois do toque. Em cada Ambiente, os Horários são sempre seguidos (RN-01). */
export function tocar(
  ids: string[],
  horarioId: string,
  ambientes: Ambiente[],
  agenda: Agenda,
) {
  const itens = itensEscolhidos(ids, ambientes, agenda);
  const novos = ambientes.flatMap((ambiente) => {
    const bloco =
      itens.find((item) => item.ambiente.id === ambiente.id)?.horarios ?? [];
    const tocado = horariosDe(ambiente, agenda).find(
      ({ id }) => id === horarioId,
    );
    return tocado ? tocarNoBloco(bloco, tocado) : bloco;
  });
  return idsDosHorarios(
    itensEscolhidos(
      novos.map(({ id }) => id),
      ambientes,
      agenda,
    ),
  );
}

/** Só para mostrar: o valor da reserva é calculado pela API. */
export function total(itens: ItemEscolhido[]) {
  return itens
    .flatMap(({ horarios }) => horarios)
    .reduce((soma, { preco }) => soma + (preco ?? 0), 0);
}
