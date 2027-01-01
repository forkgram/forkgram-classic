package org.telegram.messenger.forkgram

import org.telegram.messenger.AccountInstance
import org.telegram.messenger.MessageObject
import org.telegram.messenger.MessagesController
import org.telegram.tgnet.TLObject
import org.telegram.tgnet.TLRPC
import org.telegram.tlgen.*;
import kotlin.math.min

object ForkApi {

    @JvmStatic
    fun tlrpcMessages(
        currentAccount: Int,
        messages: ArrayList<MessageObject>,
        finish: (ArrayList<TLRPC.Message>, TLRPC.TL_error?) -> Unit
    ) {
        if (messages.isEmpty()) {
            return
        }
        val accountInstance = AccountInstance.getInstance(currentAccount)
        val channelId = messages[0].channelId
        val api = accountInstance.connectionsManager
        if (channelId != 0L) {
            val req = TLMethod_channels_getMessages()
            req.channel =
                accountInstance.messagesController.getInputChannel(channelId)
            req.id = MessagesController.getInputMessages(ArrayList(messages.map { it.realId }))
            api.sendRequest(req) { msgResponse: TLObject?, msgErr: TLRPC.TL_error? ->
                val msgRes = msgResponse as? TLGen_messages_Messages
                    ?: TLGen_messages_Messages_messagesNotModified()
                finish(msgRes.messages, msgErr)
            }
        } else {
            val req = TLMethod_messages_getMessages()
            req.id = MessagesController.getInputMessages(ArrayList(messages.map { it.realId }))
            api.sendRequest(req) { msgResponse: TLObject?, msgErr: TLRPC.TL_error? ->
                val msgRes = msgResponse as? TLGen_messages_Messages
                    ?: TLGen_messages_Messages_messagesNotModified()
                finish(msgRes.messages, msgErr)
            }
        }
    }

    @JvmStatic
    fun fullChannel(
        currentAccount: Int,
        channelId: Long,
        finish: (TLGen_messages_ChatFull) -> Unit
    ) {
        fullChannelWithStatus(currentAccount, channelId) { result ->
            if (result != null) finish(result)
        }
    }

    // [classic] #161: a missing migration lookup must not signal successful completion.
    @JvmStatic
    fun fullChannelWithStatus(
        currentAccount: Int,
        channelId: Long,
        finish: (TLGen_messages_ChatFull?) -> Unit
    ) {
        if (channelId == 0L) {
            finish(null)
            return
        }
        val accountInstance = AccountInstance.getInstance(currentAccount)
        val api = accountInstance.connectionsManager

        val req = TLMethod_channels_getFullChannel()
        req.channel = accountInstance.messagesController.getInputChannel(channelId)

        api.sendRequest(req) { response: TLObject?, msgErr: TLRPC.TL_error? ->
            finish(if (msgErr == null) response as? TLGen_messages_ChatFull else null)
        }
    }

    @JvmStatic
    fun searchAllMessages(
        currentAccount: Int,
        peer: TLGen_InputPeer,
        from: TLGen_InputPeer,
        step: (ArrayList<TLRPC.Message>) -> Unit,
        finish: () -> Unit
    ) {
        searchAllMessagesInternal(currentAccount, peer, from, step, false) { finish() }
    }

    // [classic] #161: distinguish normal end-of-history from a failed search.
    @JvmStatic
    fun searchAllMessagesWithStatus(
        currentAccount: Int,
        peer: TLGen_InputPeer,
        from: TLGen_InputPeer,
        step: (ArrayList<TLRPC.Message>) -> Unit,
        finish: (Boolean) -> Unit
    ) {
        searchAllMessagesInternal(currentAccount, peer, from, step, true, finish)
    }

    private fun searchAllMessagesInternal(
        currentAccount: Int,
        peer: TLGen_InputPeer,
        from: TLGen_InputPeer,
        step: (ArrayList<TLRPC.Message>) -> Unit,
        strict: Boolean,
        finish: (Boolean) -> Unit
    ) {
        val api = AccountInstance.getInstance(currentAccount).connectionsManager

        val found = ArrayList<TLRPC.Message>()

        fun perform(offsetId: Int) {
            val req = TLMethod_messages_search()
            req.peer = peer
            req.from_id = from
            req.limit = 100
            req.offset_id = offsetId
            req.filter = TLGen_MessagesFilter_inputMessagesFilterEmpty()
            req.q = ""
            req.flags = (0 or 1)

            api.sendRequest(req) { msgResponse: TLObject?, msgErr: TLRPC.TL_error? ->
                val msgRes = msgResponse as? TLGen_messages_Messages
                if (strict && (msgErr != null || msgRes == null || msgRes is TLGen_messages_Messages_messagesNotModified)) {
                    finish(false)
                    return@sendRequest
                }
                if (msgRes == null || msgRes.messages.isEmpty()) {
                    finish(true)
                    return@sendRequest
                }

                var newOffsetId = msgRes.messages[0].id
                for (message in msgRes.messages) {
                    found.add(message)
                    newOffsetId = min(newOffsetId, message.id)
                }
                if (strict && (newOffsetId <= 0 || offsetId != 0 && newOffsetId >= offsetId)) {
                    finish(false)
                    return@sendRequest
                }
                step(found)
                found.clear()
                perform(newOffsetId)
            }
        }

        perform(0)
    }

}
