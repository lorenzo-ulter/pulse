package org.signal.benchmark

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import org.signal.benchmark.setup.Harness
import org.signal.benchmark.setup.TestMessages
import org.signal.benchmark.setup.TestUsers
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.Base64
import org.thoughtcrime.securesms.attachments.Attachment
import org.thoughtcrime.securesms.attachments.UriAttachment
import org.thoughtcrime.securesms.database.AttachmentTable
import org.thoughtcrime.securesms.database.CallTable
import org.thoughtcrime.securesms.database.MessageType
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.StoryType
import org.thoughtcrime.securesms.database.model.databaseprotos.ChatColor
import org.thoughtcrime.securesms.database.model.databaseprotos.StoryTextPost
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.mms.IncomingMessage
import org.thoughtcrime.securesms.mms.OutgoingMessage
import org.thoughtcrime.securesms.mms.QuoteMissingState
import org.thoughtcrime.securesms.mms.QuoteModel
import org.thoughtcrime.securesms.profiles.ProfileName
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.recipients.RecipientIds
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** Fork only: fills the demo build with made-up chats, to look at the design without an account. */
object GlassDemo {
  private const val ME = true
  private const val THEM = false

  private class Chat(val first: String, val last: String, val minutesAgo: Int, val unread: Boolean, vararg val messages: Pair<Boolean, String>)

  private val chats = listOf(
    Chat(
      "Noa", "Lindgren", 3, true,
      THEM to "Made it to the coast before the rain",
      ME to "Is that the spot from last year?",
      THEM to "Same one, other side of the rocks",
      THEM to "You should come next weekend, there is room in the car",
      ME to "Saturday works for me",
      ME to "I can bring the big thermos",
      THEM to "Leaving at 7, so no staying up late"
    ),
    Chat("Ivo", "Marchetti", 48, false, THEM to "Did the new wheel arrive?", ME to "Yes, fitted it this afternoon", ME to "Zero wobble now"),
    Chat("Mara", "Oduya", 130, true, ME to "Table for four at eight?", THEM to "Perfect, I will book it"),
    Chat("Teo", "Brandt", 320, false, THEM to "Sent you the key, same way as before", ME to "Got it, thanks"),
    Chat("June", "Aalto", 1500, false, THEM to "The train was two hours late", ME to "Of course it was", THEM to "Worth it though. Look at this light"),
    Chat("Ren", "Castell", 2900, false, ME to "Happy birthday! Cake on Tuesday?", THEM to "Always yes to cake"),
    Chat("Sol", "Everhart", 4400, false, THEM to "Do you still have my drill?", ME to "It is in the hallway, come by"),
    Chat("Ines", "Falk", 5900, false, ME to "How was the concert?", THEM to "Loud. Very good."),
    Chat("Odd", "Hansen", 7400, false, THEM to "Boat is out of the water for winter"),
    Chat("Pia", "Romero", 8900, false, THEM to "Recipe is on the fridge door", ME to "Making it tonight"),
    Chat("Kai", "Novak", 10400, false, THEM to "Tickets are booked", ME to "You are the best"),
    Chat("Lena", "Sorel", 11900, false, ME to "Is the shop open on Monday?", THEM to "From ten"),
    Chat("Milo", "Tamm", 13400, false, THEM to "New record, 41 minutes")
  )

  fun setUp() {
    TestUsers.setupSelf()

    val people = TestUsers.setupTestRecipients(chats.size)
    val (unread, read) = chats.zip(people).partition { it.first.unread }

    read.forEach { (chat, id) -> insert(chat, Recipient.resolved(id)) }
    insertCalls(people)
    SignalDatabase.messages.setAllMessagesRead()
    insertGroup()
    unread.forEach { (chat, id) -> insert(chat, Recipient.resolved(id)) }
    insertVoiceNotes(Recipient.resolved(people[0]))
    // Reading everything goes by thread, and the calls above are newer than some of the chats.
    read.forEach { (_, id) -> SignalDatabase.threads.setRead(SignalDatabase.threads.getOrCreateThreadIdFor(Recipient.resolved(id))) }

    SignalStore.story.isFeatureDisabled = false
    insertStory(people[0], "Rain on the coast road", 0xFF4F6D7A.toInt(), 0xFF1D2B33.toInt())
    insertStory(people[4], "That light though", 0xFFB08968.toInt(), 0xFF3D2C22.toInt())
    insertStory(people[1], "Zero wobble", 0xFF6B7F6A.toInt(), 0xFF232D25.toInt())
  }

  /** Types for [typing] milliseconds, and then sends [bodies] a moment apart. The typing just ends if there are none. */
  fun receive(threadId: Long, bodies: List<String>, typing: Long) {
    val chat = SignalDatabase.threads.getRecipientForThreadId(threadId) ?: return
    val from = if (chat.isGroup) Recipient.resolved(RecipientIds.from(Harness.otherClients[0].serviceId)) else chat
    val typists = AppDependencies.typingStatusRepository

    if (typing > 0) {
      typists.onTypingStarted(AppDependencies.application, threadId, from, 1)
      Thread.sleep(typing)
      typists.onTypingStopped(threadId, from, 1, bodies.isNotEmpty())
    }

    bodies.forEachIndexed { i, body ->
      if (i > 0) Thread.sleep(150)
      val now = System.currentTimeMillis()
      SignalDatabase.messages.insertMessageInbox(
        IncomingMessage(
          type = MessageType.NORMAL,
          from = from.id,
          sentTimeMillis = now,
          serverTimeMillis = now,
          receivedTimeMillis = now,
          groupId = if (chat.isGroup) chat.requireGroupId() else null,
          body = body
        ),
        threadId
      )
    }
  }

  /** A group with a photo from each side, a reply, a link and a long message. */
  private fun insertGroup() {
    val group = Recipient.externalGroupExact(TestUsers.setupGroup(title = "Cabin weekend"))
    val names = listOf("Asta" to "Berg", "Bruno" to "Keller", "Cleo" to "Marsh", "Dag" to "Olsen", "Elin" to "Strand")
    val members = names.mapIndexed { i, (first, last) ->
      Recipient.resolved(RecipientIds.from(Harness.otherClients[i].serviceId)).id.also { SignalDatabase.recipients.setProfileName(it, ProfileName.fromParts(first, last)) }
    }
    var time = System.currentTimeMillis() - 90.minutes.inWholeMilliseconds
    var lastSent = 0L

    fun them(member: Int, body: String?, attachments: List<Attachment> = emptyList(), quote: QuoteModel? = null) {
      time += 1.minutes.inWholeMilliseconds
      lastSent = time
      SignalDatabase.messages.insertMessageInbox(
        IncomingMessage(
          type = MessageType.NORMAL,
          from = members[member],
          sentTimeMillis = time,
          serverTimeMillis = time,
          receivedTimeMillis = time,
          groupId = group.requireGroupId(),
          body = body,
          attachments = attachments,
          quote = quote
        ),
        SignalDatabase.threads.getOrCreateThreadIdFor(group)
      )
    }

    fun me(body: String) {
      time += 1.minutes.inWholeMilliseconds
      TestMessages.insertOutgoingTextMessage(other = group, body = body, timestamp = time)
    }

    them(0, "Who is bringing the firewood?")
    them(1, "Me. Two bags, and the axe in case it runs out")
    me("Then I take the food")
    them(2, null, listOf(photo(0xFF8FA6B2.toInt(), 0xFF2C3A33.toInt())))
    them(2, "The road is clear, I drove past this morning. There is some snow left by the gate, so park on the left side and walk the last bit")
    val question = lastSent
    me("Good to know, thanks")
    them(3, "Left side it is", quote = QuoteModel(question, members[2], "The road is clear, I drove past this morning.", QuoteMissingState.None, null, null, QuoteModel.Type.NORMAL, null))
    them(4, "Map: https://signal.org")
  }

  /** A drawn landscape, so that the demo needs no picture files. */
  private fun photo(sky: Int, ground: Int): Attachment {
    val bitmap = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = LinearGradient(0f, 0f, 0f, 900f, sky, 0xFFE3D5C0.toInt(), Shader.TileMode.CLAMP)
    canvas.drawPaint(paint)
    paint.shader = null
    paint.color = ground
    canvas.drawPath(
      Path().apply {
        moveTo(0f, 620f)
        lineTo(320f, 400f)
        lineTo(560f, 590f)
        lineTo(840f, 330f)
        lineTo(1200f, 640f)
        lineTo(1200f, 900f)
        lineTo(0f, 900f)
        close()
      },
      paint
    )

    val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    return attachment(bytes, "image/jpeg", bitmap.width, bitmap.height)
  }

  private fun insertVoiceNotes(other: Recipient) {
    val now = System.currentTimeMillis()
    val received = now - 2.minutes.inWholeMilliseconds
    SignalDatabase.messages.insertMessageInbox(
      IncomingMessage(
        type = MessageType.NORMAL,
        from = other.id,
        sentTimeMillis = received,
        serverTimeMillis = received,
        receivedTimeMillis = received,
        attachments = listOf(voiceNote(seconds = 40, seed = 1))
      ),
      SignalDatabase.threads.getOrCreateThreadIdFor(other)
    )

    val sent = now - 1.minutes.inWholeMilliseconds
    TestMessages.insertOutgoingMediaMessage(
      recipient = other,
      message = OutgoingMessage(recipient = other, attachments = listOf(voiceNote(seconds = 25, seed = 2)), timestamp = sent, isSecure = true),
      timestamp = sent
    )
  }

  /** A quiet hum with the rhythm of someone talking. */
  private fun voiceNote(seconds: Int, seed: Int): Attachment {
    val rate = 16_000
    val samples = seconds * rate
    val random = Random(seed)
    val syllable = rate / 5
    val volumes = FloatArray(samples / syllable + 2) { if (random.nextInt(6) == 0) 0.02f else 0.15f + 0.85f * random.nextFloat() }

    val wav = ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN)
    wav.put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVEfmt ".toByteArray())
    wav.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
    wav.put("data".toByteArray()).putInt(samples * 2)
    for (i in 0 until samples) {
      val position = i / syllable
      val step = (i % syllable) / syllable.toFloat()
      val volume = volumes[position] * (1 - step) + volumes[position + 1] * step
      wav.putShort((sin(2 * PI * 180 * i / rate) * volume * 6000).toInt().toShort())
    }

    return attachment(wav.array(), "audio/wav", 0, 0, voiceNote = true)
  }

  private fun attachment(bytes: ByteArray, contentType: String, width: Int, height: Int, voiceNote: Boolean = false): Attachment {
    return UriAttachment(
      dataUri = AppDependencies.blobs.forData(bytes).createForSingleSessionInMemory(),
      contentType = contentType,
      transferState = AttachmentTable.TRANSFER_PROGRESS_DONE,
      size = bytes.size.toLong(),
      width = width,
      height = height,
      fileName = null,
      fastPreflightId = null,
      voiceNote = voiceNote,
      borderless = false,
      videoGif = false,
      quote = false,
      quoteTargetContentType = null,
      caption = null,
      stickerLocator = null,
      blurHash = null,
      audioHash = null,
      transformProperties = null
    )
  }

  private fun insertCalls(people: List<RecipientId>) {
    val now = System.currentTimeMillis()

    fun call(person: Int, hoursAgo: Int, direction: CallTable.Direction, event: CallTable.Event, type: CallTable.Type = CallTable.Type.AUDIO_CALL) {
      SignalDatabase.calls.insertOneToOneCall(
        callId = person + 1L,
        timestamp = now - hoursAgo.hours.inWholeMilliseconds,
        peer = people[person],
        type = type,
        direction = direction,
        event = event
      )
    }

    call(9, 230, CallTable.Direction.INCOMING, CallTable.Event.ACCEPTED)
    call(8, 180, CallTable.Direction.OUTGOING, CallTable.Event.ACCEPTED)
    call(7, 150, CallTable.Direction.INCOMING, CallTable.Event.MISSED, CallTable.Type.VIDEO_CALL)
    call(6, 120, CallTable.Direction.OUTGOING, CallTable.Event.ACCEPTED)
  }

  private fun insertStory(from: RecipientId, text: String, topColor: Int, bottomColor: Int) {
    val now = System.currentTimeMillis()
    val post = StoryTextPost(
      body = text,
      style = StoryTextPost.Style.BOLD,
      textForegroundColor = 0xFFFFFFFF.toInt(),
      background = ChatColor(
        linearGradient = ChatColor.LinearGradient(rotation = 180f, colors = listOf(topColor, bottomColor), positions = listOf(0f, 1f))
      )
    )

    SignalDatabase.messages.insertMessageInbox(
      IncomingMessage(
        type = MessageType.NORMAL,
        from = from,
        sentTimeMillis = now - from.toLong().minutes.inWholeMilliseconds,
        serverTimeMillis = now,
        receivedTimeMillis = now,
        storyType = StoryType.TEXT_STORY_WITH_REPLIES,
        body = Base64.encodeWithPadding(post.encode())
      ),
      -1
    )
  }

  private fun insert(chat: Chat, recipient: Recipient) {
    SignalDatabase.recipients.setProfileName(recipient.id, ProfileName.fromParts(chat.first, chat.last))

    val end = System.currentTimeMillis() - chat.minutesAgo.minutes.inWholeMilliseconds
    chat.messages.forEachIndexed { i, (fromMe, body) ->
      val timestamp = end - (chat.messages.size - 1 - i).minutes.inWholeMilliseconds
      if (fromMe) {
        TestMessages.insertOutgoingTextMessage(other = recipient, body = body, timestamp = timestamp)
      } else {
        TestMessages.insertIncomingTextMessage(other = recipient, body = body, timestamp = timestamp)
      }
    }

    SignalDatabase.threads.update(SignalDatabase.threads.getOrCreateThreadIdFor(recipient), true)
  }
}
