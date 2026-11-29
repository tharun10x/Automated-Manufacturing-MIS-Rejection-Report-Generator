# Design: Sakthi Auto Manufacturing MIS

The locked system. Every Hallmark run reads this first and pages share it. Change it on purpose; the file is the rule.

Brand source: https://www.sakthiauto.com (CSS, computed styles and logo pixels, read 2026-11-29).

## System
- Genre: modern-minimal
- Shape of the first page: app screen (dashboard)
- Theme: custom (vibe: "foundry charcoal, trident orange, plain figures")
- Axes: light paper / grotesque display / warm orange accent · posture: dense, ruled, industrial
- Scope: app. Four screens: Dashboard, Reports, PMS Data Import, Distribution
- Users: production, quality and management officers reading figures and tables

## Tokens
`frontend/src/tokens.css` is the source of truth. The roles:
```css
:root {
  /* surfaces and text */
  --color-paper: oklch(97.0% 0.001 0);          /* #F5F5F4 page */
  --color-paper-2: oklch(100% 0 0);             /* #FFFFFF panels, tables */
  --color-paper-3: oklch(94.1% 0.002 0);        /* #ECEBEA toolbars, row hover */
  --color-ink: oklch(26.9% 0 0);                /* #262626 */
  --color-ink-2: oklch(40.5% 0 0);              /* #494949 company charcoal */
  --color-muted: oklch(48.5% 0 0);              /* #5F5F5F */
  --color-rule: oklch(88.2% 0 0);               /* #D8D8D8 logo grey */
  --color-field: oklch(61.7% 0 0);              /* #858585 input borders */

  /* top bar */
  --color-chrome: oklch(34.8% 0 0);             /* #3A3A3A */
  --color-chrome-ink: oklch(100% 0 0);          /* #FFFFFF */
  --color-chrome-muted: oklch(88.2% 0 0);       /* #D8D8D8 */

  /* brand */
  --color-accent: oklch(75.9% 0.177 60.6);      /* #FF9100 logo orange */
  --color-accent-ink: oklch(26.9% 0 0);         /* #262626 text on orange */
  --color-brand-rule: oklch(72.5% 0.185 48.5);  /* #FF7B21 rule under top bar */
  --color-accent-text: oklch(50.6% 0.126 54.6); /* #9A4D00 links on light */
  --color-accent-soft: oklch(96.5% 0.027 72.8); /* #FFF1E0 selected row */
  --color-focus: oklch(25.2% 0.096 261.1);      /* #041E4F company navy */

  /* state */
  --color-good: oklch(46.7% 0.116 148.1);  --color-good-bg: oklch(95.9% 0.017 153.6);
  --color-warn: oklch(47.1% 0.099 76.3);   --color-warn-bg: oklch(97.2% 0.043 94.1);
  --color-bad: oklch(50.0% 0.182 29.5);    --color-bad-bg: oklch(95.6% 0.019 25.6);

  /* charts */
  --chart-planned: oklch(88.2% 0 0);            /* #D8D8D8 */
  --chart-produced: oklch(40.5% 0 0);           /* #494949, also Pareto bars */
  --chart-line: #D66F00;                        /* rejection % and cumulative % */
  --chart-limit: oklch(50.0% 0.182 29.5);       /* #B42318 dashed limit */

  --font-display: "Barlow", system-ui, sans-serif;
  --font-body: "Karla", system-ui, sans-serif;
  --radius-card: 4px;  --radius-pill: 2px;  --rule-hair: 1px;  --shadow-card: none;
}
```

## Colour rules
- Top bar: chrome fill, 3px brand-rule line below. Active tab: accent text with a 3px accent underline.
- Orange marks the primary action, current selection and brand rule. Nothing else, apart from the chart line.
- Never white text on orange, and never accent (#FF9100) as text on a light surface. Both are about 2.3:1.
- Focus ring: navy on light surfaces, accent on the top bar.
- Warnings are not brand orange: use the warn pair. Alerts use the bad pair and always carry text or a figure.
- ECharts cannot read CSS variables from option objects: resolve the chart tokens with getComputedStyle.

## Type
- Barlow 600 for page and panel titles; Barlow 500 with tabular-nums for KPI figures.
- Karla for body, labels, tables, buttons and navigation. Tabular-nums in number columns.
- Self-host with @fontsource/barlow and @fontsource/karla so the demo works offline.
- The rupee sign falls back to the system font. Keep system-ui in both stacks.

## Controls
- Primary: accent fill, accent-ink text · 3px radius · 36px
- Secondary: 1px field outline, ink text, paper-2 fill · same radius and height

## Layout
- Keep the top bar (four destinations, no sidebar).
- Density first: tables before cards, one container style, no card inside a card.
- Dashboard order: filters, KPI figures, trend and Pareto, product table, machine table.
- The product table with over-limit rows is the screen people act on.

## Brand assets
- Text wordmark only. Use a logo only if the file is supplied at `frontend/public/sakthi-logo.png`.
- Never draw or imitate the trident mark. Replace the current favicon with a plain charcoal and orange square.
- No stock photographs, customer logos or company statistics from the public website.

## Motion
- Character: still; state changes only; under reduced motion everything ends at once.

## Exports
`frontend/src/tokens.css`. PDF and Excel equivalents: header fill #3A3A3A, header text #FFFFFF,
title rule #FF7B21, muted #5F5F5F, stripe #F5F5F4, borders #D8D8D8, alert #B42318 on #FDECEA.
