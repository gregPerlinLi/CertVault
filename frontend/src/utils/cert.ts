import type {
  CaInfoDTO,
  CertDetailDTO,
  CertInfoDTO,
  PrivkeyDetailDTO
} from "@api/types";
import type { MessageKey } from "@/composables/i18n";

export type CertPhase = "pending" | "expired" | "expiring" | "live";

export const DAY = 86_400_000;
export const EXPIRING_DAYS = 30;

export const daysLeft = (c: Pick<CertInfoDTO, "notAfter">, now = Date.now()) =>
  Math.floor((new Date(c.notAfter).getTime() - now) / DAY);

export const certPhase = (
  c: Pick<CertInfoDTO, "notBefore" | "notAfter">,
  now = Date.now()
): CertPhase => {
  if (new Date(c.notBefore).getTime() > now) {
    return "pending";
  }
  const left = new Date(c.notAfter).getTime() - now;
  if (left < 0) {
    return "expired";
  }
  if (left < EXPIRING_DAYS * DAY) {
    return "expiring";
  }
  return "live";
};

/** Fraction of lifetime remaining, 0..1 */
export const lifeLeft = (
  c: Pick<CertInfoDTO, "notBefore" | "notAfter">,
  now = Date.now()
) => {
  const start = new Date(c.notBefore).getTime();
  const end = new Date(c.notAfter).getTime();
  if (end <= start) {
    return 0;
  }
  return Math.min(1, Math.max(0, (end - now) / (end - start)));
};

export const isCa = (c: CaInfoDTO | CertInfoDTO): c is CaInfoDTO =>
  "parentCa" in c;

export interface DetailRow {
  label: string;
  value: string;
  long?: boolean;
}

type Translate = (key: MessageKey) => string;

export const certDetailRows = (d: CertDetailDTO, t: Translate) => {
  const rows: DetailRow[] = [
    { label: t("info.subject"), value: d.subject },
    { label: t("info.issuer"), value: d.issuer },
    { label: t("info.serial"), value: d.serialNumber }
  ];
  const pk = d.publicKey;
  if (pk.modulus) {
    rows.push({ label: t("info.modulus"), value: pk.modulus, long: true });
  }
  if (pk.publicExponent) {
    rows.push({ label: t("info.exponent"), value: pk.publicExponent });
  }
  if (pk.q) {
    rows.push({
      label: t("info.eccQ"),
      value: `X: ${pk.q.x}\nY: ${pk.q.y}\nCoordinate System: ${pk.q.coordinateSystem}`,
      long: true
    });
  }
  if (pk.w) {
    rows.push({
      label: t("info.eccW"),
      value: `Affine X: ${pk.w.affineX}\nAffine Y: ${pk.w.affineY}`,
      long: true
    });
  }
  if (pk.point) {
    rows.push({
      label: t("info.edPoint"),
      value: `Y: ${pk.point.y}\nX Odd: ${pk.point.xodd}`,
      long: true
    });
  }
  rows.push(
    { label: t("info.encoded"), value: pk.encoded, long: true },
    { label: t("info.format"), value: pk.format },
    { label: t("info.params"), value: pk.params ?? "null" },
    {
      label: t("info.extensions"),
      value: JSON.stringify(d.extensions, undefined, 2),
      long: true
    }
  );
  return rows;
};

export const privkeyDetailRows = (d: PrivkeyDetailDTO, t: Translate) => {
  const rows: DetailRow[] = [
    { label: t("info.algorithm"), value: d.algorithm },
    { label: t("info.format"), value: d.format }
  ];
  const k = d.privkey;
  if (k?.modulus) {
    rows.push({ label: t("info.modulus"), value: k.modulus, long: true });
  }
  if (k?.publicExponent) {
    rows.push({ label: t("info.exponent"), value: k.publicExponent });
  }
  if (k?.privateExponent) {
    rows.push({
      label: t("tools.privateExponent"),
      value: k.privateExponent,
      long: true
    });
  }
  if (k?.prime) {
    rows.push({
      label: t("tools.primes"),
      value: `p: ${k.prime.p}\nq: ${k.prime.q}\ndP: ${k.prime.exponentP}\ndQ: ${k.prime.exponentQ}`,
      long: true
    });
  }
  if (k?.coefficient) {
    rows.push({
      label: t("tools.coefficient"),
      value: k.coefficient,
      long: true
    });
  }
  if (k?.curveName) {
    rows.push({ label: t("tools.curve"), value: k.curveName });
  }
  if (k?.d) {
    rows.push({ label: t("tools.eccD"), value: k.d, long: true });
  }
  if (k?.q) {
    rows.push({
      label: t("tools.eccPublic"),
      value: `X: ${k.q.x}\nY: ${k.q.y}`,
      long: true
    });
  }
  if (k?.point) {
    rows.push({
      label: t("info.edPoint"),
      value: `X: ${k.point.x}\nY Odd: ${k.point.yodd}`,
      long: true
    });
  }
  rows.push({ label: t("info.encoded"), value: d.encoded, long: true });
  return rows;
};
