alter table schedule_day
    -- Quem a ordem do plantão dá para o dia, mesmo que outra pessoa tenha sido escolhida à mão.
    add column rotation_employee_id bigint references employee (id),
    -- Plantão escolhido à mão. Uma ordem nova não o muda.
    add column on_call_manual boolean not null default false,
    add column note varchar(80),
    -- Aumenta a cada mudança no dia, para uma edição não desfazer outra feita enquanto a tela estava aberta.
    add column version integer not null default 0;

update schedule_day set rotation_employee_id = on_call_employee_id;
