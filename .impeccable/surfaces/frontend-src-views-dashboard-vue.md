---
version: 1
slug: "frontend-src-views-dashboard-vue"
primary_target: "frontend/src/views/Dashboard.vue"
related_targets: ["frontend/src"]
---

## Scope

Whole CertVault web frontend (Operate mode): app shell, dashboard, certificate ledgers, users, binding, account, sign-in, every dialog. Full rewrite in a new visual world; adds zh-CN / en i18n and light/dark following the system with a manual override.

## Direction contract

THESIS: A private PKI is a sky of trust: roots anchor, intermediates relay, leaves burn until they expire. The shell refuses the flat admin template (header bar + grey sidebar + bare table) and floats every work area as a separate liquid-glass island over a night-sky ground.

OWN-WORLD: Deep navy night ground (light mode: pale dawn sky) with a faint, static star field and two soft shield-blue light pools. Islands are frosted glass with a 1px specular top edge and a soft offset shadow. Shield blue (#4285f4 ramp) is the only action colour; warn orange for expiring, red only for destructive acts and Superadmin. System sans with CJK fallbacks, tabular numerals for all figures and dates; mono only for UUIDs, serials, keys.

STORY: The visitor sees at once how healthy their trust chain is, what expires soon, and acts (renew, request, export, bind) without leaving the island they are in.

FIRST VIEWPORT: Left nav island (logo, nav with a sliding liquid pill marking the active item); top island with page title, language and theme switches, role-coloured user chip. Dashboard: a single ledger strip of counts; a large Trust Constellation island (roots → CAs → SSL leaves, star brightness = remaining life) beside an Expiring island (90-day runway + list with Renew); below, quick actions and recent sessions. Primary action: "Request certificate" in the quick actions and on the SSL ledger toolbar.

FORM: Assigned grounded candidate 5 of 7 (star map of the trust chain), seed: none (unavailable). Signature move: the trust constellation; signature motion: the liquid nav pill sliding between items, spring-in dialogs. Raise from declined challenger "dark-first developer console": destructive actions are visually isolated by space from their neighbours. Raise from declined "split-flap concourse": state changes restyle a row without breaking the ledger grid.

FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance

## Constraints

- Performance: backdrop-filter only on a handful of large islands and overlays, never per row; background static (no continuous animation behind glass); all motion transform/opacity, disabled under prefers-reduced-motion; glass falls back to opaque under prefers-reduced-transparency.
- Logo files unchanged.
- No backend changes; dashboard aggregates existing list endpoints client-side (first 100 CAs / SSL certs).
