<script setup lang="ts">
// A private key export the CLI asked for: compare the code, then approve or reject it
import type { CliRequestDTO, IdentityProof } from "@api/types";
import { decideCliRequest } from "@api/user/cli";
import { cliRequestTone } from "@utils/cli-request";

/* Models */
const visible = defineModel<boolean>("visible");

// Properties
const { request } = defineProps<{ request?: CliRequestDTO }>();

// Emits
const emit = defineEmits<{ decided: [request: CliRequestDTO] }>();

/* Services */
const { t, fmtDate, fmtDateTime } = useI18n();
const { success, error } = useNotify();
const uid = useId();

/* Reactive */
const password = ref("");
const busy = ref<"approve" | "reject" | null>(null);
const now = useNow({ interval: 1000 });

/* Computed */
const left = computed(() =>
  request
    ? Math.max(
        0,
        Math.floor(
          (new Date(request.expiresAt).getTime() - now.value.getTime()) / 1000
        )
      )
    : 0
);
const open = computed(() => request?.status === "PENDING" && left.value > 0);
const countdown = computed(
  () =>
    `${Math.floor(left.value / 60)}:${String(left.value % 60).padStart(2, "0")}`
);
const status = computed(() =>
  request?.status === "PENDING" && !open.value
    ? "EXPIRED"
    : (request?.status ?? "EXPIRED")
);

/* Actions */
const decide = async (approve: boolean, proof: IdentityProof = {}) => {
  if (!request || busy.value) {
    return;
  }
  busy.value = approve ? "approve" : "reject";
  try {
    const answered = await decideCliRequest({
      uuid: request.uuid,
      approve,
      ...proof
    });
    success(t(approve ? "cli.approved" : "cli.rejected"));
    emit("decided", answered);
    visible.value = false;
  } catch (err: unknown) {
    error((err as Error).message, t("cli.failed"));
  }
  password.value = "";
  busy.value = null;
};

/* Watches */
watch(visible, () => (password.value = ""));
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-key"
    width="34rem"
    :closable="!busy"
    :subtitle="t('cli.dlgSubtitle')"
    :title="t('cli.dlgTitle')">
    <form
      v-if="request"
      :id="`${uid}-form`"
      class="flex flex-col gap-4"
      @submit.prevent="decide(true, { password })">
      <div class="code-card reveal well">
        <span class="text-ink-muted text-xs">{{ t("cli.code") }}</span>
        <code class="code font-code">{{ request.code }}</code>
        <span v-if="open" class="text-ink-muted text-xs">{{
          t("cli.codeHint")
        }}</span>
      </div>

      <section class="flex flex-col gap-1.5 reveal" style="--i: 1">
        <h3 class="font-medium text-ink-muted text-xs">
          {{ t("cli.certificates", { n: request.certificates.length }) }}
        </h3>
        <ul class="cert-list well">
          <li v-for="c in request.certificates" :key="c.uuid">
            <span class="font-medium text-ink text-sm">{{
              c.comment || c.uuid
            }}</span>
            <span class="font-code text-[0.6875rem] text-ink-faint">
              <template v-if="c.algorithm">
                {{ c.algorithm }} {{ c.keySize }} ·
                {{ t("cli.validUntil", { date: fmtDate(c.notAfter!) }) }} ·
              </template>
              {{ c.uuid }}
            </span>
          </li>
        </ul>
      </section>

      <dl class="facts reveal" style="--i: 2">
        <div>
          <dt>{{ t("cli.host") }}</dt>
          <dd>{{ request.hostName ?? t("common.unknown") }}</dd>
        </div>
        <div>
          <dt>{{ t("cli.ip") }}</dt>
          <dd class="font-code">{{ request.requestIp ?? "—" }}</dd>
        </div>
        <div>
          <dt>{{ t("cli.signIn") }}</dt>
          <dd>
            {{ t(`cli.signInKind.${request.signIn}`)
            }}{{ request.signInName ? ` · ${request.signInName}` : "" }}
          </dd>
        </div>
        <div>
          <dt>{{ t("cli.version") }}</dt>
          <dd>{{ request.clientVersion ?? t("common.unknown") }}</dd>
        </div>
        <div>
          <dt>{{ t("cli.createdAt") }}</dt>
          <dd class="num">{{ fmtDateTime(request.createdAt) }}</dd>
        </div>
        <div>
          <dt>{{ open ? t("cli.timeLeft") : t("cli.statusLabel") }}</dt>
          <dd>
            <span v-if="open" class="num text-warn">{{ countdown }}</span>
            <StatusPill
              v-else
              dot
              :label="t(`cli.status.${status}`)"
              :tone="cliRequestTone(status)" />
          </dd>
        </div>
      </dl>

      <Collapse :open="open">
        <div class="flex flex-col gap-3">
          <p class="flex gap-2 items-start text-ink-muted text-xs" role="note">
            <i
              class="mt-0.5 pi pi-exclamation-triangle text-warn"
              aria-hidden="true"></i>
            {{ t("cli.warning") }}
          </p>
          <IdentityField
            v-model="password"
            :disabled="busy !== null"
            :input-id="`${uid}-password`"
            @passkey="(proof) => decide(true, proof)" />
        </div>
      </Collapse>
    </form>

    <template #footer>
      <template v-if="open">
        <Button
          icon="pi pi-times"
          severity="danger"
          variant="text"
          :disabled="busy === 'approve'"
          :label="t('cli.reject')"
          :loading="busy === 'reject'"
          @click="decide(false)"></Button>
        <Button
          icon="pi pi-check"
          type="submit"
          :disabled="!password || busy === 'reject'"
          :form="`${uid}-form`"
          :label="t('cli.approve')"
          :loading="busy === 'approve'"></Button>
      </template>
      <Button
        v-else
        severity="secondary"
        variant="text"
        :label="t('common.close')"
        @click="visible = false"></Button>
    </template>
  </GlassDialog>
</template>

<style scoped>
.code-card {
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
  align-items: center;
  padding: 0.875rem 1rem;
  text-align: center;
}
.code {
  color: var(--ink);
  font-size: 1.625rem;
  font-weight: 600;
  letter-spacing: 0.08em;
}
.cert-list {
  display: flex;
  flex-direction: column;
  max-height: 13rem;
  overflow-y: auto;
}
.cert-list li {
  display: flex;
  flex-direction: column;
  padding: 0.5rem 0.875rem;
  overflow-wrap: anywhere;
}
.cert-list li + li {
  border-top: 1px solid var(--hairline);
}
.facts {
  display: grid;
  gap: 0.75rem 1.5rem;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  margin: 0;
}
.facts dt {
  color: var(--ink-muted);
  font-size: 0.75rem;
}
.facts dd {
  margin: 0.125rem 0 0;
  color: var(--ink);
  font-size: 0.875rem;
  overflow-wrap: anywhere;
}
</style>
