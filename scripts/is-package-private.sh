#!/usr/bin/env bash
# Succeeds only when a package in ghcr.io exists and is certainly private. Usage: is-package-private.sh <owner/name>
#
# The image contains Claude Code, which may not be redistributed, and a public package can never be made private again.
# A package created by a workflow of a public repository is public, so this never creates one: the owner does it once,
# as described in docs/DEPLOY-SYNOLOGY.md. Needs a docker login.
set -euo pipefail

package=$1
tag=visibility-check
if ! docker manifest inspect "ghcr.io/$package:$tag" >/dev/null 2>&1; then
  echo "$package:$tag does not exist or this repository has no access to it."
  exit 1
fi
token=$(curl -sS "https://ghcr.io/token?service=ghcr.io&scope=repository:$package:pull" | sed -nE 's|.*"token":"([^"]+)".*|\1|p')
status=$(curl -sS -w '\n%{http_code}' -H "Authorization: Bearer ${token:-none}" \
  -H 'Accept: application/vnd.oci.image.index.v1+json, application/vnd.docker.distribution.manifest.list.v2+json, application/vnd.oci.image.manifest.v1+json, application/vnd.docker.distribution.manifest.v2+json' \
  "https://ghcr.io/v2/$package/manifests/$tag" | tail -1)
echo "Anonymous access to $package: HTTP $status"
# The login above has seen the image, so a refusal means that it is private. The registry may also hide it with a 404.
case $status in 401 | 403 | 404) exit 0 ;; *) exit 1 ;; esac
