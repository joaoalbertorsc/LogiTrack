# LogiTrack

Sistema de rastreamento de entregas dividido em cinco microsserviços Spring Boot que se comunicam por REST e Apache Kafka, protegidos com JWT e controle de acesso por roles (RBAC), com dados em PostgreSQL e DynamoDB (simulado com LocalStack) e que sobe inteiro com um único `docker compose up`.

> English: [README.md](README.md) (versão de referência; este arquivo é a tradução)

## Sumário

1. [Arquitetura](#arquitetura)
2. [Início rápido](#início-rápido)
3. [Portas e URLs](#portas-e-urls)
4. [Experimente](#experimente)
5. [Eventos Kafka](#eventos-kafka)
6. [Bancos de dados e por quê](#bancos-de-dados-e-por-quê)
7. [Segurança](#segurança)
8. [Ciclo de vida do pedido](#ciclo-de-vida-do-pedido)
9. [Testes](#testes)
10. [Executando um serviço fora do Docker](#executando-um-serviço-fora-do-docker)
11. [Configuração](#configuração)
12. [Solução de problemas](#solução-de-problemas)
13. [Decisões de projeto e limitações conhecidas](#decisões-de-projeto-e-limitações-conhecidas)
14. [Estrutura do repositório](#estrutura-do-repositório)

## Arquitetura

O diagrama completo (Mermaid) está no [README.md](README.md#architecture); ele é renderizado pelo GitHub.

| Serviço | Responsabilidade | Porta | Armazenamento |
|---|---|---|---|
| [`auth-service`](logitrack/auth-service) | Verifica credenciais (via user-service), emite tokens JWT de acesso e gerencia refresh tokens rotativos. | 8081 | PostgreSQL `authdb` |
| [`user-service`](logitrack/user-service) | Dono dos usuários, senhas (BCrypt) e roles; cadastro; verificação interna de credenciais. | 8082 | PostgreSQL `userdb` |
| [`order-service`](logitrack/order-service) | Criação, consulta e cancelamento de pedidos; controla a sequência de status; publica eventos de pedido. | 8083 | PostgreSQL `orderdb` |
| [`delivery-service`](logitrack/delivery-service) | Entregadores e entregas; consome `order-created` para atribuir um entregador; publica `delivery-assigned`. | 8084 | PostgreSQL `deliverydb` |
| [`tracking-service`](logitrack/tracking-service) | Consome todos os eventos de pedido e serve o histórico de cada pedido. | 8085 | DynamoDB (LocalStack) |

Cada serviço é um projeto Maven independente, com as camadas `controller`, `service`, `repository`, `entity`, `dto` e `config` (mais `exception`, `security`, `event`/`messaging` e `client` quando necessário), seu próprio `Dockerfile`, seu próprio banco e seu próprio README. Os serviços não compartilham código nem tabelas; compartilham apenas o segredo do JWT e os contratos dos eventos Kafka.

### O que acontece quando um pedido é feito

1. O entregador (`ENTREGADOR`) fica online: `PUT /api/couriers/me/availability`.
2. O cliente (`CLIENTE`) cria o pedido: `POST /api/orders`. O order-service salva o pedido como `CRIADO` e publica **`order-created`**.
3. O delivery-service consome `order-created`, escolhe o entregador disponível com menos entregas em aberto e publica **`delivery-assigned`**.
4. O order-service consome `delivery-assigned` e guarda o `courierId` no pedido; o tracking-service registra o evento.
5. O entregador avança o pedido: `PATCH /api/orders/{id}/status` com `COLETADO`, `EM_ROTA` e `ENTREGUE`. Cada mudança publica `order-status-changed`; ao chegar em `ENTREGUE` (ou `CANCELADO`) o delivery-service libera o entregador.
6. O cliente consulta o histórico completo: `GET /api/tracking/{orderId}`.

## Início rápido

### Requisitos

* Docker com Compose v2 (Docker Desktop no Windows/macOS, ou Docker Engine + plugin compose no Linux).
* Cerca de **4 GB de RAM disponíveis para o Docker** (cinco JVMs, Kafka, PostgreSQL e LocalStack usam aproximadamente 2,5 GB em repouso).
* Portas livres no host: `5432`, `4566`, `8081`-`8085`, `29092`.

Java e Maven **não** são necessários para rodar o sistema; as imagens são construídas dentro do Docker.

### Executar

```bash
git clone <este repositório>
cd <este repositório>
docker compose up --build
```

O primeiro build baixa as dependências Maven e leva alguns minutos; os seguintes usam cache. Quando todos os containers estiverem `healthy`, o sistema está pronto:

```bash
docker compose ps
```

A ordem de inicialização é automática: PostgreSQL, Kafka e LocalStack primeiro, depois o user-service, depois auth-service, order-service, delivery-service e tracking-service.

### Contas padrão

Um administrador é criado na primeira execução:

| E-mail | Senha | Role |
|---|---|---|
| `admin@logitrack.com` | `Admin@123` | `ADMIN` |

Clientes se cadastram sozinhos (`POST /api/users/register`); entregadores são criados pelo administrador. **Troque esses valores fora do ambiente local** (veja [Configuração](#configuração)).

### Parar

```bash
docker compose down        # para e mantém os dados
docker compose down -v     # para e apaga o volume do PostgreSQL (recomeça do zero)
```

## Portas e URLs

| Componente | Porta no host | URL |
|---|---|---|
| auth-service | 8081 | http://localhost:8081/swagger-ui.html |
| user-service | 8082 | http://localhost:8082/swagger-ui.html |
| order-service | 8083 | http://localhost:8083/swagger-ui.html |
| delivery-service | 8084 | http://localhost:8084/swagger-ui.html |
| tracking-service | 8085 | http://localhost:8085/swagger-ui.html |
| PostgreSQL | 5432 | usuário/senha `logitrack`/`logitrack` (bancos `authdb`, `userdb`, `orderdb`, `deliverydb`) |
| Kafka | 29092 | `localhost:29092` na sua máquina, `kafka:9092` entre containers |
| LocalStack (DynamoDB) | 4566 | http://localhost:4566 |

Todos os serviços expõem também `/v3/api-docs` (OpenAPI em JSON) e `/actuator/health`.

### Usando o Swagger UI

1. Abra o Swagger UI do auth-service, chame `POST /api/auth/login` com as credenciais do administrador e copie o `accessToken`.
2. Abra o Swagger UI de qualquer outro serviço, clique em **Authorize** e cole o token (sem o prefixo `Bearer `). O mesmo token vale para todos os serviços.

## Experimente

### Teste de fumaça automatizado

Com o ambiente no ar, este script percorre o fluxo completo (login, verificações de 401/403, criação de pedido, atribuição de entregador via Kafka, todas as transições de status, cancelamento e histórico no DynamoDB) e imprime `[ok]`/`[FAIL]` para cada passo. Precisa de `bash` e `curl` (o Git Bash no Windows serve).

```bash
bash scripts/smoke-test.sh
```

### Manualmente com curl

Os comandos passo a passo estão no [README.md](README.md#by-hand-with-curl) e funcionam sem alterações.

Vale testar: chamar um endpoint sem token (`401`), com a role errada, por exemplo um cliente chamando `GET /api/users` (`403`), pular um status como `CRIADO → EM_ROTA` (`409`) ou cancelar um pedido já coletado (`409`).

## Eventos Kafka

Três tópicos (3 partições cada, chave `orderId`, para manter a ordem dos eventos de um mesmo pedido), payloads em JSON. Os tópicos são criados pelos serviços na inicialização. Os consumidores usam `auto-offset-reset=earliest` e tentam três vezes um registro que falha antes de descartá-lo.

| Tópico | Produtor | Consumidores | Significado |
|---|---|---|---|
| **`order-created`** | order-service | delivery-service (atribui entregador), tracking-service | Um novo pedido foi feito. |
| `order-status-changed` | order-service | delivery-service (libera o entregador em `ENTREGUE`/`CANCELADO`), tracking-service | Qualquer transição de status, inclusive cancelamento. |
| `delivery-assigned` | delivery-service | order-service (guarda `courierId`), tracking-service | Um entregador assumiu o pedido. |

Todos os eventos trazem `eventId` (UUID, usado para idempotência), `occurredAt` (ISO-8601 UTC), `orderId` e `customerId`. Exemplos de payload estão no [README.md](README.md#kafka-events).

Detalhes de confiabilidade:

* Os produtores enviam **depois do commit** da transação, então um pedido revertido nunca gera evento; `acks=all` com produtor idempotente.
* Os consumidores são **idempotentes** (`order_id` único no delivery-service, chaves determinísticas no DynamoDB do tracking-service) e tolerantes (campos JSON desconhecidos são ignorados).
* O delivery-service também trata um cancelamento que chega antes do `order-created` correspondente (os dois tópicos não têm ordem relativa).

## Bancos de dados e por quê

| Banco | Usado por | Por quê |
|---|---|---|
| **PostgreSQL** (um banco por serviço, um container) | auth, user, order, delivery | Dados relacionais com regras de integridade: e-mails únicos, chave estrangeira entre entregas e entregadores, lock otimista em pedidos, lock de linha ao atribuir entregadores, transações ACID. Os schemas são versionados com Flyway e apenas *validados* pelo Hibernate. |
| **DynamoDB** via **LocalStack** | tracking | Histórico de eventos somente-inserção com um único padrão de acesso (todos os eventos de um pedido em ordem de tempo): chave de partição `orderId`, chave de ordenação `timestamp#eventId`. Sem joins, atributos flexíveis, escala horizontal e um serviço AWS de verdade usado pelo AWS SDK. |

Os bancos SQL e NoSQL nunca são consultados entre serviços; cada serviço acessa apenas os próprios dados.

## Segurança

* **Autenticação**: `POST /api/auth/login` devolve um JWT assinado com HS256 (30 min) e um refresh token rotativo (7 dias). Os demais serviços são resource servers OAuth2 sem estado, que validam assinatura, expiração e emissor com o `JWT_SECRET` compartilhado. Tokens ausentes, malformados, expirados ou forjados resultam em **`401`**.
* **Autorização (RBAC)**: as roles `ADMIN`, `CLIENTE` e `ENTREGADOR` viajam na claim `roles` e são aplicadas com `@PreAuthorize` nos controllers, mais verificações de posse nos services. Usuários autenticados sem permissão recebem **`403`**.
* As respostas de erro são sempre JSON: `{timestamp, status, error, message, path, details[]}`.

A matriz completa de permissões está no [README.md](README.md#security). Os endpoints `/internal/**` do user-service (usados pelo auth-service) são protegidos por uma chave de API própria, e não por JWT, e não fazem parte da API pública.

## Ciclo de vida do pedido

```
CRIADO ──► COLETADO ──► EM_ROTA ──► ENTREGUE
   └─────► CANCELADO
```

Somente essas transições são aceitas; qualquer outra resulta em `409 Conflict`. O cancelamento só é possível enquanto o pedido está `CRIADO`. `ENTREGUE` e `CANCELADO` são estados finais. `CANCELADO` é um quinto status, acrescentado aos quatro da especificação para que o cancelamento tenha um estado final.

## Testes

Cada serviço tem testes unitários da **camada de Service com Mockito**, testes dos listeners/publishers Kafka e testes da camada web que sobem a configuração de segurança real para comprovar o contrato `401` / `403` / `409`. Nenhum deles precisa de Docker.

```bash
mvn -f logitrack/pom.xml test            # todos os serviços
mvn test                                 # um serviço, de dentro do diretório dele
```

| Serviço | Testes |
|---|---:|
| auth-service | 29 |
| user-service | 33 |
| order-service | 73 |
| delivery-service | 47 |
| tracking-service | 29 |

O fluxo completo entre serviços (Kafka, PostgreSQL, DynamoDB) é coberto por [`scripts/smoke-test.sh`](scripts/smoke-test.sh), que roda contra o ambiente do Compose. Um workflow do GitHub Actions ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) executa os testes a cada push.

## Executando um serviço fora do Docker

Suba apenas a infraestrutura e rode o serviço desejado pela IDE ou pelo Maven (Java 21):

```bash
docker compose up -d postgres kafka localstack     # mais o user-service para o auth-service
cd logitrack/order-service
mvn spring-boot:run
```

Os valores padrão de cada `application.yml` apontam para `localhost` (PostgreSQL `5432`, Kafka `29092`, LocalStack `4566`), então nenhuma configuração extra é necessária.

## Configuração

O Compose lê sobrescritas opcionais de variáveis de ambiente ou de um arquivo `.env`; copie o [`.env.example`](.env.example) para começar.

| Variável | Padrão | Descrição |
|---|---|---|
| `JWT_SECRET` | valor de desenvolvimento | Segredo HS256 compartilhado por todos os serviços (≥ 32 caracteres). |
| `INTERNAL_API_KEY` | valor de desenvolvimento | Chave que protege os endpoints `/internal/**` do user-service. |
| `POSTGRES_USER` / `POSTGRES_PASSWORD` / `POSTGRES_PORT` | `logitrack` / `logitrack` / `5432` | Credenciais do PostgreSQL e porta no host. |
| `BOOTSTRAP_ADMIN_NAME` / `_EMAIL` / `_PASSWORD` | `LogiTrack Admin` / `admin@logitrack.com` / `Admin@123` | Primeiro administrador. |
| `COURIER_MAX_ACTIVE_DELIVERIES` | `3` | Entregas em aberto que um entregador pode carregar. |

O README de cada serviço lista as variáveis dele.

## Solução de problemas

| Problema | Solução |
|---|---|
| `port is already allocated` | Outro programa usa a porta. Pare-o ou mude o lado do host no `docker-compose.yml` (para o PostgreSQL use `POSTGRES_PORT=5433`). |
| Containers reiniciam ou são encerrados | O Docker precisa de mais memória: dê 4 GB ou mais (Docker Desktop → Settings → Resources). |
| `database "…db" does not exist` | O script de criação dos bancos só roda quando o volume do PostgreSQL é criado. Execute `docker compose down -v` e suba de novo. |
| O login funciona mas outro serviço responde `401` | O `JWT_SECRET` é diferente entre os serviços. Use o mesmo valor em todos (o Compose já faz isso). |
| O histórico de rastreamento está vazio após reiniciar | A edição community do LocalStack não persiste dados; o histórico vive enquanto o container existir. |
| Os serviços demoram a ficar saudáveis | Normal na primeira execução (migrações Flyway, criação dos tópicos). Acompanhe com `docker compose logs -f <serviço>`. |

## Decisões de projeto e limitações conhecidas

* **As credenciais ficam em um só lugar.** O user-service é dono das senhas; o auth-service apenas pede a ele que as verifique. O auth-service é dono dos refresh tokens, por isso tem banco próprio.
* **Segredo HS256 compartilhado.** Simples e suficiente para o exercício. Em produção, prefira assinatura assimétrica (RS256) com endpoint JWKS, para que só o auth-service tenha a chave privada.
* **Eventos são publicados após o commit, mas sem outbox transacional.** Se o Kafka estiver inacessível naquele instante, o evento é perdido (e registrado em log). Uma tabela outbox tornaria a publicação atômica.
* **Sem tópico de dead-letter.** Um registro que continua falhando é reprocessado, depois registrado em log e descartado.
* **Sem API gateway.** Cada serviço é exposto na própria porta para facilitar a inspeção; normalmente um gateway seria o ponto único de entrada.
* **Os dados do LocalStack são efêmeros**, e os segredos/senhas padrão servem apenas para desenvolvimento local.
* Os nomes dos status e das roles vêm da especificação do exercício, por isso permanecem em português.

## Estrutura do repositório

```
.
├── docker-compose.yml          # o ambiente completo, um comando
├── docker/postgres/            # cria um banco por serviço
├── scripts/smoke-test.sh       # verificação de ponta a ponta contra o ambiente no ar
├── .github/workflows/ci.yml    # testes a cada push
└── logitrack/
    ├── pom.xml                 # agregador de conveniência (os serviços continuam independentes)
    ├── auth-service/           # src/, Dockerfile, README.md, pom.xml
    ├── user-service/
    ├── order-service/
    ├── delivery-service/
    └── tracking-service/
```
