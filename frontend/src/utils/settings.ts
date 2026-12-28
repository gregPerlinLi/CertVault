import type { SystemSettingDTO } from "@api/types";
import type { MessageKey } from "@/composables/i18n";

export const DURATION_UNITS = ["s", "m", "h", "d"] as const;
export type DurationUnit = (typeof DURATION_UNITS)[number];
const SECONDS: Record<DurationUnit, number> = {
  s: 1,
  m: 60,
  h: 3600,
  d: 86400
};

/** "15m" → 15 and m; the amount is null while the field is empty */
export const parseDuration = (value: string) => {
  const m = /^(\d*)([smhd])$/.exec(value);
  return {
    amount: m?.[1] ? Number(m[1]) : null,
    unit: (m?.[2] ?? "m") as DurationUnit
  };
};

/** Largest unit without a remainder */
const formatSeconds = (s: number) => {
  const unit =
    [...DURATION_UNITS].reverse().find((u) => s % SECONDS[u] === 0) ?? "s";
  return { n: s / SECONDS[unit], unit };
};

type Translate = (
  key: MessageKey,
  params?: Record<string, string | number>
) => string;

/** Problems visible without asking the server, which checks everything again */
export const settingProblem = (
  s: SystemSettingDTO,
  value: string,
  t: Translate
) => {
  if (s.type !== "INTEGER" && s.type !== "DURATION") {
    return undefined;
  }
  const { amount, unit } = parseDuration(value);
  const n =
    s.type === "INTEGER"
      ? value === ""
        ? null
        : Number(value)
      : amount === null
        ? null
        : amount * SECONDS[unit];
  if (n !== null && n >= (s.min ?? 0) && n <= (s.max ?? Infinity)) {
    return undefined;
  }
  const show = (v: number) => {
    if (s.type === "INTEGER") {
      return String(v);
    }
    const f = formatSeconds(v);
    return `${f.n} ${t(`settings.units.${f.unit}`)}`;
  };
  return t("settings.range", { min: show(s.min ?? 0), max: show(s.max ?? 0) });
};

/** Messages of a setting: "auth.jwt.access-token-ttl" → settings.items.auth_jwt_access_token_ttl */
export const settingText = (key: string) => {
  const base = `settings.items.${key.replace(/[.-]/g, "_")}`;
  return {
    label: `${base}.label` as MessageKey,
    desc: `${base}.desc` as MessageKey
  };
};
