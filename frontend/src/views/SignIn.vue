<script setup lang="ts">
import { login } from "@api/authentication";
import { oidcLogin } from "@api/authentication/oauth";
import {
  getPasskeyLoginOptions,
  loginWithPasskey
} from "@api/authentication/passkey";
import { getCredential, isCancelled } from "@utils/webauthn";
import type { UserProfileDTO } from "@api/types";
import { signInSchema } from "@utils/schema";
import { afterSignIn } from "@/router";

/* Services */
const router = useRouter();
const { t, locale } = useI18n();
const { isDark, setPreference } = useTheme();
const { success, info, warn, error, remove } = useNotify();
const { isInvalid, clearInvalid, validate } = useFormValidator(signInSchema);

/* Stores */
const { oidcProviders } = useCommonStore();
const user = useUserStore();
const { available: passkeyAvailable, loadInfo } = usePasskeys();

/* Reactive */
const busy = ref(false);
const passkeyBusy = ref(false);

/* Hooks */
onMounted(async () => {
  // Result of an OIDC login redirect
  const query = router.currentRoute.value.query;
  if (query.oauth === "error") {
    error(
      String(query.message ?? t("auth.unknownError")),
      t("auth.signInFailed")
    );
    router.replace("/");
  }
  await loadInfo();
  offerPasskeys();
});
onBeforeUnmount(() => {
  left = true;
  stopOffer();
});

/* Actions */
const enter = (profile: UserProfileDTO) => {
  user.update(profile);
  router.push(afterSignIn(router.currentRoute.value.query.redirect));
  success(t("auth.signedIn"));
};

let left = false;
let offer: AbortController | undefined;
let renewal: ReturnType<typeof setTimeout> | undefined;
/** Only one passkey prompt can be open at a time */
const stopOffer = () => {
  clearTimeout(renewal);
  offer?.abort();
  offer = undefined;
};
/** Suggest passkeys in the browser's autofill of the username field, until the page is left */
const offerPasskeys = async () => {
  stopOffer();
  if (
    left ||
    !passkeyAvailable.value ||
    !(await PublicKeyCredential.isConditionalMediationAvailable?.())
  ) {
    return;
  }
  const mine = new AbortController();
  offer = mine;
  // The challenge lasts 15 minutes
  renewal = setTimeout(offerPasskeys, 12 * 60000);
  try {
    const options = await getPasskeyLoginOptions();
    if (mine.signal.aborted) {
      return;
    }
    const credential = await getCredential(options, {
      mediation: "conditional",
      signal: mine.signal
    });
    await finishPasskey(credential);
  } catch {
    // Autofill is only a shortcut: the button reports problems
  }
};
const finishPasskey = async (credential: AuthenticationResponseJSON) => {
  passkeyBusy.value = true;
  try {
    enter(await loginWithPasskey(credential));
  } catch (err: unknown) {
    error((err as Error).message, t("auth.signInFailed"));
    offerPasskeys();
  }
  passkeyBusy.value = false;
};
const signInWithPasskey = async () => {
  stopOffer();
  passkeyBusy.value = true;
  try {
    await finishPasskey(await getCredential(await getPasskeyLoginOptions()));
  } catch (err: unknown) {
    if (!isCancelled(err)) {
      error((err as Error).message, t("auth.signInFailed"));
    }
    offerPasskeys();
  }
  passkeyBusy.value = false;
};

const trySignIn = async (ev: Event) => {
  // Validate form
  const result = validate(ev.target as HTMLFormElement);
  if (!result.success) {
    warn(result.issues![0].message, t("common.validationError"));
    return;
  }

  // Try to sign in
  busy.value = true;
  const msg = info(t("auth.signingIn"));

  try {
    const profile = await login({
      username: result.output.username,
      password: result.output.password,
      abort: { timeout: 20000 }
    });

    enter(profile);
  } catch (err: unknown) {
    error((err as Error).message, t("auth.signInFailed"));
  }

  remove(msg);
  busy.value = false;
};
</script>

<template>
  <main class="flex flex-col items-center justify-center min-h-dvh p-4">
    <!-- Corner controls -->
    <div class="fixed flex gap-1 right-4 rise top-4" style="--i: 2">
      <ToggleIconButton
        :aria-label="isDark ? t('header.themeLight') : t('header.themeDark')"
        :icon="isDark ? 'pi-sun' : 'pi-moon'"
        @click="
          (ev: MouseEvent) =>
            setPreference(isDark ? 'light' : 'dark', ev.currentTarget)
        " />
      <ToggleIconButton
        class="w-10"
        :aria-label="t('header.switchLang')"
        :text="t('header.langShort')"
        @click="locale = locale === 'zh-CN' ? 'en' : 'zh-CN'" />
    </div>

    <div class="glass flex flex-col gap-6 max-w-sm p-7 rise w-full sm:p-8">
      <div class="flex flex-col gap-3 items-start">
        <img class="h-11 w-11" alt="" draggable="false" src="/favicon.svg" />
        <div>
          <h1 class="font-semibold text-2xl text-ink tracking-tight">
            {{ t("auth.title") }}
          </h1>
          <p class="text-ink-muted text-sm">{{ t("auth.subtitle") }}</p>
        </div>
      </div>

      <form class="flex flex-col gap-4" @submit.prevent="trySignIn">
        <Field :label="t('auth.username')" for="username">
          <InputText
            id="username"
            autocomplete="username webauthn"
            name="username"
            :disabled="busy"
            :invalid="isInvalid('username')"
            @focus="clearInvalid('username')" />
        </Field>
        <Field :label="t('auth.password')" for="password">
          <Password
            input-id="password"
            input-class="w-full"
            name="password"
            :disabled="busy"
            :feedback="false"
            :input-props="{ autocomplete: 'current-password webauthn' }"
            :invalid="isInvalid('password')"
            @focus="clearInvalid('password')"
            toggle-mask />
        </Field>
        <Button
          class="mt-1"
          type="submit"
          :label="t('auth.signIn')"
          :disabled="passkeyBusy"
          :loading="busy"></Button>
      </form>

      <!-- Passkey and OIDC -->
      <template v-if="passkeyAvailable || (oidcProviders?.length ?? 0) > 0">
        <div class="flex gap-3 items-center text-ink-faint text-xs">
          <span class="bg-hairline grow h-px"></span>
          {{ t("auth.or") }}
          <span class="bg-hairline grow h-px"></span>
        </div>
        <div class="flex flex-col gap-2 reveal">
          <Button
            v-if="passkeyAvailable"
            class="gap-2.5"
            severity="secondary"
            variant="outlined"
            :disabled="busy"
            :loading="passkeyBusy"
            @click="signInWithPasskey">
            <i
              v-if="passkeyBusy"
              class="pi pi-spin pi-spinner"
              aria-hidden="true"></i>
            <PasskeyIcon v-else class="text-accent" />
            <span>{{ t("auth.passkey") }}</span>
          </Button>
          <Button
            v-for="item in oidcProviders"
            :key="item.provider"
            class="gap-2.5"
            severity="secondary"
            variant="outlined"
            :disabled="busy || passkeyBusy"
            @click="oidcLogin(item.provider)">
            <img v-if="item.logo" class="h-5" alt="" :src="item.logo" />
            <i v-else class="pi pi-sign-in" aria-hidden="true"></i>
            <span>{{
              t("auth.continueWith", { name: item.displayName })
            }}</span>
          </Button>
        </div>
      </template>
    </div>
  </main>
</template>
