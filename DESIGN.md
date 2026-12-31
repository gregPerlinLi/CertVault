---
name: CertVault
description: Self-hosted private PKI for issuing, renewing, and controlling SSL/TLS certificates.
direction: "Trust Constellation — floating liquid-glass islands over a static night/dawn sky"
themes: [light, dark]
colors:
  # Light ("dawn") values; dark ("night") values in the Colors section
  accent: "#1a62d1"
  accent-dark: "#6b9ff7"
  brand: "#4285f4"
  accent-soft: "rgba(26, 98, 209, 0.10)"
  accent-ink: "#ffffff"
  warn: "#b5410b"
  warn-dark: "#fb9a4f"
  danger: "#c81e1e"
  danger-dark: "#f87171"
  success: "#15803d"
  success-dark: "#4ade80"
  role-admin: "{colors.accent}"
  role-superadmin: "{colors.danger}"
  ink: "#1b2338"
  ink-muted: "#46526f"
  ink-faint: "#5a6787"
  ink-dark: "#f2f5fc"
  ink-muted-dark: "#c3cce0"
  ink-faint-dark: "#9aa6c2"
  sky-base: "#e8edf7"
  sky-base-dark: "#060a17"
  glass-bg: "rgba(255, 255, 255, 0.56)"
  glass-bg-dark: "rgba(20, 28, 50, 0.50)"
  hairline: "rgba(52, 66, 104, 0.12)"
  hairline-dark: "rgba(168, 179, 204, 0.12)"
  well: "rgba(33, 42, 64, 0.045)"
  well-dark: "rgba(0, 0, 0, 0.22)"
typography:
  ui:
    fontFamily: "ui-sans-serif, system-ui, -apple-system, 'Segoe UI', 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Noto Sans CJK SC', sans-serif"
  code:
    fontFamily: "ui-monospace, 'SF Mono', 'JetBrains Mono', 'Cascadia Mono', Menlo, Consolas, monospace"
  page-title:
    fontSize: "1.25rem"
    fontWeight: 600
  island-title:
    fontSize: "1rem"
    fontWeight: 600
  body:
    fontSize: "0.9375rem"
    fontWeight: 400
  body-sm:
    fontSize: "0.875rem"
  caption:
    fontSize: "0.6875rem"
    fontWeight: 650
    textTransform: uppercase
rounded:
  island: "24px"
  island-sm: "18px"
  card: "14px"
  pill: "999px"
motion:
  ease-out: "cubic-bezier(0.22, 1, 0.36, 1)"
  ease-spring: "cubic-bezier(0.22, 1.08, 0.36, 1)"
  dur-fast: "160ms"
  dur: "280ms"
  dur-slow: "520ms"
blur:
  island: "22px"
  dialog: "28px"
  overlay: "20px"
breakpoints:
  sm: "640px"
  md: "768px"
  lg: "1024px"
  xl: "1280px"
---

# Design System: CertVault

## Overview

CertVault manages the trust roots of a private network. The interface leans on one image: a **trust constellation**. Roots are bright stars, intermediates and leaves hang off them, and an expiring certificate is a star going orange. The UI is a set of **floating liquid-glass islands** over a **static sky**: a dawn gradient in light mode, a star field at night in dark mode.

The sky never moves. Motion happens only on content: islands rise in on mount, the nav pill slides, and dialogs spring in. Everything that can be expensive (blur, shadows, transitions) is reserved for a few large surfaces, never for repeated rows.

Pinned by the direction contract `.impeccable/surfaces/frontend-src-views-dashboard-vue.md`.

**Key characteristics**

- Static sky (`.sky`) behind every page, with stars in dark mode only (`--star-opacity`).
- Frosted islands (`.glass`) with a 1px specular top edge, a 0.5px outer edge and a soft drop shadow.
- One action color (accent blue). Orange means *expiring*. Red means *destructive* or *Superadmin*. Green means *healthy* or *this session*.
- Light and dark themes, following the system by default, with a manual cycle (system → light → dark).
- Fully bilingual: Simplified Chinese and English.

## Colors

All colors are CSS custom properties in `frontend/src/main.css`. `:root` holds the light values and `.app-dark` the dark ones. They are exposed to Tailwind through `@theme inline` as `text-ink`, `text-ink-muted`, `text-ink-faint`, `text-accent`, `bg-accent-soft`, `text-warn`, `text-danger`, `text-success`, `*-soft`, `border-hairline` and `bg-well`.

### Primary

| Token | Light | Dark | Use |
|---|---|---|---|
| `--accent` | `#1a62d1` | `#6b9ff7` | The only action color: primary buttons, links, focus, active nav, admin role |
| `--accent-soft` | `rgba(26,98,209,.10)` | `rgba(66,133,244,.16)` | Selected rows, active pill fill, tonal chips |
| `--accent-ink` | `#ffffff` | `#06122b` | Text on accent |

The brand blue `#4285f4` (logo, PrimeVue preset primary 500) is darkened in light mode so it passes AA on glass.

### Critical

`--danger` (`#c81e1e` / `#f87171`) and `--danger-soft`: destructive actions, failed states, expired certificates.

### Role colors

- User: `--ink-muted`
- Admin (`.role-2`): `--role-admin` = accent
- Superadmin (`.role-3`): `--role-superadmin` = danger

Get the class with `useUserStore().getRoleClass()`. Get the localized name with `roleName(r)`.

### Severity palette

| Meaning | Token | Light / Dark |
|---|---|---|
| Healthy / current session | `--success` | `#15803d` / `#4ade80` |
| Expiring (≤ `EXPIRING_DAYS`) | `--warn` | `#b5410b` / `#fb9a4f` |
| Expired / destructive | `--danger` | `#c81e1e` / `#f87171` |
| Muted / revoked / pending | `--ink-faint` | `#5a6787` / `#9aa6c2` |

Each has a `*-soft` background used by `StatusPill`.

### Neutral

| Token | Light | Dark |
|---|---|---|
| `--ink` | `#1b2338` | `#f2f5fc` |
| `--ink-muted` | `#46526f` | `#c3cce0` |
| `--ink-faint` | `#5a6787` | `#9aa6c2` |
| `--sky-base` | `#e8edf7` | `#060a17` |
| `--glass-bg` | `rgba(255,255,255,.56)` | `rgba(20,28,50,.50)` |
| `--glass-bg-strong` | `rgba(250,252,255,.82)` | `rgba(16,22,40,.86)` |
| `--hairline` | `rgba(52,66,104,.12)` | `rgba(168,179,204,.12)` |
| `--well` | `rgba(33,42,64,.045)` | `rgba(0,0,0,.22)` |

Constellation stars use `--star-live`, `--star-warn`, `--star-dead`, `--star-link` and `--star-halo`.

### Named Rules

- **One blue.** Accent is the only color that means "you can act here". Never use it for decoration.
- **Orange is a clock.** Use `--warn` only for time running out, never for generic warnings.
- **Red is final.** Use `--danger` for destructive actions, expired items and the Superadmin role only.
- **Never pure black or white text.** Use the `--ink` scale.

## Typography

- UI: the system sans stack with CJK fallbacks (`--font-ui`). Code, UUIDs, serials and tokens use `--font-code` (`font-code`).
- Numbers in tables and tiles use `.num` (tabular figures).

### Hierarchy

| Role | Size / weight |
|---|---|
| Page title (header island) | 1.25rem / 600 |
| Island title | 1rem / 600 |
| Body | 0.9375rem / 400 |
| Secondary / table | 0.875rem |
| Meta lines (algorithm · uuid) | 0.6875rem code, `--ink-faint` |
| Section caption (`.form-section legend`) | 0.6875rem / 650, uppercase, 0.08em tracking |

### Named Rules

- **Code is data.** Anything a user might copy (UUID, token, IP) is monospaced.
- **No tracking on CJK.** Uppercase and tracked captions only affect Latin text.

## Layout

- The shell (`views/Dashboard.vue`) has a floating sidebar island, a header island and the page area, all separated by gaps so the sky shows between them.
- Pages are stacks of islands (`flex flex-col gap-4`) or grids. Page headers are not repeated: the header island shows the route title, and there are no breadcrumbs.
- Tables sit flush inside an island with `:padded="false"`. Their first and last cells get 1.25rem side padding.

### Responsive

- From `lg` up the sidebar is pinned, or floating: a 4.5rem rail of icons that opens over the page on hover and keyboard focus (`useSidebar()`, toggled in the header, remembered per browser). Its width is animated, the second exception to transform and opacity only.
- Below `lg` the sidebar becomes a glass drawer (`.glass-drawer`).
- Below `sm`, `GlassDialog` becomes a bottom sheet.
- Row operations are always visible on touch (`@media (hover: hover)` gates the dimming).
- Key/value rows in Profile collapse to one column at ≤480px.

## Elevation & Depth

There are three levels:

1. **Sky**: static, painted once, no animation.
2. **Islands** (`.glass`): `--glass-bg`, `backdrop-filter: blur(var(--blur) = 22px) saturate(170%)`, an inset top highlight, a 0.5px edge and a soft shadow. `.glass-flat` is the same tint without blur, for nested surfaces.
3. **Overlays**: dialogs (`blur(28px)`), menus, popovers and toasts (`blur(20px)`), and the dialog mask.

`.well` is a recessed area (`--well` + hairline) used for inputs, token displays and code.

### Named Rules

- **Blur is budgeted.** `backdrop-filter` is only allowed on islands, header/nav, dialogs and overlays. Never on table rows, list items or pills.
- **Static sky.** The background never animates or parallaxes.
- **Reduced transparency.** Under `prefers-reduced-transparency: reduce`, blur is removed and glass falls back to `--glass-bg-strong`.

## Shapes

- Islands: `--island-radius` 24px. Nested and small islands: `--island-radius-sm` 18px.
- Cards inside dialogs (scope cards, role radio cards, wells): 14px.
- Pills, the nav indicator, avatars and icon buttons: fully rounded.

## Motion

| Token | Value |
|---|---|
| `--ease-out` | `cubic-bezier(0.22, 1, 0.36, 1)` |
| `--ease-spring` | `cubic-bezier(0.22, 1.08, 0.36, 1)` (subtle overshoot, dialogs and nav pill only) |
| `--dur-fast` | 160ms (hover, opacity) |
| `--dur` | 280ms (page transitions, pill slide) |
| `--dur-slow` | 520ms (island rise) |

- `.rise` fades an island in and lifts it on mount. Stagger it with `style="--i: n"` (55ms per step).
- Only `transform` and `opacity` are animated, with one exception: `Collapse` (`components/ui/Collapse.vue`, class `.disclosure`; never name a class `.collapse`, Tailwind uses it for `visibility: collapse`) animates the height of a disclosure through a `0fr → 1fr` grid row. Use it for anything that expands or collapses (options under a card, advanced settings, a field that appears for one choice) instead of `v-if`. Keep the spacing inside the collapsing content, so nothing jumps.
- Line drawings and the outline of a selected row (`.perm-outline` in `ApiTokenFormDlg.vue`) animate `stroke-dashoffset` on an SVG shape. Selection and keyboard focus are separate: the focus ring only shows on `:focus-visible`.
- Anything that needs the account password uses `IdentityField` (`components/ui/IdentityField.vue`), placed last in the form: it offers a passkey when the user has one.
- Under `prefers-reduced-motion: reduce`, all animation and transition durations collapse to ~1ms.

### Loading screen

`#splash` in `index.html`, with inline styles so it shows before the scripts: the shield and its badge are drawn as lines, then coloured in, and a light runs along the outline while loading goes on. `main.ts` removes it when the first page is ready; it never holds a page back to finish an animation. `AppMarkDraw.vue` plays the same drawing once in the About dialog; keep both in step.

### Every new feature moves

A new module, dialog or view is not done until its states change smoothly. Check each of these:

| State change | Use |
|---|---|
| Island or page appears | `.rise`, staggered with `--i` |
| Table rows load, page, refresh | `usePageMotion` (also for unpaginated tables) |
| Data is loading | a skeleton or `LoadingPlaceholder` in the space the content will take; `loading` on the button that started it |
| Content expands or collapses | `Collapse` |
| One value or label replaces another | `<Transition mode="out-in">` with a short fade or 4px slide |
| A chevron or toggle changes state | rotate or slide the icon with `--dur` |
| Something new needs attention once (a created token, a result) | a short reveal, at most one highlight pulse |
| Dialogs and bottom sheets | `GlassDialog` already animates; don't add more |

Durations come from the tokens (`--dur-fast` for fades and hovers, `--dur` for movement), easing from `--ease-out`. Stagger lists at 20–30ms per item, capped. Test with reduced motion on.

Shared helpers (`main.css` and components), use them before writing new transitions:

| Helper | For |
|---|---|
| `<Transition name="swap" mode="out-in">` | a value or label replaced by another (key the child by the value) |
| `<Transition name="fade">` | something appearing or disappearing in place (filter buttons, empty states) |
| `<Transition name="pop" mode="out-in">` | a small confirming icon (file chosen, check) |
| `<TransitionGroup name="list">` | rows added to or removed from a list |
| `.reveal`, `.reveal-glow` | a new result shown once; `--i` staggers |
| `Collapse` | content that expands or collapses |
| `SwapButton` | a button whose label changes (counts, modes, Copy → Copied) |
| `ToggleIconButton` | an icon or short text that cycles (theme, language) |
| `OperationButton :loading` | a row action while it runs |
| `Field :error` | a field error that replaces its hint |

Keep stale data visible (dimmed) while refreshing instead of clearing it first, so empty states do not flash. Panels and drawers keep their content until they have finished closing.

## Components

### Buttons

PrimeVue `Button` with the `CertVaultPreset` (`src/theme.ts`, Aura base).

- Primary (accent) is for the main action of an island or dialog. Use one per surface.
- `severity="secondary" variant="outlined"` is for secondary actions.
- `variant="text"` is for tertiary actions and Cancel.
- `severity="danger" variant="text"` is for destructive bulk actions.
- Icon-only buttons must have an `aria-label` and a tooltip.

### Operation Button (signature)

`OperationButton` is a small round icon button for row actions, with a tooltip and `aria-label` taken from `label`. It sits in a right-aligned `.ops` group. Delete is separated by a hairline divider and uses `severity="danger"`.

### Badges / Status

`ui/StatusPill.vue`: `tone` = `accent | success | warn | danger | muted`, `label`, and an optional `dot`. Certificate phase comes from `utils/cert.ts` `certPhase()` (`pending | active | expiring | expired`).

### Messages

`MessageBell` in the header (count, newest messages in a popover) and `views/dashboard/Messages.vue`. Both show a `MessageItem`: a tinted icon, a title that is bold with an accent dot while unread, one line of detail, and the time. Icon, tone, text and destination of each kind come from `composables/message-text.ts`; a new kind needs an entry there and in both languages. Messages only tell: requests are answered on their own page, which the message opens. The server sends values, never sentences. The bell swings once when a message arrives.

### Role name

Shown with `roleName(role)`, colored with `.role-2` / `.role-3`. In tables it appears as a StatusPill (Superadmin danger, Admin accent, User muted). `role` is the one in effect; when a group raises it above `ownRole`, a faint line below says so.

### Inputs / Fields

`ui/Field.vue` wraps a control with a `label` (tied by `for`), an optional `hint` and a `required` marker. Group related fields in `<fieldset class="form-section"><legend>…</legend>`.

### Islands

`ui/Island.vue` takes `title`, `description` (prop or slot), an `#actions` slot, and the `flat` and `padded` props.

### Tables

PrimeVue DataTable (loaded async via `useAsyncDataTable()`), with a transparent background inside `.glass` and `.glass-dialog`. Rows carry a two-line cell (primary value plus a faint mono meta line). Hover is a tint only, with no blur.

### Dialogs & Confirms

- Every dialog uses `ui/GlassDialog.vue`: `v-model:visible`, `title`, `subtitle`, `icon`, `tone`, `width` and `closable`, with a default slot and a `#footer` slot.
- Forms have an `id`, and footer submit buttons use `form="that-id"` with `type="submit"`.
- Cancel goes left as a text button and the primary action goes right. While busy, closing and Cancel are disabled.
- The entrance springs in (`--ease-spring`), and the dialog becomes a bottom sheet on phones.
- Confirms use the global glass ConfirmDialog in `App.vue`. Pass `header`, `message`, `icon`, `acceptProps: { severity, label }` and `rejectProps`. The accept label always names the action ("Delete", "Revoke"), never "Yes".

### Toasts

PrimeVue Toast with glass styling, via `useNotify()`: `success/info/warn/error(detail, summary?)`. Progress toasts come from `info()` and are removed with `remove(msg)`.

### Navigation

`AppSidebar.vue` has grouped links, and a liquid pill indicator slides to the active item. `AppHeader.vue` has the route title, the search field of the command palette, the theme cycle, the language toggle and a user chip with a menu. The pages and who may see them are in `useNavigation()`, for the sidebar and the palette alike.

### Command palette

`CommandPalette.vue` opens with Ctrl+K (⌘K on a Mac) or from the header, and lists actions, pages, certificates and CAs. The focus stays in the field and the arrow keys move the selection. Commands are found by their name in every language (`tAll()`), certificates and CAs by the server. A new page appears there by itself; add a new global action to `commands`. The palette closes before a command opens its dialog, so dialogs never stack.

### Name and logo

Both can be changed by superadmins. Never write the product name or import the logo in a page: use `AppBrand.vue` (logo and name), `AppMark.vue` (logo only) and `{app}` in messages, which `t()` fills in. Only the About dialog and the official CLI always say CertVault.

### Dashboard

`TrustConstellation.vue` is an SVG sky of CAs and certificates: roots on the left, or on top below 640px. Pointing at or focusing a star lights its whole path to the root in accent, link after link, and the light draws back on leaving. Cross-signings are dashed accent arrows from the signing CA to the one it vouches for, and can be hidden from the key. CAs of other admins at the far end are drawn hollow, name their owner, and open nothing. `ExpiryRunway.vue` is an expiry timeline. Data is aggregated on the client from the first 100 CAs and SSL certificates.

## Internationalization

- `composables/i18n.ts` provides `useI18n()` → `{ locale, t, fmtDate, fmtDateTime, fmtNumber, fmtRelative }`. Locales are `en` and `zh-CN`.
- Dictionaries live in `i18n/en.ts` (source of truth: `MessageKey` is derived from it) and `i18n/zh.ts` (typed `typeof en`, so a missing key fails the build).
- Interpolation uses `{name}`: `t("cert.del.message", { name })`.
- Dates and numbers always go through `fmt*`. Never use raw `toLocaleString()` without the locale.
- Router `meta.title` holds an i18n key, and `document.title` updates reactively.

## Theming

`composables/theme.ts` provides `useTheme()`, which cycles system → light → dark and sets `.app-dark` or `.app-light` on `<html>`. PrimeVue uses `darkModeSelector: ".app-dark"`. CSS layer order: `theme, base, primevue, primevue-overrides, components, utilities`.

## Do's and Don'ts

### Do:

- Put new content in an `Island`. Use `:padded="false"` for tables.
- Use `GlassDialog`, `Field` and `StatusPill` instead of raw PrimeVue Dialog, labels and badges.
- Add every new string to both `en.ts` and `zh.ts`.
- Keep one primary button per island or dialog.
- Use `certPhase()` for any certificate status logic.
- Test both themes, both locales, a phone width and reduced motion.

### Don't:

- Don't add `backdrop-filter` to rows, pills or anything repeated.
- Don't animate the sky or any layout property (width, height, top), except a disclosure through `Collapse`.
- Don't ship a feature whose loading, expanding or replacing states jump without a transition.
- Don't use orange or red for decoration.
- Don't hard-code English (or Chinese) strings in components.
- Don't nest glass inside glass. Inner surfaces use `.glass-flat` or `.well`.
- Don't reintroduce breadcrumbs or per-page title bars.
