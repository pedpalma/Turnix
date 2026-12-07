-- Segredo do link do calendário da pessoa. Quem tem o link vê só os dias dela; gerar outro invalida o anterior.
alter table employee add column calendar_token varchar(64) unique;
