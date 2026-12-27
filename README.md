# Shift Alarm

Shift alarm tool for Danny's ATOSS work plans (Personaleinsatzplan).
Shows the clock, the next event with a countdown, today's shift and a weekly roster
(07:00–22:00), and rings 15/10/5 min before and on time for THD start, Pause,
Meeting and THD end. German (default), English, Italian, French. Light/dark mode.

## Files in this folder
- `index.html` – the complete tool, one file. Current version: v17.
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

## Each new month
1. Export the plan from ATOSS as PDF and put it in the Drive folder "Workplan".
2. In a chat with Claude: "New work plan is in Workplan, build it into Shift Alarm."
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
