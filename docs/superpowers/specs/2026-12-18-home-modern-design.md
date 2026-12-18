# Home page: modern look, second round (2026-12-18)

Follows the venue page (`2026-12-18-venue-page-visual-design.md`), which the user approved; same rules, same
references (Linear, Cal.com, Resy, Vercel).

## What looked old

Every court card is a bordered box whose lower half often holds one sentence ("No bookings reported for the rest of
today yet"); the hour chips scroll sideways inside the card; "Court sheet →" repeats what clicking the card does;
"How it works" is four boxes laid out 3 + 1; the QR code sits in another box.

## Design

- **Hero**: unchanged picture and search; shorter lead ("Today's paper sheets for NYC permit courts, live from
  players' photos."); "Use my location" becomes a quiet text button.
- **Section head** "Courts today" with the legend (Booked / Available / No report yet) on the same line.
- **Court cards** (Night Court): no border or panel; the photo has rounded corners and brightens on hover; name, then
  one line of facts (address · courts · hours · distance) and a small Directions link, on the page itself.
- **Today strip** in each card replaces the hour chips and the filler sentence: one thin bar per opening hour, filled
  from the bottom by the share of courts booked (green) and seen free (lime); hours that are over fade, the current
  hour has an accent outline; each bar links to that hour on the court sheet. Under it one short line: "3 bookings
  reported today" or "No bookings reported yet today", with the opening and closing hour at the ends.
- **How it works**: four numbered columns in one row (two on a tablet, one on a phone), no boxes; the number is
  large muted text instead of a lime disc.
- **Open on your phone**: no box; a hairline above it.
- Lime stays for the Search button and the "now" mark.

## Non-goals

No change to search, sorting by distance, the welcome animation or the API. The other four designs keep their own
card layouts; the strip and the steps change for all of them.
