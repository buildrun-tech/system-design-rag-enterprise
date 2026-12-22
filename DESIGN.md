---
version: beta.1
name: NotebookLM
description: "Interface neutra em três áreas, na linha do Gemini Notebook: fundo cinza-claro, painéis brancos, botões em pílula. Os valores vivem em app/frontend/src/index.css."

colors:
  light:
    bg: "#f8f8f8"
    surface: "#ffffff"
    surface-muted: "#f0f0f1"
    border: "#e3e3e5"
    text: "#1f1f1f"
    text-secondary: "#5f6368"
    primary: "#0d0d0d"
    on-primary: "#ffffff"
    danger: "#b3261e"
    success: "#137333"
  dark:
    bg: "#131314"
    surface: "#1e1f20"
    surface-muted: "#2a2b2d"
    border: "#3c4043"
    text: "#e8eaed"
    text-secondary: "#9aa0a6"
    primary: "#f3f4f6"
    on-primary: "#16171d"
    danger: "#f2b8b5"
    success: "#81c995"

typography:
  fontFamily: "system-ui, sans-serif"
  title: { fontSize: 32px, fontSizeMobile: 24px, fontWeight: 600, lineHeight: 1.25 }
  heading: { fontSize: 16px, fontWeight: 600 }
  body: { fontSize: 16px, fontWeight: 400, lineHeight: 1.5 }

spacing: { base: 8px, scale: [8, 16, 24, 32] }
radius: { item: 12px, panel: 24px, control: 999px }
motion: { duration: 400ms, easing: ease }
breakpoints: [768px, 1200px]
---

## Princípios

- **Conteúdo primeiro.** A cor de superfície separa as áreas; sem sombra e sem degradê.
- **Paleta neutra.** Preto (claro no modo escuro) marca a ação principal. Vermelho só para erro e exclusão; verde só para acerto.
- **O usuário sabe onde está.** Breadcrumb com o nome real do notebook em todas as telas internas.
- **Linguagem de gente.** Nenhum enum, código, nome de tool ou mensagem de exceção na tela.

## Estrutura

| Área | ≥ 1200px | 768 a 1199px | < 768px |
|---|---|---|---|
| Fontes | coluna de 320px | coluna de 320px | gaveta |
| Chat | centro, texto até 760px | centro | tela inteira |
| Estúdio | coluna de 320px | gaveta | gaveta |

Cada área rola sozinha. Topo e campo de mensagem ficam sempre visíveis.

## Componentes

- **Button:** pílula de 40px. `primary` para a ação principal, uma por contexto; `secondary` para o resto; `danger` só para confirmar exclusão.
- **Input:** raio de 12px, sempre com rótulo. Placeholder é exemplo, não rótulo.
- **Card:** superfície com raio de 24px. Borda aparece no hover quando o card é clicável.
- **Modal:** `<dialog>` nativo. Ações à direita, "Cancelar" antes da ação principal.
- **Mensagens:** pergunta em bolha à direita; resposta em texto livre.

## Acessibilidade

- Texto com contraste mínimo de 4,5:1 nos dois temas, incluindo o secundário.
- Foco visível: contorno de 2px na cor primary, com 2px de afastamento.
- Botão só com ícone tem `aria-label` e `title`.
- Estado nunca depende só de cor: há sempre ícone ou texto.
- `prefers-reduced-motion` desliga as animações, exceto spinner e barra de progresso, que precisam sinalizar atividade.
