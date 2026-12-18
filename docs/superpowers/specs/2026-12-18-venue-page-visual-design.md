# Venue page: modern look (2026-12-18)

## Why

The user felt the site looks "hand-written ten years ago". On the venue page the causes were: every part sits in the
same bordered box, three helper sentences above the grid, a grid of ninety identical grey cells with a dot each, and the
lime accent used for buttons, links, chips and notes alike. The venue page is the page the instructor opens most, so it
goes first. References looked at together: Linear (no borders, few type sizes), Cal.com (clear booked/free slots),
Resy (one brand colour, used sparingly), Vercel (one message per screen).

## Goals

- Fewer boxes: the description, the sheet and "Usually busy" sit on the page, separated by space and one hairline.
- One sentence of description under the photo; the rules ("Available" vs unknown, kiosk, keyboard) fold into
  **How this sheet works**, next to the legend.
- The grid reads at a glance: empty slots are quiet, booked slots solid, past hours faded, the current hour marked
  with an accent line.
- Lime only for the main action (Report a booking here / Print the paper sheet) and the "now" mark.

## Non-goals

- No new framework, font file or build step; only `app.css`, `venue.html` and `grid.js`.
- Home, admin and account pages keep their current look for now.
- No change to what the page does, to its button names, or to the API.

## Approaches

1. **Restyle in place (chosen).** Keep the page's parts and ids, change the CSS and a little markup. Cheap, keeps all
   behaviour and the user guide accurate.
2. Rebuild the sheet as a timeline (courts as rows, hours across). Closer to Cal.com, but on phones 15 hours across
   would scroll sideways a lot, and the paper sheet has hours down the side, so players would have to translate.
3. Pull in a UI kit (Tailwind etc.). Needs a build step and touches every page; too big for "try one page".

## Design

- Hero photo 320 px tall, darker gradient; facts as one line of text with dots, not pills; Directions as a small
  outlined button; the main action button sits in the hero.
- Description: plain paragraph, max 65 characters a line, no panel.
- Sheet heading: "Court sheet" + today's date + live dot. The empty-day note becomes one short muted line.
- Grid (shared with the kiosk): header and time column without boxes, small muted labels; unknown cells transparent
  with a faint outline, no dot; past rows at reduced opacity; the current hour's time label filled with the accent.
- Legend and the old explanations go into a `<details>` **How this sheet works** under the grid.
- "Usually busy": no panel, a hairline above it.
- Works with all five designs and light mode, because it only uses the existing tokens.
