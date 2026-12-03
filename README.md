# HookLens – Webhook Management Platform

HookLens is a backend application built with Spring Boot that allows developers to create webhook endpoints, receive HTTP events, and inspect stored webhook data through REST APIs.

## Features

- **User Authentication:** JWT-based authentication for secure API access.
- **API Authorization:** API key-based authentication for developer APIs.
- **Webhook Management:** Create, list, and delete webhook endpoints.
- **Webhook Ingestion:** Receive and store incoming HTTP events.
- **Event Storage:** Store request headers, query parameters, content types, and JSON payloads in PostgreSQL.
- **JSON Redaction:** Recursively mask sensitive fields such as passwords, API keys, and access tokens in API responses.
- **Event Filtering:** Retrieve events with pagination, HTTP method, and date-range filters.
- **Event Statistics:** Retrieve webhook event statistics.
- **Rate Limiting:** Limit excessive API requests.
- **Exception Handling:** Handle API errors through a centralized exception handler.
- **API Documentation:** Interactive API documentation using Swagger UI.

## Tech Stack

- Java 22
- Spring Boot
- Spring Security
- Spring Data JPA
- PostgreSQL
- JWT
- Jackson
- JUnit 5
- Testcontainers
- Maven
- Swagger / OpenAPI
- Postman

## API Endpoints

| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/v1/auth/register` | Register a user |
| POST | `/api/v1/auth/login` | Authenticate a user |
| GET | `/api/v1/auth/me` | Get authenticated user details |
| POST | `/api/v1/endpoints` | Create a webhook endpoint |
| GET | `/api/v1/endpoints` | List webhook endpoints |
| DELETE | `/api/v1/endpoints/{id}` | Delete a webhook endpoint |
| POST | `/api/v1/api-keys` | Create an API key |
| GET | `/api/v1/api-keys` | List API keys |
| DELETE | `/api/v1/api-keys/{id}` | Revoke an API key |
| POST | `/e/{token}` | Receive webhook events |
| GET | `/api/v1/developer/ping` | Verify API key authentication |
| GET | `/api/v1/developer/endpoints/{endpointId}/events` | Retrieve webhook events |
| GET | `/api/v1/developer/events/{eventId}` | Retrieve a specific event |
| GET | `/api/v1/developer/endpoints/{endpointId}/stats` | Get event statistics |
| GET | `/api/v1/health` | Check application health |

## Getting Started

### Prerequisites

- Java 22
- Maven
- PostgreSQL

### 1. Clone the repository

```bash
git clone <your-repository-url>
cd hooklens
```

### 2. Create the database

Create a PostgreSQL database named:

```sql
CREATE DATABASE hooklens_db;
```

### 3. Configure environment variables

Configure the following environment variables before running the application:

```text
DB_PASSWORD=your_database_password
JWT_SECRET=your_base64_encoded_secret
```

The JWT secret must decode to at least 32 bytes.

Do not commit passwords or secret keys to GitHub.

### 4. Run the application

On Windows PowerShell:

```powershell
.\mvnw.cmd spring-boot:run
```

The application will start at:

`http://localhost:8080`

### 5. Open API documentation

Swagger UI:

`http://localhost:8080/swagger-ui/index.html`

## Testing

Run the automated test suite:

```powershell
.\mvnw.cmd test
```

The project includes tests for:

- Webhook ingestion
- JSON redaction
- Exception handling
- Application context loading
- Integration testing using Testcontainers

Docker must be running for Testcontainers-based integration tests.

## Security

- JWT-based user authentication.
- API key-based developer API authorization.
- Webhook token validation.
- Sensitive JSON response redaction.
- Maximum webhook request body size of 1 MB.
- Rate limiting.
- User-level resource access protection.

## Project Purpose

HookLens provides backend APIs for managing webhook endpoints, receiving HTTP events, storing event data, and inspecting webhook activity.