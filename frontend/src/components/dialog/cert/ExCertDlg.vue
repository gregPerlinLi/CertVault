<script setup lang="ts">
import type { CaInfoDTO, CertInfoDTO } from "@api/types";
import { getCaPrivKey } from "@api/admin/cert/ca";
import { getCaCert } from "@api/user/cert/ca";
import { getSslCert, getSslPrivKey } from "@api/user/cert/ssl";
import { convertPemToDer, convertPemToPfx } from "@api/user/cert";
import { b64ToU8Arr, saveFile } from "@utils/index";

/* Models */
const visible = defineModel<boolean>("visible");

// Properties
const { variant, data } = defineProps<{
  variant: "ca" | "ssl";
  data?: CaInfoDTO | CertInfoDTO;
}>();

/* Services */
const { t } = useI18n();
const { success, info, error, remove } = useNotify();

/* Stores */
const { isAdmin, isSuperadmin } = useUserStore();

/* Reactives */
const busy = reactive({
  exportCert: false,
  exportChain: false,
  exportChainRoot: false,
  exportDer: false,
  exportPrivKey: false
});
const password = ref("");
const keyFormat = ref<"pem" | "pfx">("pem");
const pfxPassword = ref("");
const pfxCompatible = ref(false);
const compatId = useId();

/* Computed */
const canClose = computed(
  () =>
    !busy.exportCert &&
    !busy.exportChain &&
    !busy.exportChainRoot &&
    !busy.exportDer &&
    !busy.exportPrivKey
);
const getCertFn = computed(() => (variant === "ca" ? getCaCert : getSslCert));
const getPrivKeyFn = computed(() =>
  variant === "ca" ? getCaPrivKey : getSslPrivKey
);
const options = computed(() => [
  {
    key: "single",
    label: t("exportDlg.single"),
    icon: "pi-file",
    ext: ".pem",
    busy: busy.exportCert,
    run: () => exportCert()
  },
  {
    key: "chain",
    label: t("exportDlg.chain"),
    icon: "pi-link",
    ext: ".pem",
    busy: busy.exportChain,
    run: () => exportCert(true)
  },
  {
    key: "chain-root",
    label: t("exportDlg.chainRoot"),
    icon: "pi-sitemap",
    ext: ".pem",
    busy: busy.exportChainRoot,
    run: () => exportCert(true, true)
  },
  {
    key: "der",
    label: t("exportDlg.der"),
    icon: "pi-box",
    ext: ".der",
    busy: busy.exportDer,
    run: () => exportDer()
  }
]);
const keyFormatOptions = computed(() => [
  { value: "pem", label: "PEM" },
  { value: "pfx", label: "PFX (PKCS#12)" }
]);

/* Actions */
const exportCert = async (
  isChain: boolean = false,
  needRootCa: boolean = false
) => {
  const msg = (() => {
    if (needRootCa) {
      busy.exportChainRoot = true;
      return info(t("exportDlg.progressChainRoot"));
    } else if (isChain) {
      busy.exportChain = true;
      return info(t("exportDlg.progressChain"));
    } else {
      busy.exportCert = true;
      return info(t("exportDlg.progress"));
    }
  })();

  try {
    const cert = await getCertFn.value({
      uuid: data!.uuid,
      isChain,
      needRootCa
    });
    const pem = new TextDecoder().decode(b64ToU8Arr(cert));
    const file = new Blob([pem], { type: "application/x-pem-file" });
    saveFile(`${data!.uuid}.pem`, file);

    success(isChain ? t("exportDlg.doneChain") : t("exportDlg.done"));
  } catch (err: unknown) {
    error((err as Error).message, t("exportDlg.certFailed"));
  }

  remove(msg);
  if (needRootCa) {
    busy.exportChainRoot = false;
  } else if (isChain) {
    busy.exportChain = false;
  } else {
    busy.exportCert = false;
  }
};
const exportDer = async () => {
  busy.exportDer = true;
  const msg = info(t("exportDlg.progress"));
  try {
    const pem = await getCertFn.value({ uuid: data!.uuid });
    const res = await convertPemToDer({ cert: pem });
    saveFile(
      `${data!.uuid}.der`,
      new Blob([b64ToU8Arr(res.cert)], { type: "application/x-x509-ca-cert" })
    );
    success(t("exportDlg.done"));
  } catch (err: unknown) {
    error((err as Error).message, t("exportDlg.certFailed"));
  }
  remove(msg);
  busy.exportDer = false;
};
const onSubmit = async () => {
  busy.exportPrivKey = true;
  const msg = info(t("exportDlg.keyProgress"));

  try {
    const key = await getPrivKeyFn.value({
      uuid: data!.uuid,
      password: password.value
    });
    if (keyFormat.value === "pfx") {
      const cert = await getCertFn.value({ uuid: data!.uuid });
      const pfx = await convertPemToPfx({
        cert,
        privkey: key,
        password: pfxPassword.value,
        compatible: pfxCompatible.value
      });
      saveFile(
        `${data!.uuid}.pfx`,
        new Blob([b64ToU8Arr(pfx)], { type: "application/x-pkcs12" })
      );
    } else {
      const pem = new TextDecoder().decode(b64ToU8Arr(key));
      const file = new Blob([pem], { type: "application/x-pem-file" });
      saveFile(`${data!.uuid}.key`, file);
    }

    password.value = "";
    pfxPassword.value = "";
    success(t("exportDlg.keyDone"));
  } catch (err: unknown) {
    error((err as Error).message, t("exportDlg.keyFailed"));
  }

  remove(msg);
  busy.exportPrivKey = false;
};

/* Watch */
watch(visible, () => {
  if (!visible.value) {
    busy.exportCert = false;
    busy.exportChain = false;
    busy.exportChainRoot = false;
    busy.exportDer = false;
    busy.exportPrivKey = false;
    password.value = "";
    pfxPassword.value = "";
    pfxCompatible.value = false;
    keyFormat.value = "pem";
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-file-export"
    width="42rem"
    :closable="canClose"
    :subtitle="data?.comment"
    :title="
      variant === 'ca' ? t('exportDlg.titleCa') : t('exportDlg.titleSsl')
    ">
    <div class="flex flex-col gap-6">
      <section class="flex flex-col gap-3">
        <div>
          <h3 class="font-semibold text-ink text-sm">
            {{ t("exportDlg.certSection") }}
          </h3>
          <p class="text-ink-muted text-xs">{{ t("exportDlg.certHint") }}</p>
        </div>
        <div class="gap-2 grid grid-cols-2 sm:grid-cols-4">
          <button
            v-for="o in options"
            :key="o.key"
            class="export-tile"
            type="button"
            :disabled="o.busy"
            @click="o.run">
            <i
              class="pi text-accent"
              :class="o.busy ? 'pi-spin pi-spinner' : o.icon"></i>
            <span class="font-medium text-ink text-sm whitespace-nowrap">{{
              o.label
            }}</span>
            <span class="font-code text-ink-faint text-[0.6875rem]">{{
              o.ext
            }}</span>
          </button>
        </div>
      </section>

      <section
        v-if="variant === 'ssl' || isAdmin || isSuperadmin"
        class="flex flex-col gap-3 pt-5 border-hairline border-t">
        <div>
          <h3 class="flex font-semibold gap-2 items-center text-ink text-sm">
            <i class="pi pi-lock text-warn text-xs"></i>
            {{ t("exportDlg.keySection") }}
          </h3>
          <p class="text-ink-muted text-xs">{{ t("exportDlg.keyHint") }}</p>
        </div>
        <form class="flex flex-col gap-2" @submit.prevent="onSubmit">
          <SlideSelect
            v-model="keyFormat"
            class="self-start"
            option-label="label"
            option-value="value"
            size="small"
            :allow-empty="false"
            :aria-label="t('exportDlg.keyFormat')"
            :options="keyFormatOptions" />
          <Password
            v-model="password"
            class="grow"
            input-class="w-full"
            :aria-label="t('exportDlg.password')"
            :feedback="false"
            :input-props="{ autocomplete: 'current-password' }"
            :placeholder="t('exportDlg.password')"
            required
            toggle-mask />
          <Password
            v-if="keyFormat === 'pfx'"
            v-model="pfxPassword"
            input-class="w-full"
            :aria-label="t('exportDlg.pfxPassword')"
            :feedback="false"
            :input-props="{ autocomplete: 'new-password' }"
            :placeholder="t('exportDlg.pfxPassword')"
            toggle-mask />
          <PfxCompatSwitch
            v-if="keyFormat === 'pfx'"
            v-model="pfxCompatible"
            :input-id="compatId" />
          <Button
            class="self-end"
            icon="pi pi-key"
            severity="secondary"
            type="submit"
            variant="outlined"
            :disabled="password.length === 0"
            :label="
              keyFormat === 'pfx'
                ? t('exportDlg.exportPfx')
                : t('exportDlg.exportKey')
            "
            :loading="busy.exportPrivKey"></Button>
        </form>
      </section>
    </div>
  </GlassDialog>
</template>

<style scoped>
.export-tile {
  min-width: 0;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 0.375rem;
  padding: 0.875rem;
  border-radius: 16px;
  background: var(--well);
  border: 1px solid var(--hairline);
  transition:
    background-color var(--dur-fast) ease,
    border-color var(--dur-fast) ease,
    transform var(--dur-fast) var(--ease-out);
}
.export-tile:hover:not(:disabled) {
  background: var(--accent-soft);
  border-color: color-mix(in srgb, var(--accent), transparent 70%);
}
.export-tile:active:not(:disabled) {
  transform: scale(0.97);
}
.export-tile:disabled {
  opacity: 0.7;
  cursor: progress;
}
</style>
