---
name: smartthings-backend
description: Maintain and extend the working Spring Boot backend that controls Samsung SmartThings devices (the user's air purifier) via the SmartThings Public API. The PoC is already running — POST /api/purifier/on physically toggles the device. Use this skill for tasks like "공기청정기 켜고 끄는 서버", "SmartThings API 연동 백엔드", "PAT로 디바이스 제어", "팬 모드도 추가해줘", "디바이스 상태 폴링 붙이자", or anything mentioning SmartThings + 백엔드/서버/API. Optimized for an interview portfolio PoC: clean, demonstrable code over feature completeness.
---

# SmartThings Backend PoC — current state

Working Spring Boot 4 backend that controls a Samsung air purifier via the SmartThings Public API. As of now, the user can hit `POST /api/purifier/on` from curl/Postman and the physical device responds. This document captures the as-built structure so it can be **extended, not re-scaffolded.**

## Why this exists

The user is preparing for a Samsung Electronics interview (AI Platform Center, ST Pro Core team). The PoC is interview material — a small, real, end-to-end demonstration:

> external HTTP request → my server → SmartThings Cloud → physical device

Every line should be defensible in an interview. Prefer **clean code that tells a clear story** over many features.

## Architecture

```
[Browser / curl / Postman]
        │  HTTP
        ▼
┌───────────────────────────────────────────────┐
│ Spring Boot 4.0.6 / Java 21 / Virtual Threads │
│                                                │
│  AirPurifierController  ── /api/purifier/*    │
│         │                                      │
│  AirPurifierService     ── domain logic       │
│         │                  (lazy deviceId     │
│         │                   resolution by     │
│         │                   label)            │
│  SmartThingsClient      ── WebClient wrapper  │
│         │                                      │
│  SmartThingsConfig      ── @Bean WebClient    │
│  SmartThingsProperties     w/ Bearer header   │
│                                                │
│  GlobalExceptionHandler ── 401/403/404/409 →  │
│                            clean HTTP errors  │
└────────────────┬──────────────────────────────┘
                 │ HTTPS, Bearer PAT
                 ▼
        SmartThings Public API
        https://api.smartthings.com/v1
                 │
                 ▼
        Samsung Air Purifier
```

The three-layer split (controller → service → client) is the central design point. In an interview the user can point at the client layer and say *"this is the abstraction boundary — swap WebClient for any other transport, the service layer doesn't know."* Same shape as PKCS#11 abstracting different HSM vendors.

## File-by-file map

All under `src/main/java/com/haries/smartthing/`.

### `SmartthingApplication.java`
Standard `@SpringBootApplication` entry point. Nothing else — that's deliberate.

### `config/SmartThingsProperties.java`
```java
@ConfigurationProperties(prefix = "smartthings")
public record SmartThingsProperties(
    String baseUrl,
    String pat,
    String airPurifierDeviceId,   // optional pin
    String airPurifierLabel        // fallback: "공기청정기"
) {}
```
Record-based binding for `smartthings.*` properties. Empty `airPurifierDeviceId` → fall back to label-based discovery.

### `config/SmartThingsConfig.java`
Single `@Bean WebClient smartThingsWebClient()` that pre-bakes:
- `baseUrl` from properties
- `Authorization: Bearer {pat}` default header
- `Accept: application/json` default header

`@EnableConfigurationProperties(SmartThingsProperties.class)` here, not on the properties class itself.

### `client/SmartThingsClient.java`
Pure transport. Three public methods, no domain knowledge:
- `List<Device> listDevices()` → `GET /devices`
- `DeviceStatus getStatus(String deviceId)` → `GET /devices/{id}/status`
- `void executeCommand(String deviceId, String capability, String command)` → `POST /devices/{id}/commands`

Inner records for DTOs: `Device`, `DeviceList`, `DeviceStatus`, `CommandRequest`. All `@JsonIgnoreProperties(ignoreUnknown = true)` — the SmartThings response is huge and we only need a slice.

Two non-obvious bits worth understanding before editing:
1. **`@JsonProperty("switch")`** on `Main.switchCapability` and `SwitchCapability.switchValue`. The SmartThings JSON nests a field literally named `switch`, which is a Java reserved keyword. The annotation maps the JSON name to a legal Java identifier.
2. **`isSwitchOn()`** on `DeviceStatus` — null-safe traversal of the deeply nested `components.main.switch.switch.value`. If anything in the chain is missing, it returns `false` rather than NPE.

`WebClientResponseException` is caught and rewrapped as `SmartThingsApiException` carrying the HTTP status code. The reactive stack trace stops at the client boundary.

### `client/SmartThingsApiException.java`
Plain `RuntimeException` + `int statusCode()`. Deliberately minimal — the global handler does the work of mapping codes to user-facing messages.

### `service/AirPurifierService.java`
Domain logic. Three public methods that the controller calls: `isOn()`, `turnOn()`, `turnOff()`, plus `listAllDevices()` for the debug endpoint.

The interesting piece is **lazy deviceId resolution with double-checked locking**:
- If `airPurifierDeviceId` is configured → use it directly
- Otherwise, on first call, list all devices and find the one whose `label` matches `airPurifierLabel` (default `공기청정기`)
- Cache the result in a `volatile String resolvedDeviceId`
- DCL pattern so concurrent first-callers don't both hit `/devices`

If no device matches the label, throws `IllegalStateException` with a hint to hit `GET /api/devices`. The exception handler turns this into a `404` with the same message.

### `controller/AirPurifierController.java`
Four endpoints under `/api`:
| Method | Path                   | Returns                                           |
|--------|------------------------|---------------------------------------------------|
| GET    | `/devices`             | `List<Device>` — debugging aid                    |
| GET    | `/purifier/status`     | `{ "on": true \| false }`                         |
| POST   | `/purifier/on`         | `{ "status": "ACCEPTED", "command": "on" }`       |
| POST   | `/purifier/off`        | `{ "status": "ACCEPTED", "command": "off" }`      |

Note `ACCEPTED`, not `COMPLETED` — mirrors the SmartThings API's async semantics. The cloud accepts the command; the device toggles a beat later.

### `controller/GlobalExceptionHandler.java`
`@RestControllerAdvice` that maps `SmartThingsApiException` → HTTP using a Java 21 switch expression:
- `401` → "PAT expired or invalid. Regenerate at https://account.smartthings.com/tokens (PATs last 24h)."
- `403` → scope guidance (`r:devices:*`, `x:devices:*`)
- `404` → "Device not found. Check the deviceId via GET /api/devices."
- `409` → "Device is offline. Check Wi-Fi / power on the appliance."
- default → `502 Bad Gateway`

`IllegalStateException` (the "no device with label X" case) → `404` with the original message.

Response body shape is uniform: `{ "status", "error", "message" }`.

## Configuration & secrets

`src/main/resources/application.yml`:
```yaml
spring:
  application:
    name: smartthing
  config:
    import: "optional:file:./.env[.properties]"   # auto-load .env from project root
  threads:
    virtual:
      enabled: true                                # Java 21 virtual threads

smartthings:
  base-url: https://api.smartthings.com/v1
  pat: ${SMARTTHINGS_PAT}
  air-purifier-device-id: ${SMARTTHINGS_AIR_PURIFIER_ID:}
  air-purifier-label: ${SMARTTHINGS_AIR_PURIFIER_LABEL:공기청정기}

logging:
  level:
    com.haries.smartthing: DEBUG
```

**Secret hygiene**:
- `.env` (project root) holds `SMARTTHINGS_PAT=...` and is loaded via `spring.config.import`.
- `.env`, `.env.local`, `application-local.yml`, `application-secret.yml` are all in `.gitignore`.
- PATs expire every 24 hours — most "it broke overnight" reports are this.

**Why Virtual Threads matter here** (interview line): every request to our backend triggers an outbound HTTP call to SmartThings. That's I/O-bound — the thread sits waiting on the network. Virtual threads let thousands of these wait on a tiny pool of OS threads. For an IoT platform like ST Pro Core with many tenants × many devices, this is exactly the workload that benefits.

## Build & run

`build.gradle`:
- Spring Boot **4.0.6** (note: 4.x, not 3.x)
- Java 21 toolchain
- Dependencies: `webmvc` (controllers), `webflux` (only for `WebClient`), `validation`, `webservices`, Lombok (compileOnly)

```bash
# .env should already exist with SMARTTHINGS_PAT=...
./gradlew bootRun

# Verify
curl http://localhost:8080/api/devices | jq
curl http://localhost:8080/api/purifier/status
curl -X POST http://localhost:8080/api/purifier/on
curl -X POST http://localhost:8080/api/purifier/off
```

## Extending the PoC

The bones are in place. Common asks and where they slot in:

| Ask | Where it goes |
|-----|---------------|
| Fan speed / mode control | New service method using capability `airPurifierFanMode`; pass-through method on the client (no client changes needed if the same `executeCommand` shape works) |
| Air quality reading | Add a status accessor on `DeviceStatus` for `airQualitySensor.airQuality.value`; new controller endpoint |
| Multiple devices | Generalize `AirPurifierService` into `DeviceService<T>` keyed by label or device type — but only if the user actually demos multiple devices. YAGNI otherwise |
| Webhooks / push events | New module; SmartThings supports event subscriptions. Significant scope — only add if the interview story demands it |
| Static demo page | `src/main/resources/static/index.html` with two buttons — Spring Boot serves `/static/**` automatically |
| WireMock integration test | New test class under `src/test/java/...` — stub the four SmartThings endpoints, drive through the controller |

When extending, **keep the layer boundaries**. New SmartThings endpoints belong in the client, business rules in the service, HTTP shape in the controller. If a controller starts knowing what JSON SmartThings returns, the abstraction has leaked.

## Common pitfalls

- **PAT expires every 24 hours.** First debugging step on a 401 is "regenerate the token."
- **Air purifier label may not be `공기청정기`.** It's whatever shows in the SmartThings app. Verify with `GET /api/devices`.
- **`switch` capability is universal** — air purifiers, ACs, lights all use `{"capability":"switch","command":"on"}` for power. Device-specific capabilities (`airPurifierFanMode`, etc.) only matter for non-power features.
- **`409 Conflict` ≠ server bug.** It means the physical device is offline (Wi-Fi dropped, power off). The handler surfaces this clearly already; don't change it to a 500.
- **Don't call `.block()` outside the client layer.** All blocking happens inside `SmartThingsClient`. Service and controller code is plain synchronous Java — that's intentional and what virtual threads make safe.

## What NOT to build

The user's goal is interview material, not a product. Push back if scope creeps:
- ❌ User accounts / login UI — PAT-only is fine, single-user
- ❌ OAuth 2.0 flow — out of scope for personal PoC; mention it in the README as the "next step for production"
- ❌ Persistent database — there's nothing to persist
- ❌ Frontend framework (React/Vue) — a single static HTML file is enough
- ❌ Multi-device abstraction layer — YAGNI, demo is one purifier

If the user asks for any of these, ask what story it tells in the interview. Unclear answer → suggest a simpler alternative.

## Interview talking points the code unlocks

1. **Capability abstraction.** "SmartThings models every device as a set of capabilities (`switch`, `airPurifierFanMode`, ...). Same vendor-agnostic shape as PKCS#11 — any HSM looks the same to the application layer."
2. **Async command model.** "The API returns `ACCEPTED`, not `COMPLETED`. The cloud is decoupled from the device's state transition — that implies an event-driven backend internally, likely message queues fanning out to per-device workers. Same pattern I'd consider for ST Pro Core's tenant isolation."
3. **Auth model evolution.** "PAT for personal use, OAuth 2.0 for integrations — the dev docs explicitly steer you from one to the other. Staged authentication exactly like a B2B platform's onboarding."
4. **Virtual Threads as a deliberate choice.** "Every endpoint blocks on outbound HTTP. With virtual threads, each request runs on a virtual thread that yields the OS thread during the network wait. For IoT platforms with many tenants × many devices, this is a meaningful default — I wanted to actually try it, not just read about it."
5. **What I'd dig into.** "I noticed `409 Conflict` for offline devices. In a B2B context with thousands of devices per tenant, how does ST Pro Core surface device health — polling, webhooks, MQTT subscriptions? That's a question I'd love to ask the team."

These aren't memorized lines — they come from running the code, which is what makes them credible.
