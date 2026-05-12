I’ll provide the `API.md` content you can drop in directly, including your tested integration behaviors.

Checklist:
- [x] Include all HTTP endpoints
- [x] Include auth requirements and status codes
- [x] Include request/response examples
- [x] Reflect tested behaviors from `ControllerIntegrationTest`
- [x] Add quick local smoke-test commands (PowerShell)

```markdown
# API Documentation

This document covers the runtime HTTP API for `Agentic-Order-Manager`.

- Base URL (local): `http://localhost:8080`
- Content type: `application/json` unless noted
- Main mode for this project: `bot.mode=openclaw`

---

## 1) OpenClaw Webhook API

### POST `/webhook/openclaw/message`

Receives normalized inbound customer messages from OpenClaw, routes to AI processing, and triggers outbound delivery through OpenClaw hooks.

#### Auth
- Required header: `Authorization: Bearer <openclaw.webhook.token>`

#### Request body
```json
{
  "userId": "123456789",
  "source": "TELEGRAM",
  "message": "I want a wooden bed",
  "channel": "telegram",
  "to": "123456789"
}
```

#### Field notes
- `userId` (required): customer identifier
- `source` (optional): defaults to `TELEGRAM` if omitted
- `message` (required): inbound user text
- `channel` (optional): defaults to `telegram`
- `to` (optional): defaults to `userId`

#### Responses
- `200 OK`: accepted and processed
- `400 Bad Request`: missing/blank required fields (`userId` or `message`)
- `401 Unauthorized`: missing/invalid bearer token

#### Behavior
1. Verifies bearer token
2. Validates required payload fields
3. Calls `OrderProcessingService.handleMessage(...)`
4. Calls `OpenClawReplyClient.deliver(reply, channel, to)`

#### Tested behaviors
From `src/test/java/com/openclaw/integration/ControllerIntegrationTest.java`:
- missing `Authorization` -> `401`
- wrong token -> `401`

---

### POST `/webhook/openclaw/reminder`

Triggered by OpenClaw cron to send reminders for pending orders older than 24 hours.

#### Auth
- Required header: `Authorization: Bearer <openclaw.webhook.token>`

#### Request body
- none

#### Responses
- `200 OK`: reminder scan executed
- `401 Unauthorized`: missing/invalid bearer token

#### Behavior
1. Verifies bearer token
2. Finds orders with:
    - `status = PENDING`
    - `createdAt < now - 24h`
3. Sends reminder messages via `OpenClawReplyClient.deliver(...)`

#### Tested behavior
From `src/test/java/com/openclaw/integration/ControllerIntegrationTest.java`:
- for an old pending order, endpoint returns `200`
- `OpenClawReplyClient.deliver(...)` is called

---

## 2) OMS REST API

### GET `/api/orders`
Returns all orders.

- Response: `200 OK` + JSON array of `Order`

---

### GET `/api/orders/{id}`
Returns one order by ID.

- `200 OK` + `Order` JSON if found
- `404 Not Found` if missing

---

### POST `/api/orders`
Creates an order.

- Request body: `Order` JSON
- Response: `200 OK` + saved `Order`

---

### PUT `/api/orders/{id}`
Updates selected fields of an existing order.

- Request body: `Order` JSON
- Current update behavior in controller:
    - `status`
    - `customerName`
    - `totalUah`
- Responses:
    - `200 OK` + updated order
    - `404 Not Found`

---

### DELETE `/api/orders/{id}`
Deletes order by ID.

- `204 No Content` on success
- `404 Not Found` if missing

---

## 3) Dashboard Endpoints

### GET `/` and GET `/dashboard`
Renders Thymeleaf dashboard.

- Response: `200 OK` HTML
- Tested: dashboard returns `200` on empty DB (`ControllerIntegrationTest`)

---

### POST `/dashboard/orders/{id}/status`
Updates an order status from dashboard form submit.

#### Form fields
- `status` = enum value from `Order.OrderStatus`

#### Response
- `302 Found` redirect to `/dashboard`

---

## 4) Direct WhatsApp Webhook Endpoints (non-OpenClaw mode path)

> These are for direct Meta webhook mode, not the primary OpenClaw path.

### GET `/webhook/whatsapp`
Meta webhook verification.

Query params:
- `hub.mode`
- `hub.verify_token`
- `hub.challenge`

Responses:
- `200 OK` + `hub.challenge` on valid token
- `403 Forbidden` on invalid token

---

### POST `/webhook/whatsapp`
Receives WhatsApp webhook payload.

- Response: `200 OK` (processing errors are logged)
- Internally extracts text messages and routes to `OrderProcessingService`

---

## 5) Key Domain Types

## `Order` (high-level)
- `id`
- `orderNumber`
- `source`
- `customerId`
- `customerName`
- `customerPhone`
- `deliveryAddress`
- `notes`
- `status` (`PENDING`, `CONFIRMED`, `PREPARING`, `OUT_FOR_DELIVERY`, `DELIVERED`, `CANCELLED`)
- `totalUah`
- `createdAt`
- `items` (`List<OrderItem>`)

## `OrderItem`
- `id`
- `order`
- `productName`
- `quantity`
- `unitPriceUah`

---

## 6) Security Notes (current state)

- `/webhook/openclaw/message` and `/webhook/openclaw/reminder` are token-protected at controller level.
- `/api/orders/**` and `/dashboard/**` currently rely on app-level access (no Spring Security lock-down yet unless separately configured).
- `openclaw.webhook.token` must match what OpenClaw sends.

---

## 7) Quick Local Smoke Tests (PowerShell)

### Unauthorized webhook check
```powershell
Invoke-RestMethod `
  -Uri "http://localhost:8080/webhook/openclaw/message" `
  -Method Post `
  -ContentType "application/json" `
  -Body "{}"
```
Expected: `401`

### Authorized webhook check
```powershell
$headers = @{ Authorization = "Bearer YOUR_WEBHOOK_TOKEN" }

$body = @{
  userId  = "demo-user-1"
  source  = "TELEGRAM"
  message = "I want a wooden bed."
  channel = "telegram"
  to      = "demo-user-1"
} | ConvertTo-Json

Invoke-RestMethod `
  -Uri "http://localhost:8080/webhook/openclaw/message" `
  -Method Post `
  -Headers $headers `
  -ContentType "application/json" `
  -Body $body
```
Expected: `200`

### Dashboard check
```powershell
Invoke-WebRequest "http://localhost:8080/dashboard" | Select-Object StatusCode
```
Expected: `200`
```

