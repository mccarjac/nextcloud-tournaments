<!-- Keep these links in step with src/supportLinks.js and android/…/ui/SupportScreen.kt. -->
**Support the Project:**

[![Support on Patreon](https://img.shields.io/badge/Support-Patreon-orange.svg)](https://www.patreon.com/cw/MugatuCreations)
[![Buy Me a Coffee](https://img.shields.io/badge/Buy%20Me%20a%20Coffee-mugatucreations-FFDD00.svg?logo=buy-me-a-coffee&logoColor=black)](https://buymeacoffee.com/mugatucreations)
[![PayPal](https://img.shields.io/badge/PayPal-@mccarjac-00457C.svg?logo=paypal)](https://paypal.me/mccarjac)
[![Venmo](https://img.shields.io/badge/Venmo-@mccarjac-3D95CE.svg?logo=venmo)](https://venmo.com/mccarjac)
[![Cash App](https://img.shields.io/badge/Cash%20App-$mccarjac-00C244.svg?logo=cash-app)](https://cash.app/$mccarjac)

# Tournaments for Nextcloud

![Double elimination bracket](screenshots/double-elimination.png)

Run single elimination, double elimination and round-robin tournaments in Nextcloud 35.

- Any number of participants: the field is padded to a power of two and the top seeds get the byes (elimination). In round robin, an odd field gives each participant one bye per leg.
- Single elimination: optional third-place match.
- Double elimination: optional grand-final reset.
- Round robin: one or two legs. Points for a win, draw and loss are configurable. Ties are broken by point difference, then points scored, then head-to-head.
- Participants can be Nextcloud users, groups or Teams, or typed-in guests. Groups and Teams show their members, and guest teams can list members.
- Sharing: the owner can share with users or groups as viewers or editors. Editors can manage participants and enter results; only the owner can delete or share. Optional public read-only link.
- Correcting an earlier result re-routes the bracket. If later results depend on it, the app asks before clearing them.

## Layout

- `lib/Bracket/`: pure-PHP bracket engine (`Generator`, `Engine`, `Standings`), with no Nextcloud dependencies. Tested by `tests/Unit/BracketTest.php`.
  - The engine recomputes everything from the match graph plus the reported scores. Each match slot is filled directly (`a_init`/`b_init`) or fed by another match's winner or loser (`a_feed`/`b_feed`, e.g. `W2-1:win`). A slot with neither is a bye.
- `lib/Service/TournamentService.php`: persistence, result cascades and sharing.
- `lib/Controller/ApiController.php`: OCS API under `/ocs/v2.php/apps/tournaments/api/v1`. The bracket format is sent as `type`, because OCS reserves `format`.
- `src/`: Vue 3 + `@nextcloud/vue` 9 frontend (`main.js` for the app, `public.js` for the shared-link page).
- `android/`: native Android app for this API. See [android/README.md](android/README.md).

## Build and deploy

```sh
./build.sh    # frontend, in a node:22 container
docker run --rm -u $(id -u):$(id -g) -v $PWD:/app -w /app composer:2 sh -c 'composer install -q && vendor/bin/phpunit tests/Unit'
./deploy.sh   # copies into the nextcloud container's custom_apps, reloads Apache (opcache), enables/upgrades
```

Bump `appinfo/info.xml` `<version>` when the schema changes, so `occ upgrade` runs the new migration.

## Releasing to the Nextcloud App Store

The signing key and certificate live outside the repo, in `~/.nextcloud/certificates/tournaments.{key,crt}` (override with `TNMT_CERT_DIR`). Never commit the key. The certificate is published in [app-certificate-requests](https://github.com/nextcloud/app-certificate-requests/tree/master/tournaments).

Once, before the first release, register the app at https://apps.nextcloud.com/developer/apps/new?app_id=tournaments. The form asks for a signature over the app ID:

```sh
echo -n "tournaments" | openssl dgst -sha512 -sign ~/.nextcloud/certificates/tournaments.key | openssl base64
```

For each release:

1. Set the version in `appinfo/info.xml`, `package.json` and `package-lock.json`, and add a matching `## x.y.z – date` section to `CHANGELOG.md`. `deploy.sh` bumps the version on every run, so check it before releasing. Commit to `main`.
2. Run `./release.sh`. It writes `build/tournaments-<version>.tar.gz` and its `.sig`. When the certificate exists, it also adds `appinfo/signature.json` (Nextcloud's code-integrity check) to the archive.
3. Create a GitHub release tagged `v<version>` and attach the `.tar.gz`. GitHub's automatic source archives don't have the layout the store needs.
4. Submit the attached archive's download URL and the contents of the `.sig` file at https://apps.nextcloud.com/developer/apps/releases/new.

Don't rebuild or replace the archive after signing it: the signature only matches that exact file.

## Licence

AGPL-3.0-or-later. See [COPYING](COPYING).
