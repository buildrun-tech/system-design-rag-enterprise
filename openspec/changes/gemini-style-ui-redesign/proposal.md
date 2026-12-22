## Why

A UI atual expõe vocabulário técnico (`PENDING`, "Sources", "dev local", mensagens cruas do backend e do Cognito), não mostra em qual notebook o usuário está e esconde o histórico num `<select>`. O contêiner fixo de 1126px e o chat sem altura travada empurram o campo de mensagem para fora da tela em conversas longas.

Esta change repagina todas as telas na linha do Gemini Notebook (topo, fontes à esquerda, chat no centro, estúdio à direita), sem feature nova e sem mudança de backend.

## What Changes

- **Layout:** topo e três áreas no workspace (Fontes, chat, Estúdio), ocupando a janela inteira; painéis laterais recolhíveis, que viram gavetas em telas menores.
- **Navegação:** breadcrumb com o nome real do notebook e logo que volta à lista; o botão "voltar" sai.
- **Adicionar fontes:** o popup entregue por `add-url-source` (arquivo ou link `https`) ganha o novo visual e textos, com o mesmo contrato de API. O motivo da falha de cada fonte continua visível.
- **Conversas:** lista com título e data no lugar do `<select>`; "Nova conversa" e "Excluir conversa" ficam no mesmo painel.
- **Estúdio:** card "Quiz" no lugar do menu "Ações".
- **Notebooks:** grade de cards inteiramente clicáveis, com card "Criar notebook"; exclusão confirmada em modal próprio.
- **Login:** textos amigáveis, campos com rótulo visível.
- **Linguagem:** vocabulário único em português e tradução de erros por código; nenhum enum, nome de tool ou texto de exceção chega ao usuário.
- **Modo DEV:** disponível só no ambiente local (`vite dev`). **BREAKING** para quem inspeciona SSE em produção: usar o DevTools do navegador.
- **Correções de usabilidade:** erro ao excluir notebook passa a aparecer; falha no envio devolve o texto ao campo; envio bloqueado durante a resposta; falha de carregamento deixa de parecer lista vazia.
- **Identidade:** fundo cinza-claro, painéis brancos, cantos de 24px, botões em pílula, paleta neutra, texto secundário com contraste WCAG AA; equivalentes no modo escuro.

Fora de escopo, por serem features novas: pesquisa de fontes na web, compartilhar, notas, renomear notebook, arrastar e soltar arquivos, sugestões de pergunta, outros geradores do Estúdio e persistência do quiz na tela.

## Capabilities

### New Capabilities
- `frontend-user-language`: vocabulário voltado ao usuário final e tradução de erros da API e da autenticação.

### Modified Capabilities
- `frontend-design-system`: tokens, botão e card no novo estilo; modal com `<dialog>`; regras de acessibilidade.
- `frontend-notebooks`: card clicável, card de criação, exclusão em modal, erros visíveis.
- `frontend-workspace`: layout em três áreas, breadcrumb, popup de fontes, lista de conversas, modo DEV só em ambiente local, retomada após falha no envio.
- `frontend-auth`: rótulos de login, erros amigáveis e acesso ao "Sair".
- `tool-progress-display`: duração e nome técnico só no modo DEV.
- `conversation-quiz`: quiz acionado pelo Estúdio e exibido em modal.

## Impact

- **Dependência:** `add-url-source` precisa estar implementada e arquivada antes. As duas mexem em `WorkspacePage.tsx` e na spec `frontend-workspace`; os deltas daqui modificam requisitos criados lá.
- **Frontend:** `pages/*`, `components/*`, `index.css`, `components/ui/*`, `dev/useDevMode.ts`, `auth/useDirectAuth.ts`, `api/client.ts`, `index.html`, `e2e/*`.
- **Backend, API, DB, infra:** nenhuma mudança.
- **Dependências npm:** nenhuma nova.
- **Docs:** `DESIGN.md`.
