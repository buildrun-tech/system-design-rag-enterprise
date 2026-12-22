## MODIFIED Requirements

### Requirement: Painel lateral direito de quiz
O frontend SHALL exibir, no painel Estúdio à direita do workspace, o card "Quiz". Ao acioná-lo e confirmar, SHALL abrir um modal, chamar o `POST`, consultar o `GET` a cada 2 segundos enquanto o status for `PENDING` ou `PROCESSING` e interromper o polling em `COMPLETED` ou `FAILED`, ao fechar o modal ou ao desmontar a página.

#### Scenario: Confirmação
- **WHEN** o usuário aciona o card "Quiz"
- **THEN** o sistema pede confirmação antes de gerar
- **AND** informa que fechar a janela descarta o quiz

#### Scenario: Geração em andamento
- **WHEN** o usuário confirma a geração
- **THEN** o modal mostra "Criando seu quiz…" com indicador de carregamento
- **AND** o frontend consulta o status a cada 2 segundos

#### Scenario: Falha na geração
- **WHEN** o job retorna `FAILED` ou a requisição falha
- **THEN** o modal mostra "Não foi possível criar o quiz." e o botão "Tentar de novo"
- **AND** o `errorMessage` recebido não é exibido

#### Scenario: Sem conversa ativa
- **WHEN** não há conversa carregada
- **THEN** o card "Quiz" fica desabilitado
