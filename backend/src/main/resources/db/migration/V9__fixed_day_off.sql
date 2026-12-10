-- Dia útil de folga fixa da pessoa, de 1 (segunda) a 5 (sexta), como o isodow do Postgres. Só vale com a folga
-- fixa ligada nas regras da escala.
alter table employee
    add column fixed_day_off smallint,
    add constraint employee_fixed_day_off_check check (fixed_day_off between 1 and 5);

-- Regras usadas para montar a escala, em uma linha só.
create table schedule_rules (
    id             boolean primary key default true,
    fixed_days_off boolean not null default false,
    constraint schedule_rules_single_row check (id)
);

insert into schedule_rules default values;
