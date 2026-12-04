-- Só os feriados adicionados à mão: os nacionais são calculados pela API.
create table holiday (
    date date        primary key,
    name varchar(60) not null
);

-- Cada pessoa fica uma semana, e a volta se repete a partir da primeira semana de cada uma.
create table on_call_turn (
    id          bigint generated always as identity primary key,
    employee_id bigint not null unique references employee (id),
    first_week  date   not null unique,
    constraint on_call_turn_first_week_check check (extract(isodow from first_week) = 1)
);
