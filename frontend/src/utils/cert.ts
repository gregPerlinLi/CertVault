import type { CaInfoDTO, CertInfoDTO, RevocationReason } from "@api/types";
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

/** i18n key of an RFC 5280 CRLReason code */
export const revocationReasonKey = (code?: number | null): MessageKey =>
  `revoke.reasons.r${(code ?? 0) as RevocationReason}`;

/** Something with an expiry date on the dashboard; cross certificates carry the name and dates only */
export type RunwayItem =
  | { variant: "ca"; data: CaInfoDTO }
  | { variant: "ssl"; data: CertInfoDTO }
  | {
      variant: "cross";
      data: {
        uuid: string;
        comment: string;
        notBefore: string;
        notAfter: string;
      };
    };
