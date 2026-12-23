#!/usr/bin/env bash
# Builds the App Store release: build/tournaments-<version>.tar.gz plus its signature.
#
#   ./release.sh            build + archive (+ code signature when the certificate exists)
#
# Signing material lives outside the repo, in $TNMT_CERT_DIR (default ~/.nextcloud/certificates):
#   tournaments.key  private key (never commit, never share)
#   tournaments.crt  certificate issued by Nextcloud (after the app-certificate-requests PR is merged)
set -euo pipefail
cd "$(dirname "$0")"
APP=tournaments
CERTS=${TNMT_CERT_DIR:-$HOME/.nextcloud/certificates}
KEY=$CERTS/$APP.key
CRT=$CERTS/$APP.crt
VERSION=$(sed -n 's|.*<version>\(.*\)</version>.*|\1|p' appinfo/info.xml)

./build.sh

rm -rf build && mkdir -p build/$APP
cp -r appinfo lib templates img js css COPYING README.md CHANGELOG.md build/$APP/
# Source maps and license sidecars are not needed at runtime.
find build/$APP/js -name '*.map' -delete

if [[ -f $CRT ]]; then
	# Code signature (appinfo/signature.json) so Nextcloud's integrity check passes.
	# occ needs a configured instance, so this runs in the live nextcloud container on a
	# temporary copy; the key is removed again right after.
	C=${NEXTCLOUD_CONTAINER:-nextcloud}
	T=/tmp/tnmt-sign-$$
	docker exec "$C" mkdir -p $T
	docker cp "build/$APP" "$C:$T/$APP"
	docker cp "$KEY" "$C:$T/app.key"
	docker cp "$CRT" "$C:$T/app.crt"
	docker exec "$C" chown -R www-data:www-data $T
	trap 'docker exec "$C" rm -rf $T' EXIT
	docker exec -u www-data "$C" php occ integrity:sign-app --privateKey=$T/app.key --certificate=$T/app.crt --path=$T/$APP
	docker cp "$C:$T/$APP/appinfo/signature.json" "build/$APP/appinfo/signature.json"
else
	echo "note: $CRT not found - skipping code signature (fine for a test build)" >&2
fi

tar -C build -czf build/$APP-$VERSION.tar.gz $APP
echo "built build/$APP-$VERSION.tar.gz"
if [[ -f $KEY ]]; then
	openssl dgst -sha512 -sign "$KEY" build/$APP-$VERSION.tar.gz | openssl base64 -A > build/$APP-$VERSION.tar.gz.sig
	echo "signature: build/$APP-$VERSION.tar.gz.sig (paste into the App Store release form)"
fi
