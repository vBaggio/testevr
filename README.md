# Sistema de Pedidos Desktop Assíncrono

Aplicação desktop Java Swing que envia pedidos a um serviço Spring Boot. O serviço processa os pedidos de forma assíncrona via RabbitMQ e expõe endpoints HTTP para consulta de status, que o cliente consome via polling.

---

## Stack

| Componente | Tecnologia |
|-----------|-----------|
| Backend | Java 21, Spring Boot 3.3.5, Gradle (Kotlin DSL) |
| Mensageria | RabbitMQ (CloudAMQP) |
| Frontend | Java 21, Java Swing, `java.net.http.HttpClient` |

---

## Visão Geral

```
━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━ BACKEND ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━

 POST /api/pedidos  ──► OrderController ──► [pedidos.entrada.vinib]
 GET  /status/{id}  ──► OrderController ──► Map em memória ──► OrderStatusDTO
                                                   │
                                         OrderConsumerService (1–10s)
                                                   │
                                      ┌────────────┴────────────┐
                                  SUCESSO (80%)            FALHA (20%)
                                      │                         │
                         [pedidos.status.sucesso.vinib]  [pedidos.status.falha.vinib]
                         + Map["id"] = "SUCESSO"         + Map["id"] = "FALHA"
                                                         + rejeita → DLQ

━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━ FRONTEND ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━

 Botão "Enviar"  ──► SwingWorker ──► POST /api/pedidos ──► adiciona linha: RECEBIDO
 Timer (4s)      ──► SwingWorker ──► GET  /status/{id} ──► atualiza linha: SUCESSO|FALHA
```

| Status | Origem | Significado |
|--------|--------|-------------|
| `ENVIADO, AGUARDANDO PROCESSO` | Frontend | Linha adicionada à tabela antes da resposta do backend |
| `RECEBIDO` | Backend | Pedido salvo no Map e publicado na fila |
| `SUCESSO` | Backend | Consumer processou com sucesso (80%) |
| `FALHA` | Backend | Consumer lançou `ProcessingException` (20%); mensagem vai para DLQ |
| `ERRO DE COMUNICAÇÃO` | Frontend | Backend inacessível ou resposta inválida |

> Dados em memória: reiniciar o backend apaga todos os pedidos.

---

## Backend

### Estrutura de pacotes (`com.vinib.orderservice`)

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

### API REST

#### `POST /api/pedidos`

Recebe um pedido, publica na fila e retorna `202 Accepted`.

**Request:**
```json
{ "product": "Notebook", "quantity": 1 }
```

**Response `202`:**
```json
{ "id": "3fa85f64-5717-4562-b3fc-2c963f66afa6", "status": "RECEBIDO" }
```

**Response `400`:**
```json
{ "status": 400, "message": "O produto não pode ser vazio" }
```

#### `GET /api/pedidos/status/{id}`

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
{ "status": 404, "message": "Pedido não encontrado com id: 3fa85f64-..." }
```

### Topologia RabbitMQ

| Elemento | Nome | Tipo | Routing Key |
|----------|------|------|-------------|
| Exchange | `pedidos.exchange` | direct | — |
| Fila entrada | `pedidos.entrada.vinib` | queue | `pedido.novo` |
| DLQ | `pedidos.entrada.vinib.dlq` | queue | `pedido.dlq` |
| Fila sucesso | `pedidos.status.sucesso.vinib` | queue | `pedido.sucesso` |
| Fila falha | `pedidos.status.falha.vinib` | queue | `pedido.falha` |

### Configuração — `backend/src/main/resources/application.properties`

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

### Testes

```bash
cd backend
./gradlew test
```

Testes unitários do `OrderService` com Mockito — publicação na fila, geração de UUID, consulta e atualização de status.

---

## Frontend

### Arquitetura MVCS (`com.vinib.orderclient`)

| Camada | Classe | Responsabilidade |
|--------|--------|-----------------|
| **View** | `MainFrame` | JFrame puro. Expõe campos e botão via getters. Nunca faz HTTP. |
| **Controller** | `OrderController` | Ouve eventos da View, cria SwingWorker, coordena Service → View |
| **Controller** | `StatusPollingWorker` | Timer periódico + SwingWorker por pedido |
| **Service** | `OrderService` | `HttpClient` + Jackson. Toda lógica HTTP vive aqui. |
| **Model** | `OrderRequest/Response/Status` | Records Java 21 imutáveis |
| **Config** | `AppConfig` | Lê `application.properties`. Zero hardcode de URL/porta. |

### Polling de status

Consulta `GET /api/pedidos/status/{id}` a cada **4 segundos** (configurável) para pedidos pendentes.

| Erro | Tipo | Comportamento |
|------|------|---------------|
| Backend offline | Retriável | Tenta até 3 vezes, depois marca `ERRO DE COMUNICAÇÃO` |
| HTTP 5xx | Retriável | Tenta até 3 vezes, depois marca `ERRO DE COMUNICAÇÃO` |
| HTTP 404 | Permanente | Marca `ERRO DE COMUNICAÇÃO` imediatamente |
| JSON malformado | Permanente | Marca `ERRO DE COMUNICAÇÃO` imediatamente |

### Modelo de threading (Swing EDT)

O Swing é single-threaded: toda atualização visual deve ocorrer na EDT. HTTP nunca roda na EDT.

```
EDT                          Background Thread
 │                                  │
 │── clique no botão                │
 │── SwingWorker.execute() ────────►│── doInBackground(): POST /api/pedidos
 │◄────────────────── done() ───────│
 │── addRow() na JTable             │
 │                                  │
 │── Timer dispara (4s)             │
 │── SwingWorker.execute() ────────►│── doInBackground(): GET /api/pedidos/status/{id}
 │◄────────────────── done() ───────│
 │── setValueAt() na JTable         │
```

- **`doInBackground()`** — thread separada, nunca toca em componentes Swing
- **`done()`** — chamado na EDT, único lugar onde a tabela é atualizada
- **`javax.swing.Timer`** — dispara na EDT, delega HTTP para SwingWorkers

### Configuração — `frontend/src/main/resources/application.properties`

```properties
api.base.url=http://localhost:8080
polling.interval.ms=4000
```

---

## Como executar

> **Pré-requisito:** Java 21+ e conexão com a internet (RabbitMQ CloudAMQP).

**1. Backend**

```bash
cd backend
./gradlew bootRun
```

Servidor disponível em `http://localhost:8080`.

**2. Frontend**

```bash
cd frontend
./gradlew run
```

> Inicie o backend antes do frontend.
