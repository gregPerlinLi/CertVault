import type { Directive } from "vue";

// v-auto-height: animates the element's height when its single child changes size.
// The element should clip its overflow (e.g. `overflow-hidden`). Width changes
// (viewport resizes) are applied immediately.
const EASE = "cubic-bezier(0.22, 1, 0.36, 1)";
const cleanups = new WeakMap<HTMLElement, () => void>();

const reduced = () =>
  window.matchMedia("(prefers-reduced-motion: reduce)").matches;

export const vAutoHeight: Directive<HTMLElement> = {
  mounted(el) {
    let observed: Element | null = null;
    let width = -1;
    let height = el.getBoundingClientRect().height;
    let anim: Animation | null = null;

    const ro = new ResizeObserver(([entry]) => {
      const w = Math.round(entry.contentRect.width);
      const resized = w !== width;
      width = w;
      // Height shown right now: mid-animation or the last settled one
      const from = anim ? el.getBoundingClientRect().height : height;
      anim?.cancel();
      anim = null;
      const to = el.getBoundingClientRect().height;
      height = to;
      if (resized || reduced() || !el.isConnected || Math.abs(from - to) < 1) {
        return;
      }
      anim = el.animate([{ height: `${from}px` }, { height: `${to}px` }], {
        duration: Math.min(240 + Math.abs(to - from) * 0.3, 480),
        easing: EASE
      });
      anim.onfinish = () => (anim = null);
    });

    const observe = () => {
      const child = el.firstElementChild;
      if (child !== observed) {
        if (observed) {
          ro.unobserve(observed);
        }
        observed = child;
        width = -1;
        if (child) {
          ro.observe(child);
        }
      }
    };
    observe();
    // The child can be replaced (async components, v-if)
    const mo = new MutationObserver(observe);
    mo.observe(el, { childList: true });

    cleanups.set(el, () => {
      ro.disconnect();
      mo.disconnect();
      anim?.cancel();
    });
  },
  unmounted(el) {
    cleanups.get(el)?.();
    cleanups.delete(el);
  }
};
