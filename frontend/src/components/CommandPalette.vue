<script setup lang="ts">
// Everything by keyboard: actions, pages, certificates and CAs in one list below a search field.
// The focus stays in the field; the arrow keys move the selection.
import type { CaInfoDTO, CertInfoDTO } from "@api/types";
import type { MessageKey } from "@/composables/i18n";
import type { ThemeMode } from "@/composables/theme";
import { getAllCaInfo } from "@api/admin/cert/ca";
import { getAllBindedCaInfo } from "@api/user/cert/ca";
import { getAllSslCertInfo } from "@api/user/cert/ssl";
import { certPhase } from "@utils/cert";

/* Constants */
/** Certificates and CAs shown of each kind */
const LIMIT = 5;

/* Types */
interface Item {
  id: string;
  icon: string;
  label: string;
  /** What the search looks at; certificates are searched by the server */
  search?: string;
  hint?: string;
  tone?: "warn" | "danger";
  /** A page opens at once, everything else once the palette is gone */
  to?: string | { path: string; query: Record<string, string> };
  run?: () => void;
}
interface Group {
  label: MessageKey;
  items: Item[];
}
type Variant = "ca" | "ssl";

/* Services */
const route = useRoute();
const router = useRouter();
const { t, tAll, locale, fmtDate, fmtNumber } = useI18n();
const { preference, setPreference } = useTheme();
const { pinned, toggle: toggleSidebar } = useSidebar();
const { visible: aboutOpen } = useAbout();
const { groups: pages } = useNavigation();
const { visible, changes, matchesShortcut } = useCommandPalette();
const { trySignOut } = useSignOut();
const { isAdmin, isSuperadmin } = useUserStore();
const hasSidebar = useMediaQuery("(min-width: 1024px)");

/* Reactives */
const query = ref("");
const selected = ref(0);
const field = useTemplateRef<HTMLInputElement>("field");
const list = useTemplateRef<HTMLElement>("list");
const dialog = reactive({
  target: undefined as CaInfoDTO | CertInfoDTO | undefined,
  variant: "ssl" as Variant,
  info: false,
  reqSsl: false,
  reqCa: false,
  importCa: false
});

/* Certificates and CAs, found by the server */
const none = () => ({
  ssl: [] as CertInfoDTO[],
  sslTotal: 0,
  ca: [] as CaInfoDTO[],
  caTotal: 0
});
const found = ref(none());
const searching = ref(false);
const failed = ref(false);
let abort: AbortController | undefined;
/** Enter was pressed while the list still showed the certificates of an earlier search */
let runWhenFound = false;

const isPrivileged = computed(() => isAdmin.value || isSuperadmin.value);
const keyword = computed(() => query.value.trim());

const search = async () => {
  abort?.abort();
  if (!visible.value || keyword.value === "") {
    return;
  }
  const own = (abort = new AbortController());
  const params = {
    page: 1,
    limit: LIMIT,
    keyword: keyword.value,
    abort: { signal: own.signal }
  };
  const [ssl, ca] = await Promise.allSettled([
    getAllSslCertInfo(params),
    (isPrivileged.value ? getAllCaInfo : getAllBindedCaInfo)(params)
  ]);
  if (own.signal.aborted) {
    return;
  }
  const sslPage = ssl.status === "fulfilled" ? ssl.value : undefined;
  const caPage = ca.status === "fulfilled" ? ca.value : undefined;
  found.value = {
    ssl: sslPage?.list ?? [],
    sslTotal: sslPage?.total ?? 0,
    ca: caPage?.list ?? [],
    caTotal: caPage?.total ?? 0
  };
  failed.value = !sslPage || !caPage;
  searching.value = false;
  if (runWhenFound) {
    runWhenFound = false;
    run(current.value);
  }
};
watch(keyword, (k) => {
  selected.value = 0;
  runWhenFound = false;
  failed.value = false;
  searching.value = k !== "";
  if (k === "") {
    abort?.abort();
    found.value = none();
  }
});
watchDebounced(keyword, search, { debounce: 200 });

/* Commands */
const themes: { mode: ThemeMode; label: MessageKey; icon: string }[] = [
  { mode: "auto", label: "header.themeAuto", icon: "pi-desktop" },
  { mode: "light", label: "header.themeLight", icon: "pi-sun" },
  { mode: "dark", label: "header.themeDark", icon: "pi-moon" }
];
const command = (
  label: MessageKey,
  icon: string,
  what: Pick<Item, "to" | "run" | "hint">
): Item => ({ id: label, icon, label: t(label), search: tAll(label), ...what });

const commands = computed<Group[]>(() => [
  {
    label: "palette.actions",
    items: [
      command("dashboard.actions.requestSsl", "pi-plus", {
        run: () => (dialog.reqSsl = true)
      }),
      ...(isPrivileged.value
        ? [
            command("dashboard.actions.requestCa", "pi-building-columns", {
              run: () => (dialog.reqCa = true)
            }),
            command("dashboard.actions.importCa", "pi-upload", {
              run: () => (dialog.importCa = true)
            })
          ]
        : [])
    ]
  },
  {
    label: "palette.goTo",
    items: pages.value
      .flatMap((g) => g.items.map((i) => ({ ...i, group: g.label })))
      .filter((i) => i.to !== route.path)
      .map((i) =>
        command(i.label, i.icon, {
          to: i.to,
          hint: i.group === "nav.overview" ? undefined : t(i.group)
        })
      )
  },
  {
    label: "palette.interface",
    items: [
      ...themes
        .filter(({ mode }) => mode !== preference.value)
        .map(({ mode, label, icon }) =>
          command(label, icon, { run: () => setPreference(mode) })
        ),
      command("header.switchLang", "pi-language", {
        run: () => (locale.value = locale.value === "zh-CN" ? "en" : "zh-CN")
      }),
      ...(hasSidebar.value
        ? [
            command(pinned.value ? "nav.float" : "nav.pin", "pi-thumbtack", {
              run: toggleSidebar
            })
          ]
        : []),
      command("nav.apiDocs", "pi-book", {
        run: () =>
          window.open("/swagger-ui/index.html", "_blank", "noopener,noreferrer")
      }),
      command("about.title", "pi-info-circle", {
        run: () => (aboutOpen.value = true)
      }),
      command("auth.signOut", "pi-sign-out", { run: trySignOut })
    ]
  }
]);

/* Results */
const state = (c: CaInfoDTO | CertInfoDTO): Pick<Item, "hint" | "tone"> => {
  if (c.revokedAt) {
    return { hint: t("cert.status.revoked"), tone: "danger" };
  }
  if ("available" in c && !c.available) {
    return { hint: t("cert.status.disabled"), tone: "danger" };
  }
  switch (certPhase(c)) {
    case "expired":
      return { hint: t("cert.status.expired"), tone: "danger" };
    case "expiring":
      return { hint: t("cert.status.expiring"), tone: "warn" };
    case "pending":
      return { hint: t("cert.status.notYet") };
    default:
      return { hint: fmtDate(c.notAfter) };
  }
};
const results = (
  variant: Variant,
  data: (CaInfoDTO | CertInfoDTO)[],
  total: number
): Item[] => {
  const items: Item[] = data.map((c) => ({
    id: `${variant}:${c.uuid}`,
    icon: variant === "ca" ? "pi-building-columns" : "pi-verified",
    label: c.comment || c.uuid,
    ...state(c),
    run: () => {
      dialog.variant = variant;
      dialog.target = c;
      dialog.info = true;
    }
  }));
  if (total > data.length) {
    items.push({
      id: `${variant}:all`,
      icon: "pi-arrow-right",
      label: t("palette.all", { n: fmtNumber(total) }),
      to: {
        path: `/dashboard/certificates/${variant}`,
        query: { q: keyword.value }
      }
    });
  }
  return items;
};
const groups = computed<Group[]>(() => {
  const words = keyword.value.toLowerCase().split(/\s+/).filter(Boolean);
  const matching = commands.value.map((g) => ({
    ...g,
    items: g.items.filter((i) =>
      words.every((w) => i.search!.toLowerCase().includes(w))
    )
  }));
  const { ssl, sslTotal, ca, caTotal } = found.value;
  return [
    ...matching,
    { label: "nav.sslCerts" as const, items: results("ssl", ssl, sslTotal) },
    { label: "nav.caCerts" as const, items: results("ca", ca, caTotal) }
  ].filter((g) => g.items.length > 0);
});
const items = computed(() => groups.value.flatMap((g) => g.items));
const current = computed(() => items.value[selected.value]);
const optionId = (item: Item) => `palette-${item.id}`;
watch(items, (all) => {
  selected.value = Math.max(0, Math.min(selected.value, all.length - 1));
});

/* Selection */
const move = (by: number) => {
  const n = items.value.length;
  if (n === 0) {
    return;
  }
  selected.value = (selected.value + by + n) % n;
  nextTick(() => {
    if (selected.value === 0) {
      // Also show the heading of the first group
      list.value?.scrollTo({ top: 0 });
      return;
    }
    list.value
      ?.querySelector("[aria-selected='true']")
      ?.scrollIntoView({ block: "nearest" });
  });
};
let pending: (() => void) | undefined;
const run = (item: Item | undefined) => {
  if (!item || !visible.value) {
    return;
  }
  pending = item.run;
  visible.value = false;
  if (item.to) {
    // The page takes the focus
    opener = null;
    void router.push(item.to);
  }
};
const onKey = (ev: KeyboardEvent) => {
  // Keys that belong to an input method, such as Enter to accept Chinese characters
  if (ev.isComposing || ev.keyCode === 229) {
    return;
  }
  if (ev.key === "ArrowDown" || ev.key === "ArrowUp") {
    ev.preventDefault();
    move(ev.key === "ArrowDown" ? 1 : -1);
  } else if (ev.key === "Enter") {
    ev.preventDefault();
    // Commands are up to date at once, certificates only after the search
    if (searching.value && current.value?.search === undefined) {
      runWhenFound = true;
    } else {
      run(current.value);
    }
  }
};

/* Opening and closing */
let opener: HTMLElement | null = null;
watch(visible, (v) => {
  if (v) {
    opener = document.activeElement as HTMLElement | null;
    query.value = "";
    selected.value = 0;
  } else {
    abort?.abort();
  }
});
const onHidden = () => {
  const action = pending;
  pending = undefined;
  opener?.focus({ preventScroll: true });
  opener = null;
  action?.();
  if (action) {
    // Dialogs leave the focus where it was; keyboard users go on inside the one that just opened
    setTimeout(() => {
      const opened = document.querySelector<HTMLElement>(".p-dialog");
      if (opened && !opened.contains(document.activeElement)) {
        opened.tabIndex = -1;
        opened.focus({ preventScroll: true });
      }
    }, 50);
  }
};
useEventListener(document, "keydown", (ev: KeyboardEvent) => {
  if (!matchesShortcut(ev)) {
    return;
  }
  ev.preventDefault();
  if (ev.repeat) {
    return;
  }
  // Another dialog may hold a half-filled form
  if (
    visible.value ||
    !document.querySelector(".p-dialog-mask, .p-drawer-mask")
  ) {
    visible.value = !visible.value;
  }
});
onBeforeUnmount(() => {
  abort?.abort();
  visible.value = false;
});
</script>

<template>
  <Dialog
    v-model:visible="visible"
    class="command-palette glass-dialog"
    position="top"
    :closable="false"
    :draggable="false"
    :pt="{ root: { 'aria-label': t('palette.title') } }"
    block-scroll
    close-on-escape
    dismissable-mask
    modal
    @after-hide="onHidden"
    @show="field?.focus()">
    <template #container>
      <div class="flex flex-col max-h-[inherit] min-h-0">
        <div class="border-b border-hairline flex gap-3 items-center px-5">
          <i
            class="pi text-ink-faint"
            :class="searching ? 'pi-spin pi-spinner' : 'pi-search'"
            aria-hidden="true"></i>
          <input
            ref="field"
            v-model="query"
            class="grow min-w-0 palette-field py-4 text-ink"
            aria-autocomplete="list"
            aria-controls="palette-list"
            aria-expanded="true"
            autocomplete="off"
            autofocus
            enterkeyhint="go"
            maxlength="100"
            role="combobox"
            spellcheck="false"
            type="text"
            :aria-activedescendant="current ? optionId(current) : undefined"
            :aria-label="t('palette.open')"
            :placeholder="t('palette.placeholder')"
            @keydown="onKey" />
          <Button
            class="-mr-2 shrink-0 sm:hidden"
            icon="pi pi-times"
            severity="secondary"
            variant="text"
            rounded
            :aria-label="t('common.close')"
            @click="visible = false"></Button>
        </div>

        <div ref="list" v-auto-height class="min-h-0 overflow-y-auto">
          <div class="p-2">
            <div
              id="palette-list"
              role="listbox"
              :aria-busy="searching"
              :aria-label="t('palette.title')">
              <div
                v-for="g in groups"
                :key="g.label"
                role="group"
                :aria-label="t(g.label)">
                <p
                  class="font-semibold pb-1 pt-2.5 px-3 text-[0.6875rem] text-ink-faint tracking-[0.08em] uppercase"
                  aria-hidden="true">
                  {{ t(g.label) }}
                </p>
                <div
                  v-for="i in g.items"
                  :id="optionId(i)"
                  :key="i.id"
                  class="palette-item"
                  role="option"
                  :aria-selected="i === current"
                  @click="run(i)"
                  @mousedown.prevent
                  @pointermove="selected = items.indexOf(i)">
                  <i class="pi shrink-0" :class="i.icon" aria-hidden="true"></i>
                  <span class="grow min-w-0 truncate">{{ i.label }}</span>
                  <span
                    v-if="i.hint"
                    class="num shrink-0 text-xs"
                    :class="
                      i.tone === 'danger'
                        ? 'text-danger'
                        : i.tone === 'warn'
                          ? 'text-warn'
                          : 'text-ink-faint'
                    "
                    >{{ i.hint }}</span
                  >
                </div>
              </div>
            </div>
            <p v-if="failed" class="px-3 py-3 text-danger text-sm">
              {{ t("palette.failed") }}
            </p>
            <p
              v-else-if="items.length === 0"
              class="px-3 py-8 text-center text-ink-muted text-sm">
              {{ t(searching ? "palette.searching" : "palette.empty") }}
            </p>
          </div>
        </div>

        <footer
          class="border-hairline border-t gap-4 hidden items-center px-5 py-2.5 sm:flex text-ink-faint text-xs"
          aria-hidden="true">
          <span><kbd>↑</kbd> <kbd>↓</kbd> {{ t("palette.select") }}</span>
          <span><kbd>Enter</kbd> {{ t("palette.run") }}</span>
          <span><kbd>Esc</kbd> {{ t("palette.close") }}</span>
        </footer>
        <p class="sr-only" aria-live="polite">
          {{
            keyword && !searching
              ? t("palette.results", { n: items.length })
              : ""
          }}
        </p>
      </div>
    </template>
  </Dialog>

  <!-- Dialogs of the commands -->
  <DispCertInfoDlg
    v-model:visible="dialog.info"
    :data="dialog.target"
    :variant="dialog.variant" />
  <ReqNewCertDlg
    v-model:visible="dialog.reqSsl"
    variant="ssl"
    @success="changes++" />
  <template v-if="isPrivileged">
    <ReqNewCertDlg
      v-model:visible="dialog.reqCa"
      variant="ca"
      @success="changes++" />
    <ImCaDlg v-model:visible="dialog.importCa" @success="changes++" />
  </template>
</template>

<style scoped>
.palette-field {
  background: none;
  border: 0;
  outline: none;
}
.palette-field::placeholder {
  color: var(--ink-faint);
}
.palette-item {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  padding: 0.55rem 0.75rem;
  border-radius: 14px;
  font-size: 0.875rem;
  color: var(--ink);
  cursor: pointer;
  scroll-margin-block: 0.5rem;
}
.palette-item .pi {
  color: var(--ink-muted);
}
.palette-item[aria-selected="true"] {
  background: var(--accent-soft);
}
.palette-item[aria-selected="true"] .pi {
  color: var(--accent);
}
kbd {
  padding: 0.05rem 0.35rem;
  border: 1px solid var(--hairline);
  border-radius: 6px;
  background: var(--well);
}
</style>

<style>
/* Hangs from the top, so it does not move while the list changes its length and stays above on-screen keyboards */
.p-dialog.command-palette {
  width: min(38rem, calc(100vw - 1.5rem));
  max-height: min(70dvh, 34rem);
  margin: max(12dvh, 0.75rem) 0 0;
}
@media (width < 40rem) {
  .p-dialog.command-palette {
    max-height: 60dvh;
    margin-top: max(0.75rem, env(safe-area-inset-top));
  }
}
</style>
