# Report page: pick the court and hour on the sheet (2026-12-18)

## Why

On the report page the court and the hour were two dropdowns, with taken and past hours greyed out inside the list.
The user found it hard to see what is free. Players already know the grid from the venue page, so they should pick on
the same grid.

## Approaches

- **A (chosen)**: the report page shows today's sheet for the chosen courts; selecting a slot picks court and hour.
- B: keep the dropdowns and add the grid above them; two ways to do one thing.
- C: only drop the venue page's "Report it" window; the report page itself stays hard to use.

## Design

- **Courts**: one button per venue in a row instead of a dropdown; the chosen one is filled.
- **Court and hour**: the shared court grid (`js/grid.js`), opening at the current hour, live like the venue page.
  Selecting a slot outlines it in the accent and writes "Court 5 · 18:00–19:00" under the grid.
  - My booking: hours that are over and booked slots cannot be chosen (they stay focusable for the keyboard but do
    nothing). Doubles for 2 hours outlines both hours; a start whose second hour is booked or after closing is refused
    with a short reason.
  - The sheet doesn't match the app: booked slots can be chosen too (that is the point); ended ones cannot.
  - If a live update or a change of play type makes the chosen slot impossible, the choice is cleared with the reason.
  - Nothing is chosen in advance unless the address says so (`?v=…&court=…&time=…` from the venue page).
- **Phone**: the picker grid drops its minimum width, so six courts fit on a 375 px screen.
- **Venue page**: selecting an empty slot as a player goes straight to the report page with that slot chosen (no
  "Report it" window). Booked slots still open who plays; administrators still get the note about Admin → Bookings.
- `CourtGrid.mount` takes `venue` as a function, like `date`, so the report page can switch venues and call the
  returned refresh.

## Non-goals

No change to the server, the photo step, players, or what is sent.
