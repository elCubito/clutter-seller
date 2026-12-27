# clutter-seller

A private, single-user app for quickly listing used items for sale.

1. Take photos of an item with your phone in the web app.
2. AI (Claude Code in headless mode) drafts the title, description, condition, category hints and package size.
3. AI searches the web for similar offers; the app computes price statistics and suggests a price.
4. Review and approve the draft on a PC, choosing the target services (OLX, Vinted).
5. A custom Chrome extension fills in the "add listing" form on the open OLX/Vinted page. A human always clicks "Publish".

> **Status:** Stage 2 – adding items from the phone and browsing them on a PC. See [docs/PLAN.md](docs/PLAN.md) for the roadmap.

## Tech stack

- **Backend:** Java 25, Spring Boot 4, Spring Data JPA, Flyway, PostgreSQL
- **Frontend:** Angular 22, served by the backend
- **Browser extension:** Chrome Manifest V3, TypeScript (planned, Stage 6)
- **Tests:** JUnit 5, AssertJ, Spring Boot Test, Testcontainers, Vitest, Playwright
- **Ops:** Docker Compose, GitHub Actions

## Repository layout

| Path | Contents |
|---|---|
| `pom.xml`, `src/` | Spring Boot backend (modular monolith, packages per feature) |
| `compose.yaml` | PostgreSQL for local development |
| `docs/` | Roadmap and design notes |
| `frontend/` | Angular app; end-to-end tests in `frontend/e2e` |
| `extension/` | Chrome extension (Stage 6) |

## Prerequisites

- JDK 25+
- Docker (for the dev database and for Testcontainers in tests)

## Running locally

```sh
cp .env.example .env   # then set CLUTTER_PASSWORD
./mvnw spring-boot:run
```

Spring Boot's Docker Compose support starts PostgreSQL from `compose.yaml` automatically.
Open <http://localhost:8080> and log in with the credentials from `.env`.

For frontend work, keep the backend running and start `npm start` in `frontend/`; <http://localhost:4200> reloads on
changes and passes `/api` to the backend.

Uploaded photos are stored in `./data/photos` (setting `clutter.photos.storage-dir`).

## API

| Method | Path | Description |
|---|---|---|
| `POST` | `/api/items` | Create an item from `multipart/form-data`: `photos` (one or more JPEG/PNG files), optional `note` |
| `GET` | `/api/items` | List items, newest first |
| `GET` | `/api/items/{id}` | Item details with photos and listings |
| `DELETE` | `/api/items/{id}` | Delete an item with its photos |
| `PUT` | `/api/items/{id}/photos/order` | Reorder photos: `{"photoIds": [...]}`, the first one is the main photo |
| `GET` | `/api/items/{id}/photos/{photoId}` | Photo file; append `/thumbnail` for the preview |

Errors are returned as `application/problem+json` (RFC 9457). When a photo is rejected, `photoIndex`
(zero-based) and `reason` tell which one and why. Photos are re-encoded on upload, so EXIF data,
including the GPS position, never reaches the disk.

Everything requires HTTP Basic credentials. Requests that change something also need an `X-Requested-With` header
(any value), which protects against CSRF.

```sh
curl -u clutter:change-me -H "X-Requested-With: curl" \
  -F photos=@front.jpg -F photos=@back.jpg -F "note=Winter jacket" http://localhost:8080/api/items
```

## Tests

```sh
./mvnw verify
```

This builds the frontend too (Maven downloads its own Node). To skip that: `-Dskip.npm -Dskip.installnodenpm`.

End-to-end tests run against the built app, so run `verify` first:

```sh
cd frontend
npx playwright install chromium
npm run e2e
```

Integration tests start a throwaway PostgreSQL container via Testcontainers, so Docker must be running.

## License

[MIT](LICENSE)
