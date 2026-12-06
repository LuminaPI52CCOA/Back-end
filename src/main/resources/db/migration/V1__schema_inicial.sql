-- =============================================================================
-- Flyway V1: Schema Inicial do Banco de Dados Lumina (17 tabelas + índices)
-- Extraído do DDL base de Banco-de-dados/lumina.sql para inicialização
-- automática e versionada no Amazon RDS for MySQL 8.0.
-- Nota: Colunas de primeiro acesso/desativação e constraints uk_usuario_email /
-- uk_usuario_cpf da tabela usuario são aplicadas na migração V2.
-- =============================================================================

CREATE TABLE IF NOT EXISTS estado_civil (
    id_estado_civil INT AUTO_INCREMENT PRIMARY KEY,
    descricao VARCHAR(50) NOT NULL
);

CREATE TABLE IF NOT EXISTS convenio (
    id_convenio INT AUTO_INCREMENT PRIMARY KEY,
    nome VARCHAR(100) NOT NULL
);

CREATE TABLE IF NOT EXISTS perfil (
    id_perfil INT AUTO_INCREMENT PRIMARY KEY,
    nome VARCHAR(50) NOT NULL
);

CREATE TABLE IF NOT EXISTS usuario (
    id_usuario INT AUTO_INCREMENT PRIMARY KEY,
    nome VARCHAR(100) NOT NULL,
    cpf VARCHAR(15) NOT NULL,
    email VARCHAR(255) NOT NULL,
    senha VARCHAR(255) NOT NULL,
    fk_perfil INT NOT NULL,
    cro VARCHAR(15),
    ativo TINYINT(1) DEFAULT 1,
    CONSTRAINT fkUsuarioPerfil
        FOREIGN KEY (fk_perfil)
        REFERENCES perfil(id_perfil)
);

CREATE TABLE IF NOT EXISTS cliente (
    id_cliente INT AUTO_INCREMENT PRIMARY KEY,
    nome VARCHAR(100) NOT NULL,
    cpf VARCHAR(15) UNIQUE,
    rg VARCHAR(15),
    data_nascimento DATE NOT NULL,
    numero_celular VARCHAR(15) NOT NULL,
    email VARCHAR(255),
    sexo CHAR(1),
    naturalidade VARCHAR(100),
    nacionalidade VARCHAR(100),
    fk_estado_civil INT,
    endereco_residencial VARCHAR(100),
    cep VARCHAR(8),
    bairro VARCHAR(100) NULL,
    fk_cliente_indicacao INT,
    fk_responsavel INT,
    grau_parentesco_responsavel VARCHAR(30),
    ativo TINYINT(1),
    CONSTRAINT fkClienteEstadoCivil
        FOREIGN KEY (fk_estado_civil)
        REFERENCES estado_civil(id_estado_civil),
    CONSTRAINT fkClienteClienteIndicacao
        FOREIGN KEY (fk_cliente_indicacao)
        REFERENCES cliente(id_cliente),
    CONSTRAINT fkClienteResponsavel
        FOREIGN KEY (fk_responsavel)
        REFERENCES cliente(id_cliente)
);

CREATE TABLE IF NOT EXISTS cliente_convenio (
    id_cliente_convenio INT AUTO_INCREMENT PRIMARY KEY,
    fk_cliente INT NOT NULL,
    fk_convenio INT NOT NULL,
    numero_inscricao VARCHAR(45),
    CONSTRAINT fkClienteConvenio_Cliente
        FOREIGN KEY (fk_cliente)
        REFERENCES cliente(id_cliente),
    CONSTRAINT fkClienteConvenio_Convenio
        FOREIGN KEY (fk_convenio)
        REFERENCES convenio(id_convenio)
);

CREATE TABLE IF NOT EXISTS anamnese (
    id_anamnese INT AUTO_INCREMENT PRIMARY KEY,
    fk_cliente INT NOT NULL,
    data_anamnese DATE NOT NULL,
    fazendo_tratamento TINYINT(1),
    descricao_tratamento VARCHAR(100),
    dores_cabeca_face_atm TINYINT(1),
    alergia_medicamentosa TINYINT(1),
    descricao_alergia_medicamentosa VARCHAR(100),
    reacao_anestesia_local TINYINT(1),
    sensibilidade_dentaria TINYINT(1),
    bruxismo_apertamento TINYINT(1),
    sangramento_gengival TINYINT(1),
    possui_habito TINYINT(1),
    descricao_habito VARCHAR(100),
    historico_diabetes TINYINT(1),
    sangramento_excessivo TINYINT(1),
    problema_cardiaco TINYINT(1),
    descricao_problema_cardiaco VARCHAR(100),
    pressao_arterial_normal TINYINT(1),
    descricao_pressao_arterial VARCHAR(100),
    historico_desmaio_convulsao TINYINT(1),
    gestante TINYINT(1),
    historico_carie TINYINT(1) DEFAULT 0,
    CONSTRAINT fkAnamneseCliente
        FOREIGN KEY (fk_cliente)
        REFERENCES cliente(id_cliente)
);

CREATE TABLE IF NOT EXISTS especialidade (
    id_especialidade INT AUTO_INCREMENT PRIMARY KEY,
    nome VARCHAR(45) NOT NULL
);

CREATE TABLE IF NOT EXISTS consulta (
    id_consulta INT AUTO_INCREMENT PRIMARY KEY,
    fk_cliente INT NOT NULL,
    fk_usuario INT NOT NULL,
    fk_especialidade INT NULL,
    data DATE NOT NULL,
    horario_inicio TIME NOT NULL,
    horario_fim TIME NOT NULL,
    status VARCHAR(20) DEFAULT 'AGENDADA',
    observacoes VARCHAR(500) NULL,
    tipo_dente VARCHAR(45) NULL,
    pular_odontograma TINYINT(1) NOT NULL DEFAULT 0,
    lembrete_enviado TINYINT(1) DEFAULT 0,
    alexa_reminder_id VARCHAR(255),
    CONSTRAINT fkConsultaCliente
        FOREIGN KEY (fk_cliente)
        REFERENCES cliente(id_cliente),
    CONSTRAINT fkConsultaUsuario
        FOREIGN KEY (fk_usuario)
        REFERENCES usuario(id_usuario),
    CONSTRAINT fkConsultaEspecialidade
        FOREIGN KEY (fk_especialidade)
        REFERENCES especialidade(id_especialidade)
);

CREATE INDEX idx_consulta_dentista_data ON consulta (fk_usuario, data, horario_inicio);

CREATE TABLE IF NOT EXISTS usuario_alexa (
    id_usuario_alexa INT AUTO_INCREMENT PRIMARY KEY,
    fk_usuario INT NOT NULL,
    alexa_user_id VARCHAR(255) NOT NULL UNIQUE,
    api_endpoint VARCHAR(100) DEFAULT 'https://api.amazonalexa.com',
    codigo_pareamento VARCHAR(6) NULL,
    codigo_expiracao DATETIME NULL,
    ativo TINYINT(1) DEFAULT 1,
    criado_em TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    atualizado_em TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fkUsuarioAlexa_Usuario
        FOREIGN KEY (fk_usuario)
        REFERENCES usuario(id_usuario)
);

CREATE TABLE IF NOT EXISTS procedimento (
    id_procedimento INT AUTO_INCREMENT PRIMARY KEY,
    fk_especialidade INT NOT NULL,
    nome_procedimento VARCHAR(45) NOT NULL,
    exige_dente TINYINT(1),
    preco_base DECIMAL(10,2),
    CONSTRAINT fkProcedimentoEspecialidade
        FOREIGN KEY (fk_especialidade)
        REFERENCES especialidade(id_especialidade)
);

CREATE TABLE IF NOT EXISTS dente (
    numero_dente INT PRIMARY KEY,
    nome VARCHAR(100) NOT NULL,
    arcada VARCHAR(15) NOT NULL,
    quadrante TINYINT NOT NULL
);

CREATE TABLE IF NOT EXISTS consulta_procedimento (
    id_consulta_procedimento INT AUTO_INCREMENT PRIMARY KEY,
    fk_consulta INT NOT NULL,
    fk_procedimento INT NOT NULL,
    fk_dente INT NULL,
    observacao VARCHAR(45),
    status VARCHAR(20),
    valor_aplicado DECIMAL(10,2),
    CONSTRAINT fkConsultaProcedimento_Consulta
        FOREIGN KEY (fk_consulta)
        REFERENCES consulta(id_consulta),
    CONSTRAINT fkConsultaProcedimento_Procedimento
        FOREIGN KEY (fk_procedimento)
        REFERENCES procedimento(id_procedimento),
    CONSTRAINT fkConsultaProcedimento_Dente
        FOREIGN KEY (fk_dente)
        REFERENCES dente(numero_dente)
);

CREATE TABLE IF NOT EXISTS consulta_dente (
    fk_consulta INT NOT NULL,
    fk_dente INT NOT NULL,
    CONSTRAINT pkConsultaDente
        PRIMARY KEY (fk_consulta, fk_dente),
    CONSTRAINT fkConsultaDente_Consulta
        FOREIGN KEY (fk_consulta)
        REFERENCES consulta(id_consulta),
    CONSTRAINT fkConsultaDente_Dente
        FOREIGN KEY (fk_dente)
        REFERENCES dente(numero_dente)
);

CREATE TABLE IF NOT EXISTS notificacao_whatsapp (
    id_notificacao BIGINT AUTO_INCREMENT PRIMARY KEY,
    fk_consulta INT NOT NULL,
    fk_cliente INT NOT NULL,
    fk_destinatario INT NOT NULL,
    nome_destinatario VARCHAR(100) NOT NULL,
    grau_parentesco VARCHAR(30) NULL,
    numero_telefone_higienizado VARCHAR(20) NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDENTE',
    motivo_falha VARCHAR(255) NULL,
    data_consulta DATE NOT NULL,
    horario_consulta TIME NOT NULL,
    token_confirmacao VARCHAR(64) NOT NULL,
    limite_confirmacao_em DATETIME NOT NULL,
    confirmado_em DATETIME NULL,
    criado_em DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    disparado_em DATETIME NULL,
    fk_usuario_disparo INT NULL,
    CONSTRAINT uk_notificacao_consulta UNIQUE (fk_consulta),
    CONSTRAINT uk_notificacao_token UNIQUE (token_confirmacao),
    CONSTRAINT fkNotificacao_Consulta FOREIGN KEY (fk_consulta) REFERENCES consulta(id_consulta),
    CONSTRAINT fkNotificacao_Cliente FOREIGN KEY (fk_cliente) REFERENCES cliente(id_cliente),
    CONSTRAINT fkNotificacao_Destinatario FOREIGN KEY (fk_destinatario) REFERENCES cliente(id_cliente),
    CONSTRAINT fkNotificacao_UsuarioDisparo FOREIGN KEY (fk_usuario_disparo) REFERENCES usuario(id_usuario)
);

CREATE INDEX idx_notificacao_data_status ON notificacao_whatsapp (data_consulta, status);
CREATE INDEX idx_notificacao_token ON notificacao_whatsapp (token_confirmacao);

CREATE TABLE IF NOT EXISTS tipo_midia (
    id_tipo_midia INT AUTO_INCREMENT PRIMARY KEY,
    nome VARCHAR(100) NOT NULL,
    descricao VARCHAR(255) NULL,
    fk_usuario INT NULL,
    ativo TINYINT(1) DEFAULT 1,
    criado_em TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fkTipoMidia_Usuario FOREIGN KEY (fk_usuario) REFERENCES usuario(id_usuario)
);

CREATE TABLE IF NOT EXISTS cliente_midia (
    id_cliente_midia INT AUTO_INCREMENT PRIMARY KEY,
    fk_cliente INT NOT NULL,
    fk_usuario INT NOT NULL,
    fk_tipo_midia INT NOT NULL,
    fk_consulta INT NULL,
    chave_s3 VARCHAR(500) NOT NULL UNIQUE,
    nome_original VARCHAR(255) NOT NULL,
    extensao VARCHAR(20) NOT NULL,
    mime_type VARCHAR(100) NOT NULL,
    tamanho_bytes BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    legenda VARCHAR(500) NULL,
    ativo TINYINT(1) DEFAULT 1,
    criado_em TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    atualizado_em TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    data_exclusao DATETIME NULL,
    fk_usuario_exclusao INT NULL,
    CONSTRAINT fkClienteMidia_Cliente FOREIGN KEY (fk_cliente) REFERENCES cliente(id_cliente),
    CONSTRAINT fkClienteMidia_Usuario FOREIGN KEY (fk_usuario) REFERENCES usuario(id_usuario),
    CONSTRAINT fkClienteMidia_TipoMidia FOREIGN KEY (fk_tipo_midia) REFERENCES tipo_midia(id_tipo_midia),
    CONSTRAINT fkClienteMidia_Consulta FOREIGN KEY (fk_consulta) REFERENCES consulta(id_consulta),
    CONSTRAINT fkClienteMidia_UsuarioExclusao FOREIGN KEY (fk_usuario_exclusao) REFERENCES usuario(id_usuario)
);

CREATE INDEX idx_cliente_midia_busca ON cliente_midia (fk_cliente, ativo, fk_tipo_midia, criado_em);
CREATE INDEX idx_tipo_midia_usuario ON tipo_midia (fk_usuario, ativo);
