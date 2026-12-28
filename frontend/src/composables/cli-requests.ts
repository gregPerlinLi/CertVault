import { countCliRequests } from "@api/user/cli";

/** Requests of the CLI waiting for the signed-in user, shared by the sidebar and the page */
export const useCliRequests = createGlobalState(() => {
  const { username } = useUserStore();
  const waiting = ref(0);

  const refresh = async () => {
    const owner = username.value;
    const n = await countCliRequests().catch(() => waiting.value);
    if (username.value === owner) {
      waiting.value = n;
    }
  };
  watch(username, () => (waiting.value = 0));

  return { waiting, refresh };
});
