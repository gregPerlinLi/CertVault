<script setup lang="ts">
// Consent page of the OAuth server: /oauth/authorize sends the browser here with a ticket, or with an error that
// must not be sent back to the application
import type { ApiTokenPermission, OAuthRequestDTO } from "@api/types";
import { answerOAuthRequest, getOAuthRequest } from "@api/user/oauth";

/* Services */
const route = useRoute();
const { t } = useI18n();
const { error } = useNotify();
const { isActive, getSignal } = useAsyncGuard();

/* Reactive */
const ticket = String(route.query.state ?? "");
const problem = String(route.query.error ?? "");
const state = ref<"loading" | "ready" | "gone" | "error" | "done" | "denied">(
  problem ? "error" : "loading"
);
const request = ref<OAuthRequestDTO | null>(null);
const busy = ref<"approve" | "deny" | null>(null);

/* Computed */
const problemText = computed(() =>
  problem === "invalid_client"
    ? t("oauth.errors.client")
    : problem === "invalid_redirect_uri"
      ? t("oauth.errors.redirect")
      : t("oauth.errors.other")
);

/* Actions */
const load = async () => {
  try {
    const res = await getOAuthRequest({
      ticket,
      abort: { signal: getSignal() }
    });
    if (isActive.value) {
      request.value = res;
      state.value = "ready";
    }
  } catch {
    if (isActive.value) {
      state.value = "gone";
    }
  }
};
const answer = async (approve: boolean, scopes: ApiTokenPermission[]) => {
  busy.value = approve ? "approve" : "deny";
  try {
    const { redirectUrl } = await answerOAuthRequest({
      ticket,
      approve,
      scopes
    });
    // Applications with their own URL scheme open next to this page, so it says what happened
    state.value = approve ? "done" : "denied";
    window.location.assign(redirectUrl);
  } catch (err: unknown) {
    error((err as Error).message, t("oauth.failed"));
  }
  busy.value = null;
};

/* Hooks */
onMounted(() => {
  if (!problem) {
    load();
  }
});
</script>

<template>
  <OAuthShell>
    <Transition mode="out-in" name="swap">
      <div
        v-if="state === 'loading'"
        key="loading"
        class="flex flex-col gap-4"
        role="status"
        :aria-label="t('oauth.loading')">
        <Skeleton height="2.75rem" width="75%" />
        <Skeleton height="7rem" />
        <Skeleton height="10rem" />
      </div>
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
        :body="t('oauth.doneBody')"
        :title="t('oauth.doneTitle')" />
      <OAuthOutcome
        v-else-if="state === 'denied'"
        key="denied"
        icon="pi-ban"
        tone="muted"
        :body="t('oauth.deniedBody')"
        :title="t('oauth.deniedTitle')" />
      <OAuthOutcome
        v-else-if="state === 'gone'"
        key="gone"
        icon="pi-clock"
        tone="muted"
        :body="t('oauth.goneBody')"
        :title="t('oauth.goneTitle')" />
      <OAuthOutcome
        v-else
        key="error"
        icon="pi-times"
        tone="danger"
        :body="problemText"
        :title="t('oauth.errors.title')" />
    </Transition>
  </OAuthShell>
</template>
