# Turnix

Sistema web para consultar e organizar a escala de trabalho de uma equipe.

## Tecnologias

- **API** (`backend/`): Java 21, Spring Boot, Flyway e Postgres 17
- **Web** (`frontend/`): Next.js, TypeScript, Tailwind e componentes no padrão do shadcn/ui

Tudo roda em Docker.

## Como rodar

É preciso ter Docker com Compose.

```sh
cp .env.example .env   # e troque a senha e a chave dos backups
make dev
curl http://localhost:8080/actuator/health
```

A resposta deve trazer `"status":"UP"`. A verificação inclui a conexão com o banco. O site fica em `http://localhost:3000`.

Para rodar outra cópia do sistema ao mesmo tempo, defina no `.env` dela outro `COMPOSE_PROJECT_NAME` e outras portas, como no fim do `.env.example`. Cada projeto tem o próprio banco.

| Comando | Faz |
| --- | --- |
| `make dev` | Sobe tudo, com o site, a API e o banco acessíveis só em `127.0.0.1` |
| `make dev-api` | Sobe a API e o banco e para o site, para rodá-lo com `npm run dev` |
| `make dev-db` | Sobe só o banco, para rodar a API pela IDE com `DB_PASSWORD` e `BACKUP_KEY` definidas |
| `make up` | Sobe tudo sem abrir portas no host |
| `make down` | Para tudo e mantém os dados |
| `make logs` | Acompanha os logs |
| `make admin-create username=admin` | Cria uma conta de admin e mostra a senha provisória |
| `make admin-password username=admin` | Cria outra senha provisória para um admin e encerra as sessões dele |
| `make test` | Roda todos os testes |
| `make test-api` | Roda os testes da API; precisa do Java 21 e do Docker |
| `make test-web` | Roda os testes da web; precisa do Node 24 |

## Versões

- **Numeração:** cada versão é uma tag `vX.Y.Z` no Git. `Z` sobe em correções, `Y` em funções novas e `X` em mudanças que exigem cuidado na atualização.
- **Lançar:** na `main`, `git tag -a v1.0.0 -m "v1.0.0"` e `git push origin v1.0.0`. As notas da versão saem de `gh release create v1.0.0 --generate-notes`.
- **No site:** `make up` e `make dev` gravam no build a saída de `git describe --tags`, que aparece no fim da página da conta. Numa tag, é o nome dela; depois dela, vem seguida do número de commits e do início do hash (`v1.0.0-3-gabc1234`), e de `-dirty` quando há mudanças sem commit. Sem o `make`, defina `APP_VERSION`; sem ela, aparece `dev`.

## Acesso

- **Primeira conta:** com o banco no ar, crie um admin com `make admin-create`. A senha provisória aparece uma única vez e precisa ser trocada no primeiro acesso.
- **Demais contas:** um admin cria na tela Gerência, com a mesma regra da senha provisória. Contas não são apagadas, só desativadas. Sempre resta um admin ativo.
- **Tipos de conta:** funcionário, que aparece na escala e pede trocas; admin, que muda a escala, as contas e o backup; e RH, que vê tudo o que o admin vê (rascunhos, contas, contagem, planilha, histórico completo e todas as trocas), sem mudar nada. Admin e RH não aparecem na escala. O RH abre a tela Gerência só para consulta, sem o backup, e o sininho dele avisa só dos meses publicados.
- **Sessão:** fica em um cookie que só o navegador lê e termina depois de 1 hora sem uso. As consultas que o site faz sozinho, como a do sininho, não contam como uso: com o site aberto e ninguém mexendo, a sessão também termina.
- **Origem:** a API só aceita escritas vindas do endereço em `APP_ORIGIN`. Na publicação, defina o endereço real do site.
- **HTTPS:** o cookie exige HTTPS, menos com `make dev`.
- **Auditoria:** guarda as entradas certas e erradas (com o usuário digitado, se tiver o formato de um usuário, para não guardar uma senha digitada no campo errado), os bloqueios por tentativas, as saídas, as trocas da própria senha, os backups baixados, conferidos e restaurados (e as restaurações recusadas), os links do calendário criados ou trocados, as planilhas exportadas e os acessos negados, com data, conta, IP e navegador. Admin e RH a consultam na tela Gerência, em Auditoria, com filtro por pessoa, tipo e período. Cada registro é apagado depois de um ano. A auditoria fica fora do backup e não é apagada na restauração; os registros de contas que não existem no backup ficam sem conta, só com o usuário.
- **IP:** a API usa o IP que o proxy reverso informa no `X-Forwarded-For`, aceito só de endereços da rede interna. Na publicação, o proxy reverso precisa substituir esse cabeçalho pelo IP de quem fez o pedido, como o Caddy faz por padrão.
- **Documentação da API:** com `make dev`, em `http://localhost:8080/swagger-ui.html`. Serve para consulta: as escritas feitas por ela são recusadas, porque vêm de outra origem.

## Escala

- **Início:** mostra o resumo de hoje, o próximo fim de semana ou feriado (para cada pessoa, o próximo em que ela trabalha), os próximos sete dias com as observações, as trocas mais recentes e os próximos feriados. Um admin vê também o que precisa de atenção na escala publicada. Cada dia leva à tela Escala, com ele já escolhido.
- **Consulta:** a tela Escala mostra um mês por vez, com quem trabalha nos fins de semana e feriados, quem está fora nos outros dias e o plantão. Cada pessoa pode ver a equipe ou só a própria escala, e um admin pode escolher qualquer pessoa.
- **Meses:** criados em ordem na tela Gerência, a começar pelo atual ou pelo próximo, até o fim do próximo ano. Cada um nasce em rascunho, com trabalho de segunda a sexta, folga nos fins de semana e feriados, a folga fixa (se estiver ligada) e o plantão. A equipe só vê os publicados, e a publicação não tem volta. Crie cada mês antes de ele começar: os dias que já passaram são preenchidos com a equipe e a ordem do plantão do momento da criação.
- **Folga fixa:** cada funcionário pode ter um dia de folga fixo, de segunda a sexta, escolhido pelo admin na conta. A folga fixa é ligada e desligada na tela Gerência, a qualquer momento. Ligada, o dia entra no padrão da escala: nos meses novos, em quem entra na equipe e em "Voltar ao padrão". Feriado não substitui a folga fixa: quem tem folga fixa no dia de um feriado removido continua de folga. Ligar, desligar ou mudar o dia de alguém muda os meses em rascunho a partir de hoje, só nos dias que continuam como o padrão anterior os deixou; os meses publicados não mudam sozinhos. A semana em que uma pessoa com folga fixa trabalha em todos os dias úteis gera um aviso, sem bloquear.
- **Feriados:** os nacionais são calculados pela API, inclusive a Sexta-feira Santa. Os estaduais, os municipais e os pontos facultativos são adicionados na tela Gerência, até o fim do próximo ano.
- **Plantão:** uma semana por pessoa, de segunda a domingo, na ordem definida na Gerência. Mudanças valem a partir da próxima segunda-feira e mantêm os dias em que o plantão foi escolhido à mão. Quem é desativado sai da ordem, e a única pessoa no plantão não pode ser desativada.
- **Edição:** na tela Escala, um admin muda as situações, o plantão e a observação de um dia, e lança férias ou ausência entre duas datas, até o fim do próximo ano. Os meses do período que ainda não existem são criados em rascunho. "Voltar ao padrão" desfaz um período: trabalho de segunda a sexta, menos na folga fixa, e folga nos fins de semana e feriados. Se o dia mudou enquanto a janela estava aberta, nada é salvo, e ela mostra como ele está. A observação tem até 80 caracteres e é vista por toda a equipe.
- **Fins de semana:** a outra visão da tela Escala é uma grade com os fins de semana e feriados do mês, uma linha por pessoa. Nela, um admin alterna entre trabalho e folga em vários dias, até de meses diferentes, e salva tudo de uma vez: entram todas as mudanças, ou nenhuma. Se um dos dias mudou na escala antes de salvar, as mudanças dele são desfeitas, e as dos outros continuam na tela. Férias e ausências aparecem na grade, mas mudam na visão do mês.
- **Planilha:** "Exportar planilha", na tela Escala, baixa o mês aberto em `.xlsx`, com as mesmas regras de acesso da consulta: a grade de todos os dias, o plantão e uma tabela só com os fins de semana e feriados, todas a partir dos mesmos dados. Cada situação aparece por escrito e com a sua cor; quem folga em um feriado aparece como "Feriado", em amarelo. Um rascunho sai com essa indicação no título.
- **Trocas:** um funcionário oferece um dia em que trabalha e pede a um colega de folga nele um dia em que o colega trabalha e ele folga. Os dois dias são fins de semana ou feriados, ou são dias úteis da mesma semana, como na troca da folga fixa; um dia útil não se troca por um fim de semana. Só valem dias a partir de amanhã, de meses publicados, e o mesmo dia de uma pessoa não entra em duas trocas abertas. O colega aceita ou recusa, e depois um admin aprova ou recusa; quem pediu pode cancelar enquanto a troca estiver aberta. A aprovação muda os dois dias das duas pessoas de uma vez e entra no histórico. Se a escala de uma das pessoas muda em um dos dias, ou se um deles chega, a troca deixa de valer, inclusive quando a pessoa é desativada. A tela Trocas mostra as abertas e as concluídas, com cada etapa, e o menu conta as que esperam uma resposta de quem entrou. Um funcionário vê só as próprias e pode pedir uma troca por ela, pela lista dos seus próximos dias de trabalho que podem ser trocados ou pelo dia escolhido na tela Escala; um admin vê as da equipe.
- **Contagem:** na página da conta, para o mês escolhido, quantos fins de semana e feriados cada pessoa trabalhou e quantas dobradinhas (folga no sábado e no domingo) teve. Um fim de semana conta no mês do domingo. Segue as mesmas regras de acesso da consulta do mês.
- **Calendário:** na página da conta, um funcionário gera um link para assinar a própria escala no Google Agenda ou no calendário do iPhone. O calendário traz só os dias dessa pessoa em meses publicados e só o que foge do padrão: trabalho em fim de semana ou feriado, folga em dia de semana, férias, ausência e plantão, com os dias seguidos juntos. O link funciona sem entrar no sistema, então quem o tiver vê essa escala; gerar outro invalida o anterior, e ele é apagado quando a conta é desativada.
- **Sininho:** no topo, avisa cada conta do que a envolve: um pedido de troca para quem precisa responder, cada resposta e decisão para as outras pessoas da troca, troca aceita pelo colega para os admins, que também são avisados se ela for cancelada ou deixar de valer antes da decisão, troca que deixou de valer porque a escala mudou, mês publicado e mudanças que um admin fez nos dias ou no plantão da pessoa em um mês publicado, inclusive ao desativar um colega, com um aviso só por operação. Quem fez a mudança não é avisado. O sininho mostra os 30 avisos mais recentes e conta os que estão por ler; abrir marca como lidos. O site confere a cada minuto e, quando chega um aviso, busca de novo a escala e as trocas. Avisos com mais de 90 dias são apagados.
- **Avisos:** dias sem ninguém trabalhando e plantonistas de férias ou ausentes são apontados ao editar, ao lançar férias e ao publicar. Eles nunca impedem de salvar.
- **Histórico:** guarda quem fez cada mudança, quando, e o antes e depois. A equipe vê as da escala publicada. Só um admin vê as de contas, da ordem do plantão e dos meses em rascunho ou ainda não criados, e publicar um mês não revela o que foi feito no rascunho. Uma mudança que atinge os dois casos gera dois registros. As senhas não são guardadas nele. A tela abre pela página da conta.

## Backup

Na tela Gerência, um admin baixa um backup e restaura um que já tenha baixado.

- **Conteúdo:** um arquivo `.sql` com funcionários, contas com o hash das senhas, meses, escala, plantão, feriados, trocas e histórico. As sessões, os avisos do sininho, os links do calendário e a auditoria ficam de fora. O arquivo contém dados da equipe e deve ser guardado em lugar seguro.
- **Assinatura:** a primeira linha assina todo o resto com HMAC-SHA256, usando a chave em `BACKUP_KEY`. Gere a chave com `openssl rand -base64 32` e guarde uma cópia fora do servidor: sem ela, nenhum backup pode ser restaurado em outra máquina. Trocar a chave invalida os backups anteriores.
- **Conferência:** antes de liberar a restauração, a API confere o tamanho (até 8 MB), a assinatura e a versão do banco, sem executar nada. Um arquivo alterado, assinado com outra chave ou de outra versão é recusado. Depois de cada atualização do sistema, baixe um backup novo.
- **Restauração:** pede a senha de quem restaura e troca todos os dados pelos do backup em uma única transação: qualquer erro desfaz tudo. Os dados entram direto nas tabelas, sem executar comandos do arquivo. Todas as sessões terminam, os avisos do sininho e os links do calendário são apagados, e as senhas voltam a ser as do backup. O histórico ganha um registro da restauração, e a auditoria continua como estava.
- **Cópia anterior:** antes de restaurar, a API guarda o estado atual, assinado, no volume `backup-copies` (`/app/backups` no container). Para desfazer uma restauração, copie o arquivo com `docker compose cp escala-api:/app/backups/<arquivo> .` e restaure-o pela tela.
- **Limite:** depende de alguém baixar o arquivo. Não substitui um backup automático, com cópia fora do servidor.

## Web

Para desenvolver com recarga automática, com o Node 24:

```sh
make dev-api
cd frontend
npm ci
npm run dev
```

Abra `http://localhost:3000`. Em outro endereço ou porta, a API recusa o login, por causa da origem.

- **API:** o navegador chama sempre `/api`, no mesmo endereço do site. Na publicação, o proxy reverso leva esse caminho até a API. Sem ele, o próprio site repassa os pedidos para o endereço em `API_URL`, já definido no `make dev` e no `npm run dev`. Use `API_URL` só no desenvolvimento: o limite de tentativas de login e o IP da auditoria dependem do IP informado por um proxy reverso confiável.
- **Identidade:** o nome, o logo e as cores ficam em `src/brand`. Os ícones do site são `icon.svg` e `apple-icon.png`, em `src/app`.
- **Componentes:** com `npm run dev`, a página `/catalog` mostra todos, nos dois temas. Ela não existe na imagem do Docker.
- **Testes:** usam o Chromium e o WebKit, o motor do Safari. Na primeira vez, instale os dois com `npx playwright install --with-deps chromium webkit`.
- **Antes de enviar:** `npm run format`, `npm run lint` e `npm run typecheck`.

## Banco de dados

As tabelas são criadas por migrações do Flyway em `backend/src/main/resources/db/migration`, aplicadas quando a API sobe. Uma migração já publicada não é alterada: a mudança entra em uma nova.
