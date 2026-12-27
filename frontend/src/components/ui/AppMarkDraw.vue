<script setup lang="ts">
// The logo drawn as on the loading screen (#splash in index.html): lines first, then the colours, then a light that
// runs once along the outline. Plays when mounted; a custom logo fades in instead, as it does there
import { DEFAULT_LOGO } from "@/composables/branding";

/* Services */
const { logo } = useBranding();
</script>

<template>
  <span class="inline-block mark relative" aria-hidden="true">
    <span class="halo"></span>
    <AppMark v-if="logo !== DEFAULT_LOGO" class="fill h-full relative w-full" />
    <svg v-else class="h-full relative w-full" viewBox="0 0 24 24">
      <g transform="translate(3)">
        <g class="fill">
          <path
            d="M9,0l-9.7,4.4v6.5C-0.8,17,3.4,22.6,9,24c5.6-1.4,9.7-7,9.7-13.1V4.4L9,0z"
            fill="#4285f4" />
          <path
            d="M18.7,12c-0.1,0.8-0.2,1.6-0.4,2.2c-0.2,0.9-0.5,1.6-0.7,2.1c-0.1,0.3-0.2,0.5-0.3,0.7c-0.2,0.3-0.3,0.6-0.5,0.9c-0.4,0.7-0.8,1.2-1.2,1.7c-0.4,0.5-0.9,1-1.5,1.6c-0.6,0.5-0.7,0.7-1.4,1.1s-1.1,0.7-2.4,1.2C10,23.7,9.6,23.8,9,24l-3.2-4.4V6H9h4.7L18.7,12z"
            fill="#2879ea" />
        </g>
        <path
          class="badge fill"
          d="M9,3.3c3,0,5.4,2.4,5.4,5.5c0,1.8-0.8,3.4-2.2,4.4l0,6.5L9,16.6l-3.2,3.1l0-6.5c-1.3-1-2.2-2.6-2.2-4.4C3.6,5.7,6,3.3,9,3.3z M9,11.5c1.5,0,2.7-1.2,2.7-2.7S10.5,6,9,6S6.3,7.2,6.3,8.7S7.5,11.5,9,11.5z"
          fill="#fff" />
        <path
          class="line"
          d="M9,0l-9.7,4.4v6.5C-0.8,17,3.4,22.6,9,24c5.6-1.4,9.7-7,9.7-13.1V4.4L9,0z"
          pathLength="1" />
        <path
          class="badge-line line"
          d="M9,3.3c3,0,5.4,2.4,5.4,5.5c0,1.8-0.8,3.4-2.2,4.4l0,6.5L9,16.6l-3.2,3.1l0-6.5c-1.3-1-2.2-2.6-2.2-4.4C3.6,5.7,6,3.3,9,3.3z"
          pathLength="1" />
        <path
          class="badge-line hole line"
          d="M9,11.5c1.5,0,2.7-1.2,2.7-2.7S10.5,6,9,6S6.3,7.2,6.3,8.7S7.5,11.5,9,11.5z"
          pathLength="1" />
        <path
          class="light"
          d="M9,0l-9.7,4.4v6.5C-0.8,17,3.4,22.6,9,24c5.6-1.4,9.7-7,9.7-13.1V4.4L9,0z"
          pathLength="1" />
      </g>
    </svg>
  </span>
</template>

<style scoped>
.mark {
  --line: #1a62d1;
  --light: #7fb6ff;
  --halo: rgba(66, 133, 244, 0.22);
}
.app-dark .mark {
  --line: #84aff8;
  --light: #ffffff;
  --halo: rgba(66, 133, 244, 0.38);
}
svg {
  overflow: visible;
}
.halo {
  position: absolute;
  inset: -0.75rem;
  border-radius: 50%;
  background: radial-gradient(closest-side, var(--halo), transparent 92%);
}
/* Without motion only the finished logo is shown */
.line,
.light {
  fill: none;
  stroke: var(--line);
  stroke-width: 0.5;
  stroke-linecap: round;
  stroke-linejoin: round;
  opacity: 0;
}
.light {
  stroke: var(--light);
  stroke-dasharray: 0.14 0.86;
}
@media (prefers-reduced-motion: no-preference) {
  /* 150ms later than on the loading screen: the dialog opens first */
  .line {
    /* Slightly more than the length: no dot of the round cap before a line starts */
    stroke-dasharray: 1 1.1;
    animation:
      mark-draw 700ms cubic-bezier(0.35, 0.1, 0.25, 1) 150ms both,
      mark-out 400ms ease 1050ms forwards;
  }
  .badge-line {
    animation-duration: 550ms, 300ms;
    animation-delay: 400ms, 1050ms;
  }
  .hole {
    animation-delay: 550ms, 1050ms;
  }
  .fill {
    animation: mark-in 400ms ease 900ms both;
  }
  .badge {
    animation-delay: 1000ms;
  }
  img.fill {
    animation-delay: 150ms;
  }
  .halo {
    animation: mark-in 600ms ease 900ms both;
  }
  .light {
    animation: mark-light 1.8s linear 1350ms;
  }
}
@keyframes mark-draw {
  from {
    opacity: 1;
    stroke-dashoffset: 1.05;
  }
  to {
    opacity: 1;
    stroke-dashoffset: 0;
  }
}
@keyframes mark-in {
  from {
    opacity: 0;
  }
}
@keyframes mark-out {
  from {
    opacity: 1;
  }
  to {
    opacity: 0;
  }
}
@keyframes mark-light {
  0% {
    opacity: 0;
    stroke-dashoffset: 0;
  }
  15%,
  85% {
    opacity: 0.9;
  }
  100% {
    opacity: 0;
    stroke-dashoffset: -1;
  }
}
</style>
