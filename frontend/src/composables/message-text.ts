import type {
  CliRequestStatus,
  CrossRequestStatus,
  MessageDTO,
  MessageKind
} from "@api/types";
import type { RouteLocationRaw } from "vue-router";
import { cliRequestTone } from "@utils/cli-request";

type Tone = "accent" | "warn" | "danger" | "success" | "muted";

const LOOKS: Record<MessageKind, [icon: string, tone: Tone]> = {
  CLI_REQUEST: ["pi-key", "accent"],
  CROSS_REQUEST: ["pi-arrow-right-arrow-left", "accent"],
  CROSS_APPROVED: ["pi-check", "success"],
  CROSS_REJECTED: ["pi-times", "danger"],
  SSL_EXPIRING: ["pi-clock", "warn"],
  CA_EXPIRING: ["pi-clock", "warn"],
  TOKEN_EXPIRING: ["pi-clock", "warn"],
  PASSWORD_CHANGED: ["pi-lock", "accent"],
  PASSWORD_RESET: ["pi-lock", "warn"],
  PASSKEY_ADDED: ["pi-shield", "accent"],
  PASSKEY_REMOVED: ["pi-shield", "warn"],
  ROLE_CHANGED: ["pi-user", "accent"],
  APP_AUTHORIZED: ["pi-link", "accent"],
  SESSION_REUSED: ["pi-exclamation-triangle", "danger"],
  APP_REUSED: ["pi-exclamation-triangle", "danger"],
  CA_BOUND: ["pi-building-columns", "success"],
  CA_UNBOUND: ["pi-building-columns", "muted"],
  CA_DISABLED: ["pi-ban", "warn"],
  CA_ENABLED: ["pi-building-columns", "success"],
  CA_REVOKED: ["pi-ban", "danger"],
  ANNOUNCEMENT: ["pi-megaphone", "accent"]
};

const crossTone = (s: CrossRequestStatus): Tone =>
  s === "PENDING"
    ? "warn"
    : s === "APPROVED"
      ? "accent"
      : s === "USED"
        ? "success"
        : s === "REJECTED"
          ? "danger"
          : "muted";

/** What a message says and where it leads, in the current language */
export const useMessageText = () => {
  const { t, fmtDate } = useI18n();
  const { roleName } = useUserStore();

  const cliTitle = (names: string[] = []) =>
    t(names.length > 1 ? "messages.cliTitleMany" : "messages.cliTitle", {
      name: names[0] ?? t("common.unknown"),
      n: names.length
    });

  const title = ({ kind, data }: MessageDTO): string => {
    switch (kind) {
      case "CLI_REQUEST":
        return cliTitle(data.names);
      case "CROSS_REQUEST":
        return t("messages.crossTitle", {
          by: data.by,
          subject: data.subject
        });
      case "CROSS_REJECTED":
        return t(
          data.withdrawn
            ? "messages.kinds.CROSS_WITHDRAWN"
            : "messages.kinds.CROSS_REJECTED",
          { by: data.by, subject: data.subject }
        );
      case "SSL_EXPIRING":
        return t(
          data.step === 0
            ? "messages.kinds.SSL_EXPIRED"
            : "messages.kinds.SSL_EXPIRING",
          { name: data.name }
        );
      case "CA_EXPIRING":
        return t(
          data.step === 0
            ? "messages.kinds.CA_EXPIRED"
            : "messages.kinds.CA_EXPIRING",
          { name: data.name }
        );
      case "PASSWORD_RESET":
        return t(
          data.passkeys
            ? "messages.kinds.PASSWORD_RESET_PASSKEYS"
            : "messages.kinds.PASSWORD_RESET"
        );
      case "PASSKEY_REMOVED":
        return data.by
          ? t("messages.kinds.PASSKEYS_REMOVED")
          : t("messages.kinds.PASSKEY_REMOVED", { name: data.name ?? "—" });
      case "ROLE_CHANGED":
        return t("messages.kinds.ROLE_CHANGED", {
          from: roleName(data.from ?? null) ?? "—",
          to: roleName(data.to ?? null) ?? "—"
        });
      case "ANNOUNCEMENT":
        return data.title ?? "";
      default:
        return t(`messages.kinds.${kind}`, {
          name: data.name ?? t("common.unknown"),
          by: data.by,
          subject: data.subject
        });
    }
  };

  /** Second line, the parts separated by dots */
  const detail = ({ kind, category, data }: MessageDTO): string => {
    const parts: (string | null | undefined)[] = [];
    if (kind === "CLI_REQUEST") {
      parts.push(data.host ?? t("common.unknown"), data.code);
    } else if (kind === "CROSS_REQUEST") {
      parts.push(
        t("messages.crossDetail", { issuer: data.issuer, days: data.days }),
        data.note
      );
    } else if (category === "REQUEST") {
      parts.push(data.note);
    } else if (category === "EXPIRY" && data.until) {
      parts.push(
        t(
          data.step === 0
            ? "messages.details.expiredAt"
            : "messages.details.until",
          { date: fmtDate(data.until) }
        )
      );
    } else if (category !== "ANNOUNCEMENT") {
      parts.push(
        data.by && t("messages.byUser", { by: data.by }),
        data.ip && t("messages.fromIp", { ip: data.ip })
      );
      if (
        kind === "SESSION_REUSED" ||
        kind === "APP_REUSED" ||
        kind === "CA_DISABLED" ||
        kind === "CA_REVOKED"
      ) {
        parts.push(t(`messages.details.${kind}`));
      } else if (
        kind === "PASSWORD_CHANGED" ||
        kind === "PASSKEY_ADDED" ||
        kind === "APP_AUTHORIZED"
      ) {
        parts.push(t("messages.notYou"));
      }
    } else {
      parts.push(data.by);
    }
    return parts.filter(Boolean).join(" · ");
  };

  const status = (m: MessageDTO): { label: string; tone: Tone } | undefined => {
    if (m.status === null) {
      return undefined;
    }
    if (m.kind === "CLI_REQUEST") {
      const s = m.status as CliRequestStatus;
      return { label: t(`cli.status.${s}`), tone: cliRequestTone(s) };
    }
    const s = m.status as CrossRequestStatus;
    return { label: t(`cross.status.${s}`), tone: crossTone(s) };
  };

  const look = (m: MessageDTO) => {
    const [icon, tone] = LOOKS[m.kind];
    return {
      icon,
      tone:
        m.category === "EXPIRY" && m.data.step === 0
          ? ("danger" as const)
          : tone
    };
  };

  /** The page to deal with it */
  const target = ({
    kind,
    category,
    refId
  }: MessageDTO): RouteLocationRaw | undefined => {
    switch (kind) {
      case "CLI_REQUEST":
        return { path: "/dashboard/cli-requests", query: { request: refId } };
      case "SSL_EXPIRING":
        return { path: "/dashboard/certificates/ssl", query: { q: refId } };
      case "TOKEN_EXPIRING":
      case "APP_AUTHORIZED":
      case "APP_REUSED":
        return "/dashboard/account/integrations";
      case "ROLE_CHANGED":
        return "/dashboard/account/profile";
      case "CA_UNBOUND":
      case "ANNOUNCEMENT":
        return undefined;
    }
    switch (category) {
      case "REQUEST":
        return "/dashboard/cross-signing";
      case "ACCOUNT":
        return "/dashboard/account/security";
      default:
        return { path: "/dashboard/certificates/ca", query: { q: refId } };
    }
  };

  return { title, detail, status, look, target };
};
