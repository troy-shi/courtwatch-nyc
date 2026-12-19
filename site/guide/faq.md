# Questions

## Where are the emails?

The demo players' `@player.com` addresses are made up, so their emails are not sent. On the live demo, any account with a real address gets real email: see [Try the emails with your own inbox](./start#try-the-emails-with-your-own-inbox). When you run the demo yourself without a mail server, every email, with its codes and links, is written to the window where the server runs. The [README](https://github.com/troy-shi/courtwatch-nyc#accounts) explains how to send real ones.

## Why was my report not accepted?

The photo has no readable QR code, shows another day's or another venue's sheet, or you were not at the courts. The reason is under **My reports** on the **Report** page.

## Why can't I choose an hour?

Hours that are over, and hours already booked, cannot be chosen for a booking. Bookings are for today in New York; the last hour starts at 21:00. On the demo, an administrator can move the **Test clock** to a morning time.

## Does the site read the names on the sheet?

No. It reads only the QR code, which proves the photo is of today's sheet at those courts. An administrator reads the names and permit numbers from the photo when a decision needs them.

## How do I start again with empty data?

On your own computer: stop the server and delete the folder `.courtwatch-demo`. The next start creates only the 51 test accounts.
