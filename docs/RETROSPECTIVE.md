# CourtWatch NYC retrospective: mistakes made and what worked

Notes on the process and methods of building this project with an AI assistant. They contain no real names, permit numbers, passwords or photos.

## 1. Mistakes, and how to avoid them next time

| # | Mistake | Result | Next time |
|---|---|---|---|
| 1 | **Not testing before handing over.** The user was the first to notice a figure in an animation hidden behind a card. | Several rounds back and forth, lost time and trust. | Before each handover, take a screenshot at the user's real window size and measure in code whether elements overlap. "I tested it" needs a screenshot or a number behind it. |
| 2 | **Time edge cases.** Storing "open until 24:00" as a clock time meant a 23:59 closing time made the hour loop never stop, and a session starting at 23:00 plus one hour became 00:00, so every report was refused. | The last hour of the evening was unusable during a demo, and hard to spot on the spot. | Compute times around midnight, 24:00 and 0:00 with dated times or minutes since midnight, not clock arithmetic. Write tests for 23:00, 24:00 and crossing into the next day. |
| 3 | **Fixing one problem caused another.** Hidden screen-reader text was absolutely positioned, escaped its scroll box, and made the whole page wider on phones. | Phones shrank the page and the text became tiny. | After every round run the same checks: page width equals screen width, no console errors, and a look at a screenshot. |
| 4 | **Browser time in the front end, server time in the back end.** The home page hid past hours by the computer's clock, so moving the demo clock to the evening did not change it. | Two pages disagreed about "now" during a demo. | Take "today" and "now" from the server; the front end never decides them on its own. |
| 5 | **Misreading requests.** "Fill in every time", "add my content" and "make the home page v2" were each misunderstood or delayed. | The user had to explain again and felt brushed off. | When something is unclear, state the reading and show a small step at once; stop to ask only when a wrong guess would waste real work, and ask one question. |
| 6 | **Leftover demo server processes.** Closing a terminal tab left the database process running and holding its lock, so restarts failed. | Time spent tracking it down before each restart. | Check the port and lock file before starting; stop with Ctrl-C rather than closing the tab. |
| 7 | **Preview tool limits.** The built-in browser opening a local HTML file directly did not load the scripts and images next to it, so the page looked broken. | The code was wrongly suspected. | Test local pages through a local HTTP server. |
| 8 | **Image rights.** Most photos found online of tennis players were news agency pictures. | Using them in coursework or a public repository could infringe copyright. | Prefer licensed images such as Wikimedia Commons, and keep the author and license; images of unknown origin stay private and are never committed. |
| 9 | **Five mock-data prototypes at once**, which had to be redone on the real site. | Two separate things; the user never saw the real site. | Design on the real pages with design variables (colors, fonts, corner radius, layout): five versions are just five sets of variables, and every feature is there for free. |
| 10 | **Home page copy that oversells**, such as "book in one tap", when the site actually records bookings made on the paper sheet. | The instructor would find the claim does not match the features. | The home page says only what the site really does, and states its limits plainly. |

## 2. What worked, and is worth keeping

1. **The database guarantees concurrency rules**: only one confirmed booking per slot and one session per person per day are enforced by unique constraints and transactions, not by checking in code and then writing. Dedicated concurrency tests cover them.
2. **One list, handled at once**: issues go into a GitHub issue first, and are fixed together when the list is complete, each with its commit. Work is not interrupted halfway by new requests.
3. **Handoff notes**: short notes on the requirements, decisions and technical details let a new conversation take over in minutes without explaining everything again.
4. **Run every test before each commit and report the result honestly**, on a real PostgreSQL database.
5. **Design variables**: dark and light, several design versions, phone and desktop are all values of one set of CSS variables, so one change applies across the site.
6. **An iteration log**: each round records what changed → how it was checked → what problems were found, and the problems go into the next round. Some problems were found by checking earlier changes.
7. **Written rules for the AI**: no attribution lines, only made-up data, a list of possibly unneeded features after big changes. Once the rules are written down, the AI works the same way every time.

## 3. Is a separate "working with AI" repository worth it?

Yes, if it holds things that can be reused directly rather than a diary:

```
ai-collaboration-notes/
├── README.md            what the repository is and how to use it
├── lessons/             one retrospective per project (like this one)
├── rules/               rules to paste into CLAUDE.md, such as "test before handing over"
├── checklists/          handover checks: phone width, console errors, edge times, dark and light
└── templates/           templates for handoff notes, request lists and talk scripts
```

How it helps later:

- **Reusable rules**: give `rules/` to the AI at the start of the next project and many mistakes are avoided from the beginning.
- **Checklists let the AI test itself**: once the checks are written down, the AI runs them instead of waiting for you to find problems.
- **A portfolio**: it shows on GitHub that you plan, verify and review your work, which says more than code alone.

Keep real names, permit numbers, passwords, emails, real sign-in sheet photos and images of unknown origin out of it.
