version: alpha
name: Onyx Chapters
description: "A true-black iOS style with no accent hue: white is the accent. One raised charcoal tone holds content, controls are a family of heavy round discs and rounded-square keys, type is one grotesk set Heavy, and progress is a thin white line cut into the item's parts. Colour arrives only with content — flat saturated 16:9 posters and one card flooded with its item's own hue."
colors:
  page: "#000000"
  sheet: "#17171A"
  key: "#2E2E31"
  lift: "#3D3C41"
  ink: "#FFFFFF"
  ink-2: "#B8B7BC"
  ink-3: "#77767B"
  on-white: "#000000"
  scrim-badge: "rgba(0,0,0,0.72)"
  scrim-control: "rgba(0,0,0,0.30)"
typography:
  hero-figure: { fontFamily: SF Pro, fontSize: 64px, fontWeight: 800, lineHeight: 1.0 }
  page-title: { fontFamily: SF Pro, fontSize: 32px, fontWeight: 800, lineHeight: 1.15 }
  caps-label: { fontFamily: SF Pro, fontSize: 10.5px, fontWeight: 700, letterSpacing: 0.7px }
rounded:
  badge: 5px
  thumb: 10px
  key: 13px
  row: 19px
  tile: 22px
  stage: 24px
  card: 30px
  full: 9999px
spacing:
  surface-inset: 12px
  text-margin: 20px
  rail-height: 4px
  rail-gap: 4px
# Design System: Onyx Chapters (iOS)

All dimensions are iOS points on a 393–440pt-wide phone. This file describes a *style*: the reference app happens to queue long items made of named parts, but every example below is only an example — carry the treatment to whatever the product is.

## 1. Visual Theme & Atmosphere

Onyx Chapters is a black instrument panel. The page is true black (`#000000`) from the status bar to the home indicator, and almost everything on it is either white or a shade of charcoal. There is no accent hue anywhere in the chrome — no blue links, no green success, no orange badge. **White is the accent**: the one big round action button is a white disc with a black glyph, the reached part of a progress line is white, today's bar in a chart is white, a "done" check is a white disc. Everything that is not the point is charcoal.

Content sits on exactly one raised tone, `#17171A` — a barely-lifted sheet used for the thing that is *current* (the row you are on, the pinned "now" bar, a stat tile, a slider's capsule). Controls are a step lighter (`#2E2E31`), and the unreached part of a track or the selected tab a step lighter again (`#3D3C41`). That four-step ladder — black, sheet, key, lift — replaces shadows and borders entirely.

Colour enters only as **content**. Every item (a lesson, a workout, a recipe, an account, a playlist) owns a flat, saturated 16:9 poster: a two-tone ground with one simple geometric motif. Posters appear as thumbnails in rows and as one large "stage" at the top of a focus screen. And on an item's own page, one big card is flooded top-down with that item's hue. A screen therefore reads as: black, white type, charcoal controls, and a few vivid rectangles. Without posters the style looks empty.

Type is one grotesk set heavy: titles and figures 800, row titles 700, tiny labels in bold capitals. Shapes are soft and round: circles, capsules, and continuous-corner rectangles from 10 to 30pt.

The signature is the **notched rail**: a 4pt line cut by 4pt gaps into the item's parts, each segment as long as its share. It is how this style says "3 of 6", "halfway through part 4", or "5 days out of 7" — never a plain continuous progress bar, never a ring.

**Key Characteristics:**
- True black page `#000000`; one raised sheet tone `#17171A`; keys `#2E2E31`; tracks and selected tab `#3D3C41`
- No accent hue in the chrome — white fills mark the primary action, the current value and the done state
- One grotesk (SF Pro) at Heavy 800 / Bold 700; tiny labels are bold capitals with +0.7pt tracking
- A family of round controls: one large white disc flanked by charcoal discs, 46pt rounded-square keys, 38pt small discs
- The notched rail — a thin white line segmented into parts — for every kind of progress and tally
- Colour only from content: flat saturated 16:9 posters, and one hue-flooded card per item page
- Screens are full: 4–6 blocks stacked top to bottom, navigation in a small floating capsule

## 2. Color Palette & Roles

### Chrome (dark, the home mode)
- **Page** (`#000000`): the only background. Never a dark grey, never tinted.
- **Sheet** (`#17171A`): the raised tone — pinned "now" bar, the current row, stat tiles, slider capsule, bottom drawer, tab capsule.
- **Key** (`#2E2E31`): fills of discs, square keys, resting chart bars, count pills, the "current" status disc.
- **Lift** (`#3D3C41`): the unreached part of a rail, the selected tab, grab handles, inactive pager dots, grip glyphs.
- **White** (`#FFFFFF`): the accent. Primary disc and capsule button (with black `#000000` content), reached rail, slider knob, the current bar, done checks, small "next/new" pill.

### Text
- **Ink** (`#FFFFFF`): titles, figures, row titles, glyphs on keys.
- **Ink 2** (`#B8B7BC`): units beside figures, supporting lines, a row that is not yet reached.
- **Ink 3** (`#77767B`): metadata, capital labels, trailing counts and times, inactive tab glyphs.

### Content Hues (posters and the hue card only)
Never used for buttons, text, icons or chart bars. Each item or category gets one pair, a diagonal two-stop ground plus a contrasting motif ink:

| Poster | Ground (top-left → bottom-right) | Motif ink |
|--------|-------------------|-----------|
| Vermilion | `#E8452C` → `#B8220F` | `#FFE9D6`, deep disc `#7C150A` |
| Navy | `#243272` → `#121A44` | `#F7B23B`, quiet shapes `#3B4C96` |
| Teal | `#2F7479` → `#194449` | `#D7F2E8`, quiet shapes `#7FC4BE` |
| Sun | `#F6CF55` → `#EBA736` | `#1D2440` |
| Violet | `#7C5CF2` → `#4428A8` | `#F3EDFF` |
| Bone | `#EFE8DC` → `#D8CDBB` | `#23201C`, one shape `#D8452F` |
| Pink | `#F497AE` → `#E2648A` | `#4A1230` |

**Hue card ramp**: a vertical three-stop fall from the item's hue into near-black, e.g. `#E23A22` (0%) → `#A8200F` (52%) → `#3E1512` (100%); for navy `#2F3F8E` → `#1B2458` → `#12152E`. Controls on it are black at 26–30% opacity; text is white, supporting text white at 62–68%.

### Light Mode (secondary)
Page `#F2F2F4`, sheet `#FFFFFF`, keys `#E6E6EA`, text `#111113` / `#5E5D63` / `#9A999F`; the primary disc turns black. Build dark first.

### Semantic
No red/green. Done = white disc with black check. Current = the sheet tone behind the row. Not yet = a `#17171A` disc with an Ink 3 number.

## 3. Typography Rules

### Font Family
- **Everything**: `SF Pro` (system font). No serif, no rounded, no mono, no condensed.
- **Digits**: tabular figures on every time, count and value.
- **Chinese**: SF Pro has no Chinese glyphs — set Chinese in `PingFang SC`: Semibold wherever this table says 700/800, Medium for 500/600. Chinese small labels are 11pt Semibold with +0.5pt tracking (no capitals exist; do not fake them with Latin).

### Hierarchy

| Role | Size | Weight | Colour | Notes |
|------|------|--------|--------|-------|
| Hero Figure | 64pt | 800 | Ink | Units beside it 24pt 800 Ink 2, on the baseline ("4 h 35 min", "23.5 km") |
| Item Title | 36pt | 800 | White | On the hue card |
| Page Title | 32pt | 800 | Ink | Left-aligned, top of an overview screen |
| Tile Figure | 30pt | 800 | Ink | Unit 14pt 700 Ink 2 |
| Stage Title | 26pt | 800 | Ink | Centred under a stage poster |
| Part Name | 19pt | 800 | Ink | Centred name of the current part/step |
| Section Head | 17pt | 800 | Ink | With a 13pt 600 Ink 3 count at the trailing edge |
| Row Title | 16.5pt | 700 | Ink | 16pt in step rows, 15pt in compact rows and the now bar |
| Button Label | 15.5pt | 800 | Black on white | Capsule button |
| Subtitle | 13pt | 500 | Ink 3 | Under a page title; 12.5pt Ink 2 in the now bar |
| Trailing Value | 13pt | 600 | Ink 3 | Times, "3 of 6"; turns Ink when current or complete |
| Meta | 12pt | 500 | Ink 3 / Ink 2 | "2 days ago", "Step 4 of 6 · 12 min" |
| Chart Label | 11.5pt | 700 | Ink 3 | Current one Ink |
| Caps Label | 10.5pt | 700 | Ink 3 (Ink 2 as a row's second line) | CAPITALS, +0.7pt tracking |

## 4. Component Stylings

- **Primary Disc**: 88pt white circle, black filled glyph 32pt (weight black). Flanked by two 58pt `#2E2E31` discs with white 19pt heavy glyphs, 34pt gaps, the row centred.
- **Capsule Button**: 46pt tall white capsule, 18pt horizontal padding, optional 14pt black glyph + 7pt gap + label 15.5pt 800 black. Secondary: `#2E2E31` with white label.
- **Square Key**: 46×46pt, 13pt continuous radius, `#2E2E31`, white 17pt semibold glyph.
- **Small Disc**: 38–40pt circle, `#2E2E31`, white 15pt heavy glyph.
- **Dotted Slider**: 46pt-tall `#17171A` capsule. Dots every 7pt; 36pt white knob showing the current value in black (13pt 800, tabular).
- **Notched Rail**: 4pt high cut into segments by 4pt gaps; rest `#3D3C41`, reached white. Mini: 3pt high with 3pt gaps.
- **Poster**: 16:9 flat two-stop diagonal ground + one cropped geometric motif.
- **Thumbnail**: 132×74pt (10pt radius) in media rows; 96×54pt in drawers; 78×44pt (8pt radius) in now bar; 64×36pt (7pt radius) in tally rows.
- **Stage Poster**: screen width minus 16pt, 16:9, 24pt radius.
- **Media Row**: 10pt/9pt padding, 8pt inset, no dividers. Only the current row sits on `#17171A` (19pt radius).
- **Step Row**: 50pt tall, 12pt padding, 12pt inset, no dividers. 28pt status disc. Current row on `#17171A` (16pt radius).
- **Stat Tile**: `#17171A`, 22pt radius, 116pt tall, 14pt padding.
- **Now Bar**: `#17171A`, 20pt radius, 12pt inset, 12pt/10pt padding, mini rail at bottom.
- **Tab Capsule**: floating `#17171A` capsule, 6pt padding, 1pt white-8% border, `#3D3C41` selected slot, over a 144pt bottom fade to black.

## 5. Depth & Elevation

No shadows, glows, blurs or glass. No borders or dividers — the tab capsule's 1pt white-8% edge is the single exception. The only gradients are inside posters, the hue card, and the fade behind the tab capsule.

## 6. Do's and Don'ts

- Paint the page `#000000` and lift only current things onto `#17171A`.
- Make white the accent: at most one large white disc or capsule per screen.
- Show progress as a notched rail — never a ring or continuous bar.
- Give every item a flat 16:9 poster and let posters and one hue card carry all colour.
- Don't add an accent hue to the chrome.
- Don't put every row or block on a card; don't nest a sheet inside a sheet.
