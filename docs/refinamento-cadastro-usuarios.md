# Refinamento — Cadastro de Usuários pelo Recepcionista com Senha Provisória

## 1. História de Usuário

**Como** recepcionista da clínica,
**quero** cadastrar dentistas e outros recepcionistas sem precisar definir uma senha para eles,
**para que** o novo usuário receba o acesso por e-mail com uma senha provisória e defina a própria senha no primeiro login, e eu consiga gerenciar (visualizar e desativar) todos os usuários do sistema.

## 2. Contexto

- Hoje existe uma **tela pública de cadastro** (`/cadastro`) no front-end, onde a senha é digitada no momento do cadastro — **e também** um modal interno de cadastro de dentistas (`/dentistas` → `ModalNovoDentista`) que ainda exige senha, além de fluxos parciais de edição e desativação em `/dentistas/:id`.
- Na prática, **somente o recepcionista** (ou admin) cadastra novos usuários (dentistas e recepcionistas).
- A tela pública de cadastro será **removida**, e o cadastro passa a ser feito por uma tela interna de **Gestão de Usuários** (unificando ou alinhando os fluxos existentes em `/dentistas`), acessível ao recepcionista.
- O sistema passa a **gerar uma senha aleatória**, enviá-la por e-mail e **obrigar a troca** no primeiro login.

### Situação atual no back-end (referência)

| Item | Situação atual | Impacto |
|---|---|---|
| `POST /usuarios` | Já restrito a `ADMIN`/`RECEPCIONISTA`; recebe `senha` no `UsuarioRequest` | Remover `senha` do request; gerar senha no back |
| `UsuarioRequest.senha` | `@NotBlank` | Deixa de existir no cadastro |
| `UsuarioRequest.cro` | `@NotBlank` | Deve ser obrigatório **apenas para dentista** |
| `UsuarioRequest.ativo` | `@NotNull`, vem do front | Deve ser definido pelo back (`true` no cadastro) |
| `GET /usuarios` | Listagem já existe (`fkPerfil`, `nome`, paginação) | Ajustar para filtrar por `ativo`/termo (nome, e-mail, CPF) e expor `primeiroAcesso` |
| `DELETE /usuarios/{id}` | Já faz inativação lógica (`ativo = false`) | Substituir/complementar por `PATCH /usuarios/{id}/desativar` (regras RN15–RN18) e `reativar` |
| Envio de e-mail | Não há serviço de e-mail | Criar integração (ex.: Spring Mail / AWS SES) |
| Primeiro acesso | Não há controle | Novo campo `primeiroAcesso` / `senhaTemporariaExpiraEm` e inclusão no `UsuarioSessaoDto` |

### Situação atual no front-end (referência)

| Item / Arquivo | Situação atual | Impacto |
|---|---|---|
| Rota `/cadastro` (`src/App.jsx`, `src/pages/Cadastro/index.jsx`) | Tela pública com `nome`, `cpf`, `email`, `senha`, `cargo` (`fkPerfil`: 2 ou 3) e `cro` condicional (envia `'N/A'` para recepcionista e fallback `'SP-CD-00000'`) | Remover rota/página e qualquer referência a ela |
| `src/pages/Login/Login.jsx` | Exibe subtítulo fixo `"Recepcionista"`, link `"Cadastrar-se"` (`/cadastro`) e link inativo `"Esqueceu a sua senha?"` (`#`); redireciona sempre para `/dashboard` sem checar `primeiroAcesso` | Remover link de cadastro, ajustar subtítulo fixo e checar `primeiroAcesso` após login |
| `src/services/userService.js` | Só tem `cadastrar` via `fetch` direto (sem `apiClient`), enviando `senha` e `ativo`; mensagem 401/403 cita apenas *"administrador"* | Migrar para `apiClient`, remover `senha`/`ativo`, corrigir mensagens e adicionar listagem/desativação/reativação/reenvio/primeiro acesso |
| `/dentistas` (`src/pages/Dentistas/index.jsx`, `src/components/DoctorList/index.jsx`, `src/components/ModalNovoDentista/index.jsx`, `src/schemas/novoDentistaSchema.js`) | Já possui lista de dentistas (`GET /usuarios?fkPerfil=2`, com fallback em `/consultas` se 403), modal `+ Novo Dentista` exigindo `senha` (mín. 6 chars) e `forbiddenMessage` citando *"administradores"* | **Quebra** quando `POST /usuarios` remover `senha`; decidir unificação com Gestão de Usuários e remover campo `senha` |
| `/dentistas/:id` (`src/components/DoctorProfileOverview/index.jsx`, `src/components/ModalEditarDentista/index.jsx`, `src/services/doctorService.js`) | `deactivateDoctor` chama `DELETE /usuarios/{id}` (sem checar próprio usuário, consultas futuras nem reativação). `updateDoctor` chama `PUT /usuarios/{id}` enviando fallbacks `cpf: '00000000000'`, `senha: '123456'` e `ativo` | **Quebra/risco** quando `UsuarioResponse` omitir senha e `PUT` deixar de aceitar `senha`/`ativo`; migrar desativação para `PATCH` e remover `status`/fallbacks da edição |
| Links `/permissoes` (`DoctorList`, `DoctorProfileOverview`, `DentistaPerfilMobile`) | Botões `"Permissões"` / `"Ajustar Permissões"` apontam para `/permissoes`, rota inexistente em `App.jsx` (cai no fallback `/login`) | Remover ou tratar esses links para não redirecionar o usuário ao login |
| `src/App.jsx`, `src/utils/sessao.js`, `src/services/apiClient.js`, `src/components/Sidebar/index.jsx` | Rotas internas (`<Layout />`) não possuem guard de autenticação nem de `primeiroAcesso`; `apiClient` trata apenas `401` (não trata `403` de troca obrigatória); `Sidebar.handleLogout` só faz `navigate('/login')` **sem chamar `authService.logout()`** | Criar guard de sessão/`primeiroAcesso`, corrigir logout na `Sidebar` para limpar `localStorage.user` e cookie, e ajustar visibilidade do menu por perfil |
| `src/hooks/useDentistasOpcoes.js` vs `useDoctors.js` | Agendamento e Agenda já usam `GET /usuarios/dentistas` (apenas ativos — atende RN18). `MediaGallery` (`src/components/MediaGallery/index.jsx`) ainda usa `useDoctors()` (`GET /usuarios?fkPerfil=2`) | Avaliar migração de `MediaGallery` para `useDentistasOpcoes` (ou manter se precisar de inativos no histórico) |
| `nginx.conf` | Proxy reverso intercepta `^/(tipos-midia\|alexa\|usuarios\|...)` enviando direto para o back-end | **Não usar `/usuarios` como rota do React Router** (ao dar F5 em produção o Nginx envia para a API em vez da SPA); usar ex.: `/gestao-usuarios` ou `/equipe` |
| `Selenium - Validacao/` e `README.md` | `teste_login.py`, `teste_cadastro.py`, `executar_todos_testes.py` e `README.md` validam/documentam `/cadastro`, `"Cadastrar-se"` e `"Recepcionista"` no Login | Atualizar suíte Selenium e documentação do front-end |

## 3. Escopo

### Dentro do escopo
1. Remoção da tela pública de cadastro (`/cadastro`) e do link na tela de login.
2. Tela de Gestão de Usuários (listagem + cadastro + desativação/reativação + reenvio de acesso) e ajuste/unificação dos fluxos existentes em `/dentistas` (`ModalNovoDentista`, `DoctorProfileOverview`, `ModalEditarDentista`, `doctorService`, `userService`).
3. Geração automática de senha provisória.
4. Envio de e-mail com os dados de acesso.
5. Fluxo obrigatório de redefinição de senha no primeiro login (tela dedicada + guard de rota + logout corrigido).
6. Bloqueio de login para usuários desativados.

### Fora do escopo
- Fluxo de "Esqueci minha senha" (pode reaproveitar a estrutura, mas é outra história).
- Edição de permissões/perfis além de Dentista e Recepcionista (incluindo eventual nova tela `/permissoes`).
- Exclusão física de usuários.
- Persistência de `telefone` e `especialidades` no cadastro/edição do usuário no back-end (hoje existem visualmente em `ModalEditarDentista`, mas não existem na entidade `Usuario`).

## 4. Regras de Negócio

| ID | Regra |
|---|---|
| RN01 | Apenas usuários com perfil **Recepcionista** (ou Admin) podem cadastrar, listar, desativar e reativar usuários. |
| RN02 | O recepcionista **não informa senha** no cadastro de nenhum perfil. |
| RN03 | Ao cadastrar **Dentista**, são obrigatórios: nome, CPF, e-mail, perfil e **CRO** (e especialidades, se aplicável ao modelo atual). |
| RN04 | Ao cadastrar **Recepcionista**, são obrigatórios: nome, CPF, e-mail e perfil. CRO **não** é exibido nem exigido. |
| RN05 | CPF e e-mail devem ser **únicos** no sistema (inclusive entre usuários inativos). |
| RN06 | O sistema gera uma **senha provisória aleatória** (mín. 10 caracteres, contendo maiúscula, minúscula, número e caractere especial), usando gerador criptograficamente seguro (`SecureRandom`). |
| RN07 | A senha provisória é armazenada **apenas com hash** (BCrypt, como hoje). Nunca deve aparecer em logs nem na resposta da API. |
| RN08 | O usuário é criado com `ativo = true` e `primeiroAcesso = true`. |
| RN09 | Após o cadastro, o sistema envia um e-mail ao novo usuário com: nome, e-mail de login, senha provisória, link de acesso ao sistema e orientação de troca no primeiro acesso. |
| RN10 | Se o envio do e-mail falhar, o cadastro **não é perdido**; o recepcionista é avisado e pode **reenviar o acesso** (gera nova senha provisória e reenvia). |
| RN11 | No login, se `primeiroAcesso = true`, o usuário é redirecionado obrigatoriamente para a tela de redefinição de senha e **não pode acessar nenhuma outra funcionalidade** até concluir a troca. |
| RN12 | A nova senha deve seguir a política de senha (mín. 8 caracteres, maiúscula, minúscula, número e caractere especial), ser confirmada (digitada duas vezes) e ser **diferente** da senha provisória. |
| RN13 | Após a troca, `primeiroAcesso = false` e o usuário segue para a tela inicial do seu perfil. |
| RN14 | A senha provisória deve ter **validade** (sugestão: 72h). Expirada, o login é negado com mensagem orientando procurar a recepção (que pode reenviar o acesso). |
| RN15 | A desativação é **lógica** (`ativo = false`); os dados e o histórico (consultas, anamneses etc.) são preservados. |
| RN16 | Usuário desativado **não consegue fazer login** e sessões ativas devem ser invalidadas na próxima requisição. |
| RN17 | O recepcionista **não pode desativar o próprio usuário**. |
| RN18 | Dentista desativado **não aparece** como opção para novos agendamentos. Consultas futuras já agendadas devem ser sinalizadas ao recepcionista no momento da desativação (alerta de confirmação). |
| RN19 | Um usuário desativado pode ser **reativado** pelo recepcionista. |
| RN20 | Todas as ações (cadastro, desativação, reativação, reenvio de acesso, troca de senha) devem gerar log de auditoria (`AUDIT:`), como já é feito hoje, sem dados sensíveis. |

## 5. Critérios de Aceite (BDD)

### 5.1 Cadastro de dentista
```gherkin
Dado que estou logado como recepcionista
E estou na tela de Gestão de Usuários
Quando clico em "Novo usuário", seleciono o perfil "Dentista"
E preencho nome, CPF, e-mail e CRO válidos
E clico em "Salvar"
Então o usuário é criado como ativo e com primeiro acesso pendente
E o campo de senha não é exibido em nenhum momento
E um e-mail com a senha provisória é enviado ao dentista
E vejo a mensagem "Usuário cadastrado. Os dados de acesso foram enviados para o e-mail informado."
```

### 5.2 Cadastro de recepcionista
```gherkin
Dado que estou logado como recepcionista
Quando cadastro um novo usuário com perfil "Recepcionista"
Então o campo CRO não é exibido
E apenas nome, CPF e e-mail são obrigatórios
E o novo recepcionista recebe o e-mail com a senha provisória
```

### 5.3 Validações do cadastro
```gherkin
Cenário: E-mail ou CPF já cadastrado
  Quando tento cadastrar um usuário com e-mail ou CPF já existente
  Então o cadastro não é realizado
  E vejo a mensagem "Já existe um usuário com este e-mail/CPF"

Cenário: Dentista sem CRO
  Quando tento cadastrar um dentista sem CRO
  Então vejo a mensagem "CRO é obrigatório para dentistas"

Cenário: Falha no envio de e-mail
  Quando o usuário é salvo mas o envio do e-mail falha
  Então vejo o aviso "Usuário cadastrado, mas não foi possível enviar o e-mail"
  E a opção "Reenviar acesso" fica disponível para esse usuário
```

### 5.4 Primeiro login
```gherkin
Dado que recebi o e-mail com a senha provisória
Quando faço login com meu e-mail e a senha provisória
Então sou redirecionado para a tela "Redefinir senha"
E não consigo acessar outras telas/endpoints até redefinir a senha

Quando informo uma nova senha válida, diferente da provisória, e a confirmo
Então a senha é atualizada
E sou direcionado à tela inicial do meu perfil
E nos próximos logins não sou mais redirecionado para a redefinição

Cenário: Senha provisória expirada
  Quando faço login com uma senha provisória expirada
  Então o acesso é negado
  E vejo "Sua senha provisória expirou. Solicite um novo acesso à recepção."
```

### 5.5 Visão geral de usuários
```gherkin
Dado que estou logado como recepcionista
Quando acesso a tela de Gestão de Usuários
Então vejo a lista de todos os usuários com: nome, e-mail, CPF (mascarado), perfil, CRO (se dentista), status (Ativo/Inativo) e situação do primeiro acesso (Pendente/Concluído)
E posso buscar por nome, e-mail ou CPF
E posso filtrar por perfil e por status
E a lista é paginada
```

### 5.6 Desativar / reativar usuário
```gherkin
Dado que estou na Gestão de Usuários
Quando clico em "Desativar" em um usuário ativo
Então vejo um modal de confirmação
E, se for dentista com consultas futuras, o modal informa a quantidade de consultas afetadas
Quando confirmo
Então o status do usuário passa para "Inativo"
E ele não consegue mais fazer login

Cenário: Tentar desativar a si mesmo
  Então a ação "Desativar" não está disponível para o meu próprio usuário

Cenário: Reativar
  Quando clico em "Reativar" em um usuário inativo e confirmo
  Então o status volta para "Ativo" e ele consegue logar novamente
```

### 5.7 Reenviar acesso
```gherkin
Dado que um usuário está com primeiro acesso pendente
Quando clico em "Reenviar acesso"
Então uma nova senha provisória é gerada (invalidando a anterior)
E um novo e-mail é enviado
```

## 6. Proposta Técnica (Back-end)

### 6.1 Modelo de dados
Adicionar na tabela de usuário:

| Campo | Tipo | Descrição |
|---|---|---|
| `primeiro_acesso` | BOOLEAN NOT NULL DEFAULT FALSE | Indica troca de senha obrigatória |
| `senha_temporaria_expira_em` | TIMESTAMP NULL | Validade da senha provisória |
| `data_desativacao` | TIMESTAMP NULL | (opcional) auditoria |

> Usuários já existentes ficam com `primeiro_acesso = false` (não são afetados).

### 6.2 Endpoints

| Método | Rota | Perfil | Descrição |
|---|---|---|---|
| `POST` | `/usuarios` | RECEPCIONISTA/ADMIN | Cadastro **sem senha**. Gera senha, salva hash, envia e-mail. Retorna `201` + `UsuarioResponse` (sem senha). |
| `GET` | `/usuarios?fkPerfil=&termo=&ativo=&page=&size=&sort=` | RECEPCIONISTA/ADMIN | Listagem com filtros (nome/e-mail/CPF, perfil e status) e paginação, incluindo `ativo` e `primeiroAcesso`. |
| `PATCH` | `/usuarios/{id}/desativar` | RECEPCIONISTA/ADMIN | Desativação lógica (regras RN15–RN18; bloqueia auto-desativação). |
| `PATCH` | `/usuarios/{id}/reativar` | RECEPCIONISTA/ADMIN | Reativação. |
| `POST` | `/usuarios/{id}/reenviar-acesso` | RECEPCIONISTA/ADMIN | Gera nova senha provisória e reenvia e-mail. |
| `POST` | `/usuarios/primeiro-acesso/senha` | Autenticado com `primeiroAcesso=true` | Body: `senhaAtual`, `novaSenha`, `confirmacaoSenha`. |
| `POST` | `/usuarios/login` | Público | Mantém `userId`, `nome`, `email`, `perfil` e passa a retornar `primeiroAcesso: true/false` no `UsuarioSessaoDto`; nega login de inativos e de senha provisória expirada. |

- `DELETE /usuarios/{id}`: deixar de expor para o front (substituir por `PATCH /usuarios/{id}/desativar`), evitando exclusão física e garantindo atualização do `doctorService.deactivateDoctor` no front.
- `PUT /usuarios/{id}`: **não** deve mais permitir alterar senha nem `ativo` por esse endpoint (exige ajuste coordenado no `doctorService.updateDoctor` e `ModalEditarDentista`, que hoje enviam `ativo` e fallback de `senha`).
- **Consultas futuras na desativação (RN18):** definir se o front consultará `GET /consultas/dentista/{id}` filtrando agendamentos futuros ativos antes de abrir o modal ou se haverá endpoint/preview específico (ou retorno prévio com confirmação).
- **Compatibilidade com `GET /usuarios` existente:** `doctorService.listDoctorsPaginated` hoje envia `fkPerfil`, `nome`, `page`, `size`, `sort`; manter compatibilidade ou atualizar o serviço do front junto com o novo filtro de `ativo` e busca por e-mail/CPF.

### 6.3 Ajustes no `UsuarioRequest` / cadastro
- Remover `senha` e `ativo` do request de cadastro.
- `cro` validado condicionalmente (obrigatório só se perfil = Dentista; rejeitar placeholders como `"N/A"`).
- Criar DTOs específicos: `UsuarioCadastroRequest`, `UsuarioAtualizacaoRequest` (sem `senha` e `ativo`) e `RedefinirSenhaPrimeiroAcessoRequest`.
- No `UsuarioResponse`, nunca retornar o campo `senha` (ou retornar sempre `null`/omitido).

### 6.4 Segurança
- Filtro/interceptor: se o token pertence a usuário com `primeiroAcesso = true`, bloquear (`403`) qualquer endpoint exceto `/usuarios/primeiro-acesso/senha` e `/usuarios/logout`, retornando payload identificável para o front redirecionar à troca de senha.
- `AutenticacaoService`/`UserDetails`: `isEnabled()` deve refletir `ativo`.
- Na validação do JWT, verificar se o usuário ainda está ativo (RN16).

### 6.5 E-mail
- Criar `EmailService` (Spring Boot Mail via SMTP ou AWS SES — o projeto já usa AWS).
- Envio **assíncrono** (pode usar o RabbitMQ já configurado no projeto) para não travar o cadastro.
- Template HTML com: saudação, login, senha provisória, link do sistema, validade e aviso de troca obrigatória.
- Variáveis em `.env`: `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`, `APP_FRONT_URL`.

## 7. Proposta Técnica (Front-end)

> Caminho analisado: `/home/luiz/Documents/Projetos/lumina/front/Front-End/Front-End`

### 7.1 Remoção do cadastro público e ajustes no Login
1. **Remover** a rota `/cadastro` em `src/App.jsx` e a página `src/pages/Cadastro/`.
2. Em `src/pages/Login/Login.jsx`:
   - Remover o link `"Não possui conta? Cadastrar-se"` (`/cadastro`).
   - Remover ou generalizar `<p className={styles.cargo}>Recepcionista</p>`, pois Dentistas, Recepcionistas e Admins entram pela mesma tela.
   - Tratar o link morto `"Esqueceu a sua senha?"` (`href="#"`): ocultar até a história futura ou exibir aviso orientando solicitar novo acesso à recepção.
   - Em `fazerLogin`, inspecionar o retorno de `authService.login(email, senha)`: se `primeiroAcesso === true`, redirecionar para `/redefinir-senha` (sem navegar para `/dashboard`); caso contrário, redirecionar para a tela inicial do perfil.

### 7.2 Sessão, Logout, Interceptação HTTP e Guards de Rota
1. **Corrigir logout na `Sidebar` (`src/components/Sidebar/index.jsx`):** hoje `handleLogout` apenas executa `navigate('/login')`, mantendo `localStorage.user` sujo e o cookie HttpOnly ativo. Deve chamar `await authService.logout()` antes de navegar para `/login`.
2. **Helpers de sessão (`src/utils/sessao.js`):** adicionar `isRecepcionista()`, `isAdmin()`, `podeGerenciarUsuarios()` (`ADMIN` ou `RECEPCIONISTA`), `isPrimeiroAcesso()` e `getUsuarioLogadoId()` (usando `userId`, necessário para impedir auto-desativação na UI — RN17).
3. **Guards de rota (`src/App.jsx`):** proteger todas as rotas dentro de `<Layout />`:
   - Se não houver sessão válida (`!authService.isAuthenticated()`), redirecionar para `/login`.
   - Se `isPrimeiroAcesso() === true`, redirecionar obrigatoriamente para `/redefinir-senha` em qualquer tentativa de acesso às rotas internas.
   - Restringir a rota de Gestão de Usuários a `ADMIN` e `RECEPCIONISTA`.
4. **Interceptação de `403` no `apiClient.js` (`src/services/apiClient.js`):** além do tratamento atual de `401`, caso a API retorne `403` indicando `primeiroAcesso` pendente, atualizar o estado da sessão local e redirecionar para `/redefinir-senha`.

### 7.3 Gestão de Usuários e alinhamento com `/dentistas`
1. **Rota sem conflito com `nginx.conf`:** o `nginx.conf` do front faz proxy reverso para o back-end na regex `^/(tipos-midia|alexa|usuarios|...)`. Portanto, a rota do React Router **não deve ser `/usuarios`** (usar `/gestao-usuarios` ou `/equipe`, ou ajustar o `nginx.conf`), evitando falha ao recarregar a página (F5) em produção.
2. **Menu lateral (`src/components/Sidebar/index.jsx`):** incluir o item **Usuários / Equipe** visível apenas quando `podeGerenciarUsuarios()` for verdadeiro.
3. **Tela de Gestão de Usuários:**
   - Tabela/listagem com: nome, e-mail, CPF (alinhar formatação/ofuscação — hoje `src/utils/formatar.js` possui apenas `formatarCpf`), perfil, CRO (se dentista), status (`Ativo`/`Inativo`) e situação do primeiro acesso (`Pendente`/`Concluído`).
   - Busca por nome, e-mail ou CPF, filtros por perfil e status, e paginação (todos operados server-side via `GET /usuarios`, evitando filtragem só no cliente como ocorre hoje com `status` em `DoctorList`).
   - Botão **"Novo usuário"** abrindo modal/formulário com seleção de perfil (`Dentista`/`Recepcionista`), campo CRO condicional (obrigatório só para Dentista, sem enviar `'N/A'` ou placeholder) e **sem campo de senha**.
   - Tratamento de falha parcial no envio de e-mail (RN10 / BDD 5.3): exibir aviso sem perder o usuário criado e disponibilizar **"Reenviar acesso"** na listagem.
   - Ações por usuário:
     - **Desativar** (para ativos, oculto/desabilitado para o próprio usuário logado — RN17): modal de confirmação exibindo contagem de consultas futuras quando for dentista (RN18).
     - **Reativar** (para inativos, com modal de confirmação — RN19).
     - **Reenviar acesso** (quando `primeiroAcesso = true`).
4. **Ajustes obrigatórios nos fluxos existentes de `/dentistas`:**
   - **Definir com o PO** se `/dentistas` permanece como diretório/perfil clínico (removendo `+ Novo Dentista` e `Desativar Perfil` duplicados) ou se compartilha o novo modal/serviço (ver Seção 10).
   - Caso `ModalNovoDentista` (`src/components/ModalNovoDentista/index.jsx` + `src/schemas/novoDentistaSchema.js`) seja mantido ou adaptado: **remover obrigatoriamente o campo `senha`**, trocar o título/fluxo conforme decisão e remover o estado local temporário `dentistasCadastrados` (`local: true`) em `DoctorList` que hoje impede clicar no card recém-criado.
   - Em `DoctorList` (`src/components/DoctorList/index.jsx`): atualizar `forbiddenMessage` (que hoje cita apenas *"administradores"*).
   - Em `DoctorProfileOverview` (`src/components/DoctorProfileOverview/index.jsx`):
     - Impedir exibição/ação de desativação para o próprio usuário (RN17); exibir ação de **Reativar** quando o perfil já estiver inativo (RN19); incluir aviso de consultas futuras no modal de confirmação (RN18).
     - Remover ou tratar os botões `"Permissões"` / `"Ajustar Permissões"` em `DoctorList`, `DoctorProfileOverview` e `DentistaPerfilMobile` que apontam para `/permissoes` (rota inexistente em `App.jsx`).
   - Em `ModalEditarDentista` (`src/components/ModalEditarDentista/index.jsx` + `src/schemas/dentistaEdicaoSchema.js`): **remover o select `status` (`Ativo`/`Inativo`)** para não burlar o fluxo oficial de desativação/reativação, e alinhar campos `telefone`/`especialidades` que hoje não são persistidos pelo back-end.
   - Em `MediaGallery` (`src/components/MediaGallery/index.jsx`): hoje usa `useDoctors()` (`GET /usuarios?fkPerfil=2` + `GET /consultas`); avaliar troca para `useDentistasOpcoes()` (`GET /usuarios/dentistas`) caso deseje listar apenas dentistas ativos e evitar fallback pesado para dentistas.
   - **Agendamento (`useDentistasOpcoes`):** `FormularioAgendamento`, `FiltrosSidebar`, `ListaConsultasDia` e `NovoAgendamentoPage` já consomem `GET /usuarios/dentistas`, que filtra apenas dentistas ativos no back-end (atende RN18).

### 7.4 Serviços de API (`userService.js` e `doctorService.js`)
1. **`src/services/userService.js`:**
   - Migrar de `fetch` direto para `apiClient` (`apiGet`, `apiPost`, `apiPatch`, `apiPut`).
   - Remover `senha` e `ativo` de `cadastrar`.
   - Corrigir mensagem de `401`/`403` (que hoje cita apenas *"administrador"*).
   - Implementar métodos: `listarUsuarios(filtros)`, `cadastrarUsuario(dados)`, `desativarUsuario(id)`, `reativarUsuario(id)`, `reenviarAcesso(id)` e `redefinirSenhaPrimeiroAcesso(dados)`.
2. **`src/services/doctorService.js`:**
   - `createDoctor`: remover `senha` e `ativo` do payload (ou delegar para `userService.cadastrarUsuario`).
   - `deactivateDoctor`: trocar `apiDelete('/usuarios/' + id)` por `apiPatch('/usuarios/' + id + '/desativar')`.
   - `updateDoctor`: **remover os fallbacks `cpf: ... ?? '00000000000'` e `senha: ... ?? '123456'`** e parar de enviar `senha` e `ativo` no `PUT /usuarios/{id}`.

### 7.5 Tela Redefinir Senha (Primeiro Acesso)
1. Criar rota `/redefinir-senha` fora da `Sidebar` (layout focado como `Login`, acessível somente quando autenticado com `primeiroAcesso = true`).
2. Campos: **Senha provisória (atual)**, **Nova senha** e **Confirmar nova senha** (reaproveitando `src/components/Input` que já possui botão mostrar/ocultar senha).
3. Validação com `react-hook-form` + `zod` seguindo a **RN12** (mín. 8 caracteres, maiúscula, minúscula, número, caractere especial, confirmação igual e diferente da senha provisória), com **regras visíveis** em tempo real e **indicador de força**.
4. Ao receber `200 OK` de `POST /usuarios/primeiro-acesso/senha`: atualizar `localStorage.user` (`primeiroAcesso: false`) e redirecionar para a tela inicial do perfil.

### 7.6 Testes automatizados e documentação do Front-end
- Remover/substituir `Selenium - Validacao/teste_cadastro.py` e atualizar `Selenium - Validacao/executar_todos_testes.py`.
- Atualizar `Selenium - Validacao/teste_login.py` (que hoje valida o texto `"Recepcionista"` e o link `"Cadastrar-se"` → `/cadastro`).
- Atualizar `README.md` do repositório front-end (tabela de rotas que ainda documenta `/` → `/cadastro` e `/cadastro`).

## 8. Fluxo

```mermaid
sequenceDiagram
    actor R as Recepcionista
    participant F as Front
    participant B as Back-end
    participant E as Serviço de E-mail
    actor U as Novo usuário

    R->>F: Preenche dados (sem senha)
    F->>B: POST /usuarios
    B->>B: Gera senha aleatória, salva hash, primeiroAcesso=true
    B->>E: Envia e-mail com senha provisória
    B-->>F: 201 Created
    E-->>U: E-mail com dados de acesso
    U->>F: Login com senha provisória
    F->>B: POST /usuarios/login
    B-->>F: 200 { primeiroAcesso: true }
    F->>U: Tela "Redefinir senha"
    U->>F: Nova senha + confirmação
    F->>B: POST /usuarios/primeiro-acesso/senha
    B->>B: Salva hash, primeiroAcesso=false
    B-->>F: 200 OK
    F->>U: Tela inicial
```

## 9. Tarefas sugeridas

**Back-end**
- [x] **1.** Migration: `primeiro_acesso`, `senha_temporaria_expira_em`, `data_desativacao` (e unicidade de `email`/`cpf`).
- [x] **2.** Atualizar entidade `Usuario`, `UsuarioRepository`, DTOs e `UsuarioMapper` *(arquitetura MVC atual; `UsuarioCommand` e `UsuarioJpaEntity` foram removidos na unificação de `fix/clean-arch`)*.
- [x] **3.** `GeradorSenhaService` com `SecureRandom` e validação da política de senha.
- [x] **4.** `EmailService` + template HTML + configuração de envio (e suporte a falha parcial / envio assíncrono).
- [x] **5.** Refatorar `POST /usuarios` e `PUT /usuarios/{id}` (sem senha no cadastro, CRO condicional, `ativo` definido no back, sem alterar senha/status no `PUT`).
- [x] **6.** Endpoints de desativar, reativar, reenviar acesso e redefinir senha de primeiro acesso.
- [x] **7.** Ajustar login (`primeiroAcesso`, inativo, expiração), validação no filtro JWT e filtro de bloqueio de primeiro acesso.
- [x] **8.** Filtros (`fkPerfil`, `termo`, `ativo`) e paginação em `GET /usuarios`.
- [x] **9.** Testes unitários e de integração; atualizar Swagger.

### 9.1 Passo a passo detalhado — Back-end

> **Contexto arquitetural observado no repositório:** o back-end segue o padrão MVC unificado (`controller` → `service` → `repository` → `model`) com Java 21, DTOs em Java `record` (`dto/usuario/`) e entidades JPA com Lombok (`model/`). Não há Flyway/Liquibase nem `spring-boot-starter-mail` configurados ainda no `pom.xml`.

#### Passo 1 — Migration (`primeiro_acesso`, `senha_temporaria_expira_em`, `data_desativacao`)
1. **Definir a ferramenta de migration:** hoje o projeto usa `spring.jpa.hibernate.ddl-auto=create-drop` apenas em `application-local.properties` e `src/test/resources/application.properties` (H2 em `MODE=MySQL`), sem controle de versão SQL em `application.properties` (MySQL).
   - **Opção recomendada:** adicionar `org.flywaydb:flyway-core` e `org.flywaydb:flyway-mysql` no `pom.xml`, criando `src/main/resources/db/migration/`.
   - **Se adotar Flyway em base já existente:** configurar `spring.flyway.baseline-on-migrate=true` e `spring.flyway.baseline-version=1` em `application.properties`, e desabilitar o Flyway nos perfis H2 de teste/local (`spring.flyway.enabled=false`) caso continuem usando `ddl-auto=create-drop` (ou criar `V1__baseline.sql` e migrar tudo para `ddl-auto=validate`).
2. **Criar a migration** (ex.: `V2__usuario_primeiro_acesso_e_desativacao.sql`) alterando a tabela `usuario`:
   - `primeiro_acesso BOOLEAN NOT NULL DEFAULT FALSE` — garante que usuários existentes não sejam bloqueados;
   - `senha_temporaria_expira_em DATETIME NULL`;
   - `data_desativacao DATETIME NULL`.
3. **Garantir unicidade no banco (RN05):** antes de criar `CONSTRAINT uk_usuario_email UNIQUE (email)` e `CONSTRAINT uk_usuario_cpf UNIQUE (cpf)` na migration, validar se não existem duplicidades legadas na tabela `usuario`.
4. **Atualizar `DatabaseSeeder`** (`src/main/java/com/lumina/backend/configure/DatabaseSeeder.java`): no método `seedUsuarios()`, definir explicitamente `u.setPrimeiroAcesso(false)` para os usuários de demonstração/recepção criados no boot.

#### Passo 2 — Atualizar entidade `Usuario`, `UsuarioRepository`, DTOs e `UsuarioMapper`
1. **Entidade `Usuario` (`src/main/java/com/lumina/backend/model/Usuario.java`):**
   - Adicionar os atributos mapeados:
     - `@Column(name = "primeiro_acesso", nullable = false) private Boolean primeiroAcesso = false;`
     - `@Column(name = "senha_temporaria_expira_em") private LocalDateTime senhaTemporariaExpiraEm;`
     - `@Column(name = "data_desativacao") private LocalDateTime dataDesativacao;`
   - Adicionar `@PrePersist` para inicializar `ativo = true` e `primeiroAcesso = false` quando nulos, além de helpers de domínio como `isPrimeiroAcesso()` e `isSenhaTemporariaExpirada(LocalDateTime agora)`.
   - Atenção ao `@AllArgsConstructor`: ao adicionar novos campos na classe, manter um construtor compatível ou atualizar as chamadas existentes em `UsuarioControllerTest` e `UsuarioServiceTest`.
2. **Repositório `UsuarioRepository` (`src/main/java/com/lumina/backend/repository/UsuarioRepository.java`):**
   - Adicionar checagens de unicidade (RN05 — inclusive entre inativos):
     - `boolean existsByEmailIgnoreCase(String email);`
     - `boolean existsByCpf(String cpf);`
     - `boolean existsByEmailIgnoreCaseAndIdUsuarioNot(String email, Long idUsuario);`
     - `boolean existsByCpfAndIdUsuarioNot(String cpf, Long idUsuario);`
   - Preferir `findByEmailIgnoreCase(String email)` (ou normalizar e-mail para minúsculas no cadastro/login).
3. **Novos DTOs em `src/main/java/com/lumina/backend/dto/usuario/` (todos em Java `record`):**
   - `UsuarioCadastroRequest`: `nome` (`@NotBlank`), `cpf` (`@NotBlank @CPF`), `email` (`@NotBlank @Email`), `fkPerfil` (`@NotNull`), `cro` (opcional no Bean Validation; validado condicionalmente para Dentista). **Sem `senha` e sem `ativo`.**
   - `UsuarioAtualizacaoRequest`: `nome`, `cpf` (`@CPF`), `email` (`@Email`), `fkPerfil`, `cro`. **Sem `senha` e sem `ativo`** (Seção 6.2).
   - `RedefinirSenhaPrimeiroAcessoRequest`: `senhaAtual` (`@NotBlank`), `novaSenha` (`@NotBlank`), `confirmacaoSenha` (`@NotBlank`).
   - *(Se o back-end fornecer a contagem prévia de consultas futuras para o modal da RN18)*: criar `DesativacaoPreviewResponse(Long idUsuario, long consultasFuturas)` ou equivalente.
4. **Atualizar DTOs existentes em `dto/usuario/`:**
   - `UsuarioResponse`: **remover o campo `senha`** (RN07) e incluir `Boolean primeiroAcesso` (e opcionalmente `String perfil` além de `fkPerfil`, mais `LocalDateTime dataDesativacao`).
   - *(Para retorno de cadastro/reenvio com status de envio de e-mail — RN10)*: avaliar adicionar `Boolean emailEnviado` (e `String avisoEmail`) no DTO de resposta do cadastro/reenvio ou criar `UsuarioAcessoResponse` para não quebrar contratos de listagem.
   - `UsuarioTokenDto` e `UsuarioSessaoDto`: adicionar `boolean primeiroAcesso` para retornar no `POST /usuarios/login`.
   - `UsuarioDetalhesDto`: incluir `Boolean ativo`, `Boolean primeiroAcesso` e `LocalDateTime senhaTemporariaExpiraEm`; **alterar `isEnabled()`** (hoje retorna `true` fixo) para `return Boolean.TRUE.equals(this.ativo);`.
5. **Atualizar `UsuarioMapper` (`src/main/java/com/lumina/backend/dto/usuario/UsuarioMapper.java`):**
   - Criar `of(UsuarioCadastroRequest)` sem senha (ou delegar ao service).
   - Atualizar `toDto(Usuario)` removendo `model.getSenha()` e mapeando `primeiroAcesso`.
   - Atualizar `of(Usuario, String token)` e `ofSessao(UsuarioTokenDto)` para propagar `primeiroAcesso`.

#### Passo 3 — `GeradorSenhaService` com `SecureRandom`
1. **Criar `GeradorSenhaService`** em `src/main/java/com/lumina/backend/service/usuario/GeradorSenhaService.java` (`@Service`).
2. **Geração segura (RN06):**
   - Usar `java.security.SecureRandom` para gerar senha provisória com tamanho mínimo de 10 caracteres (sugestão: 12 caracteres).
   - Definir alfabetos separados para: letras maiúsculas, letras minúsculas, dígitos e caracteres especiais seguros (ex.: `!@#$%&*-_=+?`).
   - Garantir explicitamente ao menos 1 caractere de cada um dos 4 grupos, preencher as posições restantes a partir da união dos grupos e embaralhar com `Collections.shuffle(lista, secureRandom)` para não deixar posições fixas previsíveis.
3. **Validação da política de senha (RN12):**
   - Criar método `validarPoliticaSenha(String senha)` (aqui ou em componente dedicado) verificando: tamanho `>= 8`, pelo menos 1 maiúscula, 1 minúscula, 1 dígito e 1 caractere especial, lançando exceção clara (`400 Bad Request`) em caso de violação.

#### Passo 4 — `EmailService` + template + configuração
1. **Adicionar dependências no `pom.xml`:**
   - Se usar SMTP (`JavaMailSender`): adicionar `org.springframework.boot:spring-boot-starter-mail` e (opcional, recomendado para template limpo) `org.springframework.boot:spring-boot-starter-thymeleaf`.
   - Se optar por AWS SES SDK (ponto em aberto #1): adicionar `software.amazon.awssdk:ses` (mesma versão `2.44.10` já usada para `s3` e `textract`).
2. **Configurar propriedades:**
   - Em `application.properties`, `application.properties.example` e `.env.example`:
     - `spring.mail.host=${MAIL_HOST:}`, `spring.mail.port=${MAIL_PORT:587}`, `spring.mail.username=${MAIL_USERNAME:}`, `spring.mail.password=${MAIL_PASSWORD:}`, `spring.mail.properties.mail.smtp.auth=${MAIL_SMTP_AUTH:true}`, `spring.mail.properties.mail.smtp.starttls.enable=${MAIL_SMTP_STARTTLS:true}`, e timeouts curtos (`connectiontimeout=5000`, `timeout=5000`, `writetimeout=5000`).
     - `lumina.mail.from=${MAIL_FROM:no-reply@lumina.com}` e `lumina.mail.enabled=${MAIL_ENABLED:true}`.
     - `lumina.seguranca.senha-temporaria-validade-horas=${SENHA_TEMPORARIA_VALIDADE_HORAS:72}`.
     - **Reaproveitar `app.public-url=${APP_PUBLIC_URL:http://localhost:5173}`** que já existe em `application.properties` e `docker-compose.yml` para gerar o link de login (ou aceitar `APP_FRONT_URL` como alias).
   - Em `application-local.properties` e `src/test/resources/application.properties`: definir `lumina.mail.enabled=false` para não tentar conectar em servidor SMTP durante desenvolvimento offline ou testes automatizados.
3. **Criar template HTML:**
   - O diretório `src/main/resources/templates/` já existe (vazio). Criar `src/main/resources/templates/email-acesso-inicial.html` contendo: nome do usuário, e-mail de login, senha provisória, validade em horas, link `${appPublicUrl}/login` e aviso de troca obrigatória no primeiro acesso (RN09).
4. **Implementar `EmailService` (`src/main/java/com/lumina/backend/service/email/EmailService.java`):**
   - Método `enviarAcessoProvisorio(String destinatario, String nome, String senhaProvisoria, LocalDateTime expiraEm)` usando `JavaMailSender` + `MimeMessageHelper` (`UTF-8`, HTML).
   - **Nunca logar a senha provisória** (nem em erro nem em debug — RN07 / RN20); registrar apenas o destinatário e o resultado.
5. **Atenção ao requisito RN10 vs envio assíncrono (Seção 6.5):**
   - A **RN10 / BDD 5.3** exige avisar o recepcionista na resposta quando o envio falhar (*"Usuário cadastrado, mas não foi possível enviar o e-mail"*).
   - **Modelo síncrono protegido (recomendado para atender RN10 diretamente):** persistir o usuário primeiro e chamar `emailService.enviarAcessoProvisorio(...)` fora da transação de escrita (ou capturando `MailException`/`RuntimeException` sem rollback), retornando `emailEnviado = false` para o front exibir o aviso e habilitar **"Reenviar acesso"**.
   - **Se optar por fila assíncrona via `RabbitMqConfig`** (como citado na Seção 6.5): criar exchange/fila/DLQ seguindo o padrão de `QUEUE_WHATSAPP`, ciente de que nesse modelo a senha provisória transitará no payload AMQP (não logar o evento/DLQ) e a falha de SMTP ocorrerá após o `201 Created`.

#### Passo 5 — Refatorar `POST /usuarios` e `PUT /usuarios/{id}`
1. **Fechar brecha atual em `SecurityConfiguracao.java`:**
   - Hoje `"/usuarios"` está listado em `URLS_PERMITIDAS` (linha 75). **Remover `"/usuarios"`** de `URLS_PERMITIDAS`, mantendo públicos apenas `"/usuarios/login/**"` e `"/usuarios/logout/**"`.
2. **Mover a lógica de cadastro do controller para `UsuarioService.cadastrar(UsuarioCadastroRequest)`:**
   - Hoje `UsuarioController.cadastrarUsuarios` codifica a senha no controller e chama `service.salvar(...)`. Refatorar o controller para apenas delegar ao service e registrar o log `AUDIT:`.
3. **Implementar regras de validação no `UsuarioService.cadastrar`:**
   - Normalizar `email` (`trim().toLowerCase(Locale.ROOT)`) e higienizar `cpf` (`replaceAll("\\D", "")`).
   - Validar unicidade (RN05): `existsByEmailIgnoreCase` → `EmailDuplicadoException` (`409` no `GlobalExceptionHandler`); `existsByCpf` → `CpfDuplicadoException` (`409`).
   - Buscar o `Perfil` via `PerfilRepository.findById(request.fkPerfil())` (`EntidadeNaoEncontradaException` se não existir; validar se permite apenas `Dentista`/`Recepcionista` conforme decisão do ponto em aberto #3).
   - Validar `cro` condicional (RN03/RN04/Seção 6.3): se perfil for `Dentista`, exigir `cro` não vazio e rejeitar placeholders como `"N/A"` (lançar exceção de regra de negócio `400 Bad Request` com `"CRO é obrigatório para dentistas"` — BDD 5.3); se for `Recepcionista`/`Admin`, gravar `cro = null`.
4. **Gerar senha, estado inicial e expiração (RN06, RN07, RN08, RN14):**
   - Gerar senha provisória com `GeradorSenhaService`.
   - Persistir `passwordEncoder.encode(senhaProvisoria)`.
   - Definir `ativo = true`, `primeiroAcesso = true`, `dataDesativacao = null` e `senhaTemporariaExpiraEm = LocalDateTime.now(clock).plusHours(validadeHoras)` (injetar o bean `Clock` de `AgendaConfig` para facilitar testes determinísticos).
   - Salvar no `UsuarioRepository`, disparar `EmailService` tratando falha parcial (RN10), gerar log `AUDIT:` **sem a senha** (RN20) e retornar `201 Created` com `UsuarioResponse` sem `senha` (e indicador de envio de e-mail).
5. **Ajustar `PUT /usuarios/{id}` (`UsuarioController.atualizar` e `UsuarioService.atualizar`):**
   - Alterar o request para `UsuarioAtualizacaoRequest` (**sem `senha` e sem `ativo`** — Seção 6.2).
   - Remover `definirSenha(...)` e `existente.setAtivo(...)` de `UsuarioService.atualizar`, evitando alteração de senha ou burla de desativação por `PUT`.
   - Validar duplicidade de `email`/`cpf` ignorando o próprio `id` e consistência de `cro` caso seja Dentista.

#### Passo 6 — Endpoints de desativar, reativar, reenviar acesso e redefinir senha de primeiro acesso
1. **`PATCH /usuarios/{id}/desativar` (RN01, RN15–RN18, RN20):**
   - Anotar no `UsuarioController` com `@PreAuthorize("hasAnyRole('ADMIN', 'RECEPCIONISTA')")`.
   - No `UsuarioService.desativar(Long id, String emailLogado)`:
     - Buscar o usuário alvo (`buscarExistente(id)` → `404` se inexistente).
     - **Impedir auto-desativação (RN17):** verificar se `alvo.getEmail().equalsIgnoreCase(emailLogado)` (ou comparar IDs via `UsuarioLogadoService`); se igual, lançar exceção `400 Bad Request` (ex.: `"Você não pode desativar o próprio usuário."`).
     - Definir `alvo.setAtivo(false)` e `alvo.setDataDesativacao(LocalDateTime.now(clock))` e salvar (RN15).
     - **Consultas futuras de dentista (RN18):** criar query em `ConsultaRepository` contando/listando consultas futuras ativas do dentista (`data > hoje` ou `data = hoje` e `horarioInicio >= agora`, excluindo `CANCELADA`, `CANCELADO`, `FINALIZADA`, `CONCLUIDA`) e expor endpoint de prévia (`GET /usuarios/{id}/consultas-futuras` ou `GET /usuarios/{id}/desativacao-preview`) caso o front exiba o alerta antes da confirmação (ponto em aberto #5).
     - Registrar log `AUDIT: Usuario [{}] desativou usuario ID [{}]`.
     - Substituir o uso de `DELETE /usuarios/{id}` no front (removendo-o ou mantendo-o deprecado temporariamente apontando para a mesma regra até o ajuste do front).
2. **`PATCH /usuarios/{id}/reativar` (RN01, RN19, RN20):**
   - Anotar com `@PreAuthorize("hasAnyRole('ADMIN', 'RECEPCIONISTA')")`.
   - Em `UsuarioService.reativar(Long id)`: buscar usuário (`404` se inexistente), definir `ativo = true`, `dataDesativacao = null`, salvar e registrar log `AUDIT:`.
3. **`POST /usuarios/{id}/reenviar-acesso` (RN01, RN06–RN10, RN14, RN20):**
   - Anotar com `@PreAuthorize("hasAnyRole('ADMIN', 'RECEPCIONISTA')")`.
   - Em `UsuarioService.reenviarAcesso(Long id)`:
     - Buscar usuário (`404` se inexistente); validar se está ativo (se inativo, orientar reativar primeiro) e com `primeiroAcesso = true`.
     - Gerar **nova** senha provisória via `GeradorSenhaService`, sobrescrever `senha` com o novo hash BCrypt (invalidando a anterior imediatamente — BDD 5.7), manter `primeiroAcesso = true` e renovar `senhaTemporariaExpiraEm`.
     - Salvar e enviar e-mail via `EmailService` (retornando status do envio para tratar RN10).
     - Registrar log `AUDIT:` sem senha.
4. **`POST /usuarios/primeiro-acesso/senha` (RN11–RN13, RN20):**
   - Anotar com `@PreAuthorize("isAuthenticated()")`.
   - Obter o usuário autenticado a partir de `SecurityContextHolder.getContext().getAuthentication().getName()`.
   - Em `UsuarioService.redefinirSenhaPrimeiroAcesso(String email, RedefinirSenhaPrimeiroAcessoRequest request)`:
     - Validar que o usuário está ativo e possui `primeiroAcesso = true` (caso contrário, `400`/`403`).
     - Validar se a senha provisória não expirou (`senhaTemporariaExpiraEm` vs `LocalDateTime.now(clock)` — RN14).
     - Verificar `passwordEncoder.matches(request.senhaAtual(), usuario.getSenha())` (`400`/`401` se inválida).
     - Validar `novaSenha.equals(confirmacaoSenha)`, validar política de força via `GeradorSenhaService` e garantir `!passwordEncoder.matches(request.novaSenha(), usuario.getSenha())` (RN12: diferente da provisória).
     - Atualizar `senha = passwordEncoder.encode(request.novaSenha())`, `primeiroAcesso = false`, `senhaTemporariaExpiraEm = null` e salvar.
     - Registrar log `AUDIT:` e retornar `200 OK` com `UsuarioSessaoDto` (`primeiroAcesso = false`).

#### Passo 7 — Ajustar login (`primeiroAcesso`, inativo, expiração) e filtro de bloqueio
> **Pontos críticos no código atual:** hoje `UsuarioDetalhesDto.isEnabled()` retorna `true` fixo, e tanto `AutenticacaoProvider` quanto `AutenticacaoFilter` **não checam** `userDetails.isEnabled()`. Além disso, `GlobalExceptionHandler` captura qualquer `AuthenticationException` como `"Credenciais inválidas..."` (`401`).

1. **Atualizar `AutenticacaoProvider` (`src/main/java/com/lumina/backend/security/AutenticacaoProvider.java`):**
   - Injetar `Clock` (ou passar na criação do bean em `SecurityConfiguracao`).
   - Primeiro validar a senha (`passwordEncoder.matches(password, userDetails.getPassword())`); se inválida, lançar `BadCredentialsException` (evita vazar se uma conta existe ou está desativada antes de validar a senha).
   - Em seguida, validar status do `userDetails` (ex.: `UsuarioDetalhesDto`):
     - Se `!userDetails.isEnabled()` → lançar `DisabledException("Usuário desativado. Procure a recepção.")` (RN16).
     - Se `primeiroAcesso == true` e `senhaTemporariaExpiraEm` expirou → lançar exceção customizada (ex.: `SenhaProvisoriaExpiradaException extends AuthenticationException`) com a mensagem `"Sua senha provisória expirou. Solicite um novo acesso à recepção."` (RN14 / BDD 5.4).
2. **Mapear exceções de autenticação no `GlobalExceptionHandler`:**
   - Adicionar handlers específicos **antes** de `AuthenticationException` para `SenhaProvisoriaExpiradaException` (`401`/`403` com a mensagem de expiração) e `DisabledException` (`401`/`403` informando conta desativada).
3. **Propagar `primeiroAcesso` no retorno de `POST /usuarios/login`:**
   - Garantir que `UsuarioService.autenticar` → `UsuarioTokenDto` → `UsuarioSessaoDto` devolvam `primeiroAcesso: true/false` no JSON de resposta.
4. **Invalidar sessões de usuários desativados na próxima requisição (RN16):**
   - Em `AutenticacaoFilter.registrarAutenticacaoNoContexto` (`src/main/java/com/lumina/backend/security/AutenticacaoFilter.java`): como o filtro já recarrega `userDetails = autenticacaoService.loadUserByUsername(username)` a cada requisição, adicionar a verificação `userDetails.isEnabled()` antes de gravar a autenticação no `SecurityContextHolder` (e, opcionalmente, limpar o cookie `authToken` com `maxAge=0` quando `!userDetails.isEnabled()`). Assim, qualquer token emitido antes da desativação deixa de autenticar imediatamente.
5. **Criar `PrimeiroAcessoFilter` (`src/main/java/com/lumina/backend/security/PrimeiroAcessoFilter.java`):**
   - Estender `OncePerRequestFilter` e registrar em `SecurityConfiguracao` com `http.addFilterAfter(primeiroAcessoFilterBean(), AutenticacaoFilter.class)`.
   - Quando houver usuário autenticado no `SecurityContextHolder` cujo principal (`UsuarioDetalhesDto`) tenha `primeiroAcesso == true`:
     - Permitir somente `POST /usuarios/primeiro-acesso/senha`, `POST /usuarios/logout` e rotas técnicas liberadas (`/error/**`, `/actuator/health`, `/swagger-ui/**`, `/v3/api-docs/**`).
     - Para qualquer outro endpoint, escrever resposta `403 Forbidden` em JSON (`Content-Type: application/json`) no formato `ErroRespostaDto` (incluindo mensagem/código identificável, ex.: `"Troca de senha obrigatória no primeiro acesso."`) para o `apiClient.js` do front redirecionar para `/redefinir-senha` (RN11 / Seção 6.4).
   - Garantir que `POST /usuarios/primeiro-acesso/senha` exija autenticação em `SecurityConfiguracao` (não incluir em `URLS_PERMITIDAS`).

#### Passo 8 — Filtros e paginação em `GET /usuarios`
1. **Manter compatibilidade com chamadas existentes (`doctorService.listDoctorsPaginated`):**
   - Em `UsuarioController.listarUsuarios`, manter `@RequestParam(required = false) Integer fkPerfil`, `@RequestParam(required = false) String nome`, `@PageableDefault(page = 0, size = 6, sort = "nome", direction = Sort.Direction.ASC) Pageable pageable` e adicionar:
     - `@RequestParam(required = false) String termo`
     - `@RequestParam(required = false) Boolean ativo`
   - No `UsuarioService.listarPaginado`, adotar `termo` com fallback para `nome` caso `termo` venha nulo/em branco.
2. **Atualizar a consulta JPQL em `UsuarioRepository.buscarComFiltros`:**
   - Extrair no service duas strings a partir de `termo`:
     - `termoTexto`: `termo.trim()` (ou `null` se vazio);
     - `termoDigitos`: apenas dígitos `termo.replaceAll("\\D", "")` (deve ser `null` se não houver nenhum dígito, evitando match indevido em `LIKE '%%'`).
   - Query JPQL cobrindo perfil, status e busca por nome, e-mail ou CPF (BDD 5.5):
     ```sql
     SELECT u FROM Usuario u
     WHERE (:fkPerfil IS NULL OR u.perfil.idPerfil = :fkPerfil)
       AND (:ativo IS NULL OR u.ativo = :ativo)
       AND (
            :termoTexto IS NULL
            OR LOWER(u.nome) LIKE LOWER(CONCAT('%', :termoTexto, '%'))
            OR LOWER(u.email) LIKE LOWER(CONCAT('%', :termoTexto, '%'))
            OR (:termoDigitos IS NOT NULL AND u.cpf LIKE CONCAT('%', :termoDigitos, '%'))
       )
     ```
3. **Alinhar resposta paginada e status HTTP:**
   - Mapear cada item para `UsuarioResponse` (contendo `ativo` e `primeiroAcesso`, sem `senha`, observando a decisão do ponto em aberto #8 sobre mascaramento de CPF).
   - Verificar com o front se mantém `204 No Content` quando a página estiver vazia (comportamento atual do `UsuarioController` e `UsuarioControllerTest` 4.2) ou se passará a retornar `200 OK` com `Page` vazia.

#### Passo 9 — Testes unitários, testes de integração e atualização do Swagger
1. **Criar novas suítes unitárias:**
   - `GeradorSenhaServiceTest`: comprimento mínimo (RN06), presença dos 4 tipos de caracteres, aleatoriedade entre execuções e validação da política de senha definitiva (RN12).
   - `EmailServiceTest`: envio HTML via mock de `JavaMailSender`, conteúdo do template (nome, e-mail, senha provisória, link, validade — RN09), tratamento de `MailException` e garantia de ausência da senha em logs (RN07).
   - `PrimeiroAcessoFilterTest`: bloqueio `403` para endpoints protegidos quando `primeiroAcesso = true`, liberação de `/usuarios/primeiro-acesso/senha` e `/usuarios/logout`, e liberação total quando `primeiroAcesso = false`.
2. **Atualizar e expandir testes unitários existentes:**
   - `UsuarioServiceTest`: cadastro sem senha + duplicidade CPF/e-mail (RN05) + CRO condicional (RN03/RN04) + falha de e-mail sem perda do cadastro (RN10); `atualizar` sem alterar `senha`/`ativo`; `desativar` (bloqueando auto-desativação — RN17 — e preenchendo `dataDesativacao`); `reativar`; `reenviarAcesso`; `redefinirSenhaPrimeiroAcesso` (validando senha atual, expiração, política e proibição de repetir a provisória); `listarPaginado` com `fkPerfil`, `ativo` e `termo` (nome/e-mail/CPF).
   - `UsuarioControllerTest` e `UsuarioMapperTest`: adaptar para os novos DTOs, garantir ausência de `senha` no `UsuarioResponse` e presença de `primeiroAcesso` no `UsuarioSessaoDto`.
   - `AutenticacaoServiceTest`, `AutenticacaoProviderTest`, `AutenticacaoFilterTest` e `GlobalExceptionHandlerTest`: cobrir `isEnabled()` refletindo `ativo`, rejeição de login para inativo (RN16), rejeição de senha provisória expirada (RN14), rejeição de token no filtro após desativação (RN16) e mapeamento HTTP das novas exceções.
   - `DatabaseSeederTest`: verificar se usuários seedados são criados com `primeiroAcesso = false`.
3. **Criar teste de integração ponta a ponta (`UsuarioPrimeiroAcessoIntegrationTest`):**
   - Seguir o padrão de `ConsultaAgendamentoIntegrationTest` (`@SpringBootTest`, `@AutoConfigureMockMvc`, banco H2 em memória e `@TestConfiguration` com `Clock.fixed` + mock de `JavaMailSender` para capturar a senha provisória enviada sem depender de SMTP real).
   - Exercitar via `MockMvc` o fluxo completo: login como recepcionista → `POST /usuarios` (`201`, sem senha no response) → login do novo usuário (`200`, `primeiroAcesso: true`) → bloqueio em rota interna (`403`) → `POST /usuarios/primeiro-acesso/senha` (`200`) → acesso liberado às rotas internas (`200`) → tentativa de auto-desativação (`400`) → `PATCH /usuarios/{id}/desativar` (`204`) e invalidação imediata da sessão (`401`/`403`) → `PATCH /usuarios/{id}/reativar` (`204`) → expiração após 72h + `POST /usuarios/{id}/reenviar-acesso`.
4. **Atualizar documentação OpenAPI / Swagger:**
   - Atualizar `@Operation`, `@ApiResponses` e `@Schema` em `UsuarioController` e nos novos/alterados DTOs (`UsuarioCadastroRequest`, `UsuarioAtualizacaoRequest`, `RedefinirSenhaPrimeiroAcessoRequest`, `UsuarioResponse`, `UsuarioSessaoDto`), descrevendo os códigos `400`, `401`, `403`, `404` e `409`.
   - Validar o contrato em `/v3/api-docs` e `/swagger-ui.html` subindo com `-Dspring-boot.run.profiles=local`, e garantir a suíte 100% verde com `./mvnw clean test` (mesmo comando executado pelo CI em `.github/workflows/backend-ci.yml`).

**Front-end**
- [ ] Remover rota `/cadastro`, página `src/pages/Cadastro/` e o link `"Cadastrar-se"` em `src/pages/Login/Login.jsx`.
- [ ] Ajustar `Login.jsx`: remover/generalizar rótulo fixo `"Recepcionista"`, tratar link `"Esqueceu a sua senha?"` e redirecionar para `/redefinir-senha` quando `primeiroAcesso === true`.
- [ ] Corrigir `handleLogout` em `src/components/Sidebar/index.jsx` para chamar `await authService.logout()` (limpando `localStorage.user` e cookie).
- [ ] Adicionar helpers de perfil/sessão (`isRecepcionista`, `isAdmin`, `podeGerenciarUsuarios`, `isPrimeiroAcesso`, `getUsuarioLogadoId`) em `src/utils/sessao.js`.
- [ ] Criar guards de rota em `src/App.jsx` (autenticação obrigatória, bloqueio de navegação quando `primeiroAcesso === true` e restrição da Gestão de Usuários a Recepcionista/Admin) + tratamento de `403` de primeiro acesso em `src/services/apiClient.js`.
- [ ] Refatorar `src/services/userService.js` (migrar para `apiClient`, remover `senha`/`ativo` do cadastro, corrigir mensagem 401/403 e adicionar listagem, desativação, reativação, reenvio de acesso e redefinição de primeiro acesso).
- [ ] Ajustar `src/services/doctorService.js` e componentes de `/dentistas` (`ModalNovoDentista`, `novoDentistaSchema.js`, `DoctorList`, `DoctorProfileOverview`, `ModalEditarDentista`, `dentistaEdicaoSchema.js`, `DentistaPerfilMobile`, `MediaGallery`): remover campo `senha`, remover fallbacks de `senha`/`cpf` e campo `status` no `PUT`, migrar `deactivateDoctor` para `PATCH`, remover links órfãos `/permissoes`, impedir auto-desativação e unificar conforme decisão com o PO.
- [ ] Criar tela **Gestão de Usuários** (rota sem conflito com proxy do `nginx.conf`, ex.: `/gestao-usuarios` ou `/equipe`, e item na `Sidebar` para Recepcionista/Admin) com listagem paginada, busca por nome/e-mail/CPF, filtros por perfil e status, modal de cadastro sem senha (CRO condicional), feedback de falha de e-mail e ações *Desativar* (alerta de consultas futuras), *Reativar* e *Reenviar acesso*.
- [ ] Criar tela `/redefinir-senha` (primeiro acesso) com validação RN12, regras visíveis, indicador de força e atualização de `primeiroAcesso` na sessão.
- [ ] Atualizar `Selenium - Validacao/` (`teste_login.py`, `teste_cadastro.py`, `executar_todos_testes.py`) e `README.md` do front-end; validar `npm run lint` e `npm run build`.

## 10. Pontos em aberto (validar com o PO)
1. Qual provedor de e-mail será usado (SMTP próprio, Gmail, AWS SES)?
2. Validade da senha provisória: 72h é adequado?
3. O perfil **Admin** continua existindo? Ele também aparece/é gerenciado nesta tela?
4. Recepcionista pode **editar** dados de outros usuários (nome, e-mail, CRO)? Se o e-mail mudar, reenvia acesso? (Hoje `ModalEditarDentista` já existe no front e também exibe `telefone` e `especialidades`, que não existem na tabela `usuario` no back-end.)
5. Ao desativar um dentista com consultas futuras: apenas alertar, ou bloquear até que as consultas sejam remanejadas? E o front deve obter essa contagem consultando `GET /consultas/dentista/{id}` ou via novo endpoint/preview no back-end?
6. Como será criado o **primeiro recepcionista** em um ambiente novo? (Hoje há o `DatabaseSeeder` — manter como solução.)
7. **Unificação com `/dentistas`:** a nova tela **Gestão de Usuários** substitui o cadastro/desativação existentes em `/dentistas` (`DoctorList` / `ModalNovoDentista` / `DoctorProfileOverview`) deixando `/dentistas` apenas como diretório e perfil clínico (Alexa, Bloqueio de Agenda), ou os dois fluxos coexistirão compartilhando o novo modal sem senha?
8. **Mascaramento de CPF na listagem (BDD 5.5):** "CPF (mascarado)" significa apenas formatação (`000.000.000-00`, como já faz `formatarCpf` no front) ou ofuscação LGPD (`***.456.789-**`)?
9. **Botões `/permissoes` e link `"Esqueceu a sua senha?"`:** os links atualmente órfãos para `/permissoes` (em `DoctorList`, `DoctorProfileOverview` e `DentistaPerfilMobile`) e o link inativo `"Esqueceu a sua senha?"` (`Login.jsx`) devem ser removidos até suas respectivas histórias?
10. **Tela inicial pós-login por perfil (RN13):** todos os perfis continuam indo para `/dashboard` após login/troca de senha (comportamento atual do `Login.jsx`) ou Dentista deve ser direcionado para `/agenda`?

## 11. Definição de Pronto (DoD)
- Critérios de aceite atendidos e validados pelo PO.
- Testes automatizados cobrindo as regras RN01–RN20 relevantes ao back-end.
- Nenhuma senha (provisória ou definitiva) em logs, respostas de API ou commits.
- Swagger atualizado.
- Tela de cadastro público (`/cadastro`) e link no login removidos do front, sem campos de senha em nenhum cadastro de usuário/dentista (`ModalNovoDentista` / Gestão de Usuários).
- `doctorService.updateDoctor` sem fallbacks de senha/CPF e sem envio de `ativo` via `PUT`, `Sidebar` chamando `authService.logout()`, guards de sessão/`primeiroAcesso` ativos e rota SPA sem conflito com o proxy do `nginx.conf`.
- Testes Selenium, `README.md`, `lint` e `build` do front-end atualizados e verdes.
- Pipeline de CI verde.
