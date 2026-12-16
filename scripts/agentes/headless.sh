# A execução headless está suspensa (issue #36): iniciar.sh e despachar.sh consultam estas funções antes de iniciar
# um agente. Não há variável de ambiente para religar: isso é um PR próprio, com a autorização do Iago.
# Quem chama trata qualquer resultado diferente de 0 como suspenso, inclusive a função não existir.
headless_liberado() { return 1; }
# A forma sem --headless só vale num terminal: com a saída capturada ou redirecionada ela não é interativa.
terminal_presente() { [ -t 1 ]; }
