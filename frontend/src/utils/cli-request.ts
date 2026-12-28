import type { CliRequestStatus } from "@api/types";

/** Tone of the StatusPill */
export const cliRequestTone = (s: CliRequestStatus) =>
  s === "PENDING"
    ? "warn"
    : s === "APPROVED"
      ? "accent"
      : s === "COLLECTED"
        ? "success"
        : s === "REJECTED"
          ? "danger"
          : "muted";
