# Sistema de Pedidos Desktop Assíncrono

Aplicação desktop Java Swing que envia pedidos a um serviço Spring Boot. O serviço processa os pedidos de forma assíncrona via RabbitMQ e expõe endpoints HTTP para consulta de status, que o cliente consome via polling.

---

## Stack

| Componente | Tecnologia |
|-----------|-----------|
| Backend | Java 21, Spring Boot 3.3.5, Gradle (Kotlin DSL) |
| Mensageria | RabbitMQ (CloudAMQP) |
| Frontend | Java 21, Java Swing, `java.net.http.HttpClient` |
| Serialização | Jackson |

---

## Arquitetura

```
[Swing Client]
     │
     │  POST /api/pedidos
     ▼
[OrderController]
     │
     │  RabbitTemplate.convertAndSend()
     ▼
[pedidos.exchange] ──pedido.novo──► [pedidos.entrada.vinib]
                                            │
                                     OrderConsumerService
                                            │
                          ┌─────────────────┴──────────────────┐
                        SUCESSO (80%)                      FALHA (20%)
                          │                                     │
                  [pedidos.status.sucesso.vinib]   [pedidos.status.falha.vinib]
                  + atualiza Map "SUCESSO"         + atualiza Map "FALHA"
                                                  + rejeita → [pedidos.entrada.vinib.dlq]

[Swing Client] ──polling GET /api/pedidos/status/{id}──► Map em memória
```

---

## Módulos

```
/
├── backend/     Spring Boot — API REST + consumer RabbitMQ
└── frontend/    Java Swing — GUI desktop + polling HTTP
```

### Backend (`com.vinib.orderservice`)

```
controller/   OrderController          — POST /api/pedidos, GET /api/pedidos/status/{id}
service/      OrderService             — lógica de negócio, ConcurrentHashMap
              OrderConsumerService     — @RabbitListener, processamento assíncrono
config/       RabbitMQConfig           — Exchange, Queues, Bindings, MessageConverter
              RabbitMQProperties       — @ConfigurationProperties para props RabbitMQ
dto/          OrderRequestDTO          — record: product, quantity
              OrderResponseDTO         — record: id, status
              OrderStatusDTO           — record: orderId, status, processedAt, errorMessage
              ErrorResponseDTO         — record: status, message
model/        Order                    — POJO com ciclo de vida: RECEBIDO → SUCESSO/FALHA
exception/    GlobalExceptionHandler   — @RestControllerAdvice (400/404/500)
              OrderNotFoundException
              ProcessingException
```

### Frontend (`com.vinib.orderclient`)

```
view/         MainFrame                — JFrame: formulário + JTable de pedidos
controller/   OrderController          — liga botões ao Service
              StatusPollingWorker      — SwingWorker de polling periódico
service/      OrderService             — HttpClient + Jackson
model/        OrderRequest / OrderResponse / OrderStatus
config/       AppConfig                — lê application.properties
```

---

## API REST

### `POST /api/pedidos`

Recebe um pedido, publica na fila e retorna `202 Accepted`.

**Request:**
```json
{
  "product": "Notebook",
  "quantity": 1
}
```

**Response `202`:**
```json
{
  "id": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "status": "RECEBIDO"
}
```

**Response `400` (validação):**
```json
{
  "status": 400,
  "message": "O produto não pode ser vazio"
}
```

---

### `GET /api/pedidos/status/{id}`

Consulta o status atual de um pedido pelo UUID.

**Response `200`:**
```json
{
  "orderId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "status": "SUCESSO",
  "processedAt": "2026-03-14T11:15:39",
  "errorMessage": null
}
```

**Response `404`:**
```json
{
  "status": 404,
  "message": "Pedido não encontrado com id: 3fa85f64-..."
}
```

---

## Ciclo de Vida de um Pedido

```
[Usuário clica "Enviar Pedido"]
         │
         ▼
 "ENVIADO, AGUARDANDO PROCESSO"   ← status local do frontend (antes do primeiro GET)
         │
         │  POST /api/pedidos → 202
         ▼
    "RECEBIDO"                    ← backend confirmou, pedido publicado na fila
         │
         │  Consumer processa (1–3s, 20% falha simulada)
         ▼
   ┌─────┴─────┐
"SUCESSO"   "FALHA"               ← status finais, polling para
```

### Tabela de status

| Status | Origem | Significado |
|--------|--------|-------------|
| `ENVIADO, AGUARDANDO PROCESSO` | Frontend (local) | Linha recém-adicionada à tabela; aguarda primeira resposta do backend |
| `RECEBIDO` | Backend | Pedido salvo no Map e publicado na fila; consumer ainda não processou |
| `SUCESSO` | Backend | Consumer processou com sucesso (80% dos casos) |
| `FALHA` | Backend | Consumer lançou `ProcessingException` (20% simulados); mensagem vai para DLQ |
| `ERRO DE COMUNICAÇÃO` | Frontend (local) | Backend inacessível ou resposta inválida após esgotar retentativas |

> **Dados em memória:** o backend armazena pedidos em `ConcurrentHashMap`. Reiniciar o backend apaga todos os pedidos — status em andamento no frontend ficam como `ERRO DE COMUNICAÇÃO` após esgotarem os retries.

---

## Polling de Status

O frontend consulta `GET /api/pedidos/status/{id}` a cada **4 segundos** (configurável) para pedidos com status pendente (`ENVIADO, AGUARDANDO PROCESSO` ou `RECEBIDO`).

### Classificação de erros

| Erro | Tipo | Comportamento |
|------|------|---------------|
| Backend offline | Retriável | Tenta até 3 vezes, depois marca `ERRO DE COMUNICAÇÃO` |
| Timeout (>10s sem resposta) | Retriável | Tenta até 3 vezes, depois marca `ERRO DE COMUNICAÇÃO` |
| HTTP 5xx | Retriável | Tenta até 3 vezes, depois marca `ERRO DE COMUNICAÇÃO` |
| HTTP 404 (pedido não encontrado) | Permanente | Marca `ERRO DE COMUNICAÇÃO` imediatamente |
| JSON malformado na resposta | Permanente | Marca `ERRO DE COMUNICAÇÃO` imediatamente |

Erros retriáveis acumulam contador por pedido. Uma resposta válida do backend zera o contador. Erros permanentes não fazem retry — o mesmo payload resultaria na mesma falha.

---

## Modelo de Threading (Swing)

O Swing é **single-threaded**: toda atualização visual deve ocorrer na EDT (Event Dispatch Thread). Bloquear a EDT congela a janela.

```
EDT                          Background Thread
 │                                  │
 │── clique no botão                │
 │── SwingWorker.execute() ────────►│
 │                                  │── doInBackground()
 │                                  │   POST /api/pedidos (HTTP)
 │◄────────────────── done() ───────│
 │── addRow() na JTable             │
 │── habilita botão                 │
 │                                  │
 │── Timer dispara (4s)             │
 │── SwingWorker.execute() ────────►│
 │                                  │── doInBackground()
 │                                  │   GET /api/pedidos/status/{id}
 │◄────────────────── done() ───────│
 │── setValueAt() na JTable         │
```

- **`doInBackground()`** → roda em thread separada. Nunca toca em componentes Swing.
- **`done()`** → chamado automaticamente na EDT após o background terminar. Único lugar onde a tabela é atualizada.
- **`javax.swing.Timer`** → dispara na EDT em intervalos fixos, delega HTTP para SwingWorkers filhos.

---

## Arquitetura do Frontend (MVCS)

| Camada | Classe | Responsabilidade |
|--------|--------|-----------------|
| **View** | `MainFrame` | JFrame puro. Expõe campos e botão via getters. **Nunca faz HTTP.** |
| **Controller** | `OrderController` | Ouve eventos da View, cria SwingWorker, coordena Service → View |
| **Controller** | `StatusPollingWorker` | Timer periódico + SwingWorker por pedido. Gerencia retries. |
| **Service** | `OrderService` | `HttpClient` + Jackson. Toda lógica HTTP vive aqui. Lança `ServiceException`. |
| **Model** | `OrderRequest/Response/Status` | Records Java 21 imutáveis. |
| **Config** | `AppConfig` | Lê `application.properties`. Zero hardcode de URL/porta. |

---

## Topologia RabbitMQ

| Elemento | Nome | Tipo | Routing Key |
|----------|------|------|-------------|
| Exchange | `pedidos.exchange` | direct | — |
| Fila entrada | `pedidos.entrada.vinib` | queue | `pedido.novo` |
| DLQ | `pedidos.entrada.vinib.dlq` | queue | `pedido.dlq` |
| Fila sucesso | `pedidos.status.sucesso.vinib` | queue | `pedido.sucesso` |
| Fila falha | `pedidos.status.falha.vinib` | queue | `pedido.falha` |

---

## Como executar

### Pré-requisitos

- Java 21+
- Conexão com a internet (RabbitMQ CloudAMQP)

### Backend

```bash
cd backend
./gradlew bootRun
```

Servidor disponível em `http://localhost:8080`.

### Frontend

```bash
cd frontend
./gradlew run
```

> Inicie o backend antes do frontend.

---

## Testes

```bash
cd backend
./gradlew test
```

Testes unitários do `OrderService` com Mockito — cobertura de publicação na fila, geração de UUID, consulta e atualização de status.

---

## Configuração

### Backend — `backend/src/main/resources/application.properties`

```properties
server.port=8080

spring.rabbitmq.host=jaragua-01.lmq.cloudamqp.com
spring.rabbitmq.port=5672
spring.rabbitmq.username=<usuario>
spring.rabbitmq.password=<senha>
spring.rabbitmq.virtual-host=<vhost>

app.rabbitmq.exchange=pedidos.exchange
app.rabbitmq.queue.entrada=pedidos.entrada.vinib
app.rabbitmq.queue.dlq=pedidos.entrada.vinib.dlq
app.rabbitmq.queue.sucesso=pedidos.status.sucesso.vinib
app.rabbitmq.queue.falha=pedidos.status.falha.vinib

app.rabbitmq.routing-key.novo=pedido.novo
app.rabbitmq.routing-key.dlq=pedido.dlq
app.rabbitmq.routing-key.sucesso=pedido.sucesso
app.rabbitmq.routing-key.falha=pedido.falha
```

### Frontend — `frontend/src/main/resources/application.properties`

```properties
api.base.url=http://localhost:8080
polling.interval.ms=4000
```
