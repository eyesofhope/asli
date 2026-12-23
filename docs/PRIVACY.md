# Asli privacy note (draft)

**Status: draft, 24 Dec 2026.** This describes what the code actually does today. Before publishing the app, the owner should fill in the contact and host details marked `TODO`, have it reviewed, and host it at a public URL (Google Play requires one).

Asli is a food-label scanner. It has no account, no sign-in, no ads, and no analytics or crash-reporting SDKs.

## On your phone

- **Scan history** — the products you open are kept in the app's private database on the phone so you can revisit and compare them. "Clear scan history" removes them from the list.
- **Your health profile** (the concerns you tick, e.g. diabetes, milk allergy) — kept on the phone only, in app-private settings. It is used on the phone to show alerts next to a product and never changes a product's score, and it is never sent to a server.
- **Labels you save or edit** — kept in the app's private database on the phone.
- **Backup is disabled** (`android:allowBackup="false"`), so this local data is not copied to Google's cloud backup. Uninstalling the app deletes it.

## Camera and photos

Barcode scanning and label text recognition run **on the phone** using the bundled Google ML Kit libraries. Pictures you take or choose are read there; Asli does not upload them.

## Product lookups

When you scan or type a barcode, Asli asks a server for that product's public food data:

- If a configured Asli backend is reachable, the barcode goes to that backend, which looks it up on Open Food Facts. The backend caches the public product record and logs the barcode and source (not your IP address); a short-lived in-memory limiter keeps your IP address for rate limiting only.
- If the backend is not configured or not reachable, the app asks Open Food Facts directly (`world.openfoodfacts.org`).
- Pack photos are loaded from Open Food Facts image servers (`images.openfoodfacts.org`).

Like any internet request, those servers see your IP address and basic request headers. Your health profile, history and identity are not sent. The first version ships with a bundled offline catalogue of popular Indian products, so some scans need no network at all.

## Sharing a label for review (optional)

On the label screen you can send the label you entered to Asli's review queue. That sends the barcode, product name, brand, quantity, ingredient text, drink flag and the nutrition numbers you entered. No account or name is attached, but the server sees your IP address and standard request metadata. A person reviews it; **approved labels are published as product data shown to other users**, and rejected/pending labels stay in the review database until cleaned up. Don't type personal information into the label fields.

`TODO (owner): name the operator/entity, hosting region and retention period for submissions; add a contact email.`

## Data sources and limits

Product data comes from Open Food Facts (open database, ODbL licence) and Asli community labels. Scores are Asli's own and are not medical advice. See `HANDOFF.md` for threshold caveats.
