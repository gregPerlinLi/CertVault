<script setup lang="ts">
import type { InspectResultDTO } from "@api/types";
import {
  convertDerToPem,
  convertPemToDer,
  convertPemToPfx,
  inspectInput
} from "@api/user/cert";
import { b64ToU8Arr, readFileAsB64, saveFile, textToB64 } from "@utils/index";

/* Services */
const { t } = useI18n();
const { success, info, warn, error, remove } = useNotify();

/* Helpers */
const PEM_LABEL = { cert: "CERTIFICATE", key: "PRIVATE KEY" } as const;
type Kind = keyof typeof PEM_LABEL;

/** BASE64 encoded PEM from a PEM text or raw DER bytes */
const toPemB64 = (bytes: Uint8Array, kind: Kind) => {
  const text = new TextDecoder().decode(bytes);
  const begin = text.indexOf("-----BEGIN");
  if (begin >= 0) {
    return textToB64(text.slice(begin));
  }
  const body = window.btoa(String.fromCharCode(...bytes));
  const lines = body.match(/.{1,64}/g) ?? [];
  return textToB64(
    `-----BEGIN ${PEM_LABEL[kind]}-----\n${lines.join("\n")}\n-----END ${PEM_LABEL[kind]}-----\n`
  );
};
const fileBytes = async (file: File) =>
  new Uint8Array(await file.arrayBuffer());
const baseName = (name: string) =>
  name.replace(/\.[^.]+$/, "") || "certificate";

/* Inspect: one input, the server tells certificate, chain and private key apart */
const inspect = reactive({
  text: "",
  /** Raw bytes of a binary (DER) file, BASE64 encoded */
  binary: null as string | null,
  fileName: null as string | null,
  busy: false,
  result: null as InspectResultDTO | null,
  /** PFX password, asked for once the server says the file is locked */
  password: "",
  needsPassword: false,
  wrongPassword: false,
  /** Changes with every new result, so it settles in */
  resultKey: 0
});
const refPfxPassword = useTemplateRef<{ $el: HTMLElement }>("pfx-password");
/** Quick local guess shown while typing */
const guess = computed(() => {
  if (inspect.binary !== null) {
    return /\.(pfx|p12)$/i.test(inspect.fileName ?? "")
      ? t("tools.detect.pfx")
      : t("tools.detect.binary");
  }
  const text = inspect.text;
  const certs =
    text.match(/-----BEGIN [A-Z0-9 ]*CERTIFICATE-----/g)?.length ?? 0;
  if (certs > 1) {
    return t("tools.detect.chain", { n: certs });
  }
  if (certs === 1) {
    return t("tools.detect.cert");
  }
  if (/-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----/.test(text)) {
    return t("tools.detect.key");
  }
  return null;
});
const resultType = computed(() => {
  switch (inspect.result?.type) {
    case "CHAIN":
      return t("tools.detect.chain", {
        n: inspect.result.chain?.chain.length ?? 0
      });
    case "CERTIFICATE":
      return t("tools.detect.cert");
    case "PRIVATE_KEY":
      return t("tools.detect.key");
    case "PKCS12":
      return t("tools.detect.pfx");
    default:
      return null;
  }
});
const onInspectFile = async (ev: Event) => {
  const input = ev.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = "";
  if (!file) {
    return;
  }
  const bytes = await fileBytes(file);
  const text = new TextDecoder().decode(bytes);
  inspect.fileName = file.name;
  inspect.password = "";
  inspect.needsPassword = false;
  inspect.wrongPassword = false;
  if (text.includes("-----BEGIN")) {
    inspect.binary = null;
    inspect.text = text.slice(text.indexOf("-----BEGIN")).trim();
  } else {
    inspect.text = "";
    inspect.binary = await readFileAsB64(file);
  }
  runInspect();
};
const runInspect = async () => {
  const text = inspect.text.trim();
  if (text.length === 0 && inspect.binary === null) {
    warn(t("tools.inputEmpty"));
    return;
  }
  // The previous result stays (dimmed) until the new one arrives
  inspect.busy = true;
  try {
    const res = await inspectInput({
      input: inspect.binary ?? textToB64(text),
      password: inspect.needsPassword ? inspect.password : undefined
    });
    const locked =
      res.pkcs12?.passwordRequired === true ||
      res.pkcs12?.wrongPassword === true;
    if (locked) {
      // Keep the form open and ask (again) for the password
      inspect.wrongPassword =
        res.pkcs12!.wrongPassword && inspect.needsPassword;
      inspect.needsPassword = true;
      await nextTick();
      refPfxPassword.value?.$el.querySelector("input")?.focus();
    } else {
      inspect.result = res;
      inspect.resultKey++;
    }
  } catch (err: unknown) {
    error((err as Error).message, t("tools.inspectFailed"));
  }
  inspect.busy = false;
};
const clearInspect = () => {
  inspect.text = "";
  inspect.binary = null;
  inspect.fileName = null;
  inspect.result = null;
  inspect.password = "";
  inspect.needsPassword = false;
  inspect.wrongPassword = false;
};
watch(
  () => inspect.text,
  (v) => {
    if (v !== "" && inspect.binary !== null) {
      inspect.binary = null;
      inspect.fileName = null;
      inspect.needsPassword = false;
    }
  }
);

/* Convert */
type Mode = "pemToPfx" | "pemToDer" | "derToPem";
const convert = reactive({
  mode: "pemToPfx" as Mode,
  cert: null as File | null,
  key: null as File | null,
  password: "",
  compatible: false,
  busy: false
});
const modeOptions = computed(() =>
  (["pemToPfx", "pemToDer", "derToPem"] as const).map((value) => ({
    value,
    label: t(`tools.${value}`)
  }))
);
const accept = computed(() =>
  convert.mode === "derToPem"
    ? { cert: ".der,.cer,.crt", key: ".der,.key" }
    : { cert: ".pem,.crt,.cer", key: ".pem,.key" }
);
const onConvertFile = (slot: Kind, ev: Event) => {
  const input = ev.target as HTMLInputElement;
  convert[slot] = input.files?.[0] ?? null;
  input.value = "";
};
const runConvert = async () => {
  if (convert.cert === null) {
    warn(t("tools.certMissing"));
    return;
  }
  convert.busy = true;
  const msg = info(t("tools.converting"));
  try {
    const certBytes = await fileBytes(convert.cert);
    const keyBytes = convert.key ? await fileBytes(convert.key) : null;
    const name = baseName(convert.cert.name);
    if (convert.mode === "pemToPfx") {
      const pfx = await convertPemToPfx({
        cert: toPemB64(certBytes, "cert"),
        privkey: keyBytes ? toPemB64(keyBytes, "key") : undefined,
        password: convert.password,
        compatible: convert.compatible,
        abort: { timeout: 30000 }
      });
      saveFile(
        `${name}.pfx`,
        new Blob([b64ToU8Arr(pfx)], { type: "application/x-pkcs12" })
      );
    } else if (convert.mode === "pemToDer") {
      const res = await convertPemToDer({
        cert: toPemB64(certBytes, "cert"),
        privkey: keyBytes ? toPemB64(keyBytes, "key") : undefined
      });
      saveFile(
        `${name}.der`,
        new Blob([b64ToU8Arr(res.cert)], { type: "application/x-x509-ca-cert" })
      );
      if (res.privkey) {
        saveFile(
          `${name}.key.der`,
          new Blob([b64ToU8Arr(res.privkey)], {
            type: "application/octet-stream"
          })
        );
      }
    } else {
      const res = await convertDerToPem({
        cert: await readFileAsB64(convert.cert),
        privkey: convert.key ? await readFileAsB64(convert.key) : undefined
      });
      saveFile(
        `${name}.pem`,
        new Blob([b64ToU8Arr(res.cert)], { type: "application/x-pem-file" })
      );
      if (res.privkey) {
        saveFile(
          `${name}.key`,
          new Blob([b64ToU8Arr(res.privkey)], {
            type: "application/x-pem-file"
          })
        );
      }
    }
    success(t("tools.converted"));
  } catch (err: unknown) {
    error((err as Error).message, t("tools.convertFailed"));
  }
  remove(msg);
  convert.busy = false;
};
watch(
  () => convert.mode,
  () => {
    convert.cert = null;
    convert.key = null;
  }
);
</script>

<template>
  <div class="gap-4 grid grid-cols-1 xl:grid-cols-2 xl:items-start">
    <!-- Inspect -->
    <Island
      class="rise"
      :description="t('tools.inspectDesc')"
      :title="t('tools.inspectTitle')">
      <form class="flex flex-col gap-3" @submit.prevent="runInspect">
        <div class="relative">
          <Textarea
            v-model="inspect.text"
            class="font-code text-xs w-full"
            rows="10"
            spellcheck="false"
            :aria-describedby="guess ? 'inspect-guess' : undefined"
            :aria-label="t('tools.inspectTitle')"
            :disabled="inspect.binary !== null && inspect.busy"
            :placeholder="
              inspect.binary !== null ? undefined : t('tools.pastePlaceholder')
            " />
          <Transition name="fade">
            <p
              v-if="inspect.binary !== null && inspect.text === ''"
              class="absolute flex gap-2 inset-x-3 items-center pointer-events-none text-ink-muted text-sm top-3">
              <i class="pi pi-file" aria-hidden="true"></i>
              {{ t("tools.binaryLoaded", { name: inspect.fileName ?? "" }) }}
            </p>
          </Transition>
        </div>
        <Collapse class="-mt-3" :open="!!guess">
          <p
            id="inspect-guess"
            class="flex gap-1.5 items-center pt-3 text-ink-faint text-xs"
            aria-live="polite">
            <i class="pi pi-sparkles text-[0.6875rem]" aria-hidden="true"></i>
            <Transition mode="out-in" name="swap">
              <span :key="guess ?? ''">{{
                t("tools.detect.looksLike", { type: guess ?? "" })
              }}</span>
            </Transition>
          </p>
        </Collapse>
        <Collapse class="-mt-3" :open="inspect.needsPassword">
          <div class="pt-3">
            <Field
              error-id="pfx-password-error"
              for="pfx-password"
              :error="
                inspect.wrongPassword ? t('tools.pfx.wrongPassword') : undefined
              "
              :hint="t('tools.pfx.passwordHint')"
              :label="
                t('tools.pfx.password', { name: inspect.fileName ?? '' })
              ">
              <Password
                ref="pfx-password"
                v-model="inspect.password"
                input-class="w-full"
                input-id="pfx-password"
                :feedback="false"
                :input-props="{
                  autocomplete: 'off',
                  'aria-describedby': inspect.wrongPassword
                    ? 'pfx-password-error'
                    : undefined
                }"
                :invalid="inspect.wrongPassword"
                toggle-mask
                @update:model-value="inspect.wrongPassword = false" />
            </Field>
          </div>
        </Collapse>
        <div class="flex flex-wrap gap-2 items-center">
          <label class="file-btn">
            <input
              class="sr-only"
              type="file"
              accept=".pem,.crt,.cer,.der,.key,.ca-bundle,.pfx,.p12"
              @change="onInspectFile" />
            <i class="pi pi-folder-open"></i>
            {{ t("tools.chooseFile") }}
          </label>
          <Transition mode="out-in" name="swap">
            <span
              v-if="inspect.fileName"
              :key="inspect.fileName"
              class="max-w-48 text-ink-faint text-xs truncate">
              {{ inspect.fileName }}
            </span>
          </Transition>
          <Button
            class="ml-auto"
            severity="secondary"
            variant="text"
            :disabled="
              (inspect.text.length === 0 && inspect.binary === null) ||
              inspect.busy
            "
            :label="t('tools.clear')"
            @click="clearInspect"></Button>
          <Button
            icon="pi pi-search"
            type="submit"
            :label="t('tools.inspect')"
            :loading="inspect.busy"></Button>
        </div>
      </form>
      <!-- Result: a placeholder the first time, then each new result settles in -->
      <Transition mode="out-in" name="swap">
        <div
          v-if="inspect.busy && !inspect.result && !inspect.needsPassword"
          key="loading"
          class="border-hairline border-t flex flex-col gap-3 mt-4 pt-4"
          role="status"
          :aria-label="t('tools.inspecting')">
          <Skeleton height="1rem" width="8rem" />
          <Skeleton height="2.5rem" />
          <Skeleton height="2.5rem" width="90%" />
          <Skeleton height="2.5rem" width="75%" />
        </div>
        <section
          v-else-if="inspect.result"
          :key="inspect.resultKey"
          class="border-hairline border-t flex flex-col gap-4 mt-4 pt-4 result"
          :data-busy="inspect.busy || undefined"
          :aria-busy="inspect.busy || undefined"
          :aria-label="t('tools.result')">
          <p class="flex gap-2 items-center text-ink-muted text-xs">
            {{ t("tools.detect.detected") }}
            <StatusPill tone="accent" :label="resultType ?? ''" />
          </p>
          <Pkcs12View
            v-if="inspect.result.pkcs12"
            :result="inspect.result.pkcs12" />
          <CertChainView
            v-else-if="inspect.result.chain"
            :result="inspect.result.chain" />
          <X509Details
            v-else-if="inspect.result.certificate"
            :details="inspect.result.certificate" />
          <PrivkeyDetails
            v-else-if="inspect.result.privateKey"
            :details="inspect.result.privateKey" />
        </section>
      </Transition>
    </Island>

    <!-- Convert -->
    <Island
      class="rise"
      style="--i: 1"
      :description="t('tools.convertDesc')"
      :title="t('tools.convertTitle')">
      <form class="flex flex-col gap-4" @submit.prevent="runConvert">
        <SlideSelect
          v-model="convert.mode"
          class="self-start"
          option-label="label"
          option-value="value"
          :allow-empty="false"
          :aria-label="t('tools.mode')"
          :options="modeOptions" />
        <div class="gap-3 grid grid-cols-1 sm:grid-cols-2">
          <label
            v-for="slot in ['cert', 'key'] as const"
            :key="slot"
            class="drop"
            :data-filled="convert[slot] !== null || undefined">
            <input
              class="sr-only"
              type="file"
              :accept="accept[slot]"
              :disabled="convert.busy"
              @change="onConvertFile(slot, $event)" />
            <span class="drop-icon">
              <Transition mode="out-in" name="pop">
                <i
                  :key="convert[slot] !== null ? 'done' : 'empty'"
                  class="pi"
                  :class="
                    convert[slot] !== null
                      ? 'pi-check'
                      : slot === 'cert'
                        ? 'pi-file'
                        : 'pi-key'
                  "></i>
              </Transition>
            </span>
            <span
              class="font-semibold text-ink text-sm"
              :required="slot === 'cert' || undefined">
              {{ slot === "cert" ? t("tools.certFile") : t("tools.keyFile") }}
            </span>
            <Transition mode="out-in" name="swap">
              <span
                :key="convert[slot]?.name ?? ''"
                class="max-w-full text-ink-faint text-xs truncate">
                {{ convert[slot]?.name ?? t("tools.choose") }}
              </span>
            </Transition>
          </label>
        </div>
        <Collapse class="-mt-4" :open="convert.mode === 'pemToPfx'">
          <div class="flex flex-col gap-4 pt-4">
            <Field
              for="tools-pfx-password"
              :hint="t('tools.pfxPasswordHint')"
              :label="t('tools.pfxPassword')">
              <Password
                v-model="convert.password"
                input-class="w-full"
                input-id="tools-pfx-password"
                :feedback="false"
                :input-props="{ autocomplete: 'new-password' }"
                toggle-mask />
            </Field>
            <PfxCompatSwitch
              v-model="convert.compatible"
              input-id="tools-pfx-compat" />
          </div>
        </Collapse>
        <Button
          class="self-end"
          icon="pi pi-download"
          type="submit"
          :label="t('tools.convert')"
          :loading="convert.busy"></Button>
      </form>
    </Island>
  </div>
</template>

<style scoped>
/* A result being replaced stays visible but dimmed until the new one arrives */
.result {
  transition: opacity var(--dur) var(--ease-out);
}
.result[data-busy] {
  opacity: 0.45;
}
.drop-icon {
  transition:
    color var(--dur) var(--ease-out),
    background-color var(--dur) var(--ease-out);
}
.file-btn {
  display: inline-flex;
  align-items: center;
  gap: 0.5rem;
  padding: 0.5rem 0.875rem;
  border-radius: 999px;
  border: 1px solid var(--hairline);
  background: var(--well);
  color: var(--ink);
  font-size: 0.875rem;
  font-weight: 500;
  cursor: pointer;
  transition:
    border-color var(--dur-fast) ease,
    background-color var(--dur-fast) ease;
}
.file-btn:hover {
  background: var(--accent-soft);
}
.file-btn:focus-within {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}
.drop {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 0.375rem;
  padding: 1rem;
  border-radius: 18px;
  border: 1.5px dashed color-mix(in srgb, var(--ink-faint), transparent 50%);
  background: var(--well);
  cursor: pointer;
  transition:
    border-color var(--dur-fast) ease,
    background-color var(--dur-fast) ease;
}
.drop:hover,
.drop:focus-within {
  border-color: var(--accent);
  background: var(--accent-soft);
}
.drop:focus-within {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}
.drop[data-filled] {
  border-style: solid;
  border-color: color-mix(in srgb, var(--success), transparent 50%);
}
.drop-icon {
  display: grid;
  place-items: center;
  width: 2rem;
  height: 2rem;
  border-radius: 11px;
  color: var(--accent);
  background: var(--accent-soft);
}
.drop[data-filled] .drop-icon {
  color: var(--success);
  background: var(--success-soft);
}
</style>
