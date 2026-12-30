import type { MessageDTO } from "@api/types";
import { countUnread, deleteMessage, readMessages } from "@api/user/message";

/** Unread messages of the signed-in user, shared by the header, the sidebar and the page */
export const useMessages = createGlobalState(() => {
  const { username } = useUserStore();
  const unread = ref(0);

  const apply = async (request: Promise<number>) => {
    const owner = username.value;
    const n = await request;
    if (username.value === owner) {
      unread.value = n;
    }
  };
  /** Failures are ignored: it is repeated all the time */
  const refresh = () => apply(countUnread()).catch(() => undefined);
  const markRead = (messages: MessageDTO[]) =>
    apply(readMessages({ uuids: messages.map((m) => m.uuid) }));
  const markAllRead = () => apply(readMessages());
  const remove = (message: MessageDTO) =>
    apply(deleteMessage({ uuid: message.uuid }));

  watch(username, () => (unread.value = 0));

  return { unread, refresh, markRead, markAllRead, remove };
});
