# Shift Alarm

Shift alarm tool for Danny's ATOSS work plans (Personaleinsatzplan).
Shows the clock, the next event with a countdown, today's shift and a weekly roster
(07:00–22:00), and rings 15/10/5 min before and on time for THD start, Pause,
Meeting and THD end. German (default), English, Italian, French. Light/dark mode.

## Files in this folder
- `index.html` – the complete tool, one file. Current version: v18.
  Built-in plan: 1 Nov 2026 – 31 Jan 2027. On GitHub Pages the page also loads plan.json.
- `plan.json` – the same plan as data, read by the phone widget
  (https://raw.githubusercontent.com/aanthanur-blip/ShiftAlarm/main/plan.json).
- `README.md` – this file.

## Where it runs
- claude.ai: the "Shift Alarm" artifact (private, needs claude.ai login).
- GitHub: repository `aanthanur-blip/ShiftAlarm` (public). With Pages switched on:
  https://aanthanur-blip.github.io/ShiftAlarm/
- Opening the file in the Google Drive preview does NOT work (no scripts there).
  Open it in Chrome, or use one of the links above.

## For colleagues: team/
`team/index.html` is the same tool with no built-in plan and no GitHub saving. Each person drops
their own ATOSS PDF into it; the plan stays only in their browser. Link with Pages switched on:
https://aanthanur-blip.github.io/ShiftAlarm/team/

## Save to GitHub from the browser (no Claude needed)
On the GitHub page (https://aanthanur-blip.github.io/ShiftAlarm/), the card "Auf GitHub speichern"
writes the plan of that browser to `plan.json` (it reads the file on GitHub first and adds the
browser's days over it). It needs a GitHub key that stays only in that browser:
1. GitHub → Settings → Developer settings → Personal access tokens → Fine-grained tokens →
   Generate new token (https://github.com/settings/personal-access-tokens/new).
2. Name "Shift Alarm", expiration e.g. 1 year.
3. Repository access: Only select repositories → ShiftAlarm.
4. Permissions → Contents: Read and write. Nothing else.
5. Generate, copy, paste into the page, "Schlüssel speichern".
Lost a device? Delete the key on GitHub. It does not work in the claude.ai link (that blocks GitHub).

## Each new month
1. Export the plan from ATOSS as PDF and put it in the Drive folder "Workplan".
2. Either drop the PDF into the GitHub page and tap "Plan auf GitHub speichern",
   or in a chat with Claude: "New work plan is in Workplan, build it into Shift Alarm."
3. Claude reads the PDF, adds the month to the built-in plan (`const SEED=` in the
   script), raises the version number, updates the claude.ai artifact, and puts a
   new index.html and plan.json to this repository. The phone widget picks up
   plan.json by itself within a few hours.

## Notes for Claude (technical)
- Monthly data lives in `const SEED={ "YYYY-MM-DD": "THD 08:00-10:15, Pause 10:15-10:30, ..." | "frei" }`.
- The PDF reader is built in (`parsePdf`, pdf.js 3.11.174 from cdnjs). ATOSS pages are
  rotated 90°; text is mapped with the page viewport, the row of dates gives the columns,
  each text block goes to the nearest date column.
- To read a PDF outside the browser: run the page's own `parsePdf` with
  `pdfjs-dist@3.11.174` (legacy build) in Node.
- Settings are stored in the browser (localStorage keys `shiftalarm.v2`,
  `shiftalarm.lang`, `shiftalarm.theme`), so each web address keeps its own settings.
- Colours: THD navy, Pause green, Meeting violet. Version label is in `renderSeed()`.
