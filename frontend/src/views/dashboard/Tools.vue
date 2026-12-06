<script setup lang="ts">
import type { CertDetailDTO } from "@api/types";
import type { DetailRow } from "@utils/cert";
import {
  analyzeCert,
  analyzePrivkey,
  convertDerToPem,
  convertPemToDer,
  convertPemToPfx
} from "@api/user/cert";
import { b64ToU8Arr, readFileAsB64, saveFile, textToB64 } from "@utils/index";
import { privkeyDetailRows } from "@utils/cert";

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

/* Inspect */
const inspect = reactive({
  kind: "cert" as Kind,
  text: "",
  fileName: null as string | null,
  busy: false,
  cert: null as CertDetailDTO | null,
  rows: null as DetailRow[] | null
});
const onInspectFile = async (ev: Event) => {
  const input = ev.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = "";
  if (!file) {
    return;
  }
  const bytes = await fileBytes(file);
  inspect.fileName = file.name;
  inspect.text = new TextDecoder()
    .decode(b64ToU8Arr(toPemB64(bytes, inspect.kind)))
    .trim();
  runInspect();
};
const runInspect = async () => {
  const text = inspect.text.trim();
  if (text.length === 0) {
    warn(t("tools.inputEmpty"));
    return;
  }
  inspect.busy = true;
  inspect.cert = null;
  inspect.rows = null;
  try {
    const b64 = toPemB64(new TextEncoder().encode(text), inspect.kind);
    if (inspect.kind === "cert") {
      inspect.cert = await analyzeCert({ cert: b64 });
    } else {
      inspect.rows = privkeyDetailRows(
        await analyzePrivkey({ privkey: b64 }),
        t
      );
    }
  } catch (err: unknown) {
    error((err as Error).message, t("tools.inspectFailed"));
  }
  inspect.busy = false;
};
const clearInspect = () => {
  inspect.text = "";
  inspect.fileName = null;
  inspect.cert = null;
  inspect.rows = null;
};
watch(
  () => inspect.kind,
  () => clearInspect()
);
const copy = async (v: string) => {
  try {
    await navigator.clipboard.writeText(v);
    success(t("common.copied"));
  } catch {
    warn(t("common.copyFailed"));
  }
};

/* Convert */
type Mode = "pemToPfx" | "pemToDer" | "derToPem";
const convert = reactive({
  mode: "pemToPfx" as Mode,
  cert: null as File | null,
  key: null as File | null,
  password: "",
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
        <SlideSelect
          v-model="inspect.kind"
          class="self-start"
          option-label="label"
          option-value="value"
          :allow-empty="false"
          :aria-label="t('tools.inspectTitle')"
          :options="[
            { value: 'cert', label: t('tools.tabCert') },
            { value: 'key', label: t('tools.tabKey') }
          ]" />
        <Textarea
          v-model="inspect.text"
          class="font-code text-xs"
          rows="8"
          spellcheck="false"
          :aria-label="
            inspect.kind === 'cert' ? t('tools.tabCert') : t('tools.tabKey')
          "
          :placeholder="
            inspect.kind === 'cert'
              ? t('tools.pastePlaceholderCert')
              : t('tools.pastePlaceholderKey')
          " />
        <div class="flex flex-wrap gap-2 items-center">
          <label class="file-btn">
            <input
              class="sr-only"
              type="file"
              :accept="
                inspect.kind === 'cert'
                  ? '.pem,.crt,.cer,.der'
                  : '.pem,.key,.der'
              "
              @change="onInspectFile" />
            <i class="pi pi-folder-open"></i>
            {{ t("tools.chooseFile") }}
          </label>
          <span
            v-if="inspect.fileName"
            class="max-w-48 text-ink-faint text-xs truncate">
            {{ inspect.fileName }}
          </span>
          <Button
            class="ml-auto"
            severity="secondary"
            variant="text"
            :disabled="inspect.text.length === 0 || inspect.busy"
            :label="t('tools.clear')"
            @click="clearInspect"></Button>
          <Button
            icon="pi pi-search"
            type="submit"
            :label="t('tools.inspect')"
            :loading="inspect.busy"></Button>
        </div>
      </form>
      <section
        v-if="inspect.cert"
        class="border-hairline border-t mt-4 pt-4"
        :aria-label="t('tools.result')">
        <X509Details :details="inspect.cert" />
      </section>
      <section
        v-else-if="inspect.rows"
        class="border-hairline border-t mt-4 pt-2"
        :aria-label="t('tools.result')">
        <dl class="divide-hairline divide-y">
          <div
            v-for="row in inspect.rows"
            :key="row.label"
            class="flex flex-col gap-1.5 py-2.5">
            <dt
              class="flex items-center justify-between text-ink-muted text-sm">
              {{ row.label }}
              <Button
                v-if="row.long"
                class="h-7 w-7"
                icon="pi pi-copy"
                severity="secondary"
                size="small"
                variant="text"
                rounded
                :aria-label="`${t('common.copy')}: ${row.label}`"
                @click="copy(row.value)"></Button>
            </dt>
            <dd>
              <pre
                class="break-all font-code text-ink text-xs whitespace-pre-wrap"
                :class="
                  row.long ? 'max-h-48 overflow-y-auto px-3 py-2 well' : ''
                "
                >{{ row.value }}</pre
              >
            </dd>
          </div>
        </dl>
      </section>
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
              <i
                class="pi"
                :class="
                  convert[slot] !== null
                    ? 'pi-check'
                    : slot === 'cert'
                      ? 'pi-file'
                      : 'pi-key'
                "></i>
            </span>
            <span
              class="font-semibold text-ink text-sm"
              :required="slot === 'cert' || undefined">
              {{ slot === "cert" ? t("tools.certFile") : t("tools.keyFile") }}
            </span>
            <span class="max-w-full text-ink-faint text-xs truncate">
              {{ convert[slot]?.name ?? t("tools.choose") }}
            </span>
          </label>
        </div>
        <Field
          v-if="convert.mode === 'pemToPfx'"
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
