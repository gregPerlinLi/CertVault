<script setup lang="ts">
import type {
  CaInfoDTO,
  CertInfoDTO,
  ChainDTO,
  IdentityProof
} from "@api/types";
import { getCaPrivKey } from "@api/admin/cert/ca";
import { getCaCert, getCaChains } from "@api/user/cert/ca";
import {
  getSslCert,
  getSslChains,
  getSslPrivKey,
  getSslProfile
} from "@api/user/cert/ssl";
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
const { t, fmtDate } = useI18n();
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
const keyFormat = ref<"pem" | "pfx" | "mobileconfig">("pem");
/** More than one when a CA in the chain is cross-signed */
const chains = ref<ChainDTO[]>([]);
const anchor = ref<string>();
const anchorId = useId();
const profileChain = ref(true);
const chainId = useId();
const pfxPassword = ref("");
const pfxCompatible = ref(false);
const compatId = useId();
const passwordId = useId();

/* Computed */
const selectedChain = computed(() =>
  chains.value.find((c) => c.anchor === anchor.value)
);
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
  { value: "pfx", label: "PFX (PKCS#12)" },
  // Identity profiles for client authentication on Apple devices (SSL only)
  ...(variant === "ssl" && data?.algorithm !== "Ed25519"
    ? [{ value: "mobileconfig", label: t("exportDlg.appleProfile") }]
    : [])
]);
/** The CA whose chain an Apple device should trust */
const profileCa = computed(() =>
  data
    ? variant === "ca"
      ? data.uuid
      : (data as CertInfoDTO).caUuid
    : undefined
);
/** Apple devices do not support Ed25519 (the CA list holds the CA's algorithm, SSL the leaf's) */
const appleSupported = computed(() => data?.algorithm !== "Ed25519");
/** The key format needs its own password */
const needsKeyPassword = computed(
  () => keyFormat.value === "pfx" || keyFormat.value === "mobileconfig"
);

/** The file itself needs a password first */
const keyPasswordMissing = computed(
  () => keyFormat.value === "mobileconfig" && pfxPassword.value.length === 0
);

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
      needRootCa,
      anchor: isChain ? anchor.value : undefined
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
const onSubmit = async (
  proof: IdentityProof = { password: password.value }
) => {
  busy.exportPrivKey = true;
  const msg = info(t("exportDlg.keyProgress"));

  try {
    if (keyFormat.value === "mobileconfig") {
      const profile = await getSslProfile({
        uuid: data!.uuid,
        ...proof,
        p12Password: pfxPassword.value,
        includeChain: profileChain.value
      });
      saveFile(
        `${data!.uuid}.mobileconfig`,
        new Blob([b64ToU8Arr(profile)], {
          type: "application/x-apple-aspen-config"
        })
      );
    } else if (keyFormat.value === "pfx") {
      const key = await getPrivKeyFn.value({
        uuid: data!.uuid,
        ...proof
      });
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
      const key = await getPrivKeyFn.value({
        uuid: data!.uuid,
        ...proof
      });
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

/** Offer the roots a chain can end at; without a choice nothing is shown */
const loadChains = async () => {
  chains.value = [];
  anchor.value = undefined;
  const uuid = data?.uuid;
  if (!uuid) {
    return;
  }
  const list = await (variant === "ca" ? getCaChains : getSslChains)({
    uuid
  }).catch(() => []);
  if (visible.value && data?.uuid === uuid) {
    chains.value = list;
    anchor.value = list.find((c) => c.usual)?.anchor;
  }
};

/* Watch */
watch(visible, () => {
  if (visible.value) {
    loadChains();
  }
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
    profileChain.value = true;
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
        <Collapse class="-mt-3" :open="chains.length > 1">
          <div class="pt-3">
            <Field
              :for="anchorId"
              :hint="
                t('exportDlg.anchorHint', {
                  path: selectedChain?.cas.join(' → ') ?? ''
                })
              "
              :label="t('exportDlg.anchor')">
              <Select
                v-model="anchor"
                class="w-full"
                option-label="anchorName"
                option-value="anchor"
                :input-id="anchorId"
                :options="chains">
                <template #option="{ option }">
                  <span class="flex flex-col min-w-0">
                    <span class="truncate">{{ option.anchorName }}</span>
                    <span class="text-ink-faint text-xs">
                      {{
                        option.usual
                          ? t("exportDlg.anchorUsual")
                          : t("exportDlg.anchorCross")
                      }}
                      · {{ fmtDate(option.notAfter) }}
                    </span>
                  </span>
                </template>
              </Select>
            </Field>
          </div>
        </Collapse>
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
        v-if="profileCa"
        class="flex flex-col gap-3 pt-5 border-hairline border-t">
        <div>
          <h3 class="flex font-semibold gap-2 items-center text-ink text-sm">
            <i class="pi pi-apple text-xs"></i>
            {{ t("appleProfile.title") }}
          </h3>
          <p class="text-ink-muted text-xs">
            {{
              variant === "ca"
                ? t("appleProfile.hintCa")
                : t("appleProfile.hintSsl")
            }}
          </p>
        </div>
        <AppleProfilePanel v-if="appleSupported" :ca-uuid="profileCa" />
        <p v-else class="apple-unsupported text-sm" role="note">
          <i class="pi pi-info-circle" aria-hidden="true"></i>
          <span>{{ t("appleProfile.ed25519") }}</span>
        </p>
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
        <form class="flex flex-col gap-2" @submit.prevent="onSubmit()">
          <SlideSelect
            v-model="keyFormat"
            class="self-start"
            option-label="label"
            option-value="value"
            size="small"
            :allow-empty="false"
            :aria-label="t('exportDlg.keyFormat')"
            :options="keyFormatOptions" />
          <Collapse class="-mt-2" :open="needsKeyPassword">
            <div class="pt-2">
              <Password
                v-model="pfxPassword"
                class="w-full"
                input-class="w-full"
                :aria-label="
                  keyFormat === 'mobileconfig'
                    ? t('exportDlg.profilePassword')
                    : t('exportDlg.pfxPassword')
                "
                :feedback="false"
                :input-props="{ autocomplete: 'new-password' }"
                :placeholder="
                  keyFormat === 'mobileconfig'
                    ? t('exportDlg.profilePassword')
                    : t('exportDlg.pfxPassword')
                "
                :required="keyFormat === 'mobileconfig'"
                toggle-mask />
            </div>
          </Collapse>
          <Collapse class="-mt-2" :open="keyFormat === 'mobileconfig'">
            <div class="flex flex-col gap-2 pt-2">
              <p class="text-ink-muted text-xs">
                {{ t("exportDlg.profileKeyHint") }}
              </p>
              <label
                class="cursor-pointer flex gap-2 items-center text-sm"
                :for="chainId">
                <Checkbox v-model="profileChain" binary :input-id="chainId" />
                <span class="text-ink">{{ t("exportDlg.profileChain") }}</span>
              </label>
            </div>
          </Collapse>
          <Collapse class="-mt-2" :open="keyFormat === 'pfx'">
            <div class="pt-2">
              <PfxCompatSwitch v-model="pfxCompatible" :input-id="compatId" />
            </div>
          </Collapse>
          <IdentityField
            v-model="password"
            class="pt-1"
            :disabled="busy.exportPrivKey"
            :input-id="passwordId"
            :passkey-disabled="keyPasswordMissing"
            @passkey="onSubmit" />
          <SwapButton
            class="self-end"
            icon="pi pi-key"
            severity="secondary"
            type="submit"
            variant="outlined"
            :disabled="password.length === 0 || keyPasswordMissing"
            :label="
              keyFormat === 'mobileconfig'
                ? t('exportDlg.exportProfile')
                : keyFormat === 'pfx'
                  ? t('exportDlg.exportPfx')
                  : t('exportDlg.exportKey')
            "
            :loading="busy.exportPrivKey" />
        </form>
      </section>
    </div>
  </GlassDialog>
</template>

<style scoped>
.apple-unsupported {
  display: flex;
  gap: 0.625rem;
  align-items: flex-start;
  padding: 0.75rem 0.875rem;
  border-radius: 14px;
  color: var(--ink);
  background: var(--warn-soft, var(--well));
}
.apple-unsupported .pi {
  margin-top: 0.15rem;
  color: var(--warn);
}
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
