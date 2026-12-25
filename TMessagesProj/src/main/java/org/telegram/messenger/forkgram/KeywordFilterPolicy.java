package org.telegram.messenger.forkgram;

import android.content.SharedPreferences;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.tlgen.*;

/** Shared local-display policy; it never changes or deletes a Telegram message. */
public final class KeywordFilterPolicy {
    private KeywordFilterPolicy() {}

    public static KeywordFilter read() {
        SharedPreferences prefs = MessagesController.getGlobalMainSettings();
        return new KeywordFilter(prefs.getString(KeywordFilter.WORDS, ""),
                prefs.getBoolean(KeywordFilter.GROUPS, false),
                prefs.getBoolean(KeywordFilter.CHANNELS, false),
                prefs.getBoolean(KeywordFilter.PRIVATE, false));
    }

    public static boolean isEligible(MessageObject message, int account) {
        if (message == null || message.messageOwner == null || message.isOut()
                || message.isOutOwner() || message.isSponsored() || message.isOauthPush
                || message.isStoryPush || message.isReactionPush || message.isStoryReactionPush) {
            return false;
        }
        long dialogId = message.getDialogId();
        if (dialogId == UserConfig.getInstance(account).getClientUserId()
                || DialogObject.isEncryptedDialog(dialogId)) {
            return false;
        }
        if (message.isFcmMessage()) {
            // The push payload must explicitly carry real text, not a generated media label.
            return message.keywordFilterPushText;
        }
        return message.contentType == org.telegram.ui.Cells.Messages.ChatItemType.MESSAGE && (message.messageOwner.action == null
                || message.messageOwner.action instanceof TLGen_MessageAction_messageActionEmpty);
    }

    public static boolean matches(KeywordFilter filter, MessageObject message, int account) {
        if (!filter.isEnabled() || !isEligible(message, account)) return false;
        long dialogId = message.getDialogId();
        boolean channel = false;
        boolean group = false;
        boolean privateChat = DialogObject.isUserDialog(dialogId);
        if (DialogObject.isChatDialog(dialogId)) {
            if (message.isFcmMessage()) {
                channel = message.localChannel && !message.localSupergroup;
                group = !channel;
            } else {
                TLGen_Chat chat = MessagesController.getInstance(account).getChat(-dialogId);
                if (chat == null) return false; // Unknown scope must not be guessed.
                channel = ChatObject.isChannelAndNotMegaGroup(chat);
                group = !channel;
            }
        }
        return filter.matches(message.messageOwner.message, group, channel, privateChat);
    }
}
