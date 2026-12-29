<script setup lang="ts">
import type { CertChainItem } from "@api/types";
import { EXPIRING_DAYS, certPhase, daysLeft, lifeLeft } from "@utils/cert";

// A certificate chain drawn as the trust star map: root on the left, leaf on the right
const props = defineProps<{
  /** Leaf first, root last */
  chain: CertChainItem[];
  /** The root is in the system trust store */
  rootTrusted?: boolean;
  /** Index into chain */
  selected: number;
  label: (c: CertChainItem) => string;
  role: (c: CertChainItem, idx: number) => string;
}>();
const emit = defineEmits<{ select: [idx: number] }>();

/* Services */
const { t } = useI18n();

/* Layout: horizontal on wide screens, vertical (root on top) on phones */
const vertical = useMediaQuery("(max-width: 639px)");
const STEP = 150;
const VSTEP = 92;
const PAD = 54;
const width = computed(() =>
  vertical.value
    ? 300
    : Math.max(360, PAD * 2 + STEP * Math.max(1, props.chain.length - 1))
);
const height = computed(() =>
  vertical.value ? PAD * 2 + VSTEP * Math.max(1, props.chain.length - 1) : 150
);

interface Star {
  idx: number;
  x: number;
  y: number;
  r: number;
  kind: "root" | "mid" | "leaf";
  phase: ReturnType<typeof certPhase>;
  glow: number;
  urgency: number;
  trusted: boolean;
  platform: boolean;
  missingIssuer: boolean;
  broken: boolean;
}

const stars = computed<Star[]>(() => {
  const now = Date.now();
  const rootTrusted = props.rootTrusted ?? false;
  const n = props.chain.length;
  return props.chain.map((c, idx) => {
    // Root sits on the left; a gentle arc keeps neighbours apart
    const pos = n - 1 - idx;
    const wave = (pos % 2 === 0 ? -12 : 12) * (n > 2 ? 1 : 0);
    const x = vertical.value
      ? 96 + wave
      : (width.value - STEP * (n - 1)) / 2 + pos * STEP;
    const y = vertical.value
      ? n === 1
        ? height.value / 2
        : PAD + pos * VSTEP
      : height.value / 2 + wave;
    const range = {
      notBefore: c.details.notBefore,
      notAfter: c.details.notAfter
    };
    const phase = certPhase(range, now);
    const days = daysLeft(range, now);
    const kind: Star["kind"] = c.selfSigned
      ? "root"
      : idx === 0 && !c.ca
        ? "leaf"
        : "mid";
    return {
      idx,
      x,
      y,
      r: kind === "root" ? 8 : kind === "mid" ? 6 : 4.5,
      kind,
      phase,
      glow:
        phase === "expiring"
          ? 1
          : phase === "live"
            ? 0.45 + lifeLeft(range, now) * 0.55
            : 0.3,
      urgency:
        phase === "expiring"
          ? Math.min(1, Math.max(0, 1 - days / EXPIRING_DAYS))
          : 0,
      trusted:
        c.source === "TRUST_STORE" ||
        c.source === "TRUST_STORE_MATCH" ||
        (c.selfSigned && rootTrusted && idx === n - 1),
      platform: !!c.platformCa,
      missingIssuer: idx === n - 1 && c.signatureValid === null,
      broken: c.signatureValid === false
    };
  });
});

const links = computed(() =>
  stars.value.slice(0, -1).map((s) => {
    const p = stars.value[s.idx + 1]!;
    const mx = (p.x + s.x) / 2;
    const my = (p.y + s.y) / 2;
    return {
      id: s.idx,
      d: vertical.value
        ? `M${p.x},${p.y} C${p.x},${my} ${s.x},${my} ${s.x},${s.y}`
        : `M${p.x},${p.y} C${mx},${p.y} ${mx},${s.y} ${s.x},${s.y}`,
      broken: s.broken,
      fromStore: props.chain[p.idx]!.source === "TRUST_STORE",
      fromPlatform: props.chain[p.idx]!.source === "PLATFORM",
      hot: props.selected === s.idx || props.selected === p.idx
    };
  })
);

/** Flat-topped hexagon: the platform mark, distinct from the round trust ring */
const hexagon = (r: number) =>
  Array.from({ length: 6 }, (_, i) => {
    const a = (Math.PI / 3) * i;
    return `${i ? "L" : "M"}${(r * Math.cos(a)).toFixed(2)},${(r * Math.sin(a)).toFixed(2)}`;
  }).join(" ") + " Z";
const clip = (v: string) => (v.length > 24 ? `${v.slice(0, 23)}…` : v);
/* Selection motion */
const selStar = computed(() => stars.value[props.selected]);
const pulse = ref<{ key: number; d: string } | null>(null);
let pulseKey = 0;
watch(
  () => props.selected,
  (to, from) => {
    if (
      from === undefined ||
      from === to ||
      !stars.value[from] ||
      !stars.value[to]
    ) {
      return;
    }
    // Follow the trust links between the two stars, so the light runs along the chain
    const lo = Math.min(from, to);
    const hi = Math.max(from, to);
    const path = links.value
      .filter((l) => l.id >= lo && l.id < hi)
      .sort((a, b) => (to > from ? b.id - a.id : a.id - b.id))
      .map((l) => (to > from ? l.d : reversePath(l.d)))
      .join(" ");
    pulse.value = { key: ++pulseKey, d: path };
  }
);
/** Reverses a single cubic "M x,y C ..." path so the light can run the other way */
const reversePath = (d: string) => {
  const n = d.match(/-?\d+(\.\d+)?/g)?.map(Number) ?? [];
  if (n.length < 8) {
    return d;
  }
  const [x0, y0, x1, y1, x2, y2, x3, y3] = n as [
    number,
    number,
    number,
    number,
    number,
    number,
    number,
    number
  ];
  return `M${x3},${y3} C${x2},${y2} ${x1},${y1} ${x0},${y0}`;
};

const ariaFor = (s: Star) => {
  const c = props.chain[s.idx]!;
  const parts = [props.label(c), props.role(c, s.idx)];
  if (s.platform) parts.push(t("tools.chain.platformCa"));
  if (s.trusted) parts.push(t("tools.chain.trusted"));
  if (s.broken) parts.push(t("tools.chain.badSignature"));
  if (s.missingIssuer) parts.push(t("tools.chain.issuerMissing"));
  return parts.join(" · ");
};

const onKey = (ev: KeyboardEvent, idx: number) => {
  // Arrow keys walk the chain in visual order (root on the left)
  const towardRoot = vertical.value ? "ArrowUp" : "ArrowLeft";
  const towardLeaf = vertical.value ? "ArrowDown" : "ArrowRight";
  if (ev.key === towardRoot && idx < props.chain.length - 1) {
    emit("select", idx + 1);
  } else if (ev.key === towardLeaf && idx > 0) {
    emit("select", idx - 1);
  } else {
    return;
  }
  ev.preventDefault();
  nextTick(() =>
    (ev.currentTarget as Element | null)?.parentElement
      ?.querySelector<SVGGElement>('[aria-pressed="true"]')
      ?.focus()
  );
};
</script>

<template>
  <div class="chain-sky">
    <div class="overflow-x-auto">
      <svg
        class="block h-auto mx-auto"
        role="group"
        :aria-label="t('dashboard.sky.title')"
        :style="
          vertical
            ? { width: '100%', maxWidth: '22rem' }
            : {
                minWidth: `${Math.min(width, 520)}px`,
                width: '100%',
                maxWidth: `${width * 1.6}px`
              }
        "
        :viewBox="`0 0 ${width} ${height}`">
        <defs>
          <radialGradient id="chain-halo">
            <stop offset="0%" stop-color="var(--star-halo)" />
            <stop
              offset="100%"
              stop-color="var(--star-halo)"
              stop-opacity="0" />
          </radialGradient>
          <radialGradient id="chain-halo-warn">
            <stop
              offset="0%"
              stop-color="var(--star-warn)"
              stop-opacity="0.6" />
            <stop
              offset="100%"
              stop-color="var(--star-warn)"
              stop-opacity="0" />
          </radialGradient>
          <!-- Faded stars are see-through: keep lines out of them -->
          <mask
            id="chain-lines"
            height="100%"
            maskUnits="userSpaceOnUse"
            width="100%"
            x="0"
            y="0">
            <rect fill="white" height="100%" width="100%" />
            <circle
              v-for="s in stars"
              :key="s.idx"
              fill="black"
              :cx="s.x"
              :cy="s.y"
              :r="selected === s.idx ? s.r * 1.25 : s.r" />
          </mask>
        </defs>

        <!-- Trust links -->
        <g fill="none" mask="url(#chain-lines)" stroke-linecap="round">
          <path
            v-for="l in links"
            :key="l.id"
            class="link"
            :class="{
              'link-broken': l.broken,
              'link-store': l.fromStore,
              'link-platform': l.fromPlatform,
              'link-hot': l.hot
            }"
            :d="l.d" />
        </g>

        <!-- Missing issuer: a faint question mark where the next star would be -->
        <g
          v-if="stars.length && stars[stars.length - 1]!.missingIssuer"
          aria-hidden="true"
          class="ghost"
          :transform="
            vertical
              ? `translate(${stars[stars.length - 1]!.x} ${Math.max(14, stars[stars.length - 1]!.y - 40)})`
              : `translate(${Math.max(18, stars[stars.length - 1]!.x - 46)} ${stars[stars.length - 1]!.y})`
          ">
          <circle fill="none" r="7" />
          <text dy="3.5" text-anchor="middle">?</text>
        </g>

        <!-- Light travelling along the link to the newly selected star -->
        <path
          v-if="pulse"
          :key="pulse.key"
          aria-hidden="true"
          class="pulse"
          fill="none"
          pathLength="1"
          :d="pulse.d" />

        <!-- Stars -->
        <g
          v-for="s in stars"
          :key="s.idx"
          class="star"
          role="button"
          tabindex="0"
          :aria-label="ariaFor(s)"
          :aria-pressed="selected === s.idx"
          :data-kind="s.kind"
          :data-phase="s.phase"
          :data-selected="selected === s.idx || undefined"
          :style="s.urgency ? { '--urgency': s.urgency } : undefined"
          :transform="`translate(${s.x} ${s.y})`"
          @click="emit('select', s.idx)"
          @keydown="onKey($event, s.idx)"
          @keydown.enter.prevent="emit('select', s.idx)"
          @keydown.space.prevent="emit('select', s.idx)">
          <circle
            v-if="s.phase === 'expiring'"
            class="flare"
            fill="url(#chain-halo-warn)"
            :r="s.r * 3.4" />
          <circle
            v-else
            fill="url(#chain-halo)"
            :opacity="s.glow"
            :r="s.r * 3.2" />
          <circle class="hit" fill="transparent" :r="s.r + 10" />
          <circle class="core" :opacity="s.glow" :r="s.r" />
          <circle
            v-if="s.kind === 'root'"
            class="ring"
            fill="none"
            :r="s.r + 4" />
          <circle
            v-if="s.trusted"
            class="trust"
            fill="none"
            :r="s.r + (s.kind === 'root' ? 8 : 5)" />
          <path
            v-if="s.platform"
            class="platform"
            fill="none"
            :d="
              hexagon(s.r + (s.kind === 'root' ? 8 : 5) + (s.trusted ? 4 : 0))
            " />
          <text
            v-if="!vertical"
            class="caption"
            text-anchor="middle"
            :y="s.r + 24">
            {{ role(chain[s.idx]!, s.idx) }}
          </text>
          <template v-else>
            <text class="caption" dy="-2" text-anchor="start" :x="s.r + 18">
              {{ role(chain[s.idx]!, s.idx) }}
            </text>
            <text class="name" dy="11" text-anchor="start" :x="s.r + 18">
              {{ clip(label(chain[s.idx]!)) }}
            </text>
          </template>
        </g>
        <!-- Selection ring: one element that glides from star to star -->
        <g
          v-if="selStar"
          aria-hidden="true"
          class="sel-move"
          pointer-events="none"
          :style="{ transform: `translate(${selStar.x}px, ${selStar.y}px)` }">
          <g class="sel-spin">
            <circle
              :key="pulse?.key ?? 'sel'"
              class="sel"
              fill="none"
              :r="selStar.r + (selStar.kind === 'root' ? 12 : 9)" />
          </g>
        </g>
      </svg>
    </div>
    <ul
      class="flex flex-wrap gap-x-4 gap-y-1 px-3 pb-2.5 text-ink-muted text-xs">
      <li class="inline-flex gap-1.5 items-center">
        <svg aria-hidden="true" class="glyph" viewBox="-8 -8 16 16">
          <circle class="g-core" r="3" />
          <circle class="g-trust" fill="none" r="6.5" />
        </svg>
        {{ t("tools.chain.legendTrusted") }}
      </li>
      <li class="inline-flex gap-1.5 items-center">
        <svg aria-hidden="true" class="glyph" viewBox="-8 -8 16 16">
          <circle class="g-core" r="3" />
          <path class="g-platform" fill="none" :d="hexagon(6.5)" />
        </svg>
        {{ t("tools.chain.legendPlatform") }}
      </li>
      <li class="inline-flex gap-1.5 items-center">
        <svg aria-hidden="true" class="glyph" viewBox="-8 -2 16 4">
          <path class="g-platform-link" d="M-8,0 L8,0" />
        </svg>
        {{ t("tools.chain.legendPlatformLink") }}
      </li>
      <li class="inline-flex gap-1.5 items-center">
        <svg aria-hidden="true" class="glyph" viewBox="-8 -2 16 4">
          <path class="g-store" d="M-8,0 L8,0" />
        </svg>
        {{ t("tools.chain.legendStore") }}
      </li>
      <li class="inline-flex gap-1.5 items-center">
        <svg aria-hidden="true" class="glyph" viewBox="-8 -2 16 4">
          <path class="g-broken" d="M-8,0 L8,0" />
        </svg>
        {{ t("tools.chain.legendBroken") }}
      </li>
    </ul>
  </div>
</template>

<style scoped>
.chain-sky {
  border-radius: var(--island-radius-sm);
  background:
    radial-gradient(90% 120% at 0% 50%, var(--accent-soft), transparent 60%),
    var(--well);
  border: 1px solid var(--hairline);
  overflow: hidden;
}
.link {
  stroke: var(--star-link);
  stroke-width: 1.25;
  transition:
    stroke var(--dur-fast) ease,
    stroke-width var(--dur-fast) ease;
}
.link-hot {
  stroke: var(--accent);
  stroke-width: 2;
}
.link-store {
  stroke-dasharray: 5 4;
}
.link-platform {
  stroke: var(--accent);
  stroke-opacity: 0.55;
  stroke-dasharray: 1 3.5;
  stroke-width: 1.75;
}
/* Completed links light up like the others */
.link-platform.link-hot {
  stroke-opacity: 1;
  stroke-width: 2.5;
}
.link-broken {
  stroke: var(--danger);
  stroke-dasharray: 2 4;
  stroke-width: 1.5;
}
.ghost circle {
  stroke: var(--star-dead);
  stroke-dasharray: 2 2.5;
}
.ghost text {
  fill: var(--star-dead);
  font-size: 9px;
  font-weight: 650;
}
.star {
  cursor: pointer;
  outline: none;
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
.star[data-phase="pending"] .core {
  fill: var(--star-dead);
}
.star .ring {
  stroke: var(--star-live);
  stroke-opacity: 0.35;
}
.star .trust {
  stroke: var(--success);
  stroke-width: 1.25;
  stroke-opacity: 0.8;
}
.star .platform {
  stroke: var(--accent);
  stroke-width: 1.25;
  stroke-linejoin: round;
}
@media (prefers-reduced-motion: no-preference) {
  .sel-move {
    transition: transform 460ms var(--ease-spring);
  }
}
.sel {
  stroke: var(--accent);
  stroke-width: 1.5;
  stroke-dasharray: 3 3;
  transform-box: fill-box;
  transform-origin: center;
}
.pulse {
  stroke: var(--accent);
  stroke-width: 2.5;
  stroke-linecap: round;
  stroke-dasharray: 0.18 1;
  stroke-dashoffset: 0.18;
  opacity: 0;
  pointer-events: none;
}
.star[data-selected] .core {
  transform: scale(1.25);
}
.star .caption {
  fill: var(--ink-faint);
  transition: fill var(--dur-fast) ease;
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.04em;
}
.star .name {
  fill: var(--ink-muted);
  font-size: 11px;
}
.star[data-selected] .caption {
  fill: var(--accent);
}
.star:hover .core,
.star:focus-visible .core {
  /* Larger than its cut-out in the lines, so it has to cover them */
  opacity: 1;
  transform: scale(1.4);
}
.star:focus-visible .hit {
  stroke: var(--accent);
  stroke-width: 1.5;
}
.star .flare {
  opacity: calc(0.55 + var(--urgency, 0) * 0.45);
  transform-box: fill-box;
  transform-origin: center;
}
@media (prefers-reduced-motion: no-preference) {
  .star .flare {
    animation: flare calc(2.6s - var(--urgency, 0) * 1.4s) ease-in-out infinite;
  }
  .star .platform {
    stroke: var(--accent);
    stroke-width: 1.25;
    stroke-linejoin: round;
  }
  .sel {
    animation: sel-in 460ms var(--ease-spring);
  }
  .sel-spin {
    animation: orbit 12s linear infinite;
    transform-box: fill-box;
    transform-origin: center;
  }
  .pulse {
    animation: pulse 620ms cubic-bezier(0.4, 0, 0.2, 1) forwards;
  }
  .star[data-selected] .core {
    animation: pop 520ms var(--ease-spring);
  }
}
@keyframes flare {
  50% {
    opacity: 0.25;
    transform: scale(0.85);
  }
}
@keyframes sel-in {
  from {
    opacity: 0.2;
    transform: scale(1.6);
  }
}
@keyframes pulse {
  0% {
    opacity: 0.95;
    stroke-dashoffset: 0.18;
  }
  80% {
    opacity: 0.95;
  }
  100% {
    opacity: 0;
    stroke-dashoffset: -1;
  }
}
@keyframes pop {
  0% {
    transform: scale(1);
  }
  45% {
    transform: scale(1.7);
  }
  100% {
    transform: scale(1.25);
  }
}
@keyframes orbit {
  to {
    transform: rotate(360deg);
  }
}
.glyph {
  width: 0.875rem;
  height: 0.875rem;
  overflow: visible;
}
.g-core {
  fill: var(--star-live);
}
.g-trust {
  stroke: var(--success);
  stroke-width: 1.25;
}
.g-platform {
  stroke: var(--accent);
  stroke-width: 1.25;
}
.g-platform-link {
  stroke: var(--accent);
  stroke-opacity: 0.7;
  stroke-width: 1.75;
  stroke-dasharray: 1 3;
  stroke-linecap: round;
}
.g-store {
  stroke: var(--star-link);
  stroke-width: 1.5;
  stroke-dasharray: 3 2.5;
}
.g-broken {
  stroke: var(--danger);
  stroke-width: 1.5;
  stroke-dasharray: 1.5 2.5;
}
</style>
