# Design system

The values in use, from `web/app/globals.css` and `mobile/lib/theme.dart`. This is the written reference; no Figma file
exists.

## Colour

| Token | Light | Dark | Use |
|---|---|---|---|
| Navy | `#13294b` | headings `#dbe8ff` | Brand, sidebar, headings |
| Blue | `#2557d6` | links `#8fb4ff` | Actions, current page |
| Background | `#f4f6f8` | `#0e131a` | Page |
| Card | `#ffffff` | `#171e28` | Surfaces |
| Text | `#1b2432` | `#e6eaf0` | Body |
| Muted | `#5b6676` | `#9eabbd` | Secondary text |
| Line | `#e1e6ec` | `#2a3441` | Borders |
| Red | `#b42318` | `#ff9b90` | Errors, critical |
| Green | `#146c43` | `#6fd6a0` | Success only |

Colour never carries a status alone: the status is also written.

## Type

Inter, then the system font, with Noto Sans Sinhala and Noto Sans Tamil as fallbacks. Web base size 15px; headings
1.65rem and 1.02rem. "Large text" raises sizes by about a quarter on the web and a fifth on the phone, on top of the
device setting. The phone uses the Material 3 type scale.

## Shape and space

Web cards have a 14px radius and controls an 8px radius and at least 2.45rem height. Phone cards have a 16px radius
and buttons and fields 12px. Gaps step in .25rem.

## Brand

The mark is the app icon, a shield with a tick. The web shows it in the sidebar and on sign-in, with simple line
icons drawn in `web/lib/icons.tsx` (no icon package). The phone uses Material icons on a soft blue square.

## Components

Web (`web/lib/ui.tsx`): Card, Form, Table, Action, Failed. Phone (`mobile/lib/features`): ResourceScreen, askFields.
Every list has a loading, empty and error state. Destructive actions ask first.

## Access

Visible focus ring (`#f59e0b`), labelled controls, reduced motion honoured from the device and from the account, and
light, dark or device theme.
