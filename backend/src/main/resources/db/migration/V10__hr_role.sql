-- Conta do RH: vê tudo, como o admin, sem mudar nada, e não aparece na escala.
alter table account drop constraint account_role_check;

alter table account add constraint account_role_check check (
    (role in ('ADMIN', 'HR') and employee_id is null)
    or (role = 'EMPLOYEE' and employee_id is not null)
);
