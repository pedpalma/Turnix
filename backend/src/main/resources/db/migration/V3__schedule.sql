create table schedule_month (
    first_day    date        primary key,
    status       varchar(20) not null,
    published_at timestamptz,
    constraint schedule_month_first_day_check check (extract(day from first_day) = 1),
    constraint schedule_month_status_check check (
        (status = 'DRAFT' and published_at is null)
        or (status = 'PUBLISHED' and published_at is not null)
    )
);

-- Um registro por dia dos meses criados. O plantão é separado da situação de cada pessoa.
create table schedule_day (
    date                date primary key,
    on_call_employee_id bigint references employee (id)
);

create table assignment (
    employee_id bigint      not null references employee (id),
    date        date        not null references schedule_day (date),
    status      varchar(20) not null,
    primary key (employee_id, date),
    constraint assignment_status_check check (status in ('WORK', 'OFF', 'VACATION', 'ABSENCE'))
);

create index assignment_date_idx on assignment (date);
