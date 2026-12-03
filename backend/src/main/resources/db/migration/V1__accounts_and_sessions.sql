create table employee (
    id         bigint generated always as identity primary key,
    name       varchar(60) not null unique,
    start_date date        not null,
    end_date   date,
    constraint employee_period_check check (end_date >= start_date)
);

create table account (
    id                   bigint generated always as identity primary key,
    username             varchar(60)  not null unique,
    password_hash        varchar(100) not null,
    role                 varchar(20)  not null,
    employee_id          bigint unique references employee (id),
    active               boolean      not null,
    must_change_password boolean      not null,
    constraint account_username_check check (username = lower(username)),
    -- Só funcionários aparecem na escala; a conta de admin não representa uma pessoa dela.
    constraint account_role_check check (
        (role = 'ADMIN' and employee_id is null)
        or (role = 'EMPLOYEE' and employee_id is not null)
    )
);

create table session (
    id           bigint generated always as identity primary key,
    account_id   bigint      not null references account (id),
    token_hash   bytea       not null unique,
    last_used_at timestamptz not null,
    expires_at   timestamptz not null
);

create index session_account_id_idx on session (account_id);
