#!/usr/bin/env bash
# Succeeds only when a package in ghcr.io is certainly private. Usage: require-private-package.sh <owner/name>
#
# The image contains Claude Code, which may not be redistributed, and a public package can never be made private again.
# So a harmless image is pushed first, and the check is made on that one. Needs a docker login with write access.
set -euo pipefail

package=$1
probe=ghcr.io/$package:visibility-check
docker pull -q busybox:stable >/dev/null
docker tag busybox:stable "$probe"
docker push -q "$probe" >/dev/null
# Proves that the registry works and the image is there, so that a refusal below really means "private".
docker manifest inspect "$probe" >/dev/null

token=$(curl -sS "https://ghcr.io/token?service=ghcr.io&scope=repository:$package:pull" | jq -r '.token // "none"')
status=$(curl -sS -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $token" \
  -H 'Accept: application/vnd.oci.image.index.v1+json, application/vnd.docker.distribution.manifest.list.v2+json, application/vnd.oci.image.manifest.v1+json, application/vnd.docker.distribution.manifest.v2+json' \
  "https://ghcr.io/v2/$package/manifests/visibility-check")
echo "Anonymous access to $package: HTTP $status"
case $status in
  401 | 403) echo "Private." ;;
  200) echo "PUBLIC. Delete the package on GitHub and create it as a private one before publishing." && exit 1 ;;
  *) echo "Cannot tell whether it is private." && exit 1 ;;
esac
