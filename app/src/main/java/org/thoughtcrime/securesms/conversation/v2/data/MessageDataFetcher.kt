/*
 * Copyright 2023 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.conversation.v2.data

import androidx.annotation.WorkerThread
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.UuidUtil
import org.signal.core.util.concurrent.SignalExecutors
import org.signal.core.util.roundedString
import org.thoughtcrime.securesms.attachments.DatabaseAttachment
import org.thoughtcrime.securesms.contactshare.SharedContactPresentation
import org.thoughtcrime.securesms.database.CallTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.Mention
import org.thoughtcrime.securesms.database.model.MessageRecord
import org.thoughtcrime.securesms.database.model.MmsMessageRecord
import org.thoughtcrime.securesms.database.model.ReactionRecord
import org.thoughtcrime.securesms.database.model.withAttachments
import org.thoughtcrime.securesms.database.model.withCall
import org.thoughtcrime.securesms.database.model.withPayment
import org.thoughtcrime.securesms.database.model.withPoll
import org.thoughtcrime.securesms.database.model.withReactions
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.groups.memberlabel.MemberLabel
import org.thoughtcrime.securesms.groups.memberlabel.MemberLabelRepository
import org.thoughtcrime.securesms.payments.Payment
import org.thoughtcrime.securesms.polls.PollRecord
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.recipients.RecipientIds
import org.thoughtcrime.securesms.recipients.RecipientUtil
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future
import kotlin.jvm.optionals.getOrNull
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.DurationUnit

/**
 * Fetches various pieces of associated message data in parallel and returns the result.
 */
object MessageDataFetcher {

  private val executor: ExecutorService = SignalExecutors.newCachedBoundedExecutor(
    "signal-msg-fetch",
    org.signal.core.util.ThreadUtil.PRIORITY_UI_BLOCKING_THREAD,
    2,
    4,
    30
  )

  /**
   * Singular version of [fetch].
   */
  fun fetch(messageRecord: MessageRecord, threadRecipient: Recipient? = null): ExtraMessageData {
    return fetch(listOf(messageRecord), threadRecipient)
  }

  /**
   * Fetches all associated message data in parallel.
   * It also performs a side-effect of resolving recipients referenced in group update messages.
   *
   * While work is spun off on various threads, the calling thread is blocked until they all complete,
   * so this should be called on a background thread.
   */
  @WorkerThread
  fun fetch(messageRecords: List<MessageRecord>, threadRecipient: Recipient? = null): ExtraMessageData {
    val startTimeNanos = System.nanoTime()
    val context = AppDependencies.application

    val messageIds: List<Long> = messageRecords.map { it.id }

    val mentionsFuture = if (threadRecipient == null || threadRecipient.isGroup) {
      executor.submitTimed {
        SignalDatabase.mentions.getMentionsForMessages(messageIds)
      }
    } else {
      null
    }

    val hasBeenQuotedFuture = executor.submitTimed {
      SignalDatabase.messages.isQuoted(messageRecords)
    }

    val reactionsFuture = executor.submitTimed {
      SignalDatabase.reactions.getReactionsForMessages(messageIds)
    }

    val attachmentsFuture = executor.submitTimed {
      SignalDatabase.attachments.getAttachmentsForMessages(messageIds)
    }

    val paymentUuidToMessageId: Map<UUID, Long> = messageRecords
      .asSequence()
      .filter { it.isMms && it.isPaymentNotification }
      .mapNotNull { record -> UuidUtil.parseOrNull(record.body)?.let { it to record.id } }
      .toMap()

    val paymentsFuture = if (paymentUuidToMessageId.isNotEmpty()) {
      executor.submitTimed {
        SignalDatabase
          .payments
          .getPayments(paymentUuidToMessageId.keys)
          .associateBy { paymentUuidToMessageId[it.uuid]!! }
      }
    } else {
      null
    }

    val hasCalls = messageRecords.any { it.isCallLog || it.isGroupCall }
    val callsFuture = if (hasCalls) {
      executor.submitTimed {
        SignalDatabase.calls.getCallsForCache(messageIds)
      }
    } else {
      null
    }

    val hasUpdates = messageRecords.any { it.isUpdate }
    val recipientsFuture = if (hasUpdates) {
      executor.submitTimed {
        messageRecords.forEach { record ->
          if (record.isUpdate) {
            record.getUpdateDisplayBody(context, null)?.let { description ->
              val ids = description.mentioned.map { RecipientIds.from(it) }
              if (ids.isNotEmpty()) {
                Recipient.resolvedList(ids)
              }
            }
          }
        }
      }
    } else {
      null
    }

    val pollsFuture = executor.submitTimed {
      SignalDatabase.polls.getPollsForMessages(messageIds)
    }

    val memberLabelsFuture = if (threadRecipient != null && threadRecipient.isPushV2Group) {
      executor.submitTimed {
        val fromRecipients = mutableSetOf<Recipient>()
        val quoteRecipientIds = mutableSetOf<RecipientId>()
        for (record in messageRecords) {
          if (!record.isOutgoing) {
            fromRecipients.add(record.fromRecipient)
          }
          if (record is MmsMessageRecord && record.quote != null) {
            quoteRecipientIds.add(record.quote!!.author)
          }
        }
        val recipients = fromRecipients + Recipient.resolvedList(quoteRecipientIds)
        MemberLabelRepository.instance.getLabelsSync(threadRecipient.requireGroupId().requireV2(), recipients)
      }
    } else {
      null
    }

    val sharedContactEntries = messageRecords
      .asSequence()
      .filterIsInstance<MmsMessageRecord>()
      .mapNotNull { record -> record.sharedContacts.firstOrNull()?.let { record.id to it } }
      .toList()

    val sharedContactsFuture = if (sharedContactEntries.isNotEmpty()) {
      executor.submitTimed {
        val groupRecord = if (threadRecipient != null && threadRecipient.isPushV2Group && RecipientUtil.isMessageRequestAccepted(Recipient.resolved(threadRecipient.id))) {
          SignalDatabase.groups.getGroup(threadRecipient.requireGroupId()).getOrNull()
        } else {
          null
        }

        sharedContactEntries.associate { (id, contact) -> id to SharedContactPresentation.resolve(contact, groupRecord) }
      }
    } else {
      null
    }

    val mentionsResult = mentionsFuture?.get()
    val hasBeenQuotedResult = hasBeenQuotedFuture.get()
    val reactionsResult = reactionsFuture.get()
    val attachmentsResult = attachmentsFuture.get()
    val paymentsResult = paymentsFuture?.get()
    val callsResult = callsFuture?.get()
    val recipientsResult = recipientsFuture?.get()
    val pollsResult = pollsFuture.get()
    val memberLabelsResult = memberLabelsFuture?.get()
    val sharedContactsResult = sharedContactsFuture?.get()

    val wallTimeMs = (System.nanoTime() - startTimeNanos).nanoseconds.toDouble(DurationUnit.MILLISECONDS)

    val cpuTimeNanos = (mentionsResult?.durationNanos ?: 0L) +
      hasBeenQuotedResult.durationNanos +
      reactionsResult.durationNanos +
      attachmentsResult.durationNanos +
      (paymentsResult?.durationNanos ?: 0L) +
      (callsResult?.durationNanos ?: 0L) +
      (recipientsResult?.durationNanos ?: 0L) +
      (memberLabelsResult?.durationNanos ?: 0L)
    val cpuTimeMs = cpuTimeNanos.nanoseconds.toDouble(DurationUnit.MILLISECONDS)

    return ExtraMessageData(
      mentionsById = mentionsResult?.result ?: emptyMap(),
      hasBeenQuoted = hasBeenQuotedResult.result,
      reactions = reactionsResult.result,
      attachments = attachmentsResult.result,
      payments = paymentsResult?.result ?: emptyMap(),
      calls = callsResult?.result ?: emptyMap(),
      polls = pollsResult.result,
      sharedContacts = sharedContactsResult?.result ?: emptyMap(),
      memberLabels = memberLabelsResult?.result,
      timeLog = "mentions: ${mentionsResult?.duration ?: "skip"}, is-quoted: ${hasBeenQuotedResult.duration}, reactions: ${reactionsResult.duration}, attachments: ${attachmentsResult.duration}, payments: ${paymentsResult?.duration ?: "skip"}, calls: ${callsResult?.duration ?: "skip"}, shared-contacts: ${sharedContactsResult?.duration ?: "skip"}, member-labels: ${memberLabelsResult?.duration ?: "n/a"} >> cpuTime: ${cpuTimeMs.roundedString(2)}, wallTime: ${wallTimeMs.roundedString(2)}"
    )
  }

  /**
   * Merges the data in [ExtraMessageData] into the provided list of [MessageRecord], outputted as
   * a new list of models.
   */
  fun updateModelsWithData(messageRecords: List<MessageRecord>, data: ExtraMessageData): List<MessageRecord> {
    return messageRecords.map { it.updateWithData(data) }
  }

  /**
   * Singular version of [updateModelsWithData]
   */
  fun updateModelWithData(messageRecord: MessageRecord, data: ExtraMessageData): MessageRecord {
    return listOf(messageRecord).map { it.updateWithData(data) }.first()
  }

  private fun MessageRecord.updateWithData(data: ExtraMessageData): MessageRecord {
    var output: MessageRecord = this

    output = data.reactions[id]?.let {
      output.withReactions(it)
    } ?: output

    output = data.attachments[id]?.let {
      output.withAttachments(it)
    } ?: output

    output = data.payments[id]?.let {
      output.withPayment(it)
    } ?: output

    output = data.calls[id]?.let {
      output.withCall(it)
    } ?: output

    output = data.polls[id]?.let {
      output.withPoll(it)
    } ?: output

    return output
  }

  private fun <T> ExecutorService.submitTimed(callable: Callable<T>): Future<TimedResult<T>> {
    return this.submit(
      Callable {
        val start = System.nanoTime()
        val result = callable.call()
        val end = System.nanoTime()

        TimedResult(result = result, durationNanos = end - start)
      }
    )
  }

  data class TimedResult<T>(
    val result: T,
    val durationNanos: Long
  ) {
    val duration: String
      get() = durationNanos.nanoseconds.toDouble(DurationUnit.MILLISECONDS).roundedString(2)
  }

  data class ExtraMessageData(
    val mentionsById: Map<Long, List<Mention>>,
    val hasBeenQuoted: Set<Long>,
    val reactions: Map<Long, List<ReactionRecord>>,
    val attachments: Map<Long, List<DatabaseAttachment>>,
    val payments: Map<Long, Payment>,
    val calls: Map<Long, CallTable.Call>,
    val polls: Map<Long, PollRecord>,
    val sharedContacts: Map<Long, SharedContactPresentation>,
    val memberLabels: Map<RecipientId, MemberLabel>?,
    val timeLog: String
  )
}
