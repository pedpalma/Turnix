create table change_log (
    id                bigint generated always as identity primary key,
    -- Nula nas mudanças feitas por comando, no servidor.
    account_id        bigint      references account (id),
    action            varchar(30) not null,
    visibility        varchar(20) not null,
    -- Conta que foi mudada, nas ações de gestão de contas.
    target_account_id bigint      references account (id),
    created_at        timestamptz not null,
    constraint change_log_visibility_check check (visibility in ('TEAM', 'ADMIN')),
    constraint change_log_target_check check (target_account_id is null or visibility = 'ADMIN')
);

create index change_log_account_id_idx on change_log (account_id);

-- Um registro por valor que mudou. O valor nulo é a ausência dele, como um dia sem ninguém de plantão.
create table change_log_item (
    id            bigint generated always as identity primary key,
    change_log_id bigint      not null references change_log (id),
    employee_id   bigint      references employee (id),
    date          date,
    field         varchar(20) not null,
    old_value     text,
    new_value     text,
    constraint change_log_item_values_check check (old_value is distinct from new_value)
);

create index change_log_item_change_log_id_idx on change_log_item (change_log_id);
