# Installing the app on a Synology NAS

Written for a DS220+ with DSM 7.2 or newer. The names of menus may differ slightly between versions of DSM.
Nothing here opens the app to the internet: it is reachable only from the home network.

You need about an hour, a PC with [Claude Code](https://code.claude.com/docs/en/setup) and an account on GitHub that
can read the image.

## 1. Give the NAS a fixed address

In the settings of your router, reserve the current address of the NAS (often called "DHCP reservation" or
"address binding"). Below it is `192.168.1.50`; use yours everywhere.

Do **not** forward any port to the NAS and do not turn on QuickConnect for this app.

## 2. Create a token for the image

The image is private, because it contains Claude Code.

1. On GitHub, open **Settings → Developer settings → Personal access tokens → Tokens (classic)**.
2. Generate a token with only the **`read:packages`** permission. Copy it; it is shown once.

## 3. Get a token for Claude

On the PC, run `claude setup-token`, approve it in the browser and copy the token. It uses your subscription and is
valid for a long time, so treat it like a password.

## 4. Prepare the folder

1. In **Package Center**, install **Container Manager**.
2. In **File Station**, create the folder `docker/clutter-seller`, and in it `data` with three folders: `photos`,
   `postgres` and `backups`.
3. Copy [`docker-compose.prod.yml`](../docker-compose.prod.yml) into `docker/clutter-seller` and rename it to
   `compose.yaml`.
4. Copy [`.env.nas.example`](../.env.nas.example) there as `.env` and fill it in. Use long random passwords. For
   `POSTGRES_PASSWORD` use letters and digits only.

`.env` contains secrets: make sure that only your account can open the shared folder `docker`.

## 5. Log in to the image registry and check Claude Code

In **Control Panel → Terminal & SNMP**, turn on SSH for a moment. On the PC, open a terminal:

```sh
ssh your-dsm-user@192.168.1.50
sudo docker login ghcr.io -u your-github-user     # paste the token from step 2 as the password
sudo docker pull ghcr.io/elcubito/clutter-seller:latest
sudo docker run --rm --entrypoint claude ghcr.io/elcubito/clutter-seller:latest --version
```

The last command has to print a version number. It is the one thing that could not be tested in advance: the DS220+
has a processor without AVX and an old Linux kernel. The image is tested on an emulated processor without AVX, but
not on that kernel. If the command crashes or hangs, stop here and see [Claude Code does not start](#claude-code-does-not-start).

## 6. Start the app

Still over SSH:

```sh
cd /volume1/docker/clutter-seller
sudo docker compose up -d
sudo docker compose ps
```

After a minute or two, `app` should be `healthy`. The `permissions` container is supposed to have finished: it only
sets the owner of the folders.

You can now turn SSH off. The project is also visible in **Container Manager → Project** (if it is not, choose
**Create** there and select the folder), where you can see the logs, stop it and start it.

## 7. Check it

- On the PC and on the phone in the home Wi-Fi: open `http://192.168.1.50:8088` and log in.
- Add an item with a real photo and wait for the description.
- In the browser extension, open **Ustawienia** and enter the same address, user and password.
- From outside: turn off Wi-Fi on the phone and open the address again. It must **not** work.

On the phone, "Add to Home screen" in the browser menu gives the app an icon.

## Updating

```sh
cd /volume1/docker/clutter-seller
sudo docker compose pull
sudo docker compose up -d
```

If a release note says that `docker-compose.prod.yml` has changed, copy the new version first. To go back to an older
version, set `CLUTTER_IMAGE=ghcr.io/elcubito/clutter-seller:<commit id>` in `.env`. Going back does not undo changes
of the database, so make a copy of the newest dump before updating.

## Backup

Once a day (and at every start) the database is saved to `data/backups`, one file per day of the week.

In **Hyper Backup**, create a task to a USB disk or another place, with these folders of `docker/clutter-seller`:

- `data/photos`
- `data/backups`
- `.env` and `compose.yaml`

Leave `data/postgres` out: files of a running database are useless as a copy.

## Restoring

1. Install the app as above, with the `.env` and `compose.yaml` from the backup, but do not start it.
2. Copy `photos` and `backups` from the backup into `data`.
3. Start only the database, load the newest dump and start the rest:

```sh
cd /volume1/docker/clutter-seller
ls -l data/backups                                  # find the newest file
sudo docker compose up -d --wait postgres
sudo docker compose run --rm --entrypoint pg_restore backup \
  -h postgres -U clutterseller -d clutterseller --clean --if-exists --exit-on-error /backups/clutterseller-3.dump
sudo docker compose up -d
```

Replace `clutterseller-3.dump` with the newest file. Copy the dump somewhere safe first: a start overwrites the file
of the current day.

## Problems

### Claude Code does not start

- The description never appears and the item says that AI is not available: check `CLAUDE_CODE_OAUTH_TOKEN` in `.env`,
  then run `sudo docker compose up -d` again.
- `Illegal instruction`, a crash or a hang in step 5: Claude Code cannot run on this NAS. The rest of the app works
  without it, but there will be no descriptions or prices. The simplest way out is to run the same
  `docker-compose.prod.yml` on a PC, with the address of the PC as `LAN_ADDRESS`.

### Others

- `Set ... in .env`: a required setting is missing, or the file is not called exactly `.env`.
- `cannot assign requested address`: `LAN_ADDRESS` is not the address of the NAS.
- `password authentication failed`: `POSTGRES_PASSWORD` was changed after the first start. Put the old one back.
- Logs: `sudo docker compose logs --tail 100 app`

## Access from outside (optional)

If you ever need the app away from home, install **Tailscale** from Package Center and on the phone, and add the
Tailscale address of the NAS as a second line under `ports` in `compose.yaml`. Do not forward ports instead.
