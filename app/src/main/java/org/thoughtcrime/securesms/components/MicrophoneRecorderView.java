package org.thoughtcrime.securesms.components;

import android.Manifest;
import android.content.Context;
import android.media.AudioManager;
import android.util.AttributeSet;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import org.signal.core.ui.permissions.Permissions;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.audio.AudioRecordingHandler;

/**
 * Fork: one tap on the microphone starts a recording, which goes on until it is sent or deleted from the message box.
 * There is no holding, sliding or locking.
 */
public final class MicrophoneRecorderView extends FrameLayout {

  private @Nullable AudioRecordingHandler handler;
  private           boolean               recording;

  private final AudioManager audioManager;

  public MicrophoneRecorderView(Context context) {
    super(context);
    this.audioManager = ContextCompat.getSystemService(context, AudioManager.class);
  }

  public MicrophoneRecorderView(Context context, AttributeSet attrs) {
    super(context, attrs);
    this.audioManager = ContextCompat.getSystemService(context, AudioManager.class);
  }

  @Override
  public void onFinishInflate() {
    super.onFinishInflate();

    findViewById(R.id.quick_audio_toggle).setOnClickListener(v -> startAction());
  }

  private void startAction() {
    if (handler == null || recording) {
      return;
    }

    if (!Permissions.hasAll(getContext(), Manifest.permission.RECORD_AUDIO)) {
      handler.onRecordPermissionRequired();
    } else if (isMicPossiblyInUse()) {
      handler.onRecorderAlreadyInUse();
    } else {
      recording = true;
      handler.onRecordPressed();
    }
  }

  public void cancelAction(boolean byUser) {
    if (recording) {
      recording = false;
      if (handler != null) handler.onRecordCanceled(byUser);
    }
  }

  public void saveAction() {
    if (recording) {
      recording = false;
      if (handler != null) handler.onRecordSaved();
    }
  }

  public void finishAction() {
    if (recording) {
      recording = false;
      if (handler != null) handler.onRecordReleased();
    }
  }

  /** For a recording that something else ended, such as another app that took over the sound. */
  public void onRecordingEnded() {
    recording = false;
  }

  public boolean isRecording() {
    return recording;
  }

  public void setHandler(@Nullable AudioRecordingHandler handler) {
    this.handler = handler;
  }

  private boolean isMicPossiblyInUse() {
    return audioManager != null &&
           (audioManager.getMode() == AudioManager.MODE_IN_COMMUNICATION || audioManager.getMode() == AudioManager.MODE_IN_CALL);
  }
}
