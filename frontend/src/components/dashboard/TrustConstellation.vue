<script setup lang="ts">
import type {
  CaInfoDTO,
  CaRefDTO,
  CertInfoDTO,
  CrossLinkDTO
} from "@api/types";
import type { CertPhase } from "@utils/cert";
import { EXPIRING_DAYS, certPhase, daysLeft, lifeLeft } from "@utils/cert";

// Properties
const props = defineProps<{
  cas: CaInfoDTO[];
  certs: CertInfoDTO[];
  truncated?: number | null;
  cross?: CrossLinkDTO[];
}>();

// Emits
const emit = defineEmits<{
  open: [variant: "ca" | "ssl", data: CaInfoDTO | CertInfoDTO];
}>();

/* Services */
const { t } = useI18n();

/* Types */
interface Star {
  id: string;
  /** issuer: a CA with no sub-CAs, it only signs end-entity certificates */
  kind: "root" | "mid" | "issuer" | "leaf";
  x: number;
  y: number;
  /** Place across the chain, shared by a CA and the stars around it */
  across: number;
  r: number;
  phase: CertPhase | "disabled";
  glow: number;
  /** 0..1, how close an expiring star is to its end */
  urgency: number;
  label: string;
  days: number;
  data: CaInfoDTO | CertInfoDTO | CaRefDTO;
  /** Owner of a CA that is only here because it is cross-signed with one of the user's */
  foreign?: string;
}

/* Layout: roots on the left on wide screens, on top on phones */
const vertical = useMediaQuery("(max-width: 639px)");
const PAD = 26;
/** Size along the chain (root to certificate) and across it */
const depth = computed(() => (vertical.value ? 460 : 640));
const breadth = computed(() => (vertical.value ? 360 : 340));
const width = computed(() => (vertical.value ? breadth.value : depth.value));
/** Without captions, phones need less room above the roots */
const TOP = 20;
const height = computed(() =>
  vertical.value ? depth.value - TOP : breadth.value
);
/** Margin beside the outermost CAs; phones leave room for their certificates */
const inset = computed(() => (vertical.value ? 72 : PAD));
/** Position of a star from its place along the chain (0..640) and across it */
const place = (along: number, across: number) => {
  const a = (along * depth.value) / 640;
  return vertical.value ? { x: across, y: a - TOP } : { x: a, y: across };
};

// Deterministic 0..1 noise from a uuid
const hash = (s: string, salt = 0) => {
  let h = 2166136261 ^ salt;
  for (let i = 0; i < s.length; i++) {
    h ^= s.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return ((h >>> 0) % 10000) / 10000;
};

const spread = (n: number, i: number) =>
  n <= 1
    ? breadth.value / 2
    : inset.value + ((breadth.value - inset.value * 2) * i) / (n - 1);

// Healthy stars fade as they age; expiring ones flare up so they stand out
const glowOf = (phase: Star["phase"], life: number, floor: number) =>
  phase === "expiring"
    ? 1
    : phase === "live"
      ? floor + life * (1 - floor)
      : 0.3;

const urgencyOf = (phase: Star["phase"], days: number) =>
  phase === "expiring" ? Math.min(1, Math.max(0, 1 - days / EXPIRING_DAYS)) : 0;

// Leaf CAs are drawn as a diamond of roughly the same area as a circle
const diamond = (r: number) => {
  const d = r * 1.3;
  return `M0,${-d} L${d},0 L0,${d} L${-d},0 Z`;
};

/* Cross-signings still in use, and the CAs they involve that are not in the user's list */
const activeCross = computed(() => {
  const now = Date.now();
  return (props.cross ?? []).filter(
    (c) => new Date(c.certificate.notAfter).getTime() >= now
  );
});
const foreignCas = computed(() => {
  const own = new Set(props.cas.map((c) => c.uuid));
  const found = new Map<string, CaRefDTO>();
  for (const c of activeCross.value) {
    for (const ca of [c.issuer, c.subject]) {
      if (!own.has(ca.uuid)) {
        found.set(ca.uuid, ca);
      }
    }
  }
  return [...found.values()];
});

const disc = (r: number) =>
  `M${-r},0 A${r},${r} 0 1,0 ${r},0 A${r},${r} 0 1,0 ${-r},0 Z`;

const stars = computed(() => {
  const now = Date.now();
  const byId = new Map<string, Star>();

  const roots = [
    ...props.cas.filter((c) => c.parentCa === null),
    ...foreignCas.value.filter((c) => c.root)
  ];
  const mids = [
    ...props.cas.filter((c) => c.parentCa !== null),
    ...foreignCas.value.filter((c) => !c.root)
  ];
  const parents = new Set(props.cas.map((c) => c.parentCa));

  const mkCa = (
    c: CaInfoDTO | CaRefDTO,
    kind: Star["kind"],
    along: number,
    across: number
  ) => {
    const phase = c.available ? certPhase(c, now) : "disabled";
    const days = daysLeft(c, now);
    const star: Star = {
      id: c.uuid,
      kind,
      ...place(along, across),
      across,
      r: kind === "root" ? 7 : 5,
      phase,
      glow: glowOf(phase, lifeLeft(c, now), 0.4),
      urgency: urgencyOf(phase, days),
      label: c.comment,
      days,
      data: c,
      foreign: "parentCa" in c ? undefined : c.owner
    };
    byId.set(c.uuid, star);
    return star;
  };

  const rootStars = roots.map((c, i) =>
    mkCa(c, "root", 70 + hash(c.uuid) * 40, spread(roots.length, i))
  );

  // Intermediates sit near their parent when it is known; leaf CAs sit a
  // step further along, closer to the certificates they sign
  const midStars = mids
    .map((c, i) => ({
      c,
      across:
        ("parentCa" in c ? byId.get(c.parentCa!)?.across : undefined) ??
        spread(mids.length, i)
    }))
    .sort((a, b) => a.across - b.across)
    .map(({ c }, i) =>
      parents.has(c.uuid) || (!("parentCa" in c) && c.allowSubCa)
        ? mkCa(c, "mid", 215 + hash(c.uuid) * 55, spread(mids.length, i))
        : mkCa(c, "issuer", 300 + hash(c.uuid) * 50, spread(mids.length, i))
    );

  // Leaves cluster around their issuing CA
  const leafStars = props.certs.map((c) => {
    const parent = byId.get(c.caUuid);
    const base =
      parent?.across ?? PAD + hash(c.uuid, 7) * (breadth.value - PAD * 2);
    const across = Math.min(
      breadth.value - PAD / 2,
      Math.max(
        PAD / 2,
        base + (hash(c.uuid, 3) - 0.5) * (vertical.value ? 120 : 110)
      )
    );
    const along = 420 + hash(c.uuid, 5) * (640 - 420 - PAD);
    const phase = certPhase(c, now);
    const days = daysLeft(c, now);
    return {
      id: c.uuid,
      kind: "leaf",
      ...place(along, across),
      across,
      r: 2.2 + lifeLeft(c, now) * 1.6,
      phase,
      glow: glowOf(phase, lifeLeft(c, now), 0.35),
      urgency: urgencyOf(phase, days),
      label: c.comment,
      days,
      data: c
    } satisfies Star;
  });

  const all: Star[] = [...rootStars, ...midStars, ...leafStars];
  return { all, byId };
});

const links = computed(() => {
  const { all, byId } = stars.value;
  const ret: { id: string; parent: string; d: string; dim: boolean }[] = [];
  for (const s of all) {
    const parentId =
      s.kind === "leaf"
        ? (s.data as CertInfoDTO).caUuid
        : (s.data as CaInfoDTO).parentCa;
    const p = parentId ? byId.get(parentId) : undefined;
    if (!p) {
      continue;
    }
    const mx = (p.x + s.x) / 2;
    const my = (p.y + s.y) / 2;
    ret.push({
      id: s.id,
      parent: p.id,
      d: vertical.value
        ? `M${p.x},${p.y} C${p.x},${my} ${s.x},${my} ${s.x},${s.y}`
        : `M${p.x},${p.y} C${mx},${p.y} ${mx},${s.y} ${s.x},${s.y}`,
      dim: s.phase === "expired" || s.phase === "disabled"
    });
  }
  return ret;
});

/* Cross-signing: a dashed arrow from the signing CA to the one it vouches for. Bent to one side of its direction,
   so mutual ones stay apart */
const showCross = ref(true);
const crossLinks = computed(() => {
  const { byId } = stars.value;
  return activeCross.value.flatMap((c) => {
    const from = byId.get(c.issuer.uuid);
    const to = byId.get(c.subject.uuid);
    if (!from || !to) {
      return [];
    }
    const dx = to.x - from.x;
    const dy = to.y - from.y;
    const len = Math.hypot(dx, dy) || 1;
    const bend = Math.min(46, 14 + len * 0.18);
    const cx = (from.x + to.x) / 2 - (dy / len) * bend;
    const cy = (from.y + to.y) / 2 + (dx / len) * bend;
    // Stop at the edge of the star, where the arrow head is
    const gap = to.r + (to.kind === "root" ? 8 : 5);
    const end = Math.hypot(to.x - cx, to.y - cy) || 1;
    const x = to.x - ((to.x - cx) / end) * gap;
    const y = to.y - ((to.y - cy) / end) * gap;
    return [
      {
        id: c.certificate.uuid,
        ends: [from.id, to.id],
        d: `M${from.x},${from.y} Q${cx},${cy} ${x},${y}`,
        // A little further, to include the tip of the arrow
        wipe: `M${from.x},${from.y} Q${cx},${cy} ${x},${y} l${((to.x - cx) / end) * 2},${((to.y - cy) / end) * 2}`
      }
    ];
  });
});
const crossSigners = (s: Star) =>
  (props.cross ?? [])
    .filter((c) => c.subject.uuid === s.id)
    .map((c) => t("cross.kinds.CROSS", { name: c.issuer.comment }));

const counts = computed(() => {
  const c = { live: 0, expiring: 0, expired: 0, other: 0 };
  for (const s of stars.value.all) {
    if (s.foreign !== undefined) continue;
    if (s.phase === "live") c.live++;
    else if (s.phase === "expiring") c.expiring++;
    else if (s.phase === "expired") c.expired++;
    else c.other++;
  }
  return c;
});

/* Focus readout */
const focused = ref<Star | null>(null);
/** Links from the focused star up to its root, with their distance from the star */
const litLinks = computed(() => {
  const parents = new Map(links.value.map((l) => [l.id, l.parent]));
  const ret = new Map<string, number>();
  let id = focused.value?.id;
  while (id !== undefined && parents.has(id) && !ret.has(id)) {
    ret.set(id, ret.size);
    id = parents.get(id);
  }
  return ret;
});
const phaseLabel = (s: Star) =>
  ({
    live: t("dashboard.sky.live"),
    expiring: t("dashboard.sky.expiring"),
    expired: t("dashboard.sky.expired"),
    pending: t("dashboard.sky.pending"),
    disabled: t("dashboard.sky.disabled")
  })[s.phase];
const kindLabel = (s: Star) => t(`dashboard.sky.kind.${s.kind}`);
const ariaFor = (s: Star) =>
  [
    s.label,
    kindLabel(s),
    ...(s.foreign === undefined
      ? []
      : [t("dashboard.sky.ownedBy", { name: s.foreign })]),
    phaseLabel(s),
    t("dashboard.sky.remaining", { n: Math.max(0, s.days) }),
    ...crossSigners(s)
  ].join(" · ");
const kinds = ["root", "mid", "issuer", "leaf"] as const;
const open = (s: Star) => {
  if (s.foreign !== undefined) {
    // Its details belong to its owner; the line below the map says what may be known
    focused.value = s;
    return;
  }
  emit(
    "open",
    s.kind === "leaf" ? "ssl" : "ca",
    s.data as CaInfoDTO | CertInfoDTO
  );
};
</script>

<template>
  <div class="flex flex-col gap-3">
    <Transition mode="out-in" name="fade">
      <div
        v-if="stars.all.length === 0"
        key="empty"
        class="flex h-64 items-center justify-center px-8 text-center text-ink-muted text-sm">
        {{ t("dashboard.sky.empty") }}
      </div>

      <div
        v-else
        :key="vertical ? 'vertical' : 'horizontal'"
        class="relative sky-well"
        :class="{ 'sky-vertical': vertical }">
        <!-- Column captions; on phones the shape key below names the tiers -->
        <div
          v-if="!vertical"
          class="font-semibold gap-2 grid grid-cols-3 pointer-events-none pt-2.5 px-3 sm:px-4 sm:text-[0.6875rem] sm:tracking-[0.08em] text-[0.625rem] text-ink-faint tracking-[0.04em] uppercase">
          <span class="truncate">{{ t("dashboard.sky.roots") }}</span>
          <span class="text-center truncate">{{
            t("dashboard.sky.intermediates")
          }}</span>
          <span class="text-right truncate">{{
            t("dashboard.sky.leaves")
          }}</span>
        </div>

        <svg
          class="block h-auto w-full"
          role="group"
          :aria-label="t('dashboard.sky.title')"
          :viewBox="`0 0 ${width} ${height}`">
          <defs>
            <radialGradient id="star-halo">
              <stop offset="0%" stop-color="var(--star-halo)" />
              <stop
                offset="100%"
                stop-color="var(--star-halo)"
                stop-opacity="0" />
            </radialGradient>
            <radialGradient id="star-halo-warn">
              <stop
                offset="0%"
                stop-color="var(--star-warn)"
                stop-opacity="0.6" />
              <stop
                offset="100%"
                stop-color="var(--star-warn)"
                stop-opacity="0" />
            </radialGradient>
            <marker
              id="cross-arrow"
              markerHeight="6"
              markerWidth="6"
              orient="auto-start-reverse"
              refX="5"
              refY="3"
              viewBox="0 0 6 6">
              <path class="cross-head" d="M0,0.5 L5.5,3 L0,5.5 Z" />
            </marker>
            <!-- Hollow and faded stars are see-through: keep lines out of them -->
            <mask
              id="sky-lines"
              height="100%"
              maskUnits="userSpaceOnUse"
              width="100%"
              x="0"
              y="0">
              <rect fill="white" height="100%" width="100%" />
              <path
                v-for="s in stars.all"
                :key="s.id"
                fill="black"
                :d="s.kind === 'issuer' ? diamond(s.r) : disc(s.r)"
                :transform="`translate(${s.x} ${s.y})`" />
            </mask>
          </defs>

          <!-- Trust links -->
          <g fill="none" mask="url(#sky-lines)" stroke-linecap="round">
            <path
              v-for="l in links"
              :key="l.id"
              class="link link-in"
              :class="{ 'link-dim': l.dim }"
              :d="l.d" />
          </g>
          <!-- The same links lit up, from the focused star to its root -->
          <g aria-hidden="true" fill="none" mask="url(#sky-lines)">
            <path
              v-for="l in links"
              :key="l.id"
              class="link-light"
              pathLength="1"
              :d="l.d"
              :data-lit="litLinks.has(l.id) || undefined"
              :style="{ '--step': litLinks.get(l.id) ?? 0 }" />
          </g>

          <Transition name="fade">
            <g
              v-if="showCross"
              fill="none"
              mask="url(#sky-lines)"
              stroke-linecap="round">
              <path
                v-for="l in crossLinks"
                :key="l.id"
                class="cross-link link-in"
                :d="l.d"
                marker-end="url(#cross-arrow)" />
              <!-- Lit up from the focused end. The dashes stay in place, so a mask uncovers them -->
              <g v-for="l in crossLinks" :key="l.id" aria-hidden="true">
                <mask
                  :id="`cross-light-${l.id}`"
                  height="100%"
                  maskUnits="userSpaceOnUse"
                  width="100%"
                  x="0"
                  y="0">
                  <path
                    v-for="(end, i) in l.ends"
                    :key="end"
                    class="cross-wipe"
                    pathLength="1"
                    stroke-linecap="butt"
                    :d="l.wipe"
                    :data-from="i === 0 ? 'issuer' : 'subject'"
                    :data-lit="focused?.id === end || undefined" />
                </mask>
                <path
                  class="cross-light cross-link"
                  marker-end="url(#cross-arrow)"
                  :d="l.d"
                  :mask="`url(#cross-light-${l.id})`" />
              </g>
            </g>
          </Transition>

          <!-- Stars -->
          <g
            v-for="s in stars.all"
            :key="s.id"
            class="star"
            tabindex="0"
            :aria-label="ariaFor(s)"
            :data-foreign="s.foreign !== undefined || undefined"
            :data-kind="s.kind"
            :data-phase="s.phase"
            :role="s.foreign === undefined ? 'button' : 'img'"
            :style="s.urgency ? { '--urgency': s.urgency } : undefined"
            :transform="`translate(${s.x} ${s.y})`"
            @blur="focused = null"
            @click="open(s)"
            @focus="focused = s"
            @keydown.enter.prevent="open(s)"
            @keydown.space.prevent="open(s)"
            @mouseenter="focused = s"
            @mouseleave="focused = null">
            <g
              class="star-in"
              :style="{
                '--d': `${(s.kind === 'root' ? 0 : s.kind === 'leaf' ? 2 : 1) * 90 + Math.round(s.across % 60)}ms`
              }">
              <circle
                v-if="s.phase === 'expiring'"
                class="flare"
                fill="url(#star-halo-warn)"
                :r="Math.max(s.r * 3.4, 11)" />
              <circle
                v-else-if="s.kind !== 'leaf'"
                fill="url(#star-halo)"
                :opacity="s.glow"
                :r="s.r * 3.2" />
              <circle
                class="hit"
                fill="transparent"
                :r="Math.max(vertical ? 14 : 9, s.r + 5)" />
              <path
                v-if="s.kind === 'issuer'"
                class="core"
                :d="diamond(s.r)"
                :opacity="s.glow" />
              <circle v-else class="core" :opacity="s.glow" :r="s.r" />
              <circle
                v-if="s.phase === 'expiring'"
                class="alert"
                fill="none"
                :r="s.r + (s.kind === 'issuer' ? 4.5 : 3)" />
              <circle
                v-if="s.kind === 'root'"
                class="ring"
                fill="none"
                :r="s.r + 4" />
            </g>
          </g>
        </svg>
      </div>
    </Transition>

    <!-- Readout + legend -->
    <div class="flex flex-wrap gap-x-5 gap-y-2 items-center min-h-6 text-xs">
      <Transition name="fade" mode="out-in">
        <p
          v-if="focused"
          :key="focused.id"
          class="break-words min-w-0 sm:truncate text-ink text-sm">
          <span class="font-semibold">{{ focused.label }}</span>
          <span class="text-ink-muted">
            · {{ kindLabel(focused) }}
            <template v-if="focused.foreign !== undefined">
              · {{ t("dashboard.sky.ownedBy", { name: focused.foreign }) }}
            </template>
            · {{ phaseLabel(focused) }}
            <template
              v-if="focused.phase === 'live' || focused.phase === 'expiring'">
              · {{ t("dashboard.sky.remaining", { n: focused.days }) }}
            </template>
          </span>
        </p>
        <div
          v-else
          class="flex flex-wrap gap-x-4 gap-y-1 items-center text-ink-muted">
          <span class="legend" data-phase="live">
            <span class="num">{{ counts.live }}</span>
            {{ t("dashboard.sky.live") }}
          </span>
          <span class="legend" data-phase="expiring">
            <span class="num">{{ counts.expiring }}</span>
            {{ t("dashboard.sky.expiring") }}
          </span>
          <span class="legend" data-phase="expired">
            <span class="num">{{ counts.expired }}</span>
            {{ t("dashboard.sky.expired") }}
          </span>
          <span class="text-ink-faint">{{ t("dashboard.sky.openHint") }}</span>
        </div>
      </Transition>
      <Transition name="fade">
        <span v-if="truncated" class="ml-auto text-ink-faint">
          {{ t("dashboard.sky.truncated", { n: truncated }) }}
        </span>
      </Transition>
    </div>

    <!-- Shape key -->
    <ul
      class="flex flex-wrap gap-x-4 gap-y-1 items-center text-ink-muted text-xs"
      :aria-label="t('dashboard.sky.shapes')">
      <li v-for="k in kinds" :key="k" class="inline-flex gap-1.5 items-center">
        <svg aria-hidden="true" class="glyph" viewBox="-8 -8 16 16">
          <path v-if="k === 'issuer'" class="core" :d="diamond(4)" />
          <circle v-else class="core" :r="k === 'leaf' ? 2.6 : 4" />
          <circle v-if="k === 'root'" class="ring" fill="none" r="6.5" />
        </svg>
        {{ t(`dashboard.sky.kind.${k}`) }}
      </li>
      <li v-if="foreignCas.length > 0" class="inline-flex gap-1.5 items-center">
        <svg aria-hidden="true" class="glyph" viewBox="-8 -8 16 16">
          <circle class="foreign-key" r="4" />
        </svg>
        {{ t("dashboard.sky.foreign") }}
      </li>
      <li v-if="crossLinks.length > 0">
        <button
          class="cross-toggle"
          type="button"
          :aria-pressed="showCross"
          @click="showCross = !showCross">
          <svg aria-hidden="true" class="glyph-wide" viewBox="0 -4 20 8">
            <path class="cross-link" d="M0,0 H13" fill="none" />
            <path class="cross-head" d="M13,-3 L19,0 L13,3 Z" />
          </svg>
          {{ t("nav.cross") }}
        </button>
      </li>
    </ul>
  </div>
</template>

<style scoped>
.sky-well {
  border-radius: var(--island-radius-sm);
  background:
    radial-gradient(120% 90% at 10% 50%, var(--accent-soft), transparent 60%),
    var(--well);
  border: 1px solid var(--hairline);
  overflow: hidden;
}
.sky-vertical {
  background:
    radial-gradient(90% 70% at 50% 8%, var(--accent-soft), transparent 60%),
    var(--well);
}

.link {
  stroke: var(--star-link);
  stroke-width: 1;
}
.link-dim {
  stroke-dasharray: 2 4;
  opacity: 0.6;
}
/* Links run from the issuer to what it signed: the light enters at that end, link after link, and draws back to it */
.link-light {
  stroke: var(--accent);
  stroke-width: 1.75;
  stroke-dasharray: 1 1.1;
  stroke-dashoffset: -1.05;
  transition: stroke-dashoffset var(--dur) var(--ease-out);
}
.link-light[data-lit] {
  stroke-dashoffset: 0;
  transition-delay: calc(var(--step) * 140ms);
}
@media (prefers-reduced-motion: reduce) {
  .link-light[data-lit] {
    transition-delay: 0ms;
  }
}

.cross-link {
  stroke: var(--accent);
  stroke-width: 1.25;
  stroke-dasharray: 5 4;
  opacity: 0.75;
}
.cross-light {
  stroke-width: 2;
  opacity: 1;
}
.cross-wipe {
  stroke: white;
  stroke-width: 16;
  stroke-dasharray: 1 1.1;
  stroke-dashoffset: 1.05;
  transition: stroke-dashoffset var(--dur) var(--ease-out);
}
.cross-wipe[data-from="subject"] {
  stroke-dashoffset: -1.05;
}
.cross-wipe[data-lit] {
  stroke-dashoffset: 0;
}
.cross-head {
  fill: var(--accent);
}
.cross-toggle {
  display: inline-flex;
  gap: 0.375rem;
  align-items: center;
  padding: 0.25rem 0.5rem;
  margin: -0.25rem 0;
  border-radius: 999px;
  cursor: pointer;
  transition:
    opacity var(--dur-fast) ease,
    background-color var(--dur-fast) ease;
}
.cross-toggle:hover {
  background: var(--accent-soft);
}
.cross-toggle[aria-pressed="false"] {
  text-decoration: line-through;
  opacity: 0.6;
}
.cross-toggle:focus-visible {
  outline: 2px solid var(--accent);
}
.glyph-wide {
  width: 1.25rem;
  height: 0.5rem;
}

.star {
  cursor: pointer;
  outline: none;
}
/* Stars light up tier by tier when the sky loads; links fade in under them */
.star-in {
  animation: star-in var(--dur-slow) var(--ease-out) both;
  animation-delay: var(--d, 0ms);
  transform-box: fill-box;
  transform-origin: center;
}
@keyframes star-in {
  from {
    opacity: 0;
    transform: scale(0.4);
  }
}
.link-in {
  animation: link-in var(--dur-slow) var(--ease-out) 120ms both;
}
@keyframes link-in {
  from {
    opacity: 0;
  }
}
.star .core {
  fill: var(--star-live);
  transition: transform var(--dur) var(--ease-spring);
  transform-box: fill-box;
  transform-origin: center;
}
.star[data-phase="expiring"] .core {
  fill: var(--star-warn);
}
.star[data-phase="expired"] .core,
.star[data-phase="pending"] .core,
.star[data-phase="disabled"] .core {
  fill: var(--star-dead);
}
.star[data-kind="issuer"] .core {
  stroke: var(--well);
  stroke-width: 0.75;
}
/* CAs of other admins: hollow, and nothing to open */
.star[data-foreign] {
  cursor: default;
}
.star[data-foreign] .core,
.foreign-key {
  fill: transparent;
  stroke: var(--star-live);
  stroke-width: 1.75;
}
.star[data-foreign][data-phase="expiring"] .core {
  stroke: var(--star-warn);
}
.star[data-foreign][data-phase="expired"] .core,
.star[data-foreign][data-phase="pending"] .core,
.star[data-foreign][data-phase="disabled"] .core {
  stroke: var(--star-dead);
}
.star .alert {
  stroke: var(--star-warn);
  stroke-width: 1.25;
  stroke-dasharray: 2.5 2;
  transform-box: fill-box;
  transform-origin: center;
}
.star .flare {
  opacity: calc(0.55 + var(--urgency, 0) * 0.45);
  transform-box: fill-box;
  transform-origin: center;
}
/* The closer to expiry, the faster and wider the pulse */
@media (prefers-reduced-motion: no-preference) {
  .star .flare {
    animation: flare calc(2.6s - var(--urgency, 0) * 1.4s) ease-in-out infinite;
  }
  .star .alert {
    animation: alert calc(2.6s - var(--urgency, 0) * 1.4s) ease-in-out infinite;
  }
}
@keyframes flare {
  50% {
    opacity: 0.25;
    transform: scale(calc(0.8 + var(--urgency, 0) * 0.1));
  }
}
@keyframes alert {
  50% {
    opacity: 0.4;
    transform: scale(1.25) rotate(45deg);
  }
}
.star .ring {
  stroke: var(--star-live);
  stroke-opacity: 0.35;
  stroke-width: 1;
}
.star:hover .core,
.star:focus-visible .core {
  /* Larger than its cut-out in the lines, so it has to cover them */
  opacity: 1;
  transform: scale(1.6);
}
/* Stays the size of its cut-out in the lines */
.star[data-foreign]:hover .core,
.star[data-foreign]:focus-visible .core {
  stroke-width: 2.75;
  transform: none;
}
.star:focus-visible .hit {
  stroke: var(--accent);
  stroke-width: 1.5;
}

.legend {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
}
.legend::before {
  content: "";
  width: 0.5rem;
  height: 0.5rem;
  border-radius: 999px;
  background: var(--star-live);
}
.legend[data-phase="expiring"]::before {
  background: var(--star-warn);
  box-shadow:
    0 0 0 2px var(--well),
    0 0 0 3px var(--star-warn);
}

.glyph {
  width: 0.875rem;
  height: 0.875rem;
  overflow: visible;
}
.glyph .core {
  fill: var(--star-live);
}
.glyph .ring {
  stroke: var(--star-live);
  stroke-opacity: 0.5;
  stroke-width: 1;
}
.legend[data-phase="expired"]::before {
  background: var(--star-dead);
}
</style>
