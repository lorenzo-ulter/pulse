package org.thoughtcrime.securesms.audio

interface AudioRecordingHandler {
  fun onRecordPressed()
  fun onRecordReleased()
  fun onRecordCanceled(byUser: Boolean)
  fun onRecordSaved()
  fun onRecordPermissionRequired()
  fun onRecorderAlreadyInUse()
}
