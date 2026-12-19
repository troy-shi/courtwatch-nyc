# Getting started

CourtWatch NYC puts the paper sign-up sheets of NYC permit tennis courts online: players report the line they signed with a photo of the sheet, and administrators keep the app matching the paper.

Open the live site at [77-113-144-116.sslip.io](https://77-113-144-116.sslip.io). It runs a labeled demo profile with synthetic test data and an adjustable test clock.

## How a booking gets into the app

1. An administrator publishes and prints the day's paper sheet. Its QR code is valid for that venue and that day only.
2. Players sign the paper sheet at the courts, as they always have.
3. One player sends a report from the courts: the court, the hour, the players, and a photo of the sheet.
4. The site finds the day's QR code in the photo and confirms the booking within seconds. It then shows as booked on every page.
5. Each player checks in on the site after the start time. A missed check-in becomes a warning for an administrator to decide.

## What the site does not do

The site never reads handwriting. It reads only the QR code. Names, permit numbers, and who gets a warning are always read from the photo and chosen by an administrator.

## Test accounts

Sign in with the permit number (or the email) and the password.

| Role | Permit number | Email | Password |
| --- | --- | --- | --- |
| Administrator | `ADMIN1` | `zs3699@nyu.edu` | `1` |
| Players | `TEST1` to `TEST50` | `test1@player.com` to `test50@player.com`; TEST1 is `h2414890352@gmail.com` | `1` |

These are demo accounts. The `@player.com` addresses are made up, so their email is written to the server log, not sent; the administrator and TEST1 use real inboxes.

## Try the emails with your own inbox

To receive the codes and links yourself, add a player with your own email:

1. Sign in as `ADMIN1` and open **Admin → Accounts → Add account**.
2. Enter a name, a permit number of your choice (for example `TEACHER1`) and your email. Under **Password**, keep **Email a link to set it**, then press **Add account**.
3. Open the link in the email within 24 hours and set a password.
4. To try **Forgot your password?**, sign out, press it on the sign-in page, and enter that permit number or email: a new link arrives. Changing the email under **My account → Settings** sends a 6-digit code the same way.

The sign-in page does not say whether an account exists, and one account gets at most one reset email a minute.

## Testing away from the courts

The demo profile adds two shortcuts, labeled as demo-only on the page:

- **Use the venue location (demo only)** sends the report as if from the courts when the browser has no location.
- **Use a synthetic test photo instead** makes a photo of today's sheet with its QR code, so no printed sheet is needed.

## Run it on your own computer

The [README](https://github.com/troy-shi/courtwatch-nyc#run-the-demo-no-database-install-needed) explains how to start the demo with one command; it then runs at `http://localhost:8080` with the same test accounts.
