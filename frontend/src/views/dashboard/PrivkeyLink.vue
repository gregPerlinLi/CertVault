<script setup lang="ts">
// A one-time private key link from an AI client (MCP): check it, choose a format, download once
import type { PrivkeyLinkInfoDTO } from "@api/types";
import { inspectPrivkeyLink, redeemPrivkeyLink } from "@api/user/mcp";
import { getSslCert } from "@api/user/cert/ssl";
import { convertPemToPfx } from "@api/user/cert";
import { b64ToU8Arr, saveFile } from "@utils/index";

/* Services */
const route = useRoute();
const { t, fmtDateTime } = useI18n();
const { success, info, error, remove } = useNotify();
const { isActive, getSignal } = useAsyncGuard();

/* Reactive */
type Gone = "invalid" | "used" | "expired";
const state = ref<"loading" | "ready" | "done" | Gone>("loading");
const link = ref<PrivkeyLinkInfoDTO | null>(null);
const format = ref<"pem" | "pfx">("pem");
const pfxPassword = ref("");
const pfxCompatible = ref(false);
const pfxTouched = ref(false);
const busy = ref(false);
const compatId = useId();
const ticket = computed(() => String(route.params.ticket ?? ""));

/* Computed */
const formatOptions = computed(() => [
  { value: "pem", label: t("privkeyLink.pem") },
  { value: "pfx", label: t("privkeyLink.pfx") }
]);
const pfxError = computed(() =>
  format.value === "pfx" && pfxTouched.value && pfxPassword.value === ""
    ? t("privkeyLink.pfxPasswordRequired")
    : undefined
);
/** The outcome shown in place of the form */
const outcome = computed(() =>
  state.value === "done" || state.value === "used" || state.value === "expired"
    ? state.value
    : "invalid"
);
const goneIcon = computed(() =>
  state.value === "expired"
    ? "pi-clock"
    : state.value === "used"
      ? "pi-check-circle"
      : "pi-ban"
);

/* Helpers */
/** The server explains why a link cannot be used; map it to a state */
const goneState = (message: string): Gone =>
  /already been used/i.test(message)
    ? "used"
    : /expired/i.test(message)
      ? "expired"
      : "invalid";

/* Actions */
const load = async () => {
  state.value = "loading";
  try {
    const res = await inspectPrivkeyLink({
      ticket: ticket.value,
      abort: { signal: getSignal() }
    });
    if (isActive.value) {
      link.value = res;
      state.value = "ready";
    }
  } catch (err: unknown) {
    if (isActive.value) {
      state.value = goneState((err as Error).message);
    }
  }
};
const download = async () => {
  if (format.value === "pfx" && pfxPassword.value === "") {
    pfxTouched.value = true;
    return;
  }
  busy.value = true;
  const msg = info(t("privkeyLink.downloading"));
  try {
    const { certUuid, privkey } = await redeemPrivkeyLink({
      ticket: ticket.value
    });
    if (format.value === "pfx") {
      const cert = await getSslCert({ uuid: certUuid });
      const pfx = await convertPemToPfx({
        cert,
        privkey,
        password: pfxPassword.value,
        compatible: pfxCompatible.value
      });
      saveFile(
        `${certUuid}.pfx`,
        new Blob([b64ToU8Arr(pfx)], { type: "application/x-pkcs12" })
      );
    } else {
      const pem = new TextDecoder().decode(b64ToU8Arr(privkey));
      saveFile(
        `${certUuid}.key`,
        new Blob([pem], { type: "application/x-pem-file" })
      );
    }
    pfxPassword.value = "";
    state.value = "done";
    success(t("privkeyLink.done"));
  } catch (err: unknown) {
    const message = (err as Error).message;
    const gone = goneState(message);
    if (gone !== "invalid" || /not valid/i.test(message)) {
      state.value = gone;
    }
    error(message, t("privkeyLink.failed"));
  }
  remove(msg);
  busy.value = false;
};

/* Hooks */
onMounted(load);
</script>

<template>
  <div class="flex justify-center">
    <Island
      class="max-w-xl rise w-full"
      :description="state === 'ready' ? t('privkeyLink.desc') : undefined"
      :title="t('privkeyLink.title')">
      <Transition mode="out-in" name="swap">
        <!-- Checking the link -->
        <div
          v-if="state === 'loading'"
          key="loading"
          class="flex flex-col gap-3"
          role="status"
          :aria-label="t('privkeyLink.loading')">
          <Skeleton height="4.5rem" />
          <Skeleton height="2rem" width="60%" />
          <Skeleton height="2.5rem" />
        </div>

        <!-- Ready to download -->
        <form
          v-else-if="state === 'ready' && link"
          key="ready"
          class="flex flex-col gap-4"
          @submit.prevent="download">
          <dl class="link-facts reveal well">
            <div>
              <dt>{{ t("privkeyLink.certificate") }}</dt>
              <dd class="font-medium text-ink">
                {{ link.comment || link.certUuid }}
                <span
                  v-if="link.comment"
                  class="block font-code text-ink-faint text-xs">
                  {{ link.certUuid }}
                </span>
              </dd>
            </div>
            <div>
              <dt>{{ t("privkeyLink.algorithm") }}</dt>
              <dd class="text-ink">{{ link.algorithm }} {{ link.keySize }}</dd>
            </div>
            <div>
              <dt>{{ t("privkeyLink.validUntil") }}</dt>
              <dd class="text-ink">{{ fmtDateTime(link.notAfter) }}</dd>
            </div>
            <div>
              <dt>{{ t("privkeyLink.linkExpires") }}</dt>
              <dd class="text-warn">{{ fmtDateTime(link.expiresAt) }}</dd>
            </div>
          </dl>

          <div class="flex flex-col gap-2 reveal" style="--i: 1">
            <span class="font-medium text-ink-muted text-xs">{{
              t("privkeyLink.format")
            }}</span>
            <SlideSelect
              v-model="format"
              class="self-start"
              option-label="label"
              option-value="value"
              size="small"
              :allow-empty="false"
              :aria-label="t('privkeyLink.format')"
              :options="formatOptions" />
            <Collapse class="-mt-2" :open="format === 'pfx'">
              <div class="flex flex-col gap-3 pt-3">
                <Field
                  error-id="privkey-pfx-error"
                  for="privkey-pfx-password"
                  required
                  :error="pfxError"
                  :hint="t('privkeyLink.pfxPasswordHint')"
                  :label="t('privkeyLink.pfxPassword')">
                  <Password
                    v-model="pfxPassword"
                    input-class="w-full"
                    input-id="privkey-pfx-password"
                    :aria-describedby="
                      pfxError ? 'privkey-pfx-error' : undefined
                    "
                    :feedback="false"
                    :input-props="{ autocomplete: 'new-password' }"
                    :invalid="!!pfxError"
                    toggle-mask
                    @blur="pfxTouched = true" />
                </Field>
                <PfxCompatSwitch v-model="pfxCompatible" :input-id="compatId" />
              </div>
            </Collapse>
          </div>

          <div
            class="flex flex-wrap gap-3 items-center justify-between reveal"
            style="--i: 2">
            <p class="flex gap-2 items-center text-ink-faint text-xs">
              <i class="pi pi-exclamation-triangle" aria-hidden="true"></i>
              {{ t("privkeyLink.warning") }}
            </p>
            <SwapButton
              icon="pi pi-download"
              type="submit"
              :label="
                format === 'pfx'
                  ? t('privkeyLink.downloadPfx')
                  : t('privkeyLink.download')
              "
              :loading="busy" />
          </div>
        </form>

        <!-- Downloaded, or the link cannot be used -->
        <div
          v-else
          :key="state"
          class="flex flex-col gap-4 items-center py-4 text-center"
          role="status">
          <span
            class="outcome-icon reveal-glow"
            :data-tone="state === 'done' ? 'success' : 'muted'"
            aria-hidden="true">
            <i class="pi" :class="state === 'done' ? 'pi-check' : goneIcon"></i>
          </span>
          <div class="flex flex-col gap-1 max-w-sm reveal" style="--i: 1">
            <h3 class="font-semibold text-base text-ink">
              {{ t(`privkeyLink.${outcome}Title`) }}
            </h3>
            <p class="text-ink-muted text-sm">
              {{ t(`privkeyLink.${outcome}Body`) }}
            </p>
          </div>
          <RouterLink
            class="p-button p-button-outlined p-button-secondary p-button-sm reveal"
            style="--i: 2"
            to="/dashboard/certificates/ssl">
            <i class="pi pi-arrow-right" aria-hidden="true"></i>
            <span>{{ t("privkeyLink.toCerts") }}</span>
          </RouterLink>
        </div>
      </Transition>
    </Island>
  </div>
</template>

<style scoped>
.link-facts {
  display: grid;
  gap: 0.75rem 1.5rem;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  padding: 0.875rem 1rem;
  margin: 0;
}
.link-facts > div:first-child {
  grid-column: 1 / -1;
}
.link-facts dt {
  color: var(--ink-muted);
  font-size: 0.75rem;
}
.link-facts dd {
  margin: 0.125rem 0 0;
  font-size: 0.875rem;
  overflow-wrap: anywhere;
}
@media (max-width: 30rem) {
  .link-facts {
    grid-template-columns: minmax(0, 1fr);
  }
}
.outcome-icon {
  display: grid;
  place-items: center;
  width: 3.25rem;
  height: 3.25rem;
  border-radius: 999px;
  font-size: 1.25rem;
}
.outcome-icon[data-tone="success"] {
  color: var(--success);
  background: color-mix(in oklab, var(--success) 14%, transparent);
}
.outcome-icon[data-tone="muted"] {
  color: var(--ink-muted);
  background: color-mix(in oklab, var(--ink-faint) 14%, transparent);
}
</style>
