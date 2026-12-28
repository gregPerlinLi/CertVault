<script setup lang="ts">
import type { CaInfoDTO } from "@api/types";
import { requestCaCert } from "@api/admin/cert/ca";
import { requestSslCert } from "@api/user/cert/ssl";
import {
  isValidSan,
  reqNewCertSchema,
  sanTypes,
  type SanType
} from "@utils/schema";

/* Models */
const visible = defineModel<boolean>("visible");

// Properties
const { variant } = defineProps<{ variant: "ca" | "ssl" }>();

// Emits
const emits = defineEmits<{ success: [] }>();

/* Services */
const { t } = useI18n();
const { success, info, warn, error, remove } = useNotify();
const { isInvalid, setInvalid, clearInvalid, validate } =
  useFormValidator(reqNewCertSchema);

/* Reactives */
const busy = ref(false);

const caSelection = ref<CaInfoDTO | null>(null);
const allowSubCa = ref(true);
const algorithm = ref<string | null>(null);
const keySize = ref<number | null>(null);
const expiry = ref(30);
const sans = ref<{ id: number; type: SanType; value: string }[]>([]);
const sanInvalid = reactive(new Set<number>());
let sanSeq = 0;

/* Computed */
const reqNewCertFn = computed(() =>
  variant === "ca" ? requestCaCert : requestSslCert
);
const isKeySizeRequired = computed(() =>
  ["RSA", "EC"].includes(caSelection.value?.algorithm ?? "")
);
const keySizeOptions = computed(() => {
  switch (caSelection.value?.algorithm || algorithm.value) {
    case "RSA":
      return [2048, 3072, 4096, 5120];
    case "EC":
      // P-256 is not offered for CA keys
      return variant === "ca" ? [384, 521] : [256, 384, 521];
    case "Ed25519":
      return [256];
    default:
      return [];
  }
});
const presets = computed(() =>
  variant === "ca" ? [365, 1825, 3650] : [30, 90, 365]
);
const sanTypeOptions = computed(() =>
  sanTypes.map((value) => ({ value, label: t(`request.sanTypes.${value}`) }))
);

/* SAN rows */
const addSan = () => {
  // New rows default to the previous row's type, DNS for the first
  const type = sans.value.at(-1)?.type ?? "DNS_NAME";
  sans.value.push({ id: ++sanSeq, type, value: "" });
};
const removeSan = (i: number) => {
  sanInvalid.delete(sans.value[i].id);
  sans.value.splice(i, 1);
};

/* Actions */
const onSubmit = async (ev: Event) => {
  // Validate form
  const result = validate(ev.target as HTMLFormElement);
  if (!result.success) {
    warn(result.issues![0].message, t("common.validationError"));
    return;
  }
  if (variant === "ssl" && caSelection.value === null) {
    setInvalid("ca-uuid");
    warn(t("request.caRequired"), t("common.validationError"));
    return;
  }
  const filledSans = sans.value.filter((s) => s.value.trim() !== "");
  const badSan = filledSans.find((s) => !isValidSan(s.type, s.value));
  if (badSan !== undefined) {
    sanInvalid.add(badSan.id);
    warn(
      t("request.sanInvalid", {
        type: t(`request.sanTypes.${badSan.type}`),
        value: badSan.value.trim()
      }),
      t("common.validationError")
    );
    return;
  }

  // Try to request
  busy.value = true;
  const msg = info(t("request.progress"));

  try {
    await reqNewCertFn.value({
      ...result.output,
      caUuid: caSelection.value?.uuid,
      allowSubCa: allowSubCa.value,
      algorithm: algorithm.value,
      keySize: keySize.value,
      expiry: expiry.value,
      subjectAltNames: filledSans.map(({ type, value }) => ({
        type,
        value: value.trim()
      })),
      abort: { timeout: -1 }
    });

    emits("success");
    visible.value = false;
    success(t("request.done"));
  } catch (err: unknown) {
    error((err as Error).message, t("request.failed"));
  }

  remove(msg);
  busy.value = false;
};

/* Watches */
watch(visible, (newValue) => {
  if (!newValue) {
    busy.value = false;
    allowSubCa.value = true;
    algorithm.value = null;
    keySize.value = null;
    expiry.value = 30;
    sans.value = [];
    sanInvalid.clear();
  }
});
watch(caSelection, (newValue) => {
  allowSubCa.value = newValue === null;
  algorithm.value = null;
  switch (newValue?.algorithm) {
    case "RSA":
      keySize.value = 2048;
      break;
    case "EC":
      keySize.value = variant === "ca" ? 384 : 256;
      break;
    case "Ed25519":
      keySize.value = 256;
      break;
  }
});
watch(algorithm, (newValue) => {
  switch (newValue) {
    case "RSA":
      keySize.value = 2048;
      break;
    case "EC":
      keySize.value = variant === "ca" ? 384 : 256;
      break;
    case "Ed25519":
      keySize.value = 256;
      break;
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    width="44rem"
    :closable="!busy"
    :icon="variant === 'ca' ? 'pi-building-columns' : 'pi-verified'"
    :subtitle="
      variant === 'ca' ? t('request.subtitleCa') : t('request.subtitleSsl')
    "
    :title="variant === 'ca' ? t('request.titleCa') : t('request.titleSsl')">
    <form
      id="req-cert-form"
      class="flex flex-col gap-6"
      novalidate
      @submit.prevent="onSubmit">
      <!-- Issuer and key -->
      <fieldset class="form-section">
        <legend>{{ t("request.secIssuer") }}</legend>
        <div class="gap-4 grid grid-cols-1 sm:grid-cols-[minmax(0,1fr)_auto]">
          <Field
            :hint="variant === 'ca' ? t('request.caHintCa') : undefined"
            :label="t('request.ca')"
            :required="variant === 'ssl'">
            <SelectCa
              v-model:selection="caSelection"
              option-label="uuid"
              :invalid="isInvalid('ca-uuid')"
              :require-sub-ca="variant === 'ca'"
              :show-clear="variant === 'ca'"
              :visible="visible ?? false"
              @focus="clearInvalid('ca-uuid')" />
          </Field>
          <Field v-if="variant === 'ca'" :label="t('request.allowSubCa')">
            <div class="flex h-10 items-center">
              <ToggleSwitch
                v-model="allowSubCa"
                :aria-label="t('request.allowSubCa')"
                :disabled="caSelection === null" />
            </div>
          </Field>
        </div>
        <div class="gap-4 grid grid-cols-2">
          <Field :label="t('request.algorithm')" :required="variant === 'ca'">
            <Transition mode="out-in" name="fade">
              <InputText
                v-if="variant === 'ssl' || caSelection !== null"
                key="inherited"
                :aria-label="t('request.algorithm')"
                :model-value="caSelection?.algorithm"
                disabled />
              <Select
                v-else
                key="choice"
                v-model="algorithm"
                :aria-label="t('request.algorithm')"
                :options="['RSA', 'EC', 'Ed25519']"></Select>
            </Transition>
          </Field>
          <Field :label="t('request.keySize')" :required="isKeySizeRequired">
            <Select
              v-model="keySize"
              :aria-label="t('request.keySize')"
              :disabled="
                caSelection?.algorithm === undefined && algorithm === null
              "
              :options="keySizeOptions"></Select>
          </Field>
        </div>
      </fieldset>

      <!-- Subject -->
      <fieldset class="form-section">
        <legend>{{ t("request.secSubject") }}</legend>
        <div class="gap-4 grid grid-cols-1 sm:grid-cols-3">
          <Field for="country" required :label="t('request.country')">
            <InputText
              id="country"
              name="country"
              :placeholder="t('request.egCountry')"
              :invalid="isInvalid('country')"
              @focus="clearInvalid('country')" />
          </Field>
          <Field for="province" required :label="t('request.province')">
            <InputText
              id="province"
              name="province"
              :placeholder="t('request.egProvince')"
              :invalid="isInvalid('province')"
              @focus="clearInvalid('province')" />
          </Field>
          <Field for="city" required :label="t('request.city')">
            <InputText
              id="city"
              name="city"
              :placeholder="t('request.egCity')"
              :invalid="isInvalid('city')"
              @focus="clearInvalid('city')" />
          </Field>
        </div>
        <div class="gap-4 grid grid-cols-1 sm:grid-cols-2">
          <Field for="organization" required :label="t('request.organization')">
            <InputText
              id="organization"
              name="organization"
              :invalid="isInvalid('organization')"
              @focus="clearInvalid('organization')" />
          </Field>
          <Field
            for="organizational-unit"
            required
            :label="t('request.orgUnit')">
            <InputText
              id="organizational-unit"
              name="organizational-unit"
              :invalid="isInvalid('organizational-unit')"
              @focus="clearInvalid('organizational-unit')" />
          </Field>
        </div>
        <Field for="common-name" required :label="t('request.commonName')">
          <InputText
            id="common-name"
            class="font-code"
            name="common-name"
            :invalid="isInvalid('common-name')"
            @focus="clearInvalid('common-name')" />
        </Field>
      </fieldset>

      <!-- Validity and names -->
      <fieldset class="form-section">
        <legend>{{ t("request.secValidity") }}</legend>
        <Field for="expiry" required :label="t('request.expiry')">
          <div class="flex flex-col gap-2 sm:flex-row sm:items-center">
            <InputNumber
              v-model="expiry"
              class="sm:w-44"
              input-id="expiry"
              name="expiry"
              :invalid="isInvalid('expiry')"
              :max="variant === 'ca' ? 7300 : 365"
              :min="1"
              :suffix="t('common.daysSuffix')"
              @focus="clearInvalid('expiry')"
              show-buttons />
            <div class="flex flex-wrap gap-2">
              <Button
                v-for="p in presets"
                :key="p"
                size="small"
                :label="t('common.days', { n: p })"
                :severity="expiry === p ? 'primary' : 'secondary'"
                :variant="expiry === p ? undefined : 'outlined'"
                rounded
                @click="expiry = p"></Button>
            </div>
          </div>
        </Field>
        <Field :label="t('request.san')">
          <div class="flex flex-col gap-2">
            <TransitionGroup
              class="flex flex-col gap-2 relative"
              name="list"
              tag="div">
              <div
                v-for="(row, i) in sans"
                :key="row.id"
                class="flex gap-2 items-center">
                <Select
                  v-model="row.type"
                  class="shrink-0 w-32 sm:w-44"
                  :aria-label="t('request.sanType')"
                  :options="sanTypeOptions"
                  option-label="label"
                  option-value="value"
                  @change="sanInvalid.delete(row.id)"></Select>
                <InputText
                  v-model="row.value"
                  class="font-code grow leading-6 min-w-0 text-sm"
                  :aria-label="t('request.sanValue')"
                  :invalid="sanInvalid.has(row.id)"
                  :placeholder="t(`request.sanEg.${row.type}`)"
                  @focus="sanInvalid.delete(row.id)" />
                <Button
                  icon="pi pi-trash"
                  severity="secondary"
                  variant="text"
                  rounded
                  :aria-label="t('request.sanRemove')"
                  @click="removeSan(i)"></Button>
              </div>
            </TransitionGroup>
            <Button
              class="self-start"
              icon="pi pi-plus"
              size="small"
              severity="secondary"
              variant="outlined"
              :label="t('request.sanAdd')"
              rounded
              @click="addSan()"></Button>
          </div>
        </Field>
        <Field for="comment" required :label="t('request.comment')">
          <InputText
            id="comment"
            name="comment"
            :invalid="isInvalid('comment')"
            :placeholder="t('request.commentPlaceholder')"
            @focus="clearInvalid('comment')" />
        </Field>
      </fieldset>
    </form>

    <template #footer>
      <Button
        severity="secondary"
        variant="text"
        :disabled="busy"
        :label="t('common.cancel')"
        @click="visible = false"></Button>
      <Button
        form="req-cert-form"
        icon="pi pi-check"
        type="submit"
        :label="t('request.submit')"
        :loading="busy"></Button>
    </template>
  </GlassDialog>
</template>
