#!/usr/bin/env bash
# Checks a built image the way it runs on the NAS. Usage: scripts/smoke-test.sh <image>
set -euo pipefail

image=$1
# "pwd -W" gives a path that Docker understands in Git Bash on Windows.
root=$(cd "$(dirname "$0")/.." && { pwd -W 2>/dev/null || pwd; })
work=$(cd "$(mktemp -d)" && { pwd -W 2>/dev/null || pwd; })
export MSYS_NO_PATHCONV=1
cp "$root/docker-compose.prod.yml" "$work/compose.yml"
# Without AI: there is no real token, and nothing should be sent anywhere.
cat > "$work/override.yml" <<YAML
services:
  app:
    environment:
      CLUTTER_AI_ENABLED: "false"
YAML
cat > "$work/.env" <<ENV
CLUTTER_IMAGE=$image
LAN_ADDRESS=127.0.0.1
POSTGRES_PASSWORD=smoke-test
CLUTTER_PASSWORD=smoke-test
CLAUDE_CODE_OAUTH_TOKEN=not-a-token
ENV
compose() { docker compose -p clutter-smoke-test --project-directory "$work" -f "$work/compose.yml" -f "$work/override.yml" "$@"; }
finish() {
  status=$?
  [ $status -eq 0 ] || compose logs --tail 60 || true
  # The files belong to the users of the containers, so a container has to delete them.
  compose down -t 5 >/dev/null 2>&1 || true
  docker run --rm -v "$work:/work" --entrypoint sh postgres:18-alpine -c 'rm -rf /work/data' || true
  rm -rf "$work"
  exit $status
}
trap finish EXIT

echo "== Starts and answers"
compose up -d --wait --wait-timeout 240 postgres app backup
url=http://127.0.0.1:8088
test "$(curl -s -o /dev/null -w '%{http_code}' $url/api/items)" = 401
curl -fsS -u clutter:smoke-test $url/ | grep -q '<app-root'
compose exec -T app sh -c 'test "$(id -u)" != 0'

api() { curl -fsS -u clutter:smoke-test -H 'X-Requested-With: smoke-test' "$@"; }

echo "== Stores photos"
item=$(api -F "photos=@$root/frontend/public/icons/icon-512.png;type=image/png" $url/api/items \
  | sed -E 's/^\{"id":"([^"]+)".*/\1/')

echo "== A deleted item comes back from the dump"
compose restart -t 1 backup
for _ in $(seq 30); do
  compose logs backup | grep -c Saved | grep -q 2 && break
  sleep 1
done
compose run --rm -T --entrypoint sh backup -c 'cp /backups/clutterseller-*.dump /backups/restore.dump'
compose exec -T app sh -c 'cp -r /data/photos /tmp/photos'
api -X DELETE "$url/api/items/$item"
test "$(api $url/api/items)" = '[]'
compose exec -T app sh -c 'cp -r /tmp/photos/. /data/photos/'
# Photos copied back in DSM belong to somebody else.
docker run --rm -v "$work/data/photos:/photos" --entrypoint chown postgres:18-alpine -R 1026:100 /photos
# The commands from docs/DEPLOY-SYNOLOGY.md
compose stop app backup
compose up -d --wait postgres
compose exec -T postgres dropdb -U clutterseller --force --if-exists clutterseller
compose exec -T postgres createdb -U clutterseller clutterseller
compose run --rm -T --entrypoint pg_restore backup \
  -h postgres -U clutterseller -d clutterseller --exit-on-error /backups/restore.dump
compose up -d --wait --wait-timeout 240 postgres app backup
photo=$(api "$url/api/items/$item" | sed -E 's/.*"photos":\[\{"id":"([^"]+)".*/\1/')
test "$(api "$url/api/items/$item/photos/$photo" | wc -c)" -gt 1000

echo "== Claude Code runs on a CPU without AVX"
# Emulates an Atom without AVX, the same generation as the Celeron J4025 of the DS220+. The answer comes from a fake
# API; what matters is that the whole program gets through.
docker run --rm --platform linux/amd64 -u root -v "$root/scripts:/scripts:ro" --entrypoint bash "$image" /scripts/claude-without-avx.sh

echo "== OK"
