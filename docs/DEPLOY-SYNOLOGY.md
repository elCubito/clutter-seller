# Installing the app on a Synology NAS

Written for a DS220+ with DSM 7.2 or newer. The names of menus may differ slightly between versions of DSM.
Nothing here opens the app to the internet: it is reachable only from the home network.

You need about an hour, a PC with [Claude Code](https://code.claude.com/docs/en/setup), and an account on
GitHub.

## 1. Give the NAS a fixed address

In the settings of your router, reserve the current address of the NAS (often called "DHCP reservation" or
"address binding"). Below it is `192.168.1.50`; use yours everywhere.

Do **not** forward any port to the NAS and do not turn on QuickConnect for this app.

## 2. Create the private package for the image

The image contains Claude Code, which may not be passed on, so it must never be public. GitHub makes packages created
by this (public) repository public, therefore you create the package yourself, once. If you do not want to use GitHub for
this at all, skip to [Without a registry](#without-a-registry).

1. Open your profile on GitHub → **Packages**. If there is a `clutter-seller` package, open its settings and delete it.
   It holds only a harmless test image.
2. Under **Settings → Developer settings → Personal access tokens → Tokens (classic)**, create two tokens and copy them:
   one with **`write:packages`** for the PC, valid for a day, and one with only **`read:packages`** for the NAS.
3. On the PC, with Docker running:

   ```sh
   docker login ghcr.io -u your-github-user          # paste the write:packages token as the password
   docker pull busybox:stable
   docker tag busybox:stable ghcr.io/elcubito/clutter-seller:visibility-check
   docker push ghcr.io/elcubito/clutter-seller:visibility-check
   docker logout ghcr.io
   ```

4. Open the new package on GitHub. It must be marked **Private**; if it is not, delete it and use
   [Without a registry](#without-a-registry).
5. In **Package settings → Manage Actions access**, add the repository `clutter-seller` with the role **Write**.
6. In the repository, open **Actions → Image**, choose the newest run on `main` and click **Re-run all jobs**. After
   that, every change on `main` publishes a new image by itself. If the run shows a warning that the image was not
   published, check points 4 and 5.

## 3. Get a token for Claude

On the PC, run `claude setup-token`, approve it in the browser and copy the token. It uses your subscription and is
valid for a long time, so treat it like a password.

## 4. Prepare the folder

1. In **Package Center**, install **Container Manager**.
2. In **File Station**, create the folder `docker/clutter-seller`, and in it `data` with three folders: `photos`,
   `postgres` and `backups`.
3. Copy [`docker-compose.prod.yml`](../docker-compose.prod.yml) into `docker/clutter-seller` and rename it to
   `compose.yaml`.
4. Copy [`.env.nas.example`](../.env.nas.example) there as `.env` and fill it in. Use long random passwords made of
   letters and digits only: other characters may be changed on the way.

`.env` contains secrets: make sure that only your account can open the shared folder `docker`.

## 5. Log in to the image registry and check Claude Code

In **Control Panel → Terminal & SNMP**, turn on SSH for a moment. On the PC, open a terminal:

```sh
ssh your-dsm-user@192.168.1.50
sudo docker login ghcr.io -u your-github-user     # paste the read:packages token as the password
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
- Filling in the forms with one click does not work from the NAS, because Chrome is on another computer. For that, run the
  app on the PC as described in the README.
- From outside: turn off Wi-Fi on the phone and open the address again. It must **not** work.

On the phone, "Add to Home screen" in the browser menu gives the app an icon.

## Updating

Turn SSH on and connect as in step 5; turn it off afterwards.

First save the database, so that you can go back. Wait until the log says `Saved` with the current time:

```sh
cd /volume1/docker/clutter-seller
sudo docker compose restart backup
sudo docker compose logs -t --tail 3 backup
sudo cp data/backups/clutterseller-$(date -u +%u).dump data/before-update.dump
```

Then update:

```sh
sudo docker compose pull
sudo docker compose up -d
```

If `docker-compose.prod.yml` has changed in the repository, copy the new version first.

### Going back to an older version

An older version may not understand a database that a newer one has upgraded. So set
`CLUTTER_IMAGE=ghcr.io/elcubito/clutter-seller:<commit id>` in `.env`, and then load `data/before-update.dump` as
described in [Restoring](#restoring). Changes made since the update are lost.

## Without a registry

The image can also be built on a PC and copied to the NAS as a file (about 350 MB). On the PC, in the folder of the
repository:

```sh
docker build --platform linux/amd64 -t clutter-seller:latest .
docker save -o clutter-seller.tar clutter-seller:latest
```

Copy `clutter-seller.tar` into `docker/clutter-seller` on the NAS, add `CLUTTER_IMAGE=clutter-seller:latest` to `.env`
there, and over SSH run:

```sh
cd /volume1/docker/clutter-seller
sudo docker load -i clutter-seller.tar
sudo docker run --rm --entrypoint claude clutter-seller:latest --version
```

This replaces the login and the pull in step 5, and `docker compose pull` when updating. Go on with step 6.

## Backup

Once a day (and at every start) the database is saved to `data/backups`, one file per day of the week.

In **Hyper Backup**, create a task to a USB disk or another place, with these folders of `docker/clutter-seller`:

- `data/photos`
- `data/backups`
- `.env` and `compose.yaml`

Leave `data/postgres` out: files of a running database are useless as a copy.

## Restoring

This **replaces** the whole database with the dump.

On a new NAS, first go through steps 1-5, with `.env` and `compose.yaml` from the backup, and copy `photos` and
`backups` into `data`.

Turn SSH on and connect as in step 5. Choose a dump (`ls -l data/backups` shows the dates) and copy it aside, because
the file of the current day is overwritten at every start:

```sh
cd /volume1/docker/clutter-seller
sudo cp data/backups/clutterseller-3.dump data/backups/restore.dump
```

Then:

```sh
sudo docker compose stop app backup
sudo docker compose up -d --wait postgres
sudo docker compose exec postgres dropdb -U clutterseller --force --if-exists clutterseller
sudo docker compose exec postgres createdb -U clutterseller clutterseller
sudo docker compose run --rm --entrypoint pg_restore backup \
  -h postgres -U clutterseller -d clutterseller --exit-on-error /backups/restore.dump
sudo docker compose up -d
sudo rm data/backups/restore.dump
```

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
- `backup` is `unhealthy`: there is no dump from the last 26 hours. See `sudo docker compose logs --tail 20 backup`.
- Logs: `sudo docker compose logs --tail 100 app`

## Access from outside (optional)

If you ever need the app away from home, use **Tailscale** instead of forwarding ports: install it from Package Center
and on the phone. Tailscale on DSM passes connections to the NAS itself, so add a second line under `ports` in
`compose.yaml`, exactly like this, and open `http://<Tailscale address of the NAS>:8088`:

```yaml
      - "127.0.0.1:8088:8080"
```

This has not been tried yet. Do not put the Tailscale address there: the app would not start.
