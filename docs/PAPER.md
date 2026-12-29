# Scan and PDF (`paper/`, 3.93.0)

Paper into PDF, and PDFs put together, taken apart, signed and made smaller. In Ultimate+ and Ultimate. No ads, no watermark, no account, and nothing leaves the phone until you share it.

![Scanning](screenshots/paper-camera.png) ![Pages](screenshots/paper-pages.png) ![Signing](screenshots/paper-sign.png)

- **Scan.** Hold the phone over a page. It finds the sheet, waits until you hold still, and takes the picture by itself. It is laid flat, and shadows and yellow light are taken out. Every photo is kept as it was taken, so the corners and the look can be changed later.
- **Bring in** photos and PDFs together, from the page or from any app's share menu. A PDF with a password asks for it once.
- **Pick** pages to turn, move, remove, or make a new PDF from.
- **Sign** with a signature you draw once, dragged into place, or draw on the page.
- **Share or save**, in three sizes, with a password (AES-256) if you like.
- **Copy the words** and **Ask Alfie about it**. Text in a PDF is taken as it is. A photo is read by his brain, if it is installed. He can be wrong. Dates he finds can go into the calendar, on your tap.

## How it works

- `PageFinder` finds the sheet without a model: strong straight edges, then the four that have the most edge under them. It needs a sheet that differs from what it lies on. White paper on a white table often isn't found: then drag the corners.
- `PageCleaner` divides every patch of the page by the colour of bare paper there.
- `Pdfs` uses PDFBox for Android (Apache-2.0). Pages from a PDF go into the new one unchanged, so text stays text. "Small" shrinks large pictures inside.
- `PaperStore` keeps pages in the app's own folder (`files/paper`). Deleting a scan deletes them.

## What it doesn't do

- No searchable text in scans: they are pictures.
- A signature here is a drawing, not a certified digital signature.
- Forms in a PDF can be drawn on, not filled in as fields. Links between pages and bookmarks are lost when pages are merged.

Tested with made-up pages on made-up desks. The camera, real paper and large PDFs were not tried on a phone.
