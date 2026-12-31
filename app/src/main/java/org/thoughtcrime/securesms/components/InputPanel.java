package org.thoughtcrime.securesms.components;

import android.animation.Animator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.pm.PackageManager;
import android.text.SpannableString;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.DimenRes;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.Observer;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestManager;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.signal.core.models.database.StickerRecord;
import org.signal.core.models.recipients.RecipientId;
import org.signal.core.ui.view.Stub;
import org.signal.core.util.ThreadUtil;
import org.signal.core.util.logging.Log;
import org.signal.glide.decryptableuri.DecryptableUri;
import org.signal.mediakeyboard.MediaKeyboardTab;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.animation.AnimationCompleteListener;
import org.thoughtcrime.securesms.animation.AnimationStartListener;
import org.thoughtcrime.securesms.audio.AudioRecordingHandler;
import org.signal.emoji.EmojiEventListener;
import org.thoughtcrime.securesms.components.emoji.EmojiToggle;
import org.thoughtcrime.securesms.components.voice.VoiceNotePlaybackState;
import org.thoughtcrime.securesms.conversation.ConversationMessage;
import org.thoughtcrime.securesms.conversation.ConversationStickerSuggestionAdapter;
import org.thoughtcrime.securesms.conversation.MessageStyler;
import org.thoughtcrime.securesms.conversation.VoiceNoteDraftView;
import org.thoughtcrime.securesms.database.DraftTable;
import org.thoughtcrime.securesms.database.model.MessageId;
import org.thoughtcrime.securesms.database.model.MessageRecord;
import org.thoughtcrime.securesms.database.model.MmsMessageRecord;
import org.thoughtcrime.securesms.database.model.Quote;
import org.thoughtcrime.securesms.linkpreview.LinkPreview;
import org.thoughtcrime.securesms.linkpreview.LinkPreviewRepository;
import org.thoughtcrime.securesms.mms.QuoteMissingState;
import org.thoughtcrime.securesms.mms.QuoteModel;
import org.thoughtcrime.securesms.mms.Slide;
import org.thoughtcrime.securesms.mms.SlideDeck;
import org.thoughtcrime.securesms.recipients.Recipient;
import org.thoughtcrime.securesms.util.MessageRecordUtil;
import org.signal.core.ui.util.ViewUtil;
import org.thoughtcrime.securesms.glass.GlassBackdropLayout;
import org.thoughtcrime.securesms.glass.RecordingWaveView;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

public class InputPanel extends ConstraintLayout
    implements AudioRecordingHandler,
               EmojiEventListener,
               ConversationStickerSuggestionAdapter.EventListener
{

  private static final String TAG = Log.tag(InputPanel.class);

  private static final long QUOTE_REVEAL_DURATION_MILLIS = 150;
  private static final int  FADE_TIME                    = 150;
  private static final long LONGEST_BOX_HOLD_MILLIS      = 400;

  private RecyclerView          stickerSuggestion;
  private Stub<QuoteView>       quoteViewStub;
  private Stub<LinkPreviewView> linkPreviewStub;
  private EmojiToggle           mediaKeyboard;
  private ComposeText           composeText;
  private ImageButton           attachButton;
  private ImageButton           quickAudioToggle;
  private AnimatingToggle       buttonToggle;
  private SendButton            sendButton;
  private View                  recordingContainer;
  private RecordingWaveView     recordingWave;
  private View                  composeContainer;
  private View                  editMessageCancel;
  private ImageView             editMessageThumbnail;
  private View                  editMessageTitle;
  private FrameLayout           composeTextContainer;
  private View                  composeBubble;

  private MicrophoneRecorderView   microphoneRecorderView;
  private RecordTime               recordTime;
  private ValueAnimator            quoteAnimator;
  private boolean                  isClearingQuote;
  private boolean                  isBoxHeld;
  private ValueAnimator            editMessageAnimator;
  private ValueAnimator            editModeRevealAnimator;
  private float                    editModeReveal;
  private int                      editMessageTitleTopMargin;
  private int                      editMessageThumbnailHeight;
  private int                      editMessageCancelStartMargin;
  private int                      editMessageCancelHiddenStartMargin;
  private Stub<VoiceNoteDraftView> voiceNoteDraftViewStub;

  private @Nullable Listener listener;
  private           boolean  emojiVisible;
  private           boolean  wallpaperEnabled;
  private           int      reservedTopSpace;

  private boolean hideForMessageRequestState;
  private boolean hideForGroupState;
  private boolean hideForBlockedState;
  private boolean hideForSearch;
  private boolean hideForSelection;

  private ConversationStickerSuggestionAdapter stickerSuggestionAdapter;
  private MessageRecord                        messageToEdit;

  private final Observer<VoiceNotePlaybackState> playbackStateObserverProxy = state -> {
    if (voiceNoteDraftViewStub.resolved()) {
      voiceNoteDraftViewStub.get().getPlaybackStateObserver().onChanged(state);
    }
  };

  public InputPanel(Context context) {
    super(context);
  }

  public InputPanel(Context context, AttributeSet attrs) {
    super(context, attrs);
  }

  public InputPanel(Context context, AttributeSet attrs, int defStyleAttr) {
    super(context, attrs, defStyleAttr);
  }

  @Override
  public void onFinishInflate() {
    super.onFinishInflate();

    this.composeContainer       = findViewById(R.id.compose_bubble);
    this.stickerSuggestion      = findViewById(R.id.input_panel_sticker_suggestion);
    this.quoteViewStub          = new Stub<>(findViewById(R.id.quote_view));
    this.linkPreviewStub        = new Stub<>(findViewById(R.id.link_preview));
    this.mediaKeyboard          = findViewById(R.id.emoji_toggle);
    this.composeText            = findViewById(R.id.embedded_text_editor);
    this.composeTextContainer   = findViewById(R.id.embedded_text_editor_container);
    this.composeBubble          = findViewById(R.id.compose_bubble);
    this.attachButton           = findViewById(R.id.inline_attachment_button);
    this.quickAudioToggle       = findViewById(R.id.quick_audio_toggle);
    this.buttonToggle           = findViewById(R.id.button_toggle);
    this.sendButton             = findViewById(R.id.send_button);
    this.recordingContainer     = findViewById(R.id.recording_container);
    this.recordingWave          = findViewById(R.id.record_wave);
    this.voiceNoteDraftViewStub = new Stub<>(findViewById(R.id.voice_note_draft_view_stub));
    this.microphoneRecorderView = findViewById(R.id.recorder_view);
    this.microphoneRecorderView.setHandler(this);
    this.recordTime             = new RecordTime(findViewById(R.id.record_time),
                                                 findViewById(R.id.record_dot),
                                                 TimeUnit.HOURS.toSeconds(1),
                                                 () -> microphoneRecorderView.cancelAction(false));
    this.editMessageCancel      = findViewById(R.id.input_panel_exit_edit_mode);
    this.editMessageTitle       = findViewById(R.id.edit_message_title);
    this.editMessageThumbnail   = findViewById(R.id.edit_message_thumbnail);

    findViewById(R.id.record_cancel).setOnClickListener(v -> microphoneRecorderView.cancelAction(true));

    mediaKeyboard.setVisibility(View.VISIBLE);
    emojiVisible = true;

    stickerSuggestionAdapter = new ConversationStickerSuggestionAdapter(Glide.with(this), this);

    stickerSuggestion.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
    stickerSuggestion.setAdapter(stickerSuggestionAdapter);

    editMessageCancel.setOnClickListener(v -> exitEditMessageMode());

    MarginLayoutParams cancelParams = (MarginLayoutParams) editMessageCancel.getLayoutParams();

    editMessageTitleTopMargin          = ((MarginLayoutParams) editMessageTitle.getLayoutParams()).topMargin;
    editMessageThumbnailHeight         = editMessageThumbnail.getLayoutParams().height;
    editMessageCancelStartMargin       = cancelParams.getMarginStart();
    editMessageCancelHiddenStartMargin = -cancelParams.width;
  }

  @Override
  protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
    if (!linkPreviewStub.resolved() || linkPreviewStub.getVisibility() != VISIBLE || MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
      super.onMeasure(widthMeasureSpec, heightMeasureSpec);
      return;
    }

    LinkPreviewView linkPreview = linkPreviewStub.get();
    linkPreview.setMaxDescriptionHeight(LinkPreviewView.NO_MAX_DESCRIPTION_HEIGHT);
    super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));

    int settledHeight     = getMeasuredHeight() - linkPreview.getMeasuredHeight() + linkPreview.getContentHeight();
    int overflow          = settledHeight - (MeasureSpec.getSize(heightMeasureSpec) - reservedTopSpace);
    int descriptionHeight = linkPreview.getDescriptionHeight();
    if (overflow > 0 && descriptionHeight > 0) {
      linkPreview.setMaxDescriptionHeight(descriptionHeight - overflow);
    }

    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
  }

  /**
   * Space at the top of the parent this panel shouldn't grow into, such as a toolbar it is laid out beneath.
   */
  public void setReservedTopSpace(int reservedTopSpace) {
    if (this.reservedTopSpace != reservedTopSpace) {
      this.reservedTopSpace = reservedTopSpace;
      requestLayout();
    }
  }

  public void setListener(final @NonNull Listener listener) {
    this.listener = listener;

    mediaKeyboard.setOnClickListener(v -> listener.onEmojiToggle());

    // Fork: the message box has no camera button, so holding the plus opens the camera.
    if (getContext().getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
      attachButton.setOnLongClickListener(v -> {
        listener.onQuickCameraToggleClicked();
        return true;
      });
    }
  }

  public void setQuote(@NonNull RequestManager requestManager,
                       long id,
                       @NonNull Recipient author,
                       @Nullable CharSequence body,
                       @NonNull SlideDeck attachments,
                       @NonNull QuoteModel.Type quoteType,
                       @Nullable Recipient group)
  {
    QuoteView quoteView = requireQuoteView();

    quoteView.setQuote(requestManager, id, author, body, QuoteMissingState.None, attachments, null, quoteType, true, null, group);
    if (listener != null) {
      quoteView.setOnClickListener(v -> listener.onQuoteClicked(id, author.getId()));
    }

    int originalHeight = quoteView.getVisibility() == VISIBLE ? quoteView.getMeasuredHeight() : 0;

    quoteView.setVisibility(VISIBLE);

    int maxWidth = composeContainer.getWidth();
    if (quoteView.getLayoutParams() instanceof MarginLayoutParams) {
      MarginLayoutParams layoutParams = (MarginLayoutParams) quoteView.getLayoutParams();
      maxWidth -= layoutParams.leftMargin + layoutParams.rightMargin;
    }
    quoteView.measure(MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST), 0);

    if (quoteAnimator != null) {
      quoteAnimator.cancel();
    }

    isClearingQuote = false;
    quoteAnimator = createHeightAnimator(quoteView, originalHeight, quoteView.getMeasuredHeight(), null);

    quoteAnimator.start();

    if (linkPreviewStub.getVisibility() == View.VISIBLE) {
      int cornerRadius = readDimen(R.dimen.message_corner_collapse_radius);
      linkPreviewStub.get().setCorners(cornerRadius, cornerRadius);
    }

    if (listener != null) {
      listener.onQuoteChanged(id, author.getId());
    }
  }

  public void clearQuote() {
    if (!quoteViewStub.resolved()) {
      return;
    }

    QuoteView quoteView = quoteViewStub.get();

    if (quoteAnimator != null) {
      quoteAnimator.cancel();
    }

    isClearingQuote = true;
    quoteAnimator = createHeightAnimator(quoteView, quoteView.getMeasuredHeight(), 0, new AnimationCompleteListener() {
      @Override
      public void onAnimationEnd(Animator animation) {
        isClearingQuote = false;
        quoteView.dismiss();

        if (linkPreviewStub.getVisibility() == View.VISIBLE) {
          int cornerRadius = readDimen(R.dimen.message_corner_radius);
          linkPreviewStub.get().setCorners(cornerRadius, cornerRadius);
        }
      }
    });

    if (!isBoxHeld) {
      quoteAnimator.start();
    }

    if (listener != null) {
      listener.onQuoteCleared();
    }
  }

  /**
   * Fork: keeps the message box as tall as it is while its contents go out, until {@link #releaseBox()}. One after the
   * other, the chat would move down first and then up.
   */
  public void holdBox() {
    isBoxHeld = true;
    setBoxHeight(composeTextContainer.getMeasuredHeight());
    removeCallbacks(releaseBox);
    postDelayed(releaseBox, LONGEST_BOX_HOLD_MILLIS);
  }

  /**
   * Fork: lets the box have its normal height again at once, in the same layout in which the message appears. What is
   * drawn of it shrinks in step with the chat, without a layout for each frame.
   */
  public void releaseBox() {
    removeCallbacks(releaseBox);
    if (!isBoxHeld) {
      return;
    }
    isBoxHeld = false;

    int originalHeight = composeBubble.getHeight();
    setBoxHeight(ViewGroup.LayoutParams.WRAP_CONTENT);
    if (isClearingQuote && !quoteAnimator.isStarted()) {
      quoteAnimator.end();
    }

    composeBubble.addOnLayoutChangeListener(new OnLayoutChangeListener() {
      @Override
      public void onLayoutChange(View v, int left, int top, int right, int bottom, int oldLeft, int oldTop, int oldRight, int oldBottom) {
        v.removeOnLayoutChangeListener(this);
        GlassBackdropLayout.shrinkPane(composeBubble, originalHeight - (bottom - top));
      }
    });
    composeBubble.requestLayout();
  }

  private final Runnable releaseBox = this::releaseBox;

  private void setBoxHeight(int height) {
    ViewGroup.LayoutParams params = composeTextContainer.getLayoutParams();
    params.height = height;
    composeTextContainer.setLayoutParams(params);
  }

  private @NonNull QuoteView requireQuoteView() {
    boolean   wasResolved = quoteViewStub.resolved();
    QuoteView quoteView   = quoteViewStub.get();
    if (!wasResolved) {
      quoteView.setWallpaperEnabled(wallpaperEnabled);
      View quoteDismiss = quoteView.findViewById(R.id.quote_dismiss_stub);
      if (quoteDismiss != null) {
        quoteDismiss.setOnClickListener(v -> clearQuote());
      }
    }

    return quoteView;
  }

  private static ValueAnimator createHeightAnimator(@NonNull View view,
                                                    int originalHeight,
                                                    int finalHeight,
                                                    @Nullable AnimationCompleteListener onAnimationComplete)
  {
    ValueAnimator animator = ValueAnimator.ofInt(originalHeight, finalHeight)
                                          .setDuration(QUOTE_REVEAL_DURATION_MILLIS);

    animator.addUpdateListener(animation -> {
      ViewGroup.LayoutParams params = view.getLayoutParams();
      params.height = (int) animation.getAnimatedValue();
      view.setLayoutParams(params);
    });

    if (onAnimationComplete != null) {
      animator.addListener(onAnimationComplete);
    }

    return animator;
  }

  public Optional<QuoteModel> getQuote() {
    if (!quoteViewStub.resolved() || isClearingQuote) {
      return Optional.empty();
    }

    QuoteView quoteView = quoteViewStub.get();
    if (quoteView.getQuoteId() > 0 && quoteView.getVisibility() == View.VISIBLE) {
      return Optional.of(new QuoteModel(quoteView.getQuoteId(),
                                        quoteView.getAuthor().getId(),
                                        quoteView.getBody().toString(),
                                        QuoteMissingState.None,
                                        quoteView.getAttachment(),
                                        quoteView.getMentions(),
                                        quoteView.getQuoteType(),
                                        quoteView.getBodyRanges(),
                                        quoteView.getGroup() != null ? quoteView.getGroup().getId() : null));
    } else {
      return Optional.empty();
    }
  }

  public boolean hasLinkPreview() {
    return linkPreviewStub.getVisibility() == View.VISIBLE && !linkPreviewStub.get().isAnimatingOut();
  }

  public void setLinkPreviewLoading() {
    LinkPreviewView linkPreview = showLinkPreview();
    linkPreview.setLoading();
  }

  public void setLinkPreviewNoPreview(@Nullable LinkPreviewRepository.Error customError) {
    LinkPreviewView linkPreview = showLinkPreview();
    linkPreview.setNoPreview(customError);
  }

  public void setLinkPreview(@NonNull RequestManager requestManager, @NonNull Optional<LinkPreview> preview) {
    if (preview.isPresent()) {
      LinkPreviewView linkPreview = showLinkPreview();
      linkPreview.setLinkPreview(requestManager, preview.get(), true);
    } else if (linkPreviewStub.resolved()) {
      LinkPreviewView linkPreview = linkPreviewStub.get();
      if (isLaidOut()) {
        linkPreview.animateOut();
      } else {
        linkPreview.cancelSizeAnimation();
        linkPreview.setVisibility(View.GONE);
      }
    }

    if (linkPreviewStub.resolved()) {
      int cornerRadius = quoteViewStub.getVisibility() == VISIBLE ? readDimen(R.dimen.message_corner_collapse_radius) : readDimen(R.dimen.message_corner_radius);
      linkPreviewStub.get().setCorners(cornerRadius, cornerRadius);
    }
  }

  private @NonNull LinkPreviewView showLinkPreview() {
    LinkPreviewView linkPreview = requireLinkPreview();
    if (isLaidOut()) {
      linkPreview.animateToContentHeight();
    } else {
      linkPreview.cancelSizeAnimation();
    }
    linkPreview.setVisibility(View.VISIBLE);
    return linkPreview;
  }

  private @NonNull LinkPreviewView requireLinkPreview() {
    boolean         wasResolved = linkPreviewStub.resolved();
    LinkPreviewView view        = linkPreviewStub.get();

    if (!wasResolved) {
      view.setCloseClickedListener(() -> {
        if (listener != null) listener.onLinkPreviewCanceled();
      });
    }

    return view;
  }

  public void clickOnComposeInput() {
    composeText.performClick();
  }

  public void setStickerSuggestions(@NonNull List<StickerRecord> stickers) {
    stickerSuggestion.setVisibility(stickers.isEmpty() ? View.GONE : View.VISIBLE);
    stickerSuggestionAdapter.setStickers(stickers);
  }

  public void showMediaKeyboardToggle(boolean show) {
    emojiVisible = show;
    mediaKeyboard.setVisibility(show ? View.VISIBLE : GONE);
  }

  public void setMediaKeyboardToggleMode(@NonNull MediaKeyboardTab tab) {
    mediaKeyboard.setStickerMode(tab);
  }

  public boolean isStickerMode() {
    return mediaKeyboard.isStickerMode();
  }

  /** True only while a keyboard of ours is the one on screen. */
  public void setMediaKeyboardToggleOffersIme(boolean offersIme) {
    if (offersIme) {
      mediaKeyboard.setToIme();
    } else {
      mediaKeyboard.setToMedia();
    }
  }

  public View getMediaKeyboardToggleAnchorView() {
    return mediaKeyboard;
  }

  public EmojiToggle getMediaKeyboardToggle() {
    return mediaKeyboard;
  }

  public void setWallpaperEnabled(boolean enabled) {
    // Fork: the message box is glass, with or without a wallpaper. GlassBackdropLayout draws it.
    final int ink = ContextCompat.getColor(getContext(), R.color.glass_ink);

    mediaKeyboard.setColorFilter(ink);
    composeText.setTextColor(ink);
    composeText.setHintTextColor(ContextCompat.getColor(getContext(), R.color.glass_dim));
    wallpaperEnabled = enabled;
    if (quoteViewStub.resolved()) {
      quoteViewStub.get().setWallpaperEnabled(enabled);
    }
  }

  public void enterEditModeIfPossible(@NonNull RequestManager requestManager, @NonNull ConversationMessage conversationMessageToEdit, boolean fromDraft, boolean clearQuote) {
    String currentText = composeText.getText() == null ? "" : composeText.getText().toString();
    if ((messageToEdit == null && currentText.isEmpty()) || (messageToEdit != null && currentText.equals(messageToEdit.getBody()))) {
      enterEditMessageMode(requestManager, conversationMessageToEdit, fromDraft, clearQuote);
    } else {
      AlertDialog.Builder builder = new MaterialAlertDialogBuilder(getContext());
      builder.setTitle(R.string.InputPanel__discard_draft);
      builder.setMessage(R.string.InputPanel__this_action_cant_be_undone);
      builder.setPositiveButton(R.string.InputPanel__discard, (dialog, which) -> enterEditMessageMode(requestManager, conversationMessageToEdit, fromDraft, clearQuote));
      builder.setNegativeButton(android.R.string.cancel, null);
      builder.show();
    }
}

  public void enterEditMessageMode(@NonNull RequestManager requestManager, @NonNull ConversationMessage conversationMessageToEdit, boolean fromDraft, boolean clearQuote) {
    boolean fromEditMessageMode = inEditMessageMode();
    int originalHeight          = composeTextContainer.getMeasuredHeight();
    SpannableString textToEdit  = conversationMessageToEdit.getDisplayBody(getContext());

    if (!fromDraft) {
      MessageStyler.convertSpoilersToComposeMode(textToEdit);
      composeText.setText(textToEdit);
      composeText.setSelection(textToEdit.length());
    }

    Quote quote = MessageRecordUtil.getQuote(conversationMessageToEdit.getMessageRecord());
    if (quote == null || clearQuote) {
      clearQuote();
    } else {
      Recipient quoteGroup = quote.getGroupRecipientId() != null ? Recipient.resolved(quote.getGroupRecipientId()) : null;
      setQuote(requestManager, quote.getId(), Recipient.resolved(quote.getAuthor()), quote.getDisplayText(), quote.getAttachment(), quote.getQuoteType(), quoteGroup);
    }

    this.messageToEdit = conversationMessageToEdit.getMessageRecord();

    updateEditModeUi();
    updateEditModeThumbnail(requestManager);

    int maxWidth = composeContainer.getWidth() - mediaKeyboard.getWidth();
    if (!fromEditMessageMode) {
      maxWidth -= editMessageCancelStartMargin - editMessageCancelHiddenStartMargin;
    }
    composeTextContainer.measure(MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED);
    int finalHeight = composeTextContainer.getMeasuredHeight();

    if (editMessageAnimator != null) {
      editMessageAnimator.cancel();
    }
    editMessageAnimator = createHeightAnimator(composeTextContainer, originalHeight, finalHeight, new AnimationCompleteListener() {
      @Override
      public void onAnimationEnd(Animator animation) {
        ViewGroup.LayoutParams params = composeTextContainer.getLayoutParams();
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        composeTextContainer.setLayoutParams(params);
      }
    });
    editMessageAnimator.start();
  }

  private void updateEditModeThumbnail(@NonNull RequestManager requestManager) {
    if (messageToEdit instanceof MmsMessageRecord) {
      MmsMessageRecord mediaEditMessage = (MmsMessageRecord) messageToEdit;
      SlideDeck        slideDeck        = mediaEditMessage.getSlideDeck();
      Slide            imageVideoSlide  = slideDeck.getSlides().stream().filter(s -> s.hasImage() || s.hasVideo() || s.hasSticker()).findFirst().orElse(null);

      if (imageVideoSlide != null && imageVideoSlide.getUri() != null) {
        editMessageThumbnail.setVisibility(VISIBLE);
        requestManager.load(new DecryptableUri(imageVideoSlide.getUri()))
                     .centerCrop()
                     .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                     .into(editMessageThumbnail);
      } else {
        editMessageThumbnail.setVisibility(View.GONE);
      }
    } else {
      editMessageThumbnail.setVisibility(View.GONE);
    }
  }

  public void exitEditMessageMode() {
    int originalHeight = composeTextContainer.getMeasuredHeight();
    if (messageToEdit != null) {
      composeText.setText("");
      messageToEdit = null;
      if (quoteViewStub.resolved()) {
        quoteViewStub.get().setMessageType(QuoteView.MessageType.PREVIEW);
      }
      clearQuote();
    }
    updateEditModeUi();

    if (isBoxHeld) {
      return;
    }

    composeTextContainer.measure(0, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));

    if (editMessageAnimator != null) {
     editMessageAnimator.cancel();
    }
    editMessageAnimator = createHeightAnimator(composeTextContainer, originalHeight, composeTextContainer.getMeasuredHeight(), new AnimationCompleteListener() {
      @Override
      public void onAnimationEnd(Animator animation) {
        ViewGroup.LayoutParams params = composeTextContainer.getLayoutParams();
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        composeTextContainer.setLayoutParams(params);
      }
    });
    editMessageAnimator.start();
  }

  private void updateEditModeUi() {
    if (inEditMessageMode()) {
      ViewUtil.focusAndShowKeyboard(composeText);
      if (listener != null) {
        listener.onEnterEditMode();
      }
    } else {
      if (listener != null) {
        listener.onExitEditMode();
      }
    }
    animateEditModeReveal(inEditMessageMode());
  }

  private void animateEditModeReveal(boolean visible) {
    if (editModeRevealAnimator != null) {
      editModeRevealAnimator.cancel();
    }

    if (editModeReveal == (visible ? 1f : 0f)) {
      return;
    }

    if (visible) {
      editMessageTitle.setVisibility(View.VISIBLE);
      editMessageThumbnail.setVisibility(View.VISIBLE);
      editMessageCancel.setVisibility(View.VISIBLE);
    }

    editMessageTitle.measure(MeasureSpec.makeMeasureSpec(composeContainer.getWidth(), MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED);
    int titleHeight = editMessageTitle.getMeasuredHeight();

    editModeRevealAnimator = ValueAnimator.ofFloat(editModeReveal, visible ? 1f : 0f)
                                          .setDuration(QUOTE_REVEAL_DURATION_MILLIS);
    editModeRevealAnimator.addUpdateListener(animation -> {
      editModeReveal = (float) animation.getAnimatedValue();
      applyEditModeReveal(titleHeight);
    });
    editModeRevealAnimator.addListener(new AnimationCompleteListener() {
      @Override
      public void onAnimationEnd(Animator animation) {
        if (editModeReveal == 0f) {
          editMessageTitle.setVisibility(View.GONE);
          editMessageThumbnail.setVisibility(View.GONE);
          editMessageCancel.setVisibility(View.GONE);
        }
      }
    });
    editModeRevealAnimator.start();
  }

  private void applyEditModeReveal(int titleHeight) {
    MarginLayoutParams titleParams = (MarginLayoutParams) editMessageTitle.getLayoutParams();
    titleParams.height    = editModeReveal == 1f ? ViewGroup.LayoutParams.WRAP_CONTENT : Math.round(titleHeight * editModeReveal);
    titleParams.topMargin = Math.round(editMessageTitleTopMargin * editModeReveal);
    editMessageTitle.setLayoutParams(titleParams);
    editMessageTitle.setAlpha(editModeReveal);

    ViewGroup.LayoutParams thumbnailParams = editMessageThumbnail.getLayoutParams();
    thumbnailParams.height = Math.round(editMessageThumbnailHeight * editModeReveal);
    editMessageThumbnail.setLayoutParams(thumbnailParams);
    editMessageThumbnail.setAlpha(editModeReveal);

    MarginLayoutParams cancelParams = (MarginLayoutParams) editMessageCancel.getLayoutParams();
    cancelParams.setMarginStart(Math.round(editMessageCancelHiddenStartMargin + (editMessageCancelStartMargin - editMessageCancelHiddenStartMargin) * editModeReveal));
    editMessageCancel.setLayoutParams(cancelParams);
    editMessageCancel.setAlpha(editModeReveal);
  }

  public boolean inEditMessageMode() {
    return messageToEdit != null;
  }

  public void setHideForMessageRequestState(boolean hideForMessageRequestState) {
    this.hideForMessageRequestState = hideForMessageRequestState;
    updateVisibility();
  }

  public void setHideForGroupState(boolean hideForGroupState) {
    this.hideForGroupState = hideForGroupState;
    updateVisibility();
  }

  public void setHideForBlockedState(boolean hideForBlockedState) {
    this.hideForBlockedState = hideForBlockedState;
    updateVisibility();
  }

  public void setHideForSearch(boolean hideForSearch) {
    this.hideForSearch = hideForSearch;
    updateVisibility();
  }

  public void setHideForSelection(boolean hideForSelection) {
    this.hideForSelection = hideForSelection;
    updateVisibility();
  }

  @Override
  public void onRecordPermissionRequired() {
    if (listener != null) listener.onRecorderPermissionRequired();
  }

  @Override
  public void onRecorderAlreadyInUse() {
    if (listener != null) listener.onRecorderAlreadyInUse();
  }

  @Override
  public void onRecordPressed() {
    if (listener != null) {
      listener.onRecorderStarted();
      recordingWave.start(listener::getRecorderMaxAmplitude);
    }
    recordTime.start();

    recordingContainer.animate().cancel();
    recordingContainer.setAlpha(0f);
    recordingContainer.setVisibility(View.VISIBLE);
    recordingContainer.animate().alpha(1f).setDuration(FADE_TIME).start();

    if (emojiVisible) {
      fadeOut(mediaKeyboard);
    }

    fadeOut(composeText);
    fadeOut(attachButton);
    fadeOut(quickAudioToggle);
  }

  @Override
  public void onRecordReleased() {
    long elapsedTime = onRecordHideEvent();

    if (listener != null) {
      Log.d(TAG, "Elapsed time: " + elapsedTime);
      if (elapsedTime > 1000) {
        listener.onRecorderFinished();
      } else {
        Toast.makeText(getContext(), R.string.glass_recording_too_short, Toast.LENGTH_SHORT).show();
        listener.onRecorderCanceled(true);
      }
    }
  }

  @Override
  public void onRecordCanceled(boolean byUser) {
    Log.d(TAG, "Recording canceled byUser=" + byUser);
    // The recorder calls this too, when another app takes over the sound
    microphoneRecorderView.onRecordingEnded();
    onRecordHideEvent();
    if (listener != null) listener.onRecorderCanceled(byUser);
  }

  @Override
  public void onRecordSaved() {
    Log.d(TAG, "Recording saved");
    onRecordHideEvent();
    if (listener != null) listener.onRecorderSaveDraft();
  }

  public void onPause() {
    this.microphoneRecorderView.cancelAction(false);
  }

  public void onSaveRecordDraft() {
    this.microphoneRecorderView.saveAction();
  }

  public @NonNull Observer<VoiceNotePlaybackState> getPlaybackStateObserver() {
    return playbackStateObserverProxy;
  }

  public void setEnabled(boolean enabled) {
    composeText.setEnabled(enabled);
    mediaKeyboard.setEnabled(enabled);
    quickAudioToggle.setEnabled(enabled);
    attachButton.setEnabled(enabled);
  }

  private long onRecordHideEvent() {
    long elapsedTime = recordTime.stop();
    recordingWave.stop();

    // The end action does not run if a new recording starts in the meantime
    recordingContainer.animate()
                      .alpha(0f)
                      .setDuration(FADE_TIME)
                      .withEndAction(() -> {
                        recordingContainer.setVisibility(View.GONE);
                        if (!voiceNoteDraftViewStub.resolved() || voiceNoteDraftViewStub.get().getDraft() == null) {
                          fadeInNormalComposeViews();
                        }
                      })
                      .start();

    return elapsedTime;
  }

  @Override
  public void onKeyEvent(KeyEvent keyEvent) {
    composeText.dispatchKeyEvent(keyEvent);
  }

  @Override
  public void onEmojiSelected(String emoji) {
    composeText.insertEmoji(emoji);
  }

  @Override
  public void onStickerSuggestionClicked(@NonNull StickerRecord sticker) {
    if (listener != null) {
      listener.onStickerSuggestionSelected(sticker);
    }
  }

  private int readDimen(@DimenRes int dimenRes) {
    return getResources().getDimensionPixelSize(dimenRes);
  }

  /** Fork: every recording goes on by itself, so this is the same as {@link #isRecordingInProgress()}. */
  public boolean isRecordingInLockedMode() {
    return microphoneRecorderView.isRecording();
  }

  public boolean isRecordingInProgress() {
    return microphoneRecorderView.isRecording();
  }

  public void releaseRecordingLockAndSend() {
    microphoneRecorderView.finishAction();
  }

  public void setVoiceNoteDraft(@Nullable DraftTable.Draft voiceNoteDraft) {
    if (voiceNoteDraft != null) {
      VoiceNoteDraftView voiceNoteDraftView = requireVoiceNoteDraft();
      voiceNoteDraftView.setDraft(voiceNoteDraft);
      voiceNoteDraftView.setVisibility(VISIBLE);
      hideNormalComposeViews();
      fadeIn(buttonToggle);
      buttonToggle.displayQuick(sendButton);
    } else {
      if (voiceNoteDraftViewStub.resolved()) {
        VoiceNoteDraftView voiceNoteDraftView = voiceNoteDraftViewStub.get();
        voiceNoteDraftView.clearDraft();
        ViewUtil.fadeOut(voiceNoteDraftView, FADE_TIME);
      }
      fadeInNormalComposeViews();
    }
  }

  public @Nullable DraftTable.Draft getVoiceNoteDraft() {
    if (!voiceNoteDraftViewStub.resolved()) return null;
    return voiceNoteDraftViewStub.get().getDraft();
  }

  private @NonNull VoiceNoteDraftView requireVoiceNoteDraft() {
    boolean            wasResolved        = voiceNoteDraftViewStub.resolved();
    VoiceNoteDraftView voiceNoteDraftView = voiceNoteDraftViewStub.get();
    if (!wasResolved) {
      voiceNoteDraftView.setListener(listener);
    }

    return voiceNoteDraftView;
  }

  private void hideNormalComposeViews() {
    if (emojiVisible) {
      mediaKeyboard.animate().cancel();
      mediaKeyboard.setAlpha(0f);
    }

    for (View view : Arrays.asList(composeText, attachButton, quickAudioToggle)) {
      view.animate().cancel();
      view.setAlpha(0f);
    }
  }

  private void fadeInNormalComposeViews() {
    if (emojiVisible) {
      fadeIn(mediaKeyboard);
    }

    fadeIn(composeText);
    fadeIn(attachButton);
    fadeIn(quickAudioToggle);
    fadeIn(buttonToggle);
  }

  private void fadeIn(@NonNull View v) {
    v.animate()
     .setListener(new AnimationStartListener() {
       @Override
       public void onAnimationStart(@NonNull Animator animation) {
         v.setVisibility(View.VISIBLE);
       }

       @Override
       public void onAnimationCancel(@NonNull Animator animation) {
         v.setVisibility(View.INVISIBLE);
       }
     })
     .alpha(1)
     .setDuration(FADE_TIME)
     .start();
  }

  private void fadeOut(@NonNull View v) {
    v.animate()
     .setListener(new AnimationCompleteListener() {
       @Override
       public void onAnimationEnd(Animator animation) {
         v.setVisibility(View.INVISIBLE);
       }

       @Override
       public void onAnimationCancel(Animator animation) {
         v.setVisibility(View.VISIBLE);
       }
     })
     .alpha(0)
     .setDuration(FADE_TIME)
     .start();
  }

  private void updateVisibility() {
    if (isHidden()) {
      setVisibility(GONE);
    } else {
      setVisibility(VISIBLE);
    }
  }

  public boolean isHidden() {
    return hideForGroupState || hideForBlockedState || hideForSearch || hideForSelection || hideForMessageRequestState;
  }

  public @Nullable MessageRecord getEditMessage() {
    return messageToEdit;
  }
  public @Nullable MessageId getEditMessageId() {
    if (messageToEdit == null) {
      return null;
    }
    return new MessageId(messageToEdit.getId());
  }

  public interface Listener extends VoiceNoteDraftView.Listener {
    void onRecorderStarted();
    int getRecorderMaxAmplitude();
    void onRecorderSaveDraft();
    void onRecorderFinished();
    void onRecorderCanceled(boolean byUser);
    void onRecorderPermissionRequired();
    void onRecorderAlreadyInUse();
    void onEmojiToggle();
    void onLinkPreviewCanceled();
    void onStickerSuggestionSelected(@NonNull StickerRecord sticker);
    void onQuoteChanged(long id, @NonNull RecipientId author);
    void onQuoteCleared();
    void onQuoteClicked(long quoteId, RecipientId authorId);
    void onEnterEditMode();
    void onExitEditMode();
    void onQuickCameraToggleClicked();
  }

  private static class RecordTime implements Runnable {

    private final @NonNull TextView recordTimeView;
    private final @NonNull View     dot;
    private final @NonNull Runnable onLimitHit;
    private final          long     limitSeconds;
    private                long     startTime;

    private RecordTime(@NonNull TextView recordTimeView, @NonNull View dot, long limitSeconds, @NonNull Runnable onLimitHit) {
      this.recordTimeView = recordTimeView;
      this.dot            = dot;
      this.limitSeconds   = limitSeconds;
      this.onLimitHit     = onLimitHit;
    }

    @MainThread
    public void start() {
      this.startTime = System.currentTimeMillis();
      showTime(0);
      ThreadUtil.cancelRunnableOnMain(this);
      ThreadUtil.runOnMainDelayed(this, TimeUnit.SECONDS.toMillis(1));
      dot.startAnimation(pulseAnimation());
    }

    @MainThread
    public long stop() {
      long elapsedTime = System.currentTimeMillis() - startTime;
      this.startTime = 0;
      ThreadUtil.cancelRunnableOnMain(this);
      dot.clearAnimation();
      return elapsedTime;
    }

    private void showTime(long seconds) {
      recordTimeView.setText(String.format(Locale.getDefault(), "%d:%02d", seconds / 60, seconds % 60));
    }

    @Override
    @MainThread
    public void run() {
      long localStartTime = startTime;
      if (localStartTime > 0) {
        long elapsedTime = System.currentTimeMillis() - localStartTime;
        long elapsedSeconds = TimeUnit.MILLISECONDS.toSeconds(elapsedTime);
        if (elapsedSeconds >= limitSeconds) {
          onLimitHit.run();
        } else {
          showTime(elapsedSeconds);
          ThreadUtil.runOnMainDelayed(this, TimeUnit.SECONDS.toMillis(1));
        }
      }
    }

    private static Animation pulseAnimation() {
      AlphaAnimation animation = new AlphaAnimation(1f, 0.25f);

      animation.setRepeatCount(Animation.INFINITE);
      animation.setRepeatMode(Animation.REVERSE);
      animation.setDuration(700);

      return animation;
    }
  }
}
