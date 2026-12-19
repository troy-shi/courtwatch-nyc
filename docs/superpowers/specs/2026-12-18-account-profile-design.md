# My account as a profile page (short design, 2026-12-18)

## Intent
Clicking your name in the top bar should feel like a social profile (Instagram style): first a clean page that shows what
others see, then separate places to change it. Today the page is one long stack of forms.

## Goals
- **Profile** (`account.html`): picture, display name, bio; buttons **Edit profile** and **Settings**.
- **Edit profile** (`account.html#edit`): change what others see: picture, display name, bio. Choosing a picture previews it;
  **Save** stores everything and returns to the profile; **Cancel** returns without saving. Remove picture stays.
- **Settings** (`account.html#settings`): private things: "Signed in as" permit · email, change email (code), change password,
  **Sign out**.

## Non-goals
- No counts (games played, warnings) on the profile.
- The name on the paper sheet is no longer editable by players; administrators already set it in Admin → Accounts.

## Approaches
- Three views in one page switched by `#edit` / `#settings` (picked: one script, browser Back works).
- Three separate HTML pages (rejected: the shared script would be copied three times).
- Keep the forms under the profile (rejected by the user: Settings page chosen).

## Decisions
- `POST /api/account/name` and the code only it uses are removed (no player-facing caller left).
- Same pages for administrators and players.
- New strings get Chinese translations in `js/app.js`; `docs/USER_GUIDE.md` and `docs/USER_GUIDE.zh.md` are updated together.
- Not committed or deployed until the user has looked at it.
