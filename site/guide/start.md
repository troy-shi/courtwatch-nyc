# Getting started

Open the live demo at [77-113-144-116.sslip.io](https://77-113-144-116.sslip.io). Players sign the paper sheet at the courts and report it with a photo; the site reads only the sheet's QR code, never the handwriting.

## Test accounts

| Role | Sign in with | Password |
| --- | --- | --- |
| Administrator | `ADMIN1` | `1` |
| Players | `TEST1` to `TEST50` | `1` |

## Testing away from the courts

On the report page, **Use a synthetic test photo instead** replaces the printed sheet, and **Use the venue location (demo only)** replaces being at the courts. Bookings are for today; after 21:00, set a morning time in **Admin → Test clock**.

## Trying the emails

Players with `@player.com` addresses get no real email. To test the password link and **Forgot your password?**, sign in as `ADMIN1`, add a player with your own email under **Admin → Accounts → Add account**, and open the link it sends.

## Run it on your own computer

See the [README](https://github.com/troy-shi/courtwatch-nyc#run-the-demo-no-database-install-needed): one command starts it at `http://localhost:8080` with the same accounts.
