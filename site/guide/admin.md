# Admin guide

Administrators work on a computer. Sign in as `ADMIN1` and press **Admin** in the top bar; its number is how many items wait for a decision. The left side has six tabs: **To do**, **Bookings**, **Accounts**, **Venues**, **Change log** and **Test clock**.

## To do

**Needs your attention** at the top counts each kind of item and links to it. Each item shows the court, the hour, who sent it and the photo; press the photo to see it full size. Every action first opens a window that names the player and the result, with **Cancel** selected.

![To do with Needs your attention](/screenshots/a01-todo.jpg)

| Section | What it means | What to do |
| --- | --- | --- |
| Sheet checks | A player says the paper and the app disagree | Compare the photo with **The app shows**. Press **It is signed: mark booked**, **Nothing to fix** or **Warn** |
| Reports waiting for review | The site could not check the photo by itself | Look at the photo, then **Approve** or **Reject** |
| Disputed reports | Two reports claim one hour, or a player already has a session that day | Read the problem line. **Approve instead** or **Reject**; a rejection shows its reason to the player |
| Warnings and appeals to decide | Missed check-ins and appeals | **Confirm warning** or **Dismiss**; for an appeal, **Uphold** or **Overturn** |

![A sheet check: the app shows the hour free, the photo shows it signed](/screenshots/a02-sheet-check.jpg)

![A disputed report: a listed player already has a session that day](/screenshots/a04-dispute.jpg)

![Reject window: the reason is shown to the player](/screenshots/a05-reject.jpg)

**It is signed: mark booked** asks you to copy the play type and the players' names and permit numbers from the photo. Leave a line empty when you cannot read it.

![Mark booked window: copy the players from the photo](/screenshots/a03-mark-booked.jpg)

**Warn** and **Confirm warning** let you choose who gets the warning: the people involved are listed first, or type a name, email or permit number. For a mismatch you can also move the booking to the line you see on the photo; a taken hour is refused and nothing changes. **Warn a player** warns anyone without a report. **Recently handled warnings** at the bottom keeps the last five decisions.

![Confirm warning window: search and choose who gets the warning](/screenshots/a06-confirm-warning.jpg)

## Bookings

Choose the courts and the date once in **Booking workspace**. Every part of the tab uses that choice.

![Bookings: workspace, publish and print, confirmed sessions](/screenshots/a07-bookings.jpg)

- **Publish** opens reporting for that place and day. The demo publishes today's sheets by itself.
- **Print the paper sheet** opens the sheet to print or save as PDF. Its QR code is valid for that place and day only; only administrators can open it.
- **Confirmed sessions** lists the day's bookings. **Revoke session** removes one; **Revoke and warn** also warns the reporter.
- **Transcribe the whole sheet** enters a line from the paper: choose the court, the start and the row (booked singles or doubles, blank, or clear an earlier blank), then **Record row**. Use it for players who do not use the app.

![Transcribe the whole sheet: one row at a time](/screenshots/a08-transcribe.jpg)

![The paper sheet, ready to print](/screenshots/a09-paper-sheet.jpg)

## Accounts

Search by name, email or permit number, or filter by status. Press a name to open the account:

- **Profile**: the name on the paper sheet, the permit number and the email.
- **Password**: email a one-time link (valid 24 hours), or set a password to give the player in person.
- **Access**: **Disable account** stops sign-in until it is enabled again; **Delete account** cannot be undone and keeps past records without the person's details.

**Add account** adds a player.

![Accounts list searched for the test players](/screenshots/a10-accounts.jpg)

![An account open on its Profile tab](/screenshots/a11-account-edit.jpg)

## Venues

Each place shows its number of courts, opening hours and the distance players must be within. **Edit** changes these, the address and the cover picture; a new court count or opening time applies to sheets published afterwards. **Hide from players** takes a place off the list and keeps its history.

**Add a court** adds a place from its full mailing address, so you can test at your own office. The site looks the address up on OpenStreetMap, adds 6 courts open 07:00–22:00 with a 150 m area, and publishes today's sheet.

![Venues](/screenshots/a12-venues.jpg)

## Change log

Every decision and change, newest first, with the time in New York, who made it and **View details**. Search, or filter by category or date.

![Change log](/screenshots/a13-change-log.jpg)

## Test clock

The demo's server time can be moved for testing, for example to reach a session's start or end. Choose a date and time (or press **+1 hour** or **+1 day**), then **Review time change** to confirm. The change applies to every player, and moving past a session's end runs the check-in checks. **Back to real time** ends it; it does not undo bookings or warnings.

![Test clock](/screenshots/a14-test-clock.jpg)
