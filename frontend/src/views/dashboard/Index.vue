<script setup lang="ts">
import type {
  CaInfoDTO,
  CertInfoDTO,
  CrossLinkDTO,
  LoginRecordDTO
} from "@api/types";
import { getCrossLinks } from "@api/admin/cert/cross";
import type { MessageKey } from "@/composables/i18n";
import { countAllUsrs, countRequestedCaCerts } from "@/api/admin/stats";
import { getAllCaInfo } from "@/api/admin/cert/ca";
import { countAllCaCerts, countAllSslCerts } from "@/api/superadmin/stats";
import { countBindedCa, countRequestedSslCerts } from "@/api/user/stats";
import { getAllBindedCaInfo } from "@/api/user/cert/ca";
import { getAllSslCertInfo } from "@/api/user/cert/ssl";
import { getUsrLoginRecs } from "@/api/user/user";
import { parseIpRegion } from "@/utils";
import type { RunwayItem } from "@utils/cert";
import { RouterLink } from "vue-router";

/* Constants */
const SAMPLE = 100;

/* Services */
const router = useRouter();
const { t, fmtNumber, fmtRelative } = useI18n();
const { error } = useNotify();
const { isActive, getSignal } = useAsyncGuard();

/* Stores */
const { displayName, isAdmin, isSuperadmin, getRoleClass } = useUserStore();

/* Reactive */
const busy = ref(false);
const loaded = ref(false);
const count = reactive({
  bindedCa: null as number | null,
  reqSsl: null as number | null,
  allUsr: null as number | null,
  reqCa: null as number | null,
  allCa: null as number | null,
  allSsl: null as number | null
});
const cas = ref<CaInfoDTO[]>([]);
const certs = ref<CertInfoDTO[]>([]);
const cross = ref<CrossLinkDTO[]>([]);
/** Fetched on their own: the sample above starts with those that expire last */
const due = reactive({ cas: [] as CaInfoDTO[], certs: [] as CertInfoDTO[] });
/** Cross-signing to renew */
const crossTarget = ref<CrossLinkDTO>();
const caTotal = ref(0);
const certTotal = ref(0);
const sessions = ref<LoginRecordDTO[]>([]);

const dialog = reactive({
  target: undefined as CaInfoDTO | CertInfoDTO | undefined,
  variant: "ssl" as "ca" | "ssl",
  info: false,
  renew: false,
  reqSsl: false,
  reqCa: false,
  importCa: false,
  cross: false
});

/* Computed */
const isPrivileged = computed(() => isAdmin.value || isSuperadmin.value);
const greeting = computed(() => {
  const h = new Date().getHours();
  const key: MessageKey =
    h < 12
      ? "dashboard.morning"
      : h < 18
        ? "dashboard.afternoon"
        : "dashboard.evening";
  return t(key, { name: "\u0000" }).split("\u0000");
});
const tiles = computed(() => {
  const ret: { key: MessageKey; value: number | null; to?: string }[] = [
    {
      key: "dashboard.stats.bindedCa",
      value: count.bindedCa,
      to: "/dashboard/certificates/ca"
    },
    {
      key: "dashboard.stats.reqSsl",
      value: count.reqSsl,
      to: "/dashboard/certificates/ssl"
    }
  ];
  if (isPrivileged.value) {
    ret.push(
      {
        key: "dashboard.stats.reqCa",
        value: count.reqCa,
        to: "/dashboard/certificates/ca"
      },
      {
        key: "dashboard.stats.allUsr",
        value: count.allUsr,
        to: "/dashboard/users"
      }
    );
  }
  if (isSuperadmin.value) {
    ret.push(
      { key: "dashboard.stats.allCa", value: count.allCa },
      { key: "dashboard.stats.allSsl", value: count.allSsl }
    );
  }
  return ret;
});
const runwayItems = computed<RunwayItem[]>(() => [
  ...due.cas
    .filter((c) => !c.revokedAt)
    .map((data) => ({ variant: "ca" as const, data })),
  ...due.certs
    .filter((c) => !c.revokedAt)
    .map((data) => ({ variant: "ssl" as const, data })),
  ...cross.value.map(({ certificate: c, subject, issuer }) => ({
    variant: "cross" as const,
    data: {
      uuid: c.uuid,
      comment: `${issuer.comment} → ${subject.comment}`,
      notBefore: c.notBefore,
      notAfter: c.notAfter
    }
  }))
]);
const truncated = computed(() =>
  caTotal.value > SAMPLE || certTotal.value > SAMPLE ? SAMPLE : null
);
const actions = computed(() => {
  const ret: {
    key: MessageKey;
    icon: string;
    primary?: boolean;
    run: () => void;
  }[] = [
    {
      key: "dashboard.actions.requestSsl",
      icon: "pi-plus",
      primary: true,
      run: () => (dialog.reqSsl = true)
    }
  ];
  if (isPrivileged.value) {
    ret.push(
      {
        key: "dashboard.actions.requestCa",
        icon: "pi-building-columns",
        run: () => (dialog.reqCa = true)
      },
      {
        key: "dashboard.actions.importCa",
        icon: "pi-upload",
        run: () => (dialog.importCa = true)
      },
      {
        key: "dashboard.actions.bindUsers",
        icon: "pi-link",
        run: () => router.push("/dashboard/binding")
      },
      {
        key: "dashboard.actions.manageUsers",
        icon: "pi-users",
        run: () => router.push("/dashboard/users")
      }
    );
  }
  ret.push(
    {
      key: "dashboard.actions.apiTokens",
      icon: "pi-key",
      run: () => router.push("/dashboard/account/integrations")
    },
    {
      key: "dashboard.actions.profile",
      icon: "pi-user-edit",
      run: () => router.push("/dashboard/account/profile")
    }
  );
  return ret;
});

/* Actions */
const canRenew = (variant: RunwayItem["variant"]) =>
  variant === "ssl" || isPrivileged.value;
const openInfo = (variant: "ca" | "ssl", data: CaInfoDTO | CertInfoDTO) => {
  dialog.variant = variant;
  dialog.target = data;
  dialog.info = true;
};
const openRenew = (variant: "ca" | "ssl", data: CaInfoDTO | CertInfoDTO) => {
  dialog.variant = variant;
  dialog.target = data;
  dialog.renew = true;
};
const openRunway = (item: RunwayItem) => {
  if (item.variant !== "cross") {
    openInfo(item.variant, item.data);
    return;
  }
  const link = cross.value.find((c) => c.certificate.uuid === item.data.uuid);
  const ca = cas.value.find(
    (c) => c.uuid === link?.subject.uuid || c.uuid === link?.issuer.uuid
  );
  if (ca) {
    openInfo("ca", ca);
  } else {
    router.push("/dashboard/cross-signing");
  }
};
const renewRunway = (item: RunwayItem) => {
  if (item.variant !== "cross") {
    openRenew(item.variant, item.data);
    return;
  }
  crossTarget.value = cross.value.find(
    (c) => c.certificate.uuid === item.data.uuid
  );
  dialog.cross = true;
};

const refresh = async () => {
  busy.value = true;
  const abort = { signal: getSignal(), timeout: 20000 };
  const listParams = {
    page: 1,
    limit: SAMPLE,
    orderBy: "status" as const,
    isAsc: false,
    abort
  };

  const dueParams = {
    page: 1,
    limit: SAMPLE,
    status: "due" as const,
    orderBy: "notAfter" as const,
    isAsc: true,
    abort
  };
  const getCas = isPrivileged.value ? getAllCaInfo : getAllBindedCaInfo;

  const jobs: Promise<unknown>[] = [
    countBindedCa({ abort }).then((v) => (count.bindedCa = v)),
    countRequestedSslCerts({ abort }).then((v) => (count.reqSsl = v)),
    getCas(listParams).then((p) => {
      cas.value = p.list ?? [];
      caTotal.value = p.total;
    }),
    getCas(dueParams).then((p) => (due.cas = p.list ?? [])),
    getAllSslCertInfo(dueParams).then((p) => (due.certs = p.list ?? [])),
    getAllSslCertInfo(listParams).then((p) => {
      certs.value = p.list ?? [];
      certTotal.value = p.total;
    }),
    getUsrLoginRecs({
      page: 1,
      limit: 5,
      orderBy: "loginTime",
      isAsc: false,
      abort
    }).then((p) => (sessions.value = p.list ?? []))
  ];
  if (isPrivileged.value) {
    jobs.push(
      countAllUsrs({ abort }).then((v) => (count.allUsr = v)),
      countRequestedCaCerts({ abort }).then((v) => (count.reqCa = v)),
      getCrossLinks({ abort }).then((v) => (cross.value = v))
    );
  }
  if (isSuperadmin.value) {
    jobs.push(
      countAllCaCerts({ abort }).then((v) => (count.allCa = v)),
      countAllSslCerts({ abort }).then((v) => (count.allSsl = v))
    );
  }

  const results = await Promise.allSettled(jobs);
  if (!isActive.value) {
    return;
  }
  const failed = results.find((r) => r.status === "rejected");
  if (failed) {
    error(
      ((failed as PromiseRejectedResult).reason as Error).message,
      t("dashboard.loadFailed")
    );
  }

  loaded.value = true;
  busy.value = false;
};

/* Hooks */
const { changes } = useCommandPalette();
watch(changes, () => refresh());
onBeforeMount(() => refresh());
</script>

<template>
  <div class="flex flex-col gap-4">
    <!-- Greeting + ledger strip -->
    <section
      class="flex flex-col gap-4 px-1 pt-2 rise xl:flex-row xl:items-end xl:justify-between">
      <div class="flex flex-col gap-1">
        <h2
          class="font-semibold text-2xl text-balance text-ink tracking-tight sm:text-3xl">
          {{ greeting[0] }}<span :class="getRoleClass()">{{ displayName }}</span
          >{{ greeting[1] }}
        </h2>
      </div>
      <Button
        class="self-start xl:self-auto"
        icon="pi pi-refresh"
        severity="secondary"
        variant="text"
        size="small"
        :label="t('common.refresh')"
        :loading="busy"
        @click="refresh"></Button>
    </section>

    <section
      class="glass grid grid-cols-2 overflow-hidden rise sm:grid-cols-3"
      style="--i: 1"
      :class="
        tiles.length > 4
          ? 'xl:grid-cols-6'
          : tiles.length > 2
            ? 'xl:grid-cols-4'
            : 'sm:grid-cols-2!'
      "
      :aria-label="t('dashboard.stats.label')">
      <component
        :is="tile.to ? RouterLink : 'div'"
        v-for="tile in tiles"
        :key="tile.key"
        class="tile"
        :to="tile.to">
        <span class="text-ink-muted text-xs">{{ t(tile.key) }}</span>
        <span class="font-semibold num text-3xl text-ink tracking-tight">
          <Transition mode="out-in" name="swap">
            <Skeleton
              v-if="tile.value === null && !loaded"
              height="2.25rem"
              width="3.5rem" />
            <span v-else :key="tile.value ?? 'none'">{{
              fmtNumber(tile.value)
            }}</span>
          </Transition>
        </span>
      </component>
    </section>

    <!-- Sky + runway -->
    <div
      class="gap-4 grid grid-cols-1 xl:grid-cols-[minmax(0,1.65fr)_minmax(0,1fr)]">
      <Island
        class="rise"
        style="--i: 2"
        :description="t('dashboard.sky.subtitle')"
        :title="t('dashboard.sky.title')">
        <Transition mode="out-in" name="fade">
          <Skeleton
            v-if="!loaded"
            class="h-[26rem]! sm:h-72!"
            border-radius="18px" />
          <TrustConstellation
            v-else
            :cas="cas"
            :certs="certs"
            :cross="cross"
            :truncated="truncated"
            @open="openInfo" />
        </Transition>
      </Island>

      <Island
        class="rise"
        style="--i: 3"
        :description="t('dashboard.runway.subtitle')"
        :title="t('dashboard.runway.title')">
        <Transition mode="out-in" name="fade">
          <div v-if="!loaded" class="flex flex-col gap-3">
            <Skeleton height="2.25rem" border-radius="12px" />
            <Skeleton
              v-for="i in 4"
              :key="i"
              height="2.5rem"
              border-radius="12px" />
          </div>
          <ExpiryRunway
            v-else
            :can-renew="canRenew"
            :items="runwayItems"
            @open="openRunway"
            @renew="renewRunway" />
        </Transition>
      </Island>
    </div>

    <!-- Actions + sessions -->
    <div
      class="gap-4 grid grid-cols-1 xl:grid-cols-[minmax(0,1fr)_minmax(0,1fr)]">
      <Island class="rise" style="--i: 4" :title="t('dashboard.actions.title')">
        <div class="gap-2 grid grid-cols-1 sm:grid-cols-2">
          <button
            v-for="a in actions"
            :key="a.key"
            class="action"
            type="button"
            :data-primary="a.primary || undefined"
            @click="a.run">
            <span class="action-icon"><i class="pi" :class="a.icon"></i></span>
            <span class="font-medium text-left text-sm">{{ t(a.key) }}</span>
            <i class="ml-auto pi pi-angle-right text-ink-faint text-xs"></i>
          </button>
        </div>
      </Island>

      <Island
        class="rise"
        style="--i: 5"
        :title="t('dashboard.sessions.title')">
        <template #actions>
          <RouterLink
            class="hover:text-accent text-ink-muted text-sm"
            to="/dashboard/account/security">
            {{ t("dashboard.sessions.viewAll") }}
            <i class="pi pi-angle-right text-xs"></i>
          </RouterLink>
        </template>
        <Transition mode="out-in" name="fade">
          <div v-if="!loaded" class="flex flex-col gap-3">
            <Skeleton
              v-for="i in 4"
              :key="i"
              height="2.5rem"
              border-radius="12px" />
          </div>
          <p
            v-else-if="sessions.length === 0"
            class="py-6 text-center text-ink-muted text-sm">
            {{ t("dashboard.sessions.empty") }}
          </p>
          <ul v-else class="divide-hairline divide-y flex flex-col">
            <li
              v-for="(s, i) in sessions"
              :key="s.uuid"
              class="flex gap-3 items-center py-2.5 reveal"
              :style="{ '--i': Math.min(i, 6) * 0.5 }">
              <span
                class="session-dot"
                :data-online="s.isOnline || undefined"
                aria-hidden="true"></span>
              <div class="flex flex-col grow min-w-0">
                <span class="text-ink text-sm truncate">
                  {{ s.browser }} · {{ s.platform }}
                </span>
                <span class="num text-ink-faint text-xs truncate">
                  {{ s.ipAddress }} · {{ parseIpRegion(s) }}
                </span>
              </div>
              <div class="flex flex-col items-end shrink-0">
                <StatusPill
                  v-if="s.isCurrentSession"
                  tone="success"
                  :label="t('dashboard.sessions.current')" />
                <StatusPill
                  v-else-if="s.isOnline"
                  tone="accent"
                  :label="t('dashboard.sessions.online')" />
                <span class="num text-ink-faint text-xs mt-0.5">
                  {{ fmtRelative(s.loginTime) }}
                </span>
              </div>
            </li>
          </ul>
        </Transition>
      </Island>
    </div>

    <!-- Dialogs -->
    <DispCertInfoDlg
      v-model:visible="dialog.info"
      :data="dialog.target"
      :variant="dialog.variant" />
    <RenewCertDlg
      v-model:visible="dialog.renew"
      :data="dialog.target"
      :variant="dialog.variant"
      @success="refresh" />
    <ReqNewCertDlg
      v-model:visible="dialog.reqSsl"
      variant="ssl"
      @success="refresh" />
    <ReqNewCertDlg
      v-if="isPrivileged"
      v-model:visible="dialog.reqCa"
      variant="ca"
      @success="refresh" />
    <CrossSignDlg
      v-if="isPrivileged"
      v-model:visible="dialog.cross"
      :issuer="crossTarget?.issuer"
      :subject="crossTarget?.subject"
      @success="refresh" />
    <ImCaDlg
      v-if="isPrivileged"
      v-model:visible="dialog.importCa"
      @success="refresh" />
  </div>
</template>

<style scoped>
.tile {
  display: flex;
  flex-direction: column;
  gap: 0.375rem;
  padding: 1rem 1.25rem;
  border-right: 1px solid var(--hairline);
  border-bottom: 1px solid var(--hairline);
  margin: 0 -1px -1px 0;
  transition: background-color var(--dur-fast) ease;
}
a.tile:hover {
  background: var(--accent-soft);
}

.action {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  padding: 0.625rem 0.75rem;
  border-radius: 16px;
  color: var(--ink);
  background: var(--well);
  border: 1px solid var(--hairline);
  transition:
    background-color var(--dur-fast) ease,
    border-color var(--dur-fast) ease,
    transform var(--dur-fast) var(--ease-out);
}
.action:hover {
  background: var(--accent-soft);
  border-color: color-mix(in srgb, var(--accent), transparent 70%);
}
.action:active {
  transform: scale(0.98);
}
.action-icon {
  display: grid;
  place-items: center;
  width: 2rem;
  height: 2rem;
  border-radius: 11px;
  color: var(--accent);
  background: var(--accent-soft);
  flex-shrink: 0;
}
.action[data-primary] {
  background: var(--accent);
  border-color: transparent;
  color: var(--accent-ink);
}
.action[data-primary] .action-icon {
  color: var(--accent-ink);
  background: color-mix(in srgb, var(--accent-ink), transparent 82%);
}
.action[data-primary] .pi-angle-right {
  color: inherit;
}
.action[data-primary]:hover {
  background: color-mix(in srgb, var(--accent), #000 8%);
}

.session-dot {
  width: 0.5rem;
  height: 0.5rem;
  border-radius: 999px;
  background: var(--star-dead);
  flex-shrink: 0;
}
.session-dot[data-online] {
  background: var(--success);
  box-shadow: 0 0 0 3px var(--success-soft);
}
</style>
