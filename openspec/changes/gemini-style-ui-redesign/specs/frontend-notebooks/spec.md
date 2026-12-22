## MODIFIED Requirements

### Requirement: Listagem de notebooks
O sistema SHALL exibir, na Tela 2, os notebooks do usuário autenticado obtidos de `GET /api/v1/notebooks`, em grade de cards com nome e data de criação.

#### Scenario: Usuário com notebooks existentes
- **WHEN** o usuário autenticado acessa a tela de notebooks
- **THEN** o sistema mostra o card "Criar notebook" seguido de um card por notebook, com nome e data

#### Scenario: Usuário sem notebooks
- **WHEN** o usuário autenticado acessa a tela de notebooks e não possui nenhum
- **THEN** o sistema explica para que serve um notebook e oferece "Criar notebook", sem erro

#### Scenario: Nome longo
- **WHEN** o nome do notebook não cabe no card
- **THEN** o texto é truncado, com o nome completo disponível em `title`

### Requirement: Criação de notebook
O sistema SHALL permitir criar um notebook informando nome (obrigatório) via `POST /api/v1/notebooks`, a partir da lista e do topo do workspace, com o mesmo modal.

#### Scenario: Criação bem-sucedida
- **WHEN** o usuário aciona "Criar notebook" e informa um nome válido
- **THEN** o sistema envia a requisição de criação e abre o workspace do novo notebook

#### Scenario: Nome inválido
- **WHEN** o usuário tenta criar um notebook com nome vazio ou só com espaços
- **THEN** o sistema não cria o notebook e mantém o modal aberto com uma mensagem

#### Scenario: Criação recusada pela API
- **WHEN** a API responde erro à criação
- **THEN** o modal continua aberto, com o nome digitado e uma mensagem amigável

### Requirement: Navegação para o workspace do notebook
O sistema SHALL navegar para a Tela 3 (workspace) ao acionar qualquer ponto do card do notebook, exceto o botão de excluir. O card SHALL ser um link, com suporte a teclado e a abrir em nova aba.

#### Scenario: Abrir notebook
- **WHEN** o usuário aciona o card de um notebook
- **THEN** o sistema navega para a rota do workspace daquele notebook (`/notebooks/{id}`)

#### Scenario: Excluir não abre
- **WHEN** o usuário aciona o botão de excluir do card
- **THEN** o sistema abre a confirmação e não navega

### Requirement: Exclusão de notebook
O sistema SHALL permitir excluir um notebook via `DELETE /api/v1/notebooks/{notebookId}`, mediante confirmação em modal que mostra o nome do notebook e avisa que a ação não pode ser desfeita.

#### Scenario: Exclusão confirmada
- **WHEN** o usuário aciona a lixeira em um notebook da lista e confirma a exclusão
- **THEN** o sistema envia a requisição de exclusão e remove o notebook da lista exibida

#### Scenario: Exclusão cancelada
- **WHEN** o usuário aciona a lixeira e cancela a confirmação
- **THEN** o sistema não envia requisição e o notebook permanece na lista

#### Scenario: Exclusão falha no backend
- **WHEN** a chamada `DELETE` retorna erro
- **THEN** o notebook volta à mesma posição e a tela mostra uma mensagem de erro, sem depender de modal aberto
