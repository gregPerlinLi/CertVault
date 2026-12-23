<script setup lang="ts">
// Connect AI clients over MCP: the endpoint, a ready-made configuration per client, and a one-click token
import type { McpInfoDTO } from "@api/types";
import { getMcpInfo } from "@api/user/mcp";
import { createApiToken } from "@api/user/token";

// Emits
const emits = defineEmits<{
  /** A token was created, the token list should refresh */
  created: [];
}>();

/* Services */
const { t, fmtDateTime } = useI18n();
const { success, warn, error } = useNotify();
const { isActive, getSignal } = useAsyncGuard();

/* Reactive */
type Client =
  "opencode" | "codex" | "claudeCode" | "claudeDesktop" | "cursor" | "vscode";
const info = ref<McpInfoDTO | null>(null);
const loading = ref(true);
const failed = ref(false);
const client = ref<Client>("opencode");
const creating = ref(false);
/** The new token value, shown once */
const token = ref<string | null>(null);
const tokenExpires = ref<string | null>(null);
const copied = ref<"url" | "snippet" | null>(null);

/* Computed */
const url = computed(() =>
  info.value ? new URL(info.value.url, window.location.origin).href : ""
);
const clientOptions = computed(() =>
  (
    [
      "opencode",
      "codex",
      "claudeCode",
      "claudeDesktop",
      "cursor",
      "vscode"
    ] as const
  ).map((value) => ({ value, label: t(`mcp.clients.${value}`) }))
);
/** OAuth when the server offers it; API tokens for automation and clients without OAuth */
const mode = ref<"oauth" | "token">("oauth");
const useOAuth = computed(() => !!info.value?.oauth && mode.value === "oauth");
const modeOptions = computed(() =>
  (["oauth", "token"] as const).map((value) => ({
    value,
    label: t(`mcp.modes.${value}`)
  }))
);
/** Placeholder until a token is created here */
const bearer = computed(() => `Bearer ${token.value ?? "<token>"}`);
const snippet = computed(() => {
  const u = url.value;
  const json = (v: unknown) => JSON.stringify(v, null, 2);
  /** Connection of clients configured with a URL and headers */
  const remote = useOAuth.value
    ? { url: u }
    : { url: u, headers: { Authorization: bearer.value } };
  switch (client.value) {
    case "opencode":
      return json({
        $schema: "https://opencode.ai/config.json",
        mcp: {
          servers: {
            certvault: {
              type: "remote",
              ...remote,
              // OpenCode tries OAuth unless told not to
              ...(useOAuth.value ? {} : { oauth: false })
            }
          }
        }
      });
    case "codex":
      return (
        `[mcp_servers.certvault]\nurl = "${u}"` +
        (useOAuth.value
          ? ""
          : `\nhttp_headers = { "Authorization" = "${bearer.value}" }`)
      );
    case "claudeCode":
      return (
        `claude mcp add --transport http certvault ${u}` +
        (useOAuth.value
          ? ""
          : ` \\\n  --header "Authorization: ${bearer.value}"`)
      );
    case "claudeDesktop":
      return json({
        mcpServers: {
          certvault: useOAuth.value
            ? { command: "npx", args: ["-y", "mcp-remote", u] }
            : {
                command: "npx",
                args: [
                  "-y",
                  "mcp-remote",
                  u,
                  "--header",
                  "Authorization:${CERTVAULT_AUTH}"
                ],
                env: { CERTVAULT_AUTH: bearer.value }
              }
        }
      });
    case "cursor":
      return json({ mcpServers: { certvault: remote } });
    case "vscode":
      return json({ servers: { certvault: { type: "http", ...remote } } });
  }
  return "";
});
const snippetWhere = computed(() => t(`mcp.where.${client.value}`));

/* Actions */
const load = async () => {
  loading.value = true;
  failed.value = false;
  try {
    const res = await getMcpInfo({ abort: { signal: getSignal() } });
    if (isActive.value) {
      info.value = res;
    }
  } catch {
    if (isActive.value) {
      failed.value = true;
    }
  }
  loading.value = false;
};
const copy = async (what: "url" | "snippet") => {
  try {
    await navigator.clipboard.writeText(
      what === "url" ? url.value : snippet.value
    );
    copied.value = what;
    setTimeout(() => {
      if (copied.value === what) {
        copied.value = null;
      }
    }, 1600);
  } catch {
    warn(t("common.copyFailed"));
  }
};
const createToken = async () => {
  creating.value = true;
  try {
    const day = new Date().toISOString().slice(0, 10);
    const res = await createApiToken({
      name: `MCP · ${day}`,
      // The read scope with only the explicit mcp permission keeps every read permission
      scopes: ["read"],
      permissions: ["mcp"],
      expiresInDays: 90
    });
    token.value = res.token;
    tokenExpires.value = res.info.expiresAt;
    success(t("mcp.tokenCreated"));
    emits("created");
  } catch (err: unknown) {
    error((err as Error).message, t("mcp.tokenFailed"));
  }
  creating.value = false;
};

/* Hooks */
onMounted(load);
</script>

<template>
  <Transition mode="out-in" name="swap">
    <!-- Loading -->
    <div
      v-if="loading"
      key="loading"
      class="flex flex-col gap-3"
      role="status"
      :aria-label="t('mcp.loading')">
      <Skeleton height="2.25rem" />
      <Skeleton height="2rem" width="70%" />
      <Skeleton height="6rem" />
    </div>

    <!-- Could not tell -->
    <div
      v-else-if="failed || !info"
      key="failed"
      class="flex flex-wrap gap-3 items-center justify-between reveal">
      <p class="flex gap-2 items-center text-danger text-sm">
        <i class="pi pi-times-circle" aria-hidden="true"></i>
        {{ t("mcp.loadFailed") }}
      </p>
      <Button
        icon="pi pi-refresh"
        severity="secondary"
        size="small"
        variant="outlined"
        :label="t('common.retry')"
        @click="load"></Button>
    </div>

    <!-- Not enabled on this server -->
    <div v-else-if="!info.enabled" key="off" class="mcp-off reveal">
      <span class="mcp-off-icon" aria-hidden="true">
        <i class="pi pi-power-off"></i>
      </span>
      <div class="flex flex-col gap-1 min-w-0">
        <p class="font-medium text-ink text-sm">{{ t("mcp.offTitle") }}</p>
        <p class="text-ink-muted text-sm">
          {{ t("mcp.offBody") }}
          <code class="font-code text-ink text-xs">MCP_ENABLED=true</code>
        </p>
      </div>
    </div>

    <!-- Enabled -->
    <div v-else key="on" class="flex flex-col gap-4">
      <!-- Endpoint -->
      <div class="flex flex-col gap-1.5 reveal">
        <span class="font-medium text-ink-muted text-xs">{{
          t("mcp.endpoint")
        }}</span>
        <div class="flex gap-2 items-center p-1.5 well">
          <code
            class="flex-1 font-code min-w-0 overflow-x-auto px-2 py-1 select-all text-ink text-sm whitespace-nowrap">
            {{ url }}
          </code>
          <SwapButton
            class="shrink-0"
            severity="secondary"
            size="small"
            variant="text"
            :icon="copied === 'url' ? 'pi pi-check' : 'pi pi-copy'"
            :label="copied === 'url' ? t('mcp.copied') : t('common.copy')"
            @click="copy('url')" />
        </div>
        <p
          v-if="info.protocol === 'modern'"
          class="flex gap-1.5 items-center text-ink-faint text-xs">
          <i class="pi pi-info-circle" aria-hidden="true"></i>
          {{ t("mcp.modernNote") }}
        </p>
      </div>

      <!-- How to sign in -->
      <div class="flex flex-col gap-3 reveal" style="--i: 1">
        <SlideSelect
          v-if="info.oauth"
          v-model="mode"
          class="self-start"
          option-label="label"
          option-value="value"
          size="small"
          :allow-empty="false"
          :aria-label="t('mcp.mode')"
          :options="modeOptions" />
        <Transition mode="out-in" name="swap">
          <p
            v-if="useOAuth"
            key="oauth"
            class="max-w-prose text-ink-muted text-sm">
            {{ t("mcp.oauthHint") }}
          </p>
          <div
            v-else-if="token === null"
            key="create"
            class="flex flex-wrap gap-3 items-center justify-between">
            <p class="max-w-prose text-ink-muted text-sm">
              {{ t("mcp.tokenHint") }}
            </p>
            <Button
              icon="pi pi-key"
              size="small"
              :label="t('mcp.createToken')"
              :loading="creating"
              @click="createToken"></Button>
          </div>
          <div v-else key="created" class="flex flex-col gap-2">
            <div class="flex gap-2 items-center p-1.5 reveal-glow well">
              <code
                class="flex-1 font-code min-w-0 overflow-x-auto px-2 py-1 select-all text-ink text-sm whitespace-nowrap">
                {{ token }}
              </code>
            </div>
            <p class="flex gap-2 items-start text-warn text-xs">
              <i
                class="mt-0.5 pi pi-exclamation-triangle"
                aria-hidden="true"></i>
              <span>
                {{ t("mcp.tokenOnce") }}
                <template v-if="tokenExpires">
                  {{
                    t("mcp.tokenExpires", { date: fmtDateTime(tokenExpires) })
                  }}
                </template>
              </span>
            </p>
          </div>
        </Transition>
      </div>

      <!-- Client configuration -->
      <div class="flex flex-col gap-2 reveal" style="--i: 2">
        <!-- Six clients do not fit a phone: the picker scrolls sideways -->
        <div class="client-scroll">
          <SlideSelect
            v-model="client"
            class="shrink-0"
            option-label="label"
            option-value="value"
            size="small"
            :allow-empty="false"
            :aria-label="t('mcp.client')"
            :options="clientOptions" />
        </div>
        <Transition mode="out-in" name="swap">
          <p :key="client" class="text-ink-faint text-xs">
            {{ snippetWhere }}
          </p>
        </Transition>
        <div class="relative snippet well">
          <Transition mode="out-in" name="fade">
            <pre
              :key="`${client}:${useOAuth}:${token !== null}`"
              class="font-code overflow-x-auto p-3 pr-24 text-ink text-xs/5"
              :aria-label="
                t('mcp.snippetLabel', { client: t(`mcp.clients.${client}`) })
              "
              tabindex="0"
              >{{ snippet }}</pre>
          </Transition>
          <SwapButton
            class="absolute right-1.5 top-1.5"
            severity="secondary"
            size="small"
            variant="outlined"
            :icon="copied === 'snippet' ? 'pi pi-check' : 'pi pi-copy'"
            :label="copied === 'snippet' ? t('mcp.copied') : t('common.copy')"
            @click="copy('snippet')" />
        </div>
        <Collapse :open="useOAuth">
          <Transition mode="out-in" name="swap">
            <p
              :key="client"
              class="flex gap-1.5 items-start pt-0.5 text-ink-muted text-xs">
              <i
                class="mt-0.5 pi pi-sign-in text-accent"
                aria-hidden="true"></i>
              {{ t(`mcp.login.${client}`) }}
            </p>
          </Transition>
        </Collapse>
        <Collapse :open="!useOAuth && token === null">
          <p class="flex gap-1.5 items-center pt-0.5 text-ink-faint text-xs">
            <i class="pi pi-info-circle" aria-hidden="true"></i>
            {{ t("mcp.placeholderNote") }}
          </p>
        </Collapse>
      </div>

      <!-- What the AI can and cannot do -->
      <ul
        class="flex flex-col gap-1.5 reveal text-ink-muted text-sm"
        style="--i: 3">
        <li class="flex gap-2 items-start">
          <i
            class="mt-1 pi pi-shield text-accent text-xs"
            aria-hidden="true"></i>
          {{ t("mcp.safetyPermissions") }}
        </li>
        <li class="flex gap-2 items-start">
          <i class="mt-1 pi pi-lock text-accent text-xs" aria-hidden="true"></i>
          {{ t("mcp.safetyKeys", { minutes: info.privkeyLinkMinutes }) }}
        </li>
        <li class="flex gap-2 items-start">
          <i
            class="mt-1 pi pi-history text-accent text-xs"
            aria-hidden="true"></i>
          {{ t("mcp.safetyAudit") }}
        </li>
      </ul>
    </div>
  </Transition>
</template>

<style scoped>
.mcp-off {
  display: flex;
  gap: 0.875rem;
  align-items: flex-start;
}
.mcp-off-icon {
  display: grid;
  place-items: center;
  flex: none;
  width: 2.25rem;
  height: 2.25rem;
  border-radius: 999px;
  color: var(--ink-muted);
  background: color-mix(in oklab, var(--ink-faint) 14%, transparent);
}
.client-scroll {
  max-width: 100%;
  overflow-x: auto;
  scrollbar-width: none;
  overscroll-behavior-x: contain;
}
.client-scroll::-webkit-scrollbar {
  display: none;
}
.client-scroll :deep(.p-selectbutton) {
  flex-wrap: nowrap;
}
.client-scroll :deep(.p-togglebutton) {
  flex: none;
  white-space: nowrap;
}
.snippet pre {
  margin: 0;
  white-space: pre;
}
.snippet pre:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: -2px;
  border-radius: inherit;
}
</style>
