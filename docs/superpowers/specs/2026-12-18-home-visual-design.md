# Home page visual polish (short design, 2026-12-18)

## Intent
The user finds the site plain. First page to polish: the court list (`index.html`, Night Court theme). Reference for
principles: Airbnb's search results (search first, picture cards, quiet secondary details).

## Problems found (desktop 1280 px, phone 375 px)
1. The welcome screen and the list both open with a big photo and "Find a court."; on a phone the courts start below the first screen.
2. Covers: two near-identical night illustrations and one real photo.
3. A bright "Open the court sheet" button on every card plus Search: no single primary action.
4. Pills everywhere (buttons, chips, inputs); "Permit required" repeated on every card.
5. Long grey text in "How it works"; the phone QR code shows on phones.

## Decisions (approved by the user)
- Shorter hero: smaller one-line title, one-sentence lead that also says every court needs a permit, search and
  "Use my location" in one row; "Back to welcome" removed.
- Night Court: cards in a grid (3 across on desktop, 1 on phone); same cover ratio; cover fades into the card.
- Whole card opens the court sheet; a quiet "Court sheet →" replaces the bright button. Search is the only bright button.
- Card details as plain text: "6 courts · 07:00–22:00 (· distance)". "Permit required" leaves the card.
- One sentence per step in "How it works"; the QR panel is hidden on phone-width screens (640 px and narrower).

## Non-goals
- No new illustration for 370 Jay Street (later, separately). No change to data, features, or the welcome screen.
- Layout changes are for Night Court; Clean, Clay, Grass and Editorial keep their own layouts and must still look right.

## Approaches
- Restyle in the existing CSS and markup (picked: no new dependencies, all five themes keep working).
- Adopt Tabler / a CSS framework (rejected: fights the project's own token-based CSS).
