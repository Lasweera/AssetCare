# Design system

The values in use, from `web/app/globals.css` and `mobile/lib/main.dart`. This is the written reference; no Figma file
exists.

## Colour

| Token | Light | Dark | Use |
|---|---|---|---|
| Navy | `#13294b` | headings `#cfe0ff` | Brand, sidebar, headings |
| Teal | `#0f766e` | links `#5fd3c4` | Actions, current page |
| Background | `#f6f7f9` | `#11161d` | Page |
| Card | `#ffffff` | `#1a212b` | Surfaces |
| Text | `#1f2933` | `#e6eaf0` | Body |
| Muted | `#5f6b7a` | `#a3afbf` | Secondary text |
| Line | `#d9dee5` | `#343f4e` | Borders |
| Red | `#b42318` | `#ff9b90` | Errors, critical |
| Green | `#146c43` | `#6fd6a0` | Success |

Colour never carries a status alone: the status is also written.

## Type

Inter, then the system font, with Noto Sans Sinhala and Noto Sans Tamil as fallbacks. Web base size 15px; headings
1.5rem and 1.05rem. "Large text" raises sizes by about a quarter on the web and a fifth on the phone, on top of the
device setting. The phone uses the Material 3 type scale.

## Shape and space

Cards have a 10px radius and 1rem padding; controls a 6px radius and at least 2.2rem height. Gaps step in .25rem.

## Components

Web (`web/lib/ui.tsx`): Card, Form, Table, Action, Failed. Phone (`mobile/lib/features`): ResourceScreen, askFields.
Every list has a loading, empty and error state. Destructive actions ask first.

## Access

Visible focus ring (`#f59e0b`), labelled controls, reduced motion honoured from the device and from the account, and
light, dark or device theme.
