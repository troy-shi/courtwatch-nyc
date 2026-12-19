# Quick test: one booking from start to finish

This run takes about ten minutes and needs no printed sheet. Use two browser windows, one of them private, so a player and the administrator can be signed in at once.

::: tip Before you start
Bookings are for today in New York, and the last hour starts at 21:00. Later in the evening, first set a morning time in **Admin → Test clock**.
:::

1. **Book.** Sign in as `TEST1`. Open **Report**, choose 370 Jay Street, and press a free court at a later hour. Choose singles; player 2 is `test2`, permit `TEST2`. Press **Use a synthetic test photo instead**, **Send report**, **Yes, send it**, then **Use the venue location (demo only)**. Within a few seconds **My reports** shows it confirmed.
2. **See it appear.** On **Courts**, open 370 Jay Street: that hour is green on the court sheet. Pages left open update by themselves.
3. **Report a mismatch.** Sign in as `TEST3`, open **Report** and choose **The sheet doesn't match the app**. Pick the same court and hour, use the synthetic photo, and send it.
4. **Decide it.** In the private window, sign in as `ADMIN1` and open **Admin → To do**. Under **Sheet checks**, press **Warn**, choose test1, choose **Mismatch**, move the booking to Court 1, and send.
5. **See the result.** As `TEST1`, open **Check in**: a window says to go to Court 1. **Warnings** shows the new warning; type a reason and press **Send appeal** to try an appeal.
6. **Try a check-in.** As `ADMIN1`, open **Test clock** and move the time to the session's start. As `TEST1`, press **Check in here** on **Check in**.
7. **Try a missed check-in (optional).** Book another hour with `TEST4` and `TEST5`, then move the test clock past its end without checking in. **To do** shows the missed check-in under **Warnings and appeals to decide**; confirm or dismiss it. Press **Back to real time** when done.

Every step above appears in **Admin → Change log**.

To test the emailed password link and **Forgot your password?** with your own inbox, see [Try the emails with your own inbox](./start#try-the-emails-with-your-own-inbox).
