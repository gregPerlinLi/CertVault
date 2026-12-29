import en from "@/i18n/en";
import zh from "@/i18n/zh";

export type Locale = "en" | "zh-CN";

type Leaves<T, P extends string = ""> = {
  [K in keyof T & string]: T[K] extends string
    ? `${P}${K}`
    : Leaves<T[K], `${P}${K}.`>;
}[keyof T & string];
export type MessageKey = Leaves<typeof en>;

const dictionaries: Record<Locale, unknown> = { en, "zh-CN": zh };

const detect = (): Locale =>
  navigator.languages.some((l) => l.toLowerCase().startsWith("zh"))
    ? "zh-CN"
    : "en";

const lookup = (dict: unknown, key: string): string | undefined => {
  let cur: any = dict;
  for (const part of key.split(".")) {
    cur = cur?.[part];
    if (cur === undefined) {
      return undefined;
    }
  }
  return typeof cur === "string" ? cur : undefined;
};

export const useI18n = createGlobalState(() => {
  const stored = useStorage<Locale | "">("certvault-locale", "");
  const locale = computed<Locale>({
    get: () => (stored.value === "" ? detect() : stored.value),
    set: (v) => (stored.value = v)
  });

  watchEffect(() => {
    document.documentElement.lang = locale.value;
  });

  const { name } = useBranding();

  /** {app} is the name of this installation */
  const t = (
    key: MessageKey,
    params?: Record<string, string | number | null | undefined>
  ) => {
    const raw =
      lookup(dictionaries[locale.value], key) ?? lookup(en, key) ?? key;
    return raw.replace(/\{(\w+)\}/g, (m, p) =>
      String(params?.[p] ?? (p === "app" ? name.value : m))
    );
  };

  /** A text in every language, for searching: "audit" also finds 审计日志 */
  const tAll = (key: MessageKey) =>
    Object.values(dictionaries)
      .map((d) => lookup(d, key) ?? "")
      .join(" ");

  const toDate = (v: string | number | Date) => {
    let d = new Date(v);
    if (Number.isNaN(d.getTime()) && typeof v === "string") {
      d = new Date(v.replace(" ", "T"));
    }
    return Number.isNaN(d.getTime()) ? null : d;
  };
  const fmtDate = (v: string | number | Date | null | undefined) =>
    v === null || v === undefined
      ? "—"
      : (toDate(v)?.toLocaleDateString(locale.value, {
          year: "numeric",
          month: "short",
          day: "numeric"
        }) ?? String(v));
  const fmtDateTime = (v: string | number | Date | null | undefined) =>
    v === null || v === undefined
      ? "—"
      : (toDate(v)?.toLocaleString(locale.value, {
          year: "numeric",
          month: "short",
          day: "numeric",
          hour: "2-digit",
          minute: "2-digit"
        }) ?? String(v));
  const fmtNumber = (v: number | null | undefined) =>
    v === null || v === undefined ? "—" : v.toLocaleString(locale.value);
  const fmtRelative = (v: string | number | Date) => {
    const diff = new Date(v).getTime() - Date.now();
    const rtf = new Intl.RelativeTimeFormat(locale.value, { numeric: "auto" });
    const abs = Math.abs(diff);
    if (abs < 3600_000) {
      return rtf.format(Math.round(diff / 60_000), "minute");
    }
    if (abs < 86400_000) {
      return rtf.format(Math.round(diff / 3600_000), "hour");
    }
    return rtf.format(Math.round(diff / 86400_000), "day");
  };

  return { locale, t, tAll, fmtDate, fmtDateTime, fmtNumber, fmtRelative };
});
