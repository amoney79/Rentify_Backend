<div align="center">

# ⚙️ RENTIFY BACKEND
### Core Payment Gateway, Escrow & Scheduling Engine

*Powering instant KCB Buni M-Pesa STK Push, Visa card processing and real-time MongoDB transaction tracking for Kenyan real estate.*

<!--Technology Stack Badges -->
<p>
<img src="https://img.shields.io/badge/Java-25-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white" alt="Java 25" />
<img src="https://img.shields.io/badge/Spring_Boot-3.5.6-6DB33F?style=for-the-badge&logo=springboot&logoColor=white"  alt="Spring Boot" />
<img src="https://img.shields.io/badge/MongoDB-Database-47A248?style=for-the-badge&logo=mongodb&logoColor=white" alt="MongoDB" />
<img src="https://img.shields.io/badge/M--Pesa_KCB_Buni-Payments-00A651?style=for-the-badge&logo=safaricom&logoColor=white" alt="M-Pesa KCB Buni" />
<img src="https://img.shields.io/badge/Visa_&_Card-Payments-1A1F71?style=for-the-badge&logo=visa&logoColor=white" alt="Visa & Card" />
</p>

<!--System status Badges--> 
<p>
<img src="https://img.shields.io/badge/Region-Kenya-EA4335?style=for-the-badge&logo=googlemaps&logoColor=white" alt="Region" />
<img src="https://img.shields.io/badge/Security-JWT_&_OAuth2-000000?style=for-the-badge&logo=auth0&logoColor=white" alt="Security" />
<img src="https://img.shields.io/badge/Status-Active-success?style=for-the-badge&logo=githubactions&logoColor=white" alt="Status" />
</p>

</div>

---

## 📌 Executive Summary

The **Rentify Backend** is  the financial and operational engine behind the Rentify Digital Real Estate Marketplace. Designed to handle high-trust property viewing scheduling across Nairobi, Mombasa, Malindi, and beyond, this RESTful Spring Boott service bridges the Rentify HTML/JS frontend with **KCB Buni banking rails** and **MongoDB**.

It automates the entire payment lifecycle:
1. **Search OAuth 2.0 Handshake:** Dynamically authenticates with KCB Buni using Base64-encoded client credentials.
2. **Instant STK Push & Card Processing:** Triggers mobile money prompts to tenants handsets and processes bank cards checkouts.
3. **Asynchronous Webhook Ingestion:** Listens for KCB Buni payment callbacks, validates statuses, and extracts official M-Pesa receipt numbers.
4. **Real-Time Status Polling:** Servers Low - latency transaction states ( 'PENDING' , 'COMPLETED' , 'FAILED' ) to the frontend receipt engine.

---

## 🏗️ System & Payment Sequence Architecture

```mermaid
sequenceDiagram
    autonumber
    actor Tenant as 🧑 Tenant (Frontend)
    participant API as ⚙️ Rentify Spring Boot API
    participant DB as 🍃 MongoDB (payments)
    participant KCB as 🏦 KCB Buni Gateway

    Tenant->>API: POST /api/payments/pay (phoneNumber, amount)
    API->>KCB: POST /token (OAuth 2.0 Client Credentials)
    KCB-->>API: Bearer Access Token
    API->>KCB: POST /mm/api/request/1.0.0/stkpush
    KCB-->>API: CheckoutRequestID
    API->>DB: Save Document (Status: PENDING)
    API-->>Tenant: 200 OK (reference: CheckoutRequestID)

    loop Every 3 Seconds
        Tenant->>API:GET/api/payments/status/{reference}
        API->>DB:fiindByReference(reference)
        DB->>API: Status: PENDING
        API->>Tenant: Status: PENDING
    end

    Note over Tenant, KCB: Tenant enters M-Pesa PIN on handset
    KCB->>API: POST /api/payments/callback (ResultCode: 0, Receipt)
    API->>DB: Update Status: COMPLETED + MpesaReceiptNumber

    Tenant->>API: GET api/payments/status/{reference}
    API->>DB: findByReference(reference)
    DB->>API: Status: COMPLETED + Receipt
    API->>Tenant: 200 OK (Trigger PDFF Receipt)
```

---

##  💎 Core Backend Capabilities

<table>
<tr>
<td width="50%" valign="top">
<h3>KCB Buni M-Pesa Engine</h3>
<ul>
<li><strong>Automated Token Management:</strong> Encodes consumer keys and secrets on the fly for KCB UAT/Production OAuth endpoints.</li>
        <li><strong>Dynamic Invoice Generation:</strong> Generates unique invoice references and tracks KCB <code>CheckoutRequestID</code> mappings.</li>
        <li><strong>Resilient Callback Parser:</strong> Safely parses nested KCB JSON callback payloads to extract <code>MpesaReceiptNumber</code> metadata.</li>
      </ul>
</td>
<td width="50%" valign="top">
<h3>MongoDB & REST Infrastructure</h3>
<ul>
<li><strong>Document Persistence:</strong> Stores full audit trails in MongoDB with indexed unique transaction references.</li>
        <li><strong>Multi-Channel Checkout:</strong> Unified controller handling both Safaricom M-Pesa STK Push and Visa/Mastercard endpoints.</li>
        <li><strong>Frontend-Ready CORS & JSON:</strong> Clean JSON responses engineered for seamless integration with the Rentify Tailwind/JS frontend.</li>
      </ul>
</td>
</tr>
</tabble>

---

## Project Structure

```text
src/main/java/com/amoney/rentify_backend/
├── controller/
│   └── PaymentController.java      # REST endpoints (/pay, /card, /callback, /status)
├── dto/
│   └── PaymentRequest.java         # Request payload validation & mapping
├── model/
│   └── Payment.java                # MongoDB @Document schema for transactions
├── repository/
│   └── PaymentRepository.java      # Spring Data MongoDB query interface
├── service/
│   └── PaymentService.java         # KCB Buni OAuth 2.0 & STK Push integration
└── RentifyApplication.java         # Spring Boot application entry point
```

---

## Getting Started

## Prerequisites
**JDK 25** & **Maven 3.8+** |
**MongoDB** |
**KCB Buni Developer Account** |
**ngrok** 

## 1. Clone & Configure Environment

```bash
git clone https://github.com
cd rentify_backend

```

Configure 'src/main/resources/application.properties`:
```properties
# Server & Database
Server.port=8080
spring.data.mongodb.uri=mongodb://localhost:27017/rentify_db

# KCB Buni Sandbox Credentials
kcb.consumer.key=YOUR_KCB_CONSUMER_KEY
kcb.consumer.secret=YOUR_KCB_CONSUMER_SECRET
kcb.token.url=https://kcbgroup.com
kcb.stk.url=https://kcbgroup.com
kcb.callback.url=https://ngrok-free.app
```

### Identity and document verification

Face comparisons use CompreFace's Verification API. Set `COMPRFACE_API_URL` to
the CompreFace service URL and `COMPRFACE_API_KEY` to its verification-service
key. OCR uses the installed Tesseract engine; set `TESSDATA_PATH` to its
`tessdata` directory when it is not discoverable from the process environment.
The returned biometric score is the face-match similarity; this flow does not
perform liveness or spoof detection.

## 2. Start   Webhook Tunnel & Server
```bash
# Terminal 1: Exponse local port 8080 for KCB callbacks 
ngrok http 8080

# Terminal 2. Run the Spring Boot backend
./mvnw spring-boot:run
```

---

## API Reference
The current payment routes are `POST /api/payments/pay`, `GET
/api/payments/status/{reference}`, and `POST /api/payments/callback`.
`POST /api/payments/card` currently returns `501 Not Implemented`; card
payments are not configured.

## Frontend API contract and implementation status

The endpoint list below is the requested frontend contract, based on the
provided API requirements. **None of these routes use an `/api/v1` prefix in
the current backend**; controller routes currently start with `/api`. A route
is marked **Partial** when a related endpoint exists but its path, request or
response shape, authorization, or required behavior does not match the
contract. **Missing** means there is no corresponding implemented endpoint.

Statuses are based on the controller mappings and service behavior in this
repository, not on frontend mock data.

### Authentication and accounts

| Method | Expected endpoint (`/api/v1`) | Status | Current backend / notes |
|---|---|---|---|
| `POST` | `/auth/register` | Partial | `POST /api/auth/register`; returns `token` (not `accessToken`); role names use `ROLE_...`. |
| `POST` | `/auth/login` | Partial | `POST /api/auth/login`; returns `token` (not `accessToken`). |
| `POST` | `/auth/refresh` | Missing | No refresh-token route. |
| `POST` | `/auth/logout` | Missing | No token/session revocation route. |
| `GET` | `/auth/me` | Partial | `GET /api/auth/me`; returns the current user, but the contract response shape differs. |
| `PATCH` | `/users/me` | Missing | No profile-update route. |
| `POST` | `/auth/password/forgot` | Missing | No password-reset request route. |
| `POST` | `/auth/password/reset` | Missing | No password-reset route. |
| `PATCH` | `/users/me/password` | Missing | No change-password route. |

### Property marketplace

| Method | Expected endpoint (`/api/v1`) | Status | Current backend / notes |
|---|---|---|---|
| `GET` | `/properties` | Partial | `GET /api/properties` exists but returns all properties without search, filters, or pagination. Use `/api/properties/public` for the public feed. |
| `GET` | `/properties/{propertyId}` | Partial | `GET /api/properties/{id}` exists; listing response is smaller than the contract and does not enforce public visibility. |
| `POST` | `/landlord/properties` | Partial | `POST /api/properties` creates a property; it does not enforce verified-landlord/agent role requirements. |
| `PATCH` | `/landlord/properties/{propertyId}` | Missing | No property-edit route. |
| `DELETE` | `/landlord/properties/{propertyId}` | Missing | No property archive/delete route. |
| `POST` | `/uploads/property-images` | Missing | No listing-image upload route. |
| `GET` | `/landlord/properties` | Missing | No owner-scoped property list. |
| `PUT` | `/landlord/properties/{propertyId}/availability` | Missing | No availability-management route. |
| `POST` | `/landlord/properties/{propertyId}/promotion` | Missing | No promotion or featured-listing route. |
| `GET` | `/users/me/favorites` | Missing | No favorites API. |
| `PUT` | `/users/me/favorites/{propertyId}` | Missing | No favorites API. |
| `DELETE` | `/users/me/favorites/{propertyId}` | Missing | No favorites API. |
| `GET` | `/properties/{propertyId}/reviews` | Missing | No reviews API. |
| `POST` | `/properties/{propertyId}/reviews` | Missing | No reviews API. |

### Viewings and bookings

| Method | Expected endpoint (`/api/v1`) | Status | Current backend / notes |
|---|---|---|---|
| `GET` | `/properties/{propertyId}/viewing-slots` | Missing | No slot-availability endpoint. |
| `POST` | `/viewings` | Partial | `POST /api/viewings/schedule`; expects `propertyId`, `viewingDate`, `viewingTime`, and `notes`. It does not reserve/check slots or calculate a viewing payment. |
| `GET` | `/viewings/me` | Partial | `GET /api/viewings/my-requests`; returns requests for the current user, with a different route and response contract. |
| `GET` | `/viewings/{viewingId}` | Missing | No single-viewing lookup route. |
| `PATCH` | `/landlord/viewings/{viewingId}` | Partial | `POST /api/viewings/{id}/respond` exists, but is not the expected route/method and does not verify the respondent is a viewing participant. |
| `POST` | `/landlord/viewings/{viewingId}/check-in` | Missing | No check-in route. |
| `POST` | `/viewings/{viewingId}/cancel` | Missing | No cancellation route. |

### Payments and receipts

| Method | Expected endpoint (`/api/v1`) | Status | Current backend / notes |
|---|---|---|---|
| `POST` | `/payments` | Partial | Legacy `POST /api/payments/pay` starts M-Pesa using client-supplied `amount` and `phoneNumber`; it is not linked to a viewing. |
| `GET` | `/payments/{paymentId}` | Partial | `GET /api/payments/status/{reference}` reads by provider reference, not payment ID, and is public. |
| `GET` | `/viewings/{viewingId}/receipt` | Missing | No receipt endpoint. |
| `POST` | `/payments/{paymentId}/refund` | Missing | No refund endpoint. |
| `POST` | `/webhooks/payments/{provider}` | Partial | `POST /api/payments/callback` handles an M-Pesa callback, but does not verify a provider signature. |
| `POST` | `/payments` (card method) | Missing | `POST /api/payments/card` exists but returns `501 Not Implemented`; no card checkout is configured. |

### Identity verification (KYC)

| Method | Expected endpoint (`/api/v1`) | Status | Current backend / notes |
|---|---|---|---|
| `POST` | `/kyc/identity` | Partial | `POST /api/verification/identity/upload-id`; multipart fields are `frontFile`, optional `backFile`, optional `idNumber`, and optional `documentType`. |
| `POST` | `/kyc/identity/{verificationId}/liveness` | Partial | `POST /api/verification/identity/biometric-check` compares the selfie to the stored ID with CompreFace; no liveness or spoof detection is performed. |
| `GET` | `/kyc/identity/{verificationId}` | Missing | No lookup by verification ID. |
| `GET` | `/users/me/verification` | Partial | `GET /api/verification/identity/status` returns the signed-in user's status under a different path and shape. |

Property ownership verification also has `POST /api/verification/property/submit`
and `GET /api/verification/property/status/{propertyId}`. OCR/CompreFace
verification needs `COMPRFACE_API_URL`, `COMPRFACE_API_KEY`, and a working
Tesseract installation; the API does not provide biometric liveness checks.

### Chat and real-time messaging

| Method | Expected endpoint (`/api/v1`) | Status | Current backend / notes |
|---|---|---|---|
| `GET` | `/conversations` | Partial | `GET /api/chat/conversations`; response differs and may include a hard-coded demo conversation. |
| `POST` | `/conversations` | Missing | No create/find conversation endpoint. |
| `GET` | `/conversations/{conversationId}` | Missing | No conversation-header endpoint. |
| `GET` | `/conversations/{conversationId}/messages` | Partial | `GET /api/chat/conversations/{conversationId}/messages` exists but does not check conversation membership. |
| `POST` | `/conversations/{conversationId}/messages` | Partial | `POST /api/chat/messages` exists; it takes `recipientId` in the body instead of a conversation ID in the path. |
| `POST` | `/conversations/{conversationId}/read` | Partial | `POST /api/chat/conversations/{conversationId}/read`; it does not verify the current user is a participant. |
| `POST` | `/uploads/chat-attachments` | Partial | `POST /api/chat/messages/upload` exists; response uses `blobName`/`url` rather than an attachment ID, and does not associate the upload with a conversation. |
| `POST` | `/conversations/{conversationId}/typing` | Missing | No typing-indicator route or event. |

WebSocket endpoints are `/ws` and `/ws-sockjs`. Current STOMP application
destinations include `/app/chat.send` and `/app/webrtc.signal`; saved chat
messages are broadcast to `/topic/messages/{conversationId}`. These do not
implement the contract's `/user/queue/conversations`,
`/topic/conversations/{conversationId}`, or typing destinations. WebSocket
authorization and conversation membership checks are not implemented.

### Landlord/agent dashboard

| Method | Expected endpoint (`/api/v1`) | Status | Current backend / notes |
|---|---|---|---|
| `GET` | `/landlord/dashboard` | Missing | No landlord dashboard endpoint. |
| `GET` | `/landlord/viewings` | Missing | No owner-scoped viewing queue. |
| `GET` | `/landlord/properties` | Missing | No owner-scoped property list. |
| `POST` | `/landlord/properties` | Partial | Generic `POST /api/properties` exists; role and verification requirements are not enforced. |
| `PATCH` | `/landlord/properties/{propertyId}` | Missing | No property-edit route. |
| `POST` | `/landlord/properties/{propertyId}/promotion` | Missing | No promotion route. |

### Admin and verification review

| Method | Expected endpoint (`/api/v1`) | Status | Current backend / notes |
|---|---|---|---|
| `GET` | `/admin/dashboard` | Partial | `GET /api/admin/metrics`; response contains placeholder metrics and has a different shape. |
| `GET` | `/admin/verifications` | Partial | `GET /api/admin/verifications`; supports role/search filters, not the expected status/type contract. |
| `GET` | `/admin/verifications/{verificationId}` | Partial | `GET /api/admin/verifications/{id}` returns an ownership dossier, not a unified identity/partner review object. |
| `POST` | `/admin/verifications/{verificationId}/decision` | Partial | `POST /api/admin/verifications/{id}/action` supports approve/reject/escalate/request-docs with different request fields. |
| `GET` | `/admin/users` | Missing | No admin user search route. |
| `PATCH` | `/admin/users/{userId}` | Missing | No admin user-management route. |
| `POST` | `/admin/users/{userId}/badge` | Missing | No badge-management route. |

Current admin routes are restricted to `ADMIN` or `VERIFICATION_OFFICER` roles.
The existing additional route `GET /api/admin/audit-logs` returns audit logs.

### Other existing routes not in the frontend contract

| Method | Endpoint | Purpose |
|---|---|---|
| `GET` | `/api/chat/webrtc/ice-servers` | Return WebRTC ICE server configuration. |
| `POST` | `/api/ocr` | Extract text from an uploaded document using Tesseract. |
| `GET` | `/data/storage/{blobName}` | Serve a locally stored upload. |

Use the **Current backend / notes** column as the working route reference. Rows
marked **Missing** need implementation before the frontend can call the expected
contract. Rows marked **Partial** need route/shape alignment and may also need
the security or business-rule work described in the notes.


---

## Security & Compliance
**Zero Credential Exposure:** KCB Consumer Keys, Consumer Secrets, and MongoDB URIs remain isolated on the server side and are never exposed to client browsers.

**Idempotent Reference Indexing:** Unique MongoDB indexes (`@Indexed(unique = true)`) prevent duplicate transaction records during network retries.
**Production Hardening:** Configured for stricts CORS origin whitelisting and HTTPS TLS termination prior to live KCB Buni production custover.

---

## Backend Roadmap

[x] **Phase 1 - Core Payment & Persistence Engine:** KCB Buni OAuth 2.0 integration, STK Push trigger, Callback webhook parser, card endpoint, and MongoDB repository.

[] **Phase 2 - KCB B2C Automated Refunds:** AAutomated M-Pesa B2C disbursement endpoint to refund viewing deposits upon verified aggentt/GPS check-in.

[] **Phase 3 - Pooperty & Schedule Microservices:** MongoDB schemas and REST APIs for verified property listings, landlord KYC documents, and time-slot locking.

[] **Phase 4 - JWT Authenticatiob & Role RBAC:** Spring Security integration for Tenants, Landlords, and Rentify Admins.

---

<div align="center">

**Rentify Technologies - Backend Engineering**
*Powering Trusted Real Estate Transactions Across East Africa*
&copy; 2026 Rentify Technologies. All rights reserved.
