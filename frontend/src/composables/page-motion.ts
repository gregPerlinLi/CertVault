// Animates paginated rows: rows slide in from the paging direction on page change,
// and only the added rows fade in when the page size grows.
const EASE = "cubic-bezier(0.22, 1, 0.36, 1)";

export const usePageMotion = (opts: {
  target: () => Element | null | undefined;
  first: () => number;
  rows: () => number;
  data: () => unknown;
  loading?: () => boolean;
  selector?: string;
}) => {
  const selector =
    opts.selector ?? ".p-datatable-tbody > tr:not(.p-datatable-empty-message)";
  const motion = usePreferredReducedMotion();
  let pending: { dir: number; all: boolean } | null = null;
  let seen = new WeakSet<Element>();
  let leaving: Animation[] = [];

  const items = () =>
    Array.from(opts.target()?.querySelectorAll<HTMLElement>(selector) ?? []);
  const off = () => motion.value === "reduce";
  const cancelLeave = () => {
    leaving.forEach((a) => a.cancel());
    leaving = [];
  };

  watch(
    () => [opts.first(), opts.rows()] as const,
    ([first, rows], [oldFirst, oldRows]) => {
      if (rows !== oldRows) {
        pending = { dir: 0, all: false };
        return;
      }
      const dir = first > oldFirst ? 1 : -1;
      pending = { dir, all: true };
      if (off()) {
        return;
      }
      cancelLeave();
      leaving = items().map((el) =>
        el.animate(
          [
            { opacity: 1, transform: "none" },
            { opacity: 0.25, transform: `translateX(${-dir * 12}px)` }
          ],
          { duration: 180, easing: EASE, fill: "forwards" }
        )
      );
    }
  );

  if (opts.loading) {
    watch(opts.loading, (loading) => {
      if (!loading) {
        nextTick(cancelLeave);
      }
    });
  }

  watch(
    opts.data,
    () => {
      const els = items();
      const kind = pending;
      pending = null;
      cancelLeave();
      if (!off()) {
        const targets = kind?.all ? els : els.filter((el) => !seen.has(el));
        targets.forEach((el, i) => {
          const dx = kind?.dir ? kind.dir * 24 : 0;
          const dy = kind?.dir ? 0 : 6;
          el.animate(
            [
              { opacity: 0, transform: `translate(${dx}px, ${dy}px)` },
              { opacity: 1, transform: "none" }
            ],
            {
              duration: 340,
              delay: Math.min(i * 22, 240),
              easing: EASE,
              fill: "backwards"
            }
          );
        });
      }
      seen = new WeakSet(els);
    },
    { flush: "post" }
  );
};
