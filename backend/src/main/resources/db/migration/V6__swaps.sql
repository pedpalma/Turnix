-- Troca de dias entre duas pessoas: quem pede folga no próprio dia e trabalha no dia do colega, e o colega faz o
-- contrário. Passa pelo colega e depois pela gerência.
create table swap_request (
    id             bigint generated always as identity primary key,
    requester_id   bigint      not null references employee (id),
    colleague_id   bigint      not null references employee (id),
    -- Dia em que quem pede trabalharia e passa a folgar.
    requester_date date        not null,
    -- Dia em que o colega trabalharia e passa a folgar.
    colleague_date date        not null,
    status         varchar(30) not null,
    created_at     timestamptz not null,
    -- Resposta do colega.
    answered_at    timestamptz,
    -- Decisão da gerência, cancelamento ou fim da validade.
    decided_at     timestamptz,
    -- Admin que aprovou ou recusou.
    decided_by     bigint      references account (id),
    constraint swap_request_people_check check (requester_id <> colleague_id),
    constraint swap_request_dates_check check (requester_date <> colleague_date),
    constraint swap_request_status_check check (status in ('PENDING_COLLEAGUE', 'PENDING_ADMIN', 'APPROVED',
        'REJECTED_BY_COLLEAGUE', 'REJECTED_BY_ADMIN', 'CANCELLED', 'INVALIDATED'))
);

create index swap_request_requester_id_idx on swap_request (requester_id);
create index swap_request_colleague_id_idx on swap_request (colleague_id);
create index swap_request_open_idx on swap_request (status)
    where status in ('PENDING_COLLEAGUE', 'PENDING_ADMIN');
