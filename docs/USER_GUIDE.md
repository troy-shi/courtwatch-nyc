# CourtWatch NYC: user guide

[中文版](USER_GUIDE.zh.md)

Public tennis courts in New York are shared with a **paper sign-up sheet** at the courts. CourtWatch puts that sheet online: players report the line they signed with a photo, and everyone can see which courts are taken before they walk over.

There are two kinds of users:

| | Player | Administrator |
|---|---|---|
| Does | Looks for a court, reports a booking, checks in, reports mistakes | Prints the paper sheet, decides reports, warns players, manages accounts and courts |
| Pages | Courts, Report, Check in, Warnings, My account | Courts, Admin |

Anyone can look at the court sheets without signing in. The footer of every page has a language switch (English / 中文).

## Sign in

Open the live demo at <https://77-113-144-116.sslip.io>, or <http://localhost:8080> after starting it yourself (see the [README](../README.md#run-the-demo-no-database-install-needed)) and choose **Sign in**. Use the permit number or the email.

| Role | Permit number | Password |
|---|---|---|
| Administrator | `ADMIN1` | `1` |
| Players | `TEST1` to `TEST50` | `1` |

There is no sign-up page: an administrator adds each player. To use both roles at once, open the administrator in a second browser or a private window.

## Try it in five minutes

You do not need to be at the courts. In demo mode, two buttons stand in for being there: **Use a synthetic test photo instead** and **Use the venue location (demo only)**.

Bookings are for today, New York time, and the last hour starts at 21:00. If it is later than that, first set a morning time under **Admin → Test clock**.

1. **Book.** As `TEST1`, open **Report**. Press 370 Jay Street and select Court 6 at a later hour. Player 2 is `test2`, permit `TEST2`. Press **Use a synthetic test photo instead**, then **Send report**, confirm, and choose the venue location. After a few seconds the booking is confirmed.
2. **Watch it appear.** Open the 370 Jay Street page in another window before you send: the cell turns green by itself.
3. **Report a mistake.** As `TEST3`, open **Report**, choose **The sheet doesn't match the app**, pick the same court and hour, and send it the same way.
4. **Decide it.** As the administrator, open **Admin → To do**. Press **Warn**, choose test1, choose *Mismatch*, move the booking to Court 1, and send.
5. **See the result.** As `TEST1`, open **Check in**: a window says which court to go to. **Warnings** shows the warning, which can be appealed once.

## For players

### Courts

After a player signs in, **My day** at the top of the home page brings together today's sessions, report statuses, check-in opening times, warnings, and booking changes. It refreshes every 30 seconds.

The list of courts. Under each one, a thin bar per hour shows today at a glance: green is booked, lime is seen free, and the current hour is outlined; select a bar to open that hour on the court sheet. Search by name or address, or press **Use my location** to sort by distance (the location stays in the browser).

![The list of courts](screenshots/guide/player-courts.jpg)

Open a court to see its **Court sheet**: hours down the side, courts across the top. It updates by itself.

![Today's court sheet](screenshots/guide/player-court-sheet.png)

| Cell | Meaning |
|---|---|
| Green, Singles or Doubles | Booked. Select it to see who plays |
| Available | An administrator saw this line empty on the paper |
| Checking photo | Somebody's report is being checked right now |
| Empty | Nobody has reported it. It may still be taken on the paper. Hours that are over are faded; the current hour is highlighted |

### Report

A sticky selection summary keeps the venue, court, time range, and play type visible as you scroll. Changing venue clears the selected slot. Press **Change selection** to return to the venue picker.

Sign the paper sheet first, then report the same line here.

![The report page](screenshots/guide/player-report.png)

1. Keep **My booking** selected. Press the button for your courts, then select the slot you signed on today's sheet; it is outlined and named under the sheet. Booked hours and hours that are over cannot be chosen. Selecting an empty slot on a venue's **Court sheet** opens this page with that slot already chosen.
2. Choose singles (2 players, 1 hour) or doubles (4 to 8 players, 1 or 2 hours) and enter the other players.
3. Add a photo of today's sheet with the whole QR code at the bottom in view.
4. Send it and allow your location. You must be within 150 m of the courts.

The QR code shows that the photo is of today's sheet at these courts, so the booking is confirmed at once. If it is not accepted, the page says why. Each player gets one session a day at each venue.

**My reports**, lower on the page, lists what you sent. Before the start you can press **Cancel booking** and give a reason; that never counts as a warning.

**The paper and the app disagree?** Choose **The sheet doesn't match the app**, pick the court and hour, add a photo of the sheet, and say what is wrong if you like. An administrator decides.

![Reporting a mistake](screenshots/guide/player-sheet-check.png)

### Check in

When your session has started, press **Check in here** at the courts. It is possible until the session ends. If you do not check in, you get a warning that an administrator looks at. Check-in is needed only when the booking was confirmed before the start and every player has an account.

If an administrator found that your booking does not match the paper sheet, a window opens here by itself and tells you where to go.

<img src="screenshots/guide/player-check-in.png" alt="The notice on the check-in page" width="300">

### Warnings

| How you get one | Does it count? |
|---|---|
| You missed a check-in | Only after an administrator confirms it. You can explain first |
| An administrator warned you | At once |

You can appeal each warning that counts **once**. Three warnings that count pause your reporting for seven days.

<img src="screenshots/guide/player-warnings.png" alt="The warnings page" width="300">

### My account

Select your name at the top right to see your profile: your picture, display name, and introduction, as others see them.

- **Edit profile** changes those three. A new picture shows at once; **Save** keeps the changes, **Cancel** drops them.
- **Settings** holds what only you see: **Change email** (a 6-digit code goes to the new address) and **Change password** each open their own page, and **Sign out** is at the bottom. **← Back** returns to the previous page.

Your name as written on the sheet is set by an administrator, under Admin → Accounts.

Forgot your password? Use the link on the sign-in page; a link to set a new one comes by email. This is for players only: an administrator cannot reset a password by email, and changes it under My account → Settings while signed in.

## For administrators

Everything is on the **Admin** page, in six tabs. The number on **Admin** is how many items wait for a decision.

### To do

![The To do tab](screenshots/guide/admin-todo.png)

Sheet checks, reports waiting for review and disputed reports appear only when one waits for you; on a quiet day the tab says **All clear.** and shows only the warnings section.

| Section | What to do |
|---|---|
| Sheet checks | A player says the paper and the app disagree. Compare the photo with "The app shows", then press **Nothing to fix** or **Warn**. If the app shows the hour free but the line is signed, press **It is signed: mark booked** |
| Reports waiting for review | The photo could not be processed. Approve or reject it |
| Disputed reports | Two reports wanted the same hour and only one could have it. Nothing needs to be done; **Reject** clears it |
| Warnings and appeals to decide | Confirm or dismiss missed check-ins, and decide appeals. **Warn a player** warns anyone, without a report |

**Warn** opens its own window:

![The warning window](screenshots/guide/admin-warn.png)

1. Choose the player. The people involved are listed first, or type a name, email, or permit to search.
2. Choose the reason: **Mismatch** (the booking is not what the paper says) or **Wrong report** (what they reported is not true).
3. For a mismatch, you can move the booking to the line you see on the photo. The app does not read handwriting, so leave it as it is when you cannot tell. A taken hour is refused, and then nothing changes and nobody is warned.
4. Add a comment for the player if you like, and send.

### Bookings

Choose the venue and date once in **Booking workspace** at the top. Publishing, printing, the sessions list, and transcription all use this selection. Changing either filter refreshes the sessions list automatically.

![The Bookings tab](screenshots/guide/admin-bookings.png)

| Section | What it is for |
|---|---|
| Publish a day's sheet | Opens reporting for one venue and day. Without it, players cannot report. The demo publishes today's sheets by itself |
| Print the paper sheet | The sheet to put up at the courts, see below |
| Confirmed sessions | All bookings of a day. **Revoke session** removes one; **Revoke and warn the reporter** also warns |
| Transcribe the whole sheet | Enter lines signed by people who do not use the app, or mark a line as blank |

### The paper sheet

Press **Print the paper sheet** on a venue's page or under Bookings. Print it, or choose "Save as PDF" in the print window. The QR code at the bottom is different for every venue and day. Only administrators can open it, so that players cannot print a sheet at home.

![The printable paper sheet](screenshots/guide/admin-print-sheet.png)

### Accounts

The admin workspace uses the same Night Court theme as the rest of the site, with sidebar navigation. Accounts has status filters and Profile / Password / Access tabs; unsaved edits are checked before closing. Venues separates Basic information, Opening rules, and Location. Change log supports search, category, New York date, and pagination. Test clock previews changes, supports +1 hour / +1 day, displays an active-test-time banner, and refreshes the booking date and lists after a change. Restoring real time does not undo bookings or warnings.


![The Accounts tab](screenshots/guide/admin-accounts.png)

Search, or select a name to open the account: edit its details, set a new password, send a link to set one, disable it, or delete it. **Add account** adds a player. Deleting an account that was used keeps its records without the person's details.

### Venues

![The Venues tab](screenshots/guide/admin-venues.png)

**Add a court**: to try the site at a place of your own, such as your office, press **Add a court** and type its full mailing address (street with house number, city, state, 5-digit ZIP code), as you would for a delivery. The court name and a cover picture are optional; without a name, the street address is used. **Find and add court** looks the address up on OpenStreetMap, adds a court with 6 courts, 07:00–22:00 and a 150 m area, and publishes today's sheet. Use **Print the paper sheet** and report from a player account; on the demo site, **Use the venue location (demo only)** lets you report from anywhere. An address the map finds only to the street, or in another ZIP code, is refused.

To change a court, press its **Edit**: the full form opens with its name, address, location, how close players must be, number of courts, opening hours, and cover picture. **Hide from players** takes a venue off the list and keeps its history.

### Change log and Test clock

**Change log** lists every decision and change, newest first. **Test clock** (demo only) changes the server's time, for example to try a check-in or a missed one; **Back to real time** ends it.

## Questions

**Where are the emails?** The demo players' addresses are made up, so their emails are not sent. When you run the demo yourself, every email, with its codes and links, is written to the window where the server runs. The [README](../README.md#accounts) explains how to send real ones.

**Why was my report not accepted?** The photo has no readable QR code, shows another day's or another venue's sheet, or you were not at the courts. The reason is under **My reports**.

**How do I start again with empty data?** Stop the server and delete the folder `.courtwatch-demo`. The next start creates only the 51 accounts.
