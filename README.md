# clutter-seller

A private, single-user app for quickly listing used items for sale.

1. Take photos of an item with your phone in the web app.
2. AI (Claude Code in headless mode, on your own subscription) drafts the title, description, condition, category hints
   and package size.
3. AI searches the web for similar offers; the app computes price statistics and suggests a price.
4. Review and approve the draft on a PC, choosing the target services (OLX, Vinted).
5. One click makes Claude fill in the "add listing" form of OLX or Vinted in your Chrome and publish it.
6. "Moje ogłoszenia" shows what is listed, what has been sold and what still has to be closed on the other service.

> **Status:** filling in the form has been used on the real OLX and Vinted. See [docs/PLAN.md](docs/PLAN.md) for the
> roadmap.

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

## Everyday use

- **Phone:** **+ Nowy**, take photos, add a note about things a photo does not show (size, defects), send. The first
  photo is the main one. In the home network the app is at `http://<address of the PC>:8080` (`ipconfig` shows the
  address).
- **Many items at once:** leave the services under **Od razu wystaw** checked when sending. AI prepares the text and the
  price, and Claude publishes the items one after another in Chrome on the PC, **without asking**. **Formularze** shows
  the links and what to look at; correct a listing by editing it on the service, then click **Sprawdzone**. An item without a price or with a too short text waits there for your decision.
  **Zatrzymaj kolejkę** stops everything. Meanwhile Windows does not fall asleep, but a closed lid still puts it to sleep.
- **One item with a review first:** uncheck the services when sending.
- **PC:** open the item, correct the description and the price, choose the services, **Zatwierdź do wystawienia**.
- **Listing:** click **Wystaw na OLX** or **Wystaw na Vinted** in the item. A new tab opens in Chrome,
  the form fills in and is published, which takes a few minutes; do not touch that tab. **Zatrzymaj** stops it.
- **When Claude could not read the link or did not publish** (e.g. a required field is unclear or there is a fee):
  finish in the tab in Chrome, paste the link and click **Oznacz jako wystawione**.
- **Before "Wypełnij jeszcze raz":** check on the service that the listing is not there yet, or you get it twice.
- **Not on this service after all:** click **Nie wystawiam na Vinted** (or OLX) in the item or in **Formularze**. The item
  then waits only for the other service. **Jednak wystaw na…** in the item brings it back.
- **After a sale:** open the item, choose where it was sold, enter the final price and click **Zapisz sprzedaż** (or use
  **Sprzedane** in "Moje ogłoszenia"). If the item is also listed on the other service, it moves to
  "Do zamknięcia", as a reminder to end that listing.

Claude opens a form only when you asked for it, by a click or when sending the photos, and publishes only that item. It is told
never to pay, promote or change your contact details; that is an instruction, not a technical barrier. It sees the whole
page of the form, including your name and phone number. Sales and ended listings are recorded by hand.

## Updating

| Part | How |
|---|---|
| App on the NAS | [docs/DEPLOY-SYNOLOGY.md](docs/DEPLOY-SYNOLOGY.md#updating) |
| App on a PC | `git pull`, then start it again; the database is upgraded by itself |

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

## Development

- **Backend:** Java 25, Spring Boot 4, Spring Data JPA, Flyway, PostgreSQL
- **Frontend:** Angular 22, served by the backend
- **Tests:** JUnit 5, AssertJ, Testcontainers, Vitest, Playwright

| Path | Contents |
|---|---|
| `pom.xml`, `src/` | Spring Boot backend (modular monolith, packages per feature) |
| `frontend/` | Angular app; end-to-end tests in `frontend/e2e` |
| `compose.yaml` | PostgreSQL for local development |
| `Dockerfile`, `docker-compose.prod.yml`, `scripts/` | Image for the NAS and its test |
| `docs/` | Roadmap, deployment |

For frontend work, keep the backend running and start `npm start` in `frontend/`; <http://localhost:4200> reloads on
changes and passes `/api` to the backend.

### Tests

Docker must be running: integration tests start a throwaway PostgreSQL.

```sh
./mvnw verify                                   # backend and frontend; -Dskip.npm -Dskip.installnodenpm skips the frontend

cd frontend                                     # end-to-end, against the app built above, with a fake AI
npx playwright install chromium
npm run e2e

cd ..                                           # the image, as it runs on the NAS
docker build -t clutter-seller:test . && bash scripts/smoke-test.sh clutter-seller:test
```

### API

Everything requires HTTP Basic credentials. Requests that change something also need an `X-Requested-With` header (any
value), which protects against CSRF. Errors are `application/problem+json` (RFC 9457).

| Method | Path | Description |
|---|---|---|
| `POST` | `/api/items` | Create an item from `multipart/form-data`: `photos` (JPEG/PNG), optional `note`, optional `marketplaces` to list on without a review |
| `GET` | `/api/items`, `/api/items/{id}` | List items; one item with photos, draft and listings |
| `DELETE` | `/api/items/{id}` | Delete an item with its photos |
| `PUT` | `/api/items/{id}/photos/order` | Reorder photos: `{"photoIds": [...]}` |
| `GET` | `/api/items/{id}/photos/{photoId}` | Photo; append `/thumbnail` for the preview |
| `POST` | `/api/items/{id}/generation` | Ask AI for a new draft |
| `GET`, `POST` | `/api/items/{id}/prices` | Price statistics; look prices up again |
| `PUT` | `/api/items/{id}/draft` | Save the draft and the price: `{"version", "draft", "price"}` |
| `POST`, `DELETE` | `/api/items/{id}/approval` | Approve for `{"marketplaces": ["OLX", "VINTED"]}`; take back for editing |
| `DELETE` | `/api/items/{id}/automatic-approval` | Review an item sent with `marketplaces` after all |
| `PUT`, `DELETE` | `/api/items/{id}/listings/{marketplace}` | List on one more marketplace; give up one where it is not published |
| `POST` | `/api/items/{id}/listings/{marketplace}/publication` | Published: `{"url"}` |
| `PUT` | `…/url` | Correct the link: `{"url"}` |
| `GET`, `POST`, `DELETE` | `…/form` | State of filling in the form in Chrome; queue it; stop it |
| `GET` | `/api/forms` | All forms, what is being prepared, what needs a decision |
| `POST`, `DELETE` | `/api/forms/pause` | Stop the queue of forms; resume it |
| `POST`, `DELETE` | `…/sale` | Sold: `{"price"}` (optional); undo |
| `POST` | `…/closure`, `…/resumption` | Closed: `{"reason": "EXPIRED"}` or `"WITHDRAWN"`; listed again: `{"url"}` |
| `GET` | `/api/listings` | "Moje ogłoszenia": `view`, `marketplace`, `title` |
| `GET` | `/api/marketplaces` | Length limits of the forms |

Photos are re-encoded on upload, so EXIF data, including the GPS position, never reaches the disk.

## License

[MIT](LICENSE)
