import {
  type ComponentProps,
  type Ref,
  type SubmitEvent,
  useState,
} from "react";
import { AvisoDePrivacidade } from "./AvisoDePrivacidade";
import { Botao } from "./Botao";
import { type Campo, type Contato, problemaDoContato } from "./contato";

/** Os mesmos limites da API. */
const MAXIMO_DO_NOME = 100;
const MAXIMO_DO_WHATSAPP = 30;

const FOCO =
  "outline-none focus-visible:shadow-vk-focus-light dark:focus-visible:shadow-vk-focus-dark";

export function FormularioDaReserva({
  ref,
  nomeDaArena,
  contato,
  aoMudar,
  enviando,
  aoEnviar,
  aoVoltar,
}: {
  ref: Ref<HTMLFormElement>;
  nomeDaArena: string;
  contato: Contato;
  aoMudar: (contato: Contato) => void;
  enviando: boolean;
  aoEnviar: () => void;
  aoVoltar: () => void;
}) {
  // Só reclama depois da primeira tentativa; daí em diante, o aviso acompanha o que se digita.
  const [tentou, setTentou] = useState(false);
  const problema = tentou ? problemaDoContato(contato) : null;

  function enviar(evento: SubmitEvent<HTMLFormElement>) {
    evento.preventDefault();
    const impede = problemaDoContato(contato);
    if (impede) {
      setTentou(true);
      evento.currentTarget
        .querySelector<HTMLInputElement>(`[name=${impede.campo}]`)
        ?.focus();
      return;
    }
    aoEnviar();
  }

  function ligarAoProblema(campo: Campo) {
    const temProblema = problema?.campo === campo;
    return {
      name: campo,
      "aria-invalid": temProblema,
      "aria-describedby": temProblema ? "problema-do-contato" : undefined,
    };
  }

  function mensagemDe(campo: Campo) {
    return (
      problema?.campo === campo && (
        <p id="problema-do-contato" role="alert" className="text-ui font-bold">
          {problema.mensagem}
        </p>
      )
    );
  }

  return (
    <form
      ref={ref}
      tabIndex={-1}
      aria-label="Seus dados"
      noValidate
      onSubmit={enviar}
      className="flex shrink-0 flex-col gap-space-2 outline-none motion-safe:animate-[entrar_200ms_ease-out]"
    >
      <CampoDeTexto
        rotulo="Nome"
        autoComplete="name"
        maxLength={MAXIMO_DO_NOME}
        value={contato.nome}
        onChange={({ target }) => aoMudar({ ...contato, nome: target.value })}
        {...ligarAoProblema("nome")}
      />
      {mensagemDe("nome")}
      <CampoDeTexto
        rotulo="WhatsApp com DDD"
        type="tel"
        autoComplete="tel"
        maxLength={MAXIMO_DO_WHATSAPP}
        value={contato.whatsapp}
        onChange={({ target }) =>
          aoMudar({ ...contato, whatsapp: target.value })
        }
        {...ligarAoProblema("whatsapp")}
      />
      {mensagemDe("whatsapp")}
      <label className="flex min-h-touch-min items-center gap-space-3 text-ui">
        <input
          type="checkbox"
          checked={contato.aceite}
          onChange={({ target }) =>
            aoMudar({ ...contato, aceite: target.checked })
          }
          className={`size-space-5 shrink-0 rounded-vk-sm accent-vk-green ${FOCO}`}
          {...ligarAoProblema("aceite")}
        />
        Aceito o aviso de privacidade
      </label>
      {mensagemDe("aceite")}
      <AvisoDePrivacidade nomeDaArena={nomeDaArena} />
      <Botao type="submit" aria-disabled={enviando}>
        {enviando ? "Reservando…" : "Confirmar reserva"}
      </Botao>
      <Botao secundario disabled={enviando} onClick={aoVoltar}>
        Voltar aos horários
      </Botao>
    </form>
  );
}

function CampoDeTexto({
  rotulo,
  ...resto
}: ComponentProps<"input"> & { rotulo: string }) {
  return (
    <label className="flex flex-col gap-space-1 text-caption">
      {rotulo}
      {/* O texto de 16 px evita que o iPhone amplie a página ao tocar no campo. */}
      <input
        {...resto}
        className={`min-h-touch-min rounded-vk-md border border-vk-navy/60 bg-vk-white px-space-3 text-body dark:border-vk-white/50 dark:bg-vk-navy ${FOCO}`}
      />
    </label>
  );
}
