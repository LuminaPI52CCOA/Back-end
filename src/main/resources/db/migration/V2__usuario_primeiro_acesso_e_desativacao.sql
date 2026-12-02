ALTER TABLE usuario
    ADD COLUMN primeiro_acesso BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN senha_temporaria_expira_em DATETIME NULL,
    ADD COLUMN data_desativacao DATETIME NULL,
    ADD CONSTRAINT uk_usuario_email UNIQUE (email),
    ADD CONSTRAINT uk_usuario_cpf UNIQUE (cpf);
