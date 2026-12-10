-- Auditoria de acessos e ações sensíveis. Fica fora do backup e não é apagada na restauração, por isso não tem
-- chave estrangeira para a conta: depois de uma restauração, account_id é refeito pelo usuário.
create table audit_event (
    id         bigint generated always as identity primary key,
    type       varchar(30)  not null,
    account_id bigint,
    -- Usuário da conta no momento; no login errado, o que foi digitado.
    username   varchar(60),
    detail     varchar(200),
    ip         varchar(45),
    user_agent varchar(300),
    created_at timestamptz  not null
);

create index audit_event_created_at_idx on audit_event (created_at);
create index audit_event_account_id_idx on audit_event (account_id, id);
create index audit_event_type_idx on audit_event (type, id);
