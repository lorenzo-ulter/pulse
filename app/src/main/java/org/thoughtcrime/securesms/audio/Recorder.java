package org.thoughtcrime.securesms.audio;

import android.os.ParcelFileDescriptor;

import java.io.IOException;

/**
 * Simple abstraction of the interface for the original voice note recording and the new.
 */
public interface Recorder {
  void start(ParcelFileDescriptor fileDescriptor) throws IOException;
  void stop();

  /** Fork: the loudest sample since the last call, from 0 to 32767. 0 while not recording. */
  int getMaxAmplitude();
}
