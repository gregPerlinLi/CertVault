<script setup lang="ts">
// Device sign-in of the CertVault CLI: enter the code shown in the terminal, check the request, answer
import type { ApiTokenPermission, OAuthRequestDTO } from "@api/types";
import { answerDeviceRequest, getDeviceRequest } from "@api/user/oauth";

/* Services */
const route = useRoute();
const { t } = useI18n();
const { error } = useNotify();

/* Reactive */
const state = ref<"code" | "ready" | "done" | "denied">("code");
const input = ref("");
const checking = ref(false);
const problem = ref<string>();
const request = ref<OAuthRequestDTO | null>(null);
const busy = ref<"approve" | "deny" | null>(null);

/* The code is eight letters, shown as XXXX-XXXX */
const format = (v: string) => {
  const s = v
    .toUpperCase()
    .replace(/[^A-Z]/g, "")
    .slice(0, 8);
  return s.length > 4 ? `${s.slice(0, 4)}-${s.slice(4)}` : s;
};
const code = computed({
  get: () => input.value,
  set: (v: string | undefined) => {
    input.value = format(v ?? "");
    problem.value = undefined;
  }
});
// A link from the terminal fills the code in; the user still has to confirm it
code.value = String(route.query.user_code ?? "");

/* Actions */
const check = async () => {
  if (input.value.length !== 9) {
    problem.value = t("oauth.device.incomplete");
    return;
  }
  checking.value = true;
  try {
    request.value = await getDeviceRequest({ code: input.value });
    state.value = "ready";
  } catch (err: unknown) {
    problem.value = (err as Error).message.includes("(429)")
      ? t("oauth.device.tooMany")
      : t("oauth.device.unknown");
  }
  checking.value = false;
};
const answer = async (approve: boolean, scopes: ApiTokenPermission[]) => {
  busy.value = approve ? "approve" : "deny";
  try {
    await answerDeviceRequest({ code: input.value, approve, scopes });
    state.value = approve ? "done" : "denied";
  } catch (err: unknown) {
    error((err as Error).message, t("oauth.failed"));
  }
  busy.value = null;
};
</script>

<template>
  <OAuthShell>
    <Transition mode="out-in" name="swap">
      <form
        v-if="state === 'code'"
        key="code"
        class="flex flex-col gap-5"
        @submit.prevent="check">
        <div class="flex flex-col gap-1">
          <h1 class="font-semibold text-ink text-lg">
            {{ t("oauth.device.title") }}
          </h1>
          <p class="text-ink-muted text-sm">{{ t("oauth.device.desc") }}</p>
        </div>
        <Field
          error-id="device-code-error"
          for="device-code"
          :error="problem"
          :hint="t('oauth.device.hint')"
          :label="t('oauth.device.code')">
          <InputText
            id="device-code"
            v-model="code"
            autocapitalize="characters"
            autocomplete="off"
            autofocus
            class="code-input font-code"
            placeholder="XXXX-XXXX"
            spellcheck="false"
            :aria-describedby="problem ? 'device-code-error' : undefined"
            :invalid="!!problem" />
        </Field>
        <Button
          class="self-end"
          type="submit"
          :label="t('oauth.device.continue')"
          :loading="checking"></Button>
      </form>
      <AuthorizeForm
        v-else-if="state === 'ready' && request"
        key="ready"
        :busy="busy"
        :request="request"
        @answer="answer" />
      <OAuthOutcome
        v-else-if="state === 'done'"
        key="done"
        icon="pi-check"
        tone="success"
        :body="t('oauth.device.doneBody')"
        :title="t('oauth.doneTitle')" />
      <OAuthOutcome
        v-else
        key="denied"
        icon="pi-ban"
        tone="muted"
        :body="t('oauth.deniedBody')"
        :title="t('oauth.deniedTitle')" />
    </Transition>
  </OAuthShell>
</template>

<style scoped>
.code-input {
  font-size: 1.5rem;
  letter-spacing: 0.15em;
  text-align: center;
}
</style>
