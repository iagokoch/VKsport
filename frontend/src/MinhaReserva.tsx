import { useQuery } from "@tanstack/react-query";
import { useSyncExternalStore } from "react";
import { buscarReservaDoLink, ErroDaApi, type ReservaDoLink } from "./api";
import { LinkSecundario } from "./Botao";
import { CopiarLink } from "./CopiarLink";
import { dataPorExtenso, horaNaArena, reais } from "./formato";
import { linkDaReserva } from "./linkDaReserva";
import { Carregando, Falha, Pagina } from "./Pagina";
import { Passo } from "./Passo";

function acompanharEndereco(avisar: () => void) {
  window.addEventListener("hashchange", avisar);
  return () => window.removeEventListener("hashchange", avisar);
}

/** Colar outro link pessoal na mesma aba muda só o que vem depois do #, sem recarregar. */
function useToken() {
  return useSyncExternalStore(acompanharEndereco, () =>
    window.location.hash.slice(1),
  );
}

/** O 404 é uma resposta: como erro, uma falha de rede depois dele traria de volta a reserva antiga. */
async function buscarOuNulo(token: string) {
  try {
    return await buscarReservaDoLink(token);
  } catch (erro) {
    if (erro instanceof ErroDaApi && erro.status === 404) {
      return null;
    }
    throw erro;
  }
}

export function MinhaReserva() {
  const token = useToken();
  const reserva = useQuery({
    queryKey: ["minha-reserva", token],
    queryFn: () => buscarOuNulo(token),
  });
  return (
    <Pagina>
      <title>Minha reserva | VK Sports</title>
      {reserva.data === null ? (
        <LinkInvalido />
      ) : reserva.data ? (
        <>
          {reserva.isError && (
            <p role="status" className="text-ui font-bold">
              Não deu para atualizar agora. Esta é a última informação que
              temos.
            </p>
          )}
          <Detalhes reserva={reserva.data} token={token} />
        </>
      ) : reserva.isError ? (
        <Falha consulta={reserva} oQue="sua reserva" />
      ) : (
        <Carregando oQue="sua reserva" />
      )}
    </Pagina>
  );
}

function LinkInvalido() {
  return (
    <>
      <h1 className="text-title-md">Este link não abre nenhuma reserva</h1>
      <p>
        Confira se ele foi copiado inteiro. Se a arena gerou um link novo, este
        deixou de valer: peça o novo a ela.
      </p>
    </>
  );
}

const TITULO = {
  AGUARDANDO_PAGAMENTO: "Falta pagar para confirmar",
  PAGA: "Tudo certo, é só jogar",
  CANCELADA: "Reserva cancelada",
};

function Detalhes({
  reserva,
  token,
}: {
  reserva: ReservaDoLink;
  token: string;
}) {
  const cancelada = reserva.status === "CANCELADA";
  return (
    <>
      <div>
        <p className="break-words text-ui">{reserva.espaco}</p>
        <h1 className="text-title-md">{TITULO[reserva.status]}</h1>
      </div>
      <ol>
        <Passo
          marca={cancelada ? "×" : "✓"}
          feito={!cancelada}
          titulo={cancelada ? "Horários liberados" : "Horário separado"}
        >
          <Itens reserva={reserva} />
        </Passo>
        {cancelada ? (
          <Passo marca="2" titulo="Ficou com dúvida?">
            <p>
              Fale com a arena. Para jogar em outro dia, faça uma reserva nova.
            </p>
          </Passo>
        ) : (
          <PassosAteOJogo reserva={reserva} />
        )}
      </ol>
      <div className="mt-auto flex flex-col gap-space-2 sm:mt-0">
        {!cancelada && (
          <>
            <p className="text-caption">
              Guarde este link para voltar aqui. Quem abrir vê a reserva, sem o
              seu nome.
            </p>
            <CopiarLink key={token} link={linkDaReserva(token)} />
          </>
        )}
        <LinkSecundario href={`/${encodeURIComponent(reserva.slug)}`}>
          Ver horários da arena
        </LinkSecundario>
      </div>
    </>
  );
}

function PassosAteOJogo({ reserva }: { reserva: ReservaDoLink }) {
  const valor = reais.format(reserva.valor);
  const primeiro = reserva.itens.find((item) => !item.cancelado);
  return (
    <>
      {reserva.status === "PAGA" ? (
        <Passo marca="✓" feito titulo="Pagamento recebido">
          <p>A arena confirmou {valor}.</p>
        </Passo>
      ) : (
        <Passo marca="2" titulo={`Pague ${valor} à arena`}>
          <p>A arena marca como paga quando receber.</p>
        </Passo>
      )}
      {primeiro && (
        <Passo
          marca="3"
          titulo={`Chegue às ${horaNaArena(primeiro.inicio, reserva.fuso)}`}
        >
          <p>Precisa mudar ou cancelar? Fale com a arena.</p>
        </Passo>
      )}
    </>
  );
}

function Itens({ reserva }: { reserva: ReservaDoLink }) {
  const reservaCancelada = reserva.status === "CANCELADA";
  return (
    <>
      <p>{dataPorExtenso(reserva.data)}</p>
      {reserva.itens.map(({ ambiente, inicio, fim, cancelado }) => {
        const texto = `${ambiente}, ${horaNaArena(inicio, reserva.fuso)} às ${horaNaArena(fim, reserva.fuso)}`;
        return (
          <div key={ambiente + inicio}>
            <p>{cancelado ? <s>{texto}</s> : texto}</p>
            {cancelado && !reservaCancelada && (
              <p className="font-bold">A arena cancelou este item.</p>
            )}
          </div>
        );
      })}
    </>
  );
}
