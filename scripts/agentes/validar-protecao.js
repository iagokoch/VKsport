// Confere, antes de o iniciar.sh abrir um agente, que a proteção das sessões está inteira (agents/protocolo.md).
//   node validar-protecao.js SETTINGS_DO_PROJETO [OUTROS_SETTINGS...]
// O primeiro precisa ser exatamente a proteção esperada: chave ou valor a mais é recusado, para que afrouxá-la
// exija mudar também este arquivo. Os outros, se existirem, não podem ampliar a lista de servidores MCP, porque o
// Claude soma as listas de todos os arquivos.
"use strict";
const fs = require("fs");

const SERVIDOR_PERMITIDO = "ai-memory";
const REGRAS_NEGADAS = [
  "mcp__claude-in-chrome",
  "mcp__claude-artifacts",
  "mcp__claude-code-remote",
  "RemoteTrigger",
  "SendToProject",
  "SendToProjectContext",
  "DesignSync",
];

function recusar(motivo) {
  console.error(`proteção inválida: ${motivo}`);
  process.exit(1);
}

const ehObjeto = (valor) => valor !== null && typeof valor === "object" && !Array.isArray(valor);
const temSoAsChaves = (objeto, chaves) =>
  ehObjeto(objeto) && Object.keys(objeto).sort().join() === [...chaves].sort().join();
const ehServidorPermitido = (entrada) =>
  temSoAsChaves(entrada, ["serverName"]) && entrada.serverName === SERVIDOR_PERMITIDO;

function lerSettings(caminho) {
  let conteudo;
  try {
    conteudo = JSON.parse(fs.readFileSync(caminho, "utf8"));
  } catch {
    recusar(`${caminho} está ausente, ilegível ou não é JSON válido`);
  }
  if (!ehObjeto(conteudo)) recusar(`${caminho} não é um objeto JSON`);
  return conteudo;
}

function conferirProjeto(settings) {
  if (!temSoAsChaves(settings, ["disableClaudeAiConnectors", "allowedMcpServers", "permissions"])) {
    recusar("o settings do projeto precisa ter só disableClaudeAiConnectors, allowedMcpServers e permissions");
  }
  if (settings.disableClaudeAiConnectors !== true) recusar("disableClaudeAiConnectors precisa ser true");
  const servidores = settings.allowedMcpServers;
  if (!Array.isArray(servidores) || servidores.length !== 1 || !ehServidorPermitido(servidores[0])) {
    recusar(`allowedMcpServers precisa listar só ${SERVIDOR_PERMITIDO}, por serverName`);
  }
  const permissoes = settings.permissions;
  if (!temSoAsChaves(permissoes, ["deny"]) || !Array.isArray(permissoes.deny)) {
    recusar("permissions precisa ter só a lista deny");
  }
  const faltam = REGRAS_NEGADAS.filter((regra) => !permissoes.deny.includes(regra));
  if (faltam.length > 0) recusar(`faltam regras de deny: ${faltam.join(", ")}`);
}

function conferirQueNaoAmplia(caminho) {
  if (!fs.existsSync(caminho)) return;
  const servidores = lerSettings(caminho).allowedMcpServers;
  if (servidores === undefined) return;
  if (!Array.isArray(servidores) || !servidores.every(ehServidorPermitido)) {
    recusar(`${caminho} amplia a lista de servidores MCP`);
  }
}

const [settingsDoProjeto, ...outrosSettings] = process.argv.slice(2);
if (!settingsDoProjeto) recusar("nenhum arquivo informado");
conferirProjeto(lerSettings(settingsDoProjeto));
outrosSettings.forEach(conferirQueNaoAmplia);
