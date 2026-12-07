-- Avisos do sininho, um por conta. O texto é gravado pronto, como a pessoa o lê.
create table notification (
    id         bigint generated always as identity primary key,
    account_id bigint       not null references account (id),
    type       varchar(30)  not null,
    text       varchar(300) not null,
    -- Página do site que mostra o assunto do aviso.
    link       varchar(200) not null,
    read_at    timestamptz,
    created_at timestamptz  not null
);

create index notification_account_id_idx on notification (account_id, id);
create index notification_created_at_idx on notification (created_at);
