<script setup lang="ts">
// Confirms who is asking for a sensitive operation: the account password, or a passkey. The passkey prompt
// answers at once, so its button also starts the operation (the "passkey" event).
import type { IdentityProof } from "@api/types";
import { isCancelled } from "@utils/webauthn";

/* Models */
const password = defineModel<string>({ required: true });

// Properties
const {
  label,
  disabled = false,
  passkeyDisabled = false
} = defineProps<{
  inputId: string;
  label?: string;
  disabled?: boolean;
  invalid?: boolean;
  /** Something else has to be filled in first */
  passkeyDisabled?: boolean;
}>();

// Emits
const emit = defineEmits<{ passkey: [proof: IdentityProof]; focus: [] }>();

/* Services */
const { t } = useI18n();
const { error } = useNotify();
const { canConfirm, ensure, confirm } = usePasskeys();

/* Stores */
const { isPasswdInit } = useUserStore();

/* Reactive */
const asking = ref(false);

/* Computed */
const hasPassword = computed(() => isPasswdInit.value !== false);

/* Hooks */
onMounted(ensure);

/* Actions */
const usePasskey = async () => {
  asking.value = true;
  try {
    emit("passkey", await confirm());
  } catch (err: unknown) {
    if (!isCancelled(err)) {
      error((err as Error).message, t("passkey.failed"));
    }
  }
  asking.value = false;
};
</script>

<template>
  <div class="flex flex-col min-w-0">
    <Field
      v-if="hasPassword"
      :for="inputId"
      :label="label ?? t('exportDlg.password')"
      :required="!canConfirm">
      <Password
        v-model="password"
        input-class="w-full"
        :disabled="disabled || asking"
        :feedback="false"
        :input-id="inputId"
        :input-props="{ autocomplete: 'current-password' }"
        :invalid="invalid"
        fluid
        toggle-mask
        @focus="emit('focus')" />
    </Field>
    <p v-else-if="!canConfirm" class="text-ink-muted text-sm">
      {{ t("passkey.noMethod") }}
    </p>
    <Collapse :open="canConfirm">
      <div :class="{ 'pt-2': hasPassword }">
        <Button
          class="gap-2 w-full"
          severity="secondary"
          type="button"
          variant="outlined"
          :disabled="disabled || passkeyDisabled"
          :loading="asking"
          @click="usePasskey">
          <i v-if="asking" class="pi pi-spin pi-spinner" aria-hidden="true"></i>
          <PasskeyIcon v-else />
          <span>{{ t("passkey.confirm") }}</span>
        </Button>
      </div>
    </Collapse>
  </div>
</template>
