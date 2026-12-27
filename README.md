# clutter-seller

A private, single-user app for quickly listing used items for sale.

1. Take photos of an item with your phone in the web app.
2. AI (Claude Code in headless mode, on your own subscription) drafts the title, description, condition, category hints
   and package size.
3. AI searches the web for similar offers; the app computes price statistics and suggests a price.
4. Review and approve the draft on a PC, choosing the target services (OLX, Vinted).
5. One click makes Claude fill in the "add listing" form of OLX or Vinted in your Chrome. A human always clicks "Publish".
6. "Moje ogłoszenia" shows what is listed, what has been sold and what still has to be closed on the other service.

> **Status:** filling in the form has been used on the real OLX. For Vinted it is new and has been tried only on a local
> imitation of its form. The older extension in `extension/` does not recognize the current form of OLX and is not developed any more. See
> [docs/PLAN.md](docs/PLAN.md) for the roadmap.

## Installing

Run the app on the PC where you use Chrome: only there can it fill in the forms. On a NAS everything else works.

### The app on a Synology NAS

Follow [docs/DEPLOY-SYNOLOGY.md](docs/DEPLOY-SYNOLOGY.md). It also covers updating, backup and restoring.

### The app on a PC

You need JDK 25+, Docker and [Claude Code](https://code.claude.com/docs/en/setup) 2.1.259 or
newer, logged in with `claude`.

```sh
cp .env.example .env   # then set CLUTTER_PASSWORD; the app does not start without it
./mvnw spring-boot:run
```

PostgreSQL starts by itself from `compose.yaml`. Open <http://localhost:8080> and log in with the user and password from
`.env`. Photos are stored in `./data/photos`.

On Windows, this puts an icon on the desktop that starts everything, including Docker, and opens the app:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\windows\create-shortcut.ps1
```

### Claude in Chrome

Needed for filling in the forms. Install the [Claude extension](https://claude.ai/chrome), log in with the same account
as in Claude Code (`claude`, then `/login`; a token from `claude setup-token` is not enough), and log in to OLX and Vinted.

### The older extension (optional)

Build it (Node.js 24):

```sh
cd extension
npm ci
npm run build
```

Install it in Chrome:

1. Open `chrome://extensions` and turn on **Developer mode**.
2. Click **Load unpacked** and choose `extension/dist`.
3. Pin the extension, click its icon and enter the address of the app (`http://localhost:8080`, or the address of the
   NAS), the user name and the password. Chrome asks for access to that address. If the question closes the popup, open
   it again.

## Everyday use

- **Phone:** **+ Nowy**, take photos, add a note about things a photo does not show (size, defects), send. The first
  photo is the main one.
- **PC:** open the item, correct the description and the price, choose the services, **Zatwierdź do wystawienia**.
- **Listing:** click **Wystaw na OLX** or **Wystaw na Vinted** in the item. A new tab opens in Chrome and the form
  fills in, which takes 1-3 minutes; do not touch that tab. Then check everything, choose the parcel and publish
  yourself. The app lists what needs your attention.
- **After publishing:** paste the link in the item and click **Oznacz jako wystawione**.
- **After a sale:** open the item, choose where it was sold, enter the final price and click **Zapisz sprzedaż** (or use
  **Sprzedane** in "Moje ogłoszenia"). If the item is also listed on the other service, it moves to
  "Do zamknięcia", as a reminder to end that listing.

Claude opens the form only after your click and is told never to publish, pay or change your contact details. It sees the
whole page of the form, including your name and phone number. All statuses are changed by hand.

## Updating

| Part | How |
|---|---|
| App on the NAS | [docs/DEPLOY-SYNOLOGY.md](docs/DEPLOY-SYNOLOGY.md#updating) |
| App on a PC | `git pull`, then start it again; the database is upgraded by itself |
| Extension | `git pull`, `npm ci` and `npm run build` in `extension/`, then the reload icon on `chrome://extensions` |

## Backup

On the NAS, a dump of the database is made every day, and Hyper Backup copies it together with the photos:
[how to set it up](docs/DEPLOY-SYNOLOGY.md#backup) and [how to restore](docs/DEPLOY-SYNOLOGY.md#restoring).

On a PC, with the default settings of the database:

```sh
docker compose exec -T postgres pg_dump -U clutterseller -Fc clutterseller > clutterseller.dump   # and copy data/photos
```

Restoring **replaces** the whole database. Stop the app, put the photos back into `data/photos` and run:

```sh
docker compose up -d --wait
docker compose exec -T postgres dropdb -U clutterseller --force --if-exists clutterseller
docker compose exec -T postgres createdb -U clutterseller clutterseller
docker compose exec -T postgres pg_restore -U clutterseller -d clutterseller < clutterseller.dump
```

Without your own `POSTGRES_DB` and `POSTGRES_USER` in `.env`, both names are `clutterseller`. Run these commands in Git Bash or on Linux: `>` in Windows PowerShell damages binary files.

The extension has nothing to back up except its settings.

## Development

- **Backend:** Java 25, Spring Boot 4, Spring Data JPA, Flyway, PostgreSQL
- **Frontend:** Angular 22, served by the backend
- **Extension:** Chrome Manifest V3, TypeScript
- **Tests:** JUnit 5, AssertJ, Testcontainers, Vitest, Playwright

| Path | Contents |
|---|---|
| `pom.xml`, `src/` | Spring Boot backend (modular monolith, packages per feature) |
| `frontend/` | Angular app; end-to-end tests in `frontend/e2e` |
| `extension/` | Chrome extension; end-to-end tests in `extension/e2e` |
| `compose.yaml` | PostgreSQL for local development |
| `Dockerfile`, `docker-compose.prod.yml`, `scripts/` | Image for the NAS and its test |
| `docs/` | Roadmap, deployment, saving the forms |

For frontend work, keep the backend running and start `npm start` in `frontend/`; <http://localhost:4200> reloads on
changes and passes `/api` to the backend.

### Tests

Docker must be running: integration tests start a throwaway PostgreSQL.

```sh
./mvnw verify                                   # backend and frontend; -Dskip.npm -Dskip.installnodenpm skips the frontend

cd frontend                                     # end-to-end, against the app built above, with a fake AI
npx playwright install chromium
npm run e2e

cd ../extension                                 # on local pages; the tests cannot reach the real marketplaces
npm run build && npm test && npm run e2e

cd ..                                           # the image, as it runs on the NAS
docker build -t clutter-seller:test . && bash scripts/smoke-test.sh clutter-seller:test
```

### API

Everything requires HTTP Basic credentials. Requests that change something also need an `X-Requested-With` header (any
value), which protects against CSRF. Errors are `application/problem+json` (RFC 9457).

| Method | Path | Description |
|---|---|---|
| `POST` | `/api/items` | Create an item from `multipart/form-data`: `photos` (JPEG/PNG), optional `note` |
| `GET` | `/api/items`, `/api/items/{id}` | List items; one item with photos, draft and listings |
| `DELETE` | `/api/items/{id}` | Delete an item with its photos |
| `PUT` | `/api/items/{id}/photos/order` | Reorder photos: `{"photoIds": [...]}` |
| `GET` | `/api/items/{id}/photos/{photoId}` | Photo; append `/thumbnail` for the preview |
| `POST` | `/api/items/{id}/generation` | Ask AI for a new draft |
| `GET`, `POST` | `/api/items/{id}/prices` | Price statistics; look prices up again |
| `PUT` | `/api/items/{id}/draft` | Save the draft and the price: `{"version", "draft", "price"}` |
| `POST`, `DELETE` | `/api/items/{id}/approval` | Approve for `{"marketplaces": ["OLX", "VINTED"]}`; take back for editing |
| `POST` | `/api/items/{id}/listings/{marketplace}/publication` | Published: `{"url"}` |
| `PUT` | `…/url` | Correct the link: `{"url"}` |
| `GET`, `POST` | `…/form` | State of filling in the form in Chrome; start it |
| `POST`, `DELETE` | `…/sale` | Sold: `{"price"}` (optional); undo |
| `POST` | `…/closure`, `…/resumption` | Closed: `{"reason": "EXPIRED"}` or `"WITHDRAWN"`; listed again: `{"url"}` |
| `GET` | `/api/listings` | "Moje ogłoszenia": `view`, `marketplace`, `title` |
| `GET` | `/api/marketplaces` | Length limits of the forms |
| `GET` | `/api/export/items`, `/api/export/items/{id}?target=olx` | For the extension: items to list; values for one form |

Photos are re-encoded on upload, so EXIF data, including the GPS position, never reaches the disk.

## License

[MIT](LICENSE)
