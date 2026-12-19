# Add a test court from a street address (short design, 2026-12-18)

## Intent
The instructor may want to test reporting and check-in at a place of their own (their office). Today an administrator
must type latitude and longitude. They should only type a mailing address, as on a checkout form.

## Form (Admin → Venues, "Add a test court")
Street address *, Apt / Suite, City *, State * (list), ZIP code * (5 digits), Court name (empty: the street address).
Button: **Find and add court**.

## Rules
- The server asks OpenStreetMap (Nominatim, US only) for the address. Only a match with a house number and street,
  in the same ZIP code, counts as a real address. Otherwise: "We couldn't find this exact address…", nothing is added.
- No answer from the map service: 503 with "try again in a minute"; nothing is added.
- On success, in one transaction: the venue (6 courts, 07:00–22:00, 150 m area, link name from the court name), an audit
  entry, and today's published sheet. The page shows the address found, a map link, and links to the court and its sheet.
- Administrators only. Requests name the site ("CourtWatch NYC"), never a person. "© OpenStreetMap contributors" is shown.
- The map call happens before the transaction, so the database is never held open while waiting for the network.

## Non-goals
- No USPS (post office) check; no "use my current location" button. The full venue form stays for editing.

## Approaches
- Server-side lookup with Java's HttpClient and the JSON library already in the project (picked).
- Lookup from the browser (rejected: the site's Content Security Policy allows only its own server).
- Ask the user's device position (rejected by the user: the instructor should type an address).

## Tests
A test double replaces the network call with saved answers: a house-number match adds the court and publishes today's
sheet; a street-only match and a different ZIP are refused; a 4-digit ZIP is refused before any lookup; no answer gives
503; a player cannot use it.
