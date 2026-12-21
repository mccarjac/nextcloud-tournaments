#!/usr/bin/env bash
# Copies the built app into the running Nextcloud and enables or upgrades it.
# Build the frontend first: ./build.sh
set -euo pipefail
cd "$(dirname "$0")"
C=${NEXTCLOUD_CONTAINER:-nextcloud}
DEST=/var/www/html/custom_apps/tournaments
# Browsers cache app scripts as immutable, keyed on the app version, so every
# deploy bumps the patch version (appinfo/info.xml + package.json) to bust the cache.
ver=$(sed -n 's|.*<version>\(.*\)</version>.*|\1|p' appinfo/info.xml)
IFS=. read -r maj min pat <<< "$ver"
new="$maj.$min.$((pat + 1))"
sed -i "s|<version>$ver</version>|<version>$new</version>|" appinfo/info.xml
sed -i "0,/\"version\": \"$ver\"/s//\"version\": \"$new\"/" package.json
echo "version $ver -> $new"

dirs=(appinfo lib templates img)
[[ -d js ]] && dirs+=(js)
[[ -d css ]] && dirs+=(css)
docker exec "$C" rm -rf "$DEST.new"
docker exec "$C" mkdir -p "$DEST.new"
tar -c "${dirs[@]}" | docker exec -i "$C" tar -x -C "$DEST.new"
docker exec "$C" sh -c "chown -R www-data:www-data $DEST.new && rm -rf $DEST && mv $DEST.new $DEST"
# PHP opcache only revalidates every 60s; a graceful reload picks up the new code now.
docker exec "$C" apache2ctl -k graceful 2>/dev/null || true
occ() { docker exec -u www-data "$C" php occ "$@"; }
if occ app:list --output=json | grep -q '"tournaments"'; then
  occ upgrade --no-interaction >/dev/null || true
  occ app:enable tournaments
else
  occ app:enable tournaments
fi
