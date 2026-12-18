# My account as a profile page — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Turn `account.html` into a profile view with separate Edit profile and Settings views.

**Architecture:** One page, three `<section>` views shown by `location.hash` ('' / `#edit` / `#settings`); a `hashchange`
listener switches them. Server keeps the profile, avatar, email and password endpoints; the player name endpoint goes.

**Tech Stack:** static HTML + `js/app.js` helpers (`CW.api`, `CW.avatar`, translations), Spring Boot, JUnit/MockMvc.

**Spec:** `docs/superpowers/specs/2026-12-18-account-profile-design.md`

## Global Constraints
- Only fictional data; no Claude attribution in commits; run `./mvnw test` before any commit; not committed or deployed until the user looks.
- Every new English string gets a Chinese entry in `js/app.js`; strings no page uses any more are removed.

## Review Focus
- Opening `account.html#edit` or `#settings` directly (bookmark, reload) shows that view.
- Cancel after choosing a picture discards the preview; Save with only a new picture uploads it and keeps name/bio.
- Display name already taken: the error shows on the Edit view, nothing is saved, the view stays open.
- Removing the picture works with no display name set (letter avatar from the account name).
- Phone width (375 px): profile header and two buttons fit without overflow.

---

### Task 1: Remove the player name-change endpoint
**Files:** Modify `account/AccountController.java` (drop `NameRequest`, `changeName`), `account/AccountService.java`
(drop `changeName`), `account/AccountRepository.java` (drop `updateName`), `ModificationTest.java`
(`userChangesNamePasswordAndVerifiedEmail` → `userChangesPasswordAndVerifiedEmail`, drop the `/api/account/name` call).
- [ ] Remove the code and the test call; `./mvnw test` passes.

### Task 2: Three views on `account.html`
**Files:** Modify `static/account.html`, `static/js/app.js` (translations), `static/css/app.css` (profile header).
- [ ] Profile view: large avatar (96 px), display name (or "No display name yet"), bio, buttons **Edit profile** (`#edit`) and **Settings** (`#settings`).
- [ ] Edit view: picture input with instant preview, **Remove picture**, display name, bio, **Save** (uploads a chosen picture, then PUTs profile, then reloads to `account.html`), **Cancel** (back to `account.html`).
- [ ] Settings view: "Signed in as" permit · email, email form, password form, **Sign out**.
- [ ] Drop the name form and its strings; add Chinese for new strings.

### Task 3: User guides
**Files:** `docs/USER_GUIDE.md`, `docs/USER_GUIDE.zh.md` — rewrite the My account paragraph for the three views.

### Task 4: Verify
- [ ] `./mvnw test`; start the demo server; check the three views at desktop and 375 px in the browser pane.
