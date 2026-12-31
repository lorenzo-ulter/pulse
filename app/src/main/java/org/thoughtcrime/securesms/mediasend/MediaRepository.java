package org.thoughtcrime.securesms.mediasend;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.provider.MediaStore.Images;
import android.provider.MediaStore.Video;
import android.provider.OpenableColumns;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import org.signal.core.database.SqlUtil;
import org.signal.core.models.media.Media;
import org.signal.core.models.media.MediaFolder;
import org.signal.core.models.media.TransformProperties;
import org.signal.core.ui.util.StorageUtil;
import org.signal.core.util.Stopwatch;
import org.signal.core.util.concurrent.SignalExecutors;
import org.signal.core.util.logging.Log;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.dependencies.AppDependencies;
import org.thoughtcrime.securesms.keyvalue.SignalStore;
import org.thoughtcrime.securesms.mms.PartAuthority;
import org.thoughtcrime.securesms.util.MediaUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;
import kotlin.Pair;

/**
 * Handles the retrieval of media present on the user's device.
 */
public class MediaRepository {

  private static final String TAG    = Log.tag(MediaRepository.class);
  private static final String CAMERA = "Camera";

  private static final int MAX_MEDIA_ITEMS = 5_000;

  /**
   * Retrieves a list of folders that contain media.
   */
  public void getFolders(@NonNull Context context, @NonNull Callback<List<MediaFolder>> callback) {
    SignalExecutors.BOUNDED.execute(() -> callback.onComplete(getFoldersSync(context)));
  }

  @WorkerThread
  public @NonNull List<MediaFolder> getFoldersSync(@NonNull Context context) {
    if (!StorageUtil.canReadAnyFromMediaStore()) {
      Log.w(TAG, "No storage permissions!", new Throwable());
      return Collections.emptyList();
    }

    return getFolders(context);
  }

  /**
   * Retrieves a list of recent media items (images and videos).
   */
  public Single<List<Media>> getRecentMedia() {
    return getRecentMedia(MAX_MEDIA_ITEMS);
  }

  /**
   * Retrieves up to [limit] recent media items (images and videos) in [bucketId], avoiding full-gallery scans.
   */
  public Single<List<Media>> getRecentMedia(@NonNull String bucketId, int limit) {
    return Single.<List<Media>>fromCallable(() -> {
                   if (!StorageUtil.canReadAnyFromMediaStore()) {
                     Log.w(TAG, "No storage permissions!", new Throwable());
                     return Collections.emptyList();
                   }

                   List<Media> combined = getMediaInBucket(AppDependencies.getApplication(), bucketId, limit);
                   return combined.size() > limit ? new ArrayList<>(combined.subList(0, limit)) : combined;
                 })
                 .onErrorReturn(t -> {
                   Log.w(TAG, "Unable to get media for bucket " + bucketId, t);
                   return Collections.emptyList();
                 })
                 .subscribeOn(Schedulers.io());
  }

  /**
   * Retrieves up to [limit] recent media items (images and videos), avoiding full-gallery MediaStore scans.
   */
  public Single<List<Media>> getRecentMedia(int limit) {
    return getRecentMedia(Media.ALL_MEDIA_BUCKET_ID, limit);
  }

  /**
   * Retrieves media folders reactively on an IO thread.
   */
  public Single<List<MediaFolder>> getFoldersRx() {
    return Single.<List<MediaFolder>>fromCallable(() -> getFoldersSync(AppDependencies.getApplication()))
                 .onErrorReturn(t -> {
                   Log.w(TAG, "Unable to get media folders", t);
                   return Collections.emptyList();
                 })
                 .subscribeOn(Schedulers.io());
  }

  /**
   * Retrieves a list of media items (images and videos) that are present int he specified bucket.
   */
  public void getMediaInBucket(@NonNull Context context, @NonNull String bucketId, @NonNull Callback<List<Media>> callback) {
    SignalExecutors.BOUNDED.execute(() -> callback.onComplete(getMediaInBucketSync(context, bucketId)));
  }

  @WorkerThread
  private @NonNull List<Media> getMediaInBucketSync(@NonNull Context context, @NonNull String bucketId) {
    if (!StorageUtil.canReadAnyFromMediaStore()) {
      Log.w(TAG, "No storage permissions!", new Throwable());
      return Collections.emptyList();
    }

    return getMediaInBucket(context, bucketId);
  }

  /**
   * Given an existing list of {@link Media}, this will ensure that the media is populate with as
   * much data as we have, like width/height.
   */
  public void getPopulatedMedia(@NonNull Context context, @NonNull List<Media> media, @NonNull Callback<List<Media>> callback) {
    if (media.stream().allMatch(this::isPopulated)) {
      callback.onComplete(media);
      return;
    }

    if (!StorageUtil.canReadAnyFromMediaStore()) {
      Log.w(TAG, "No storage permissions!", new Throwable());
      callback.onComplete(media);
      return;
    }


    SignalExecutors.BOUNDED.execute(() -> callback.onComplete(getPopulatedMedia(context, media)));
  }

  void getMostRecentItem(@NonNull Context context, @NonNull Callback<Optional<Media>> callback) {
    if (!StorageUtil.canReadAnyFromMediaStore()) {
      Log.w(TAG, "No storage permissions!", new Throwable());
      callback.onComplete(Optional.empty());
      return;
    }

    SignalExecutors.BOUNDED.execute(() -> callback.onComplete(getMostRecentItem(context)));
  }

  static void transformMedia(@NonNull Context context,
                             @NonNull List<Media> currentMedia,
                             @NonNull Map<Media, MediaTransform> modelsToTransform,
                             @NonNull Callback<LinkedHashMap<Media, Media>> callback)
  {
    SignalExecutors.BOUNDED.execute(() -> callback.onComplete(transformMediaSync(context, currentMedia, modelsToTransform)));
  }

  @VisibleForTesting
  @WorkerThread
  @NonNull List<MediaFolder> getFolders(@NonNull Context context) {
    FolderResult imageFolders       = getFolders(context, Images.Media.EXTERNAL_CONTENT_URI);
    FolderResult videoFolders       = getFolders(context, Video.Media.EXTERNAL_CONTENT_URI);
    Map<String, FolderData> folders = new HashMap<>(imageFolders.getFolderData());

    for (Map.Entry<String, FolderData> entry : videoFolders.getFolderData().entrySet()) {
      if (folders.containsKey(entry.getKey())) {
        folders.get(entry.getKey()).incrementCount(entry.getValue().getCount());
      } else {
        folders.put(entry.getKey(), entry.getValue());
      }
    }

    String            cameraBucketId = imageFolders.getCameraBucketId() != null ? imageFolders.getCameraBucketId() : videoFolders.getCameraBucketId();
    FolderData        cameraFolder   = cameraBucketId != null ? folders.remove(cameraBucketId) : null;
    List<MediaFolder> mediaFolders   = folders.values().stream()
                                              .filter(folder -> folder.getTitle() != null)
                                              .map(folder -> new MediaFolder(folder.getThumbnail(),
                                                                            folder.getTitle(),
                                                                            folder.getCount(),
                                                                            folder.getBucketId(),
                                                                            MediaFolder.FolderType.NORMAL))
                                              .sorted((o1, o2) -> o1.getTitle().toLowerCase().compareTo(o2.getTitle().toLowerCase())).collect(Collectors.toList());

    Uri allMediaThumbnail = imageFolders.getThumbnailTimestamp() > videoFolders.getThumbnailTimestamp() ? imageFolders.getThumbnail() : videoFolders.getThumbnail();

    if (allMediaThumbnail != null) {
      int allMediaCount = mediaFolders.stream().reduce(0, (count, folder) -> count + folder.getItemCount(), Integer::sum);

      if (cameraFolder != null) {
        allMediaCount += cameraFolder.getCount();
      }

      mediaFolders.add(0, new MediaFolder(allMediaThumbnail, context.getString(R.string.MediaRepository_all_media), allMediaCount, Media.ALL_MEDIA_BUCKET_ID, MediaFolder.FolderType.NORMAL));
    }

    if (cameraFolder != null) {
      mediaFolders.add(0, new MediaFolder(cameraFolder.getThumbnail(), cameraFolder.getTitle(), cameraFolder.getCount(), cameraFolder.getBucketId(), MediaFolder.FolderType.CAMERA));
    }

    return mediaFolders;
  }

  @WorkerThread
  private @NonNull FolderResult getFolders(@NonNull Context context, @NonNull Uri contentUri) {
    long                    globalThumbnailId  = -1;
    long                    thumbnailTimestamp = 0;
    Map<String, FolderData> folders            = new HashMap<>();

    String[] projection = new String[] { Images.Media._ID, Images.Media.BUCKET_ID, Images.Media.BUCKET_DISPLAY_NAME, Images.Media.DATE_MODIFIED };
    String   selection  = isNotPending() + " AND " + Images.Media.MIME_TYPE + " NOT LIKE ?";
    String[] args       = SqlUtil.buildArgs("%image/svg%");

    try (Cursor cursor = context.getContentResolver().query(contentUri, projection, selection, args, null)) {
      if (cursor != null) {
        int idColumn        = cursor.getColumnIndexOrThrow(projection[0]);
        int bucketIdColumn  = cursor.getColumnIndexOrThrow(projection[1]);
        int titleColumn     = cursor.getColumnIndexOrThrow(projection[2]);
        int timestampColumn = cursor.getColumnIndexOrThrow(projection[3]);

        while (cursor.moveToNext()) {
          long       rowId     = cursor.getLong(idColumn);
          String     bucketId  = cursor.getString(bucketIdColumn);
          long       timestamp = cursor.getLong(timestampColumn);
          FolderData folder    = folders.get(bucketId);

          if (folder == null) {
            String title = cursor.getString(titleColumn);
            folder = new FolderData(contentUri, localizeTitle(context, title), bucketId, CAMERA.equals(title));
            folders.put(bucketId, folder);
          }

          folder.incrementCount();
          folder.replaceThumbnailIfNewest(rowId, timestamp);

          if (timestamp > thumbnailTimestamp) {
            globalThumbnailId  = rowId;
            thumbnailTimestamp = timestamp;
          }
        }
      }
    }

    FolderData cameraFolder = null;
    for (FolderData folder : folders.values()) {
      if (folder.isCamera() && (cameraFolder == null || folder.getThumbnailTimestamp() > cameraFolder.getThumbnailTimestamp())) {
        cameraFolder = folder;
      }
    }

    String cameraBucketId  = cameraFolder != null ? cameraFolder.getBucketId() : null;
    Uri    globalThumbnail = globalThumbnailId != -1 ? ContentUris.withAppendedId(contentUri, globalThumbnailId) : null;

    return new FolderResult(cameraBucketId, globalThumbnail, thumbnailTimestamp, folders);
  }

  private @NonNull String localizeTitle(@NonNull Context context, @NonNull String title) {
    if (CAMERA.equals(title)) {
      return context.getString(R.string.MediaRepository__camera);
    } else {
      return title;
    }
  }

  @WorkerThread
  private @NonNull List<Media> getMediaInBucket(@NonNull Context context, @NonNull String bucketId) {
    return getMediaInBucket(context, bucketId, MAX_MEDIA_ITEMS);
  }

  @WorkerThread
  private @NonNull List<Media> getMediaInBucket(@NonNull Context context, @NonNull String bucketId, int limit) {
    Stopwatch stopwatch = new Stopwatch("getMediaInBucket");

    List<Media> images = getMediaInBucket(context, bucketId, Images.Media.EXTERNAL_CONTENT_URI, true, limit);
    List<Media> videos = getMediaInBucket(context, bucketId, Video.Media.EXTERNAL_CONTENT_URI, false, limit);
    List<Media> media  = new ArrayList<>(images.size() + videos.size());

    stopwatch.split("post fetch");

    media.addAll(images);
    media.addAll(videos);
    Collections.sort(media, (o1, o2) -> Long.compare(o2.getDate(), o1.getDate()));
    stopwatch.split("post sort");

    stopwatch.stop(TAG);
    return media;
  }

  @WorkerThread
  private @NonNull List<Media> getMediaInBucket(@NonNull Context context, @NonNull String bucketId, @NonNull Uri contentUri, boolean isImage) {
    return getMediaInBucket(context, bucketId, contentUri, isImage, MAX_MEDIA_ITEMS);
  }

  @WorkerThread
  private @NonNull List<Media> getMediaInBucket(@NonNull Context context, @NonNull String bucketId, @NonNull Uri contentUri, boolean isImage, int limit) {
    int         effectiveLimit = Math.min(limit, MAX_MEDIA_ITEMS);
    List<Media> media          = new ArrayList<>(Math.min(effectiveLimit, 128));
    String      selection      = Images.Media.BUCKET_ID + " = ? AND " + isNotPending() + " AND " + Images.Media.MIME_TYPE + " NOT LIKE ?";
    String[]    selectionArgs  = new String[] { bucketId, "%image/svg%" };
    String      sortBy         = Images.Media.DATE_MODIFIED + " DESC";

    String[] projection;

    if (isImage) {
      projection = new String[]{Images.Media._ID, Images.Media.MIME_TYPE, Images.Media.DATE_MODIFIED, Images.Media.ORIENTATION, Images.Media.WIDTH, Images.Media.HEIGHT, Images.Media.SIZE};
    } else if (Build.VERSION.SDK_INT >= 29) {
      projection = new String[]{Images.Media._ID, Images.Media.MIME_TYPE, Images.Media.DATE_MODIFIED, MediaStore.MediaColumns.ORIENTATION, Images.Media.WIDTH, Images.Media.HEIGHT, Images.Media.SIZE, Video.Media.DURATION};
    } else {
      projection = new String[]{Images.Media._ID, Images.Media.MIME_TYPE, Images.Media.DATE_MODIFIED, Images.Media.WIDTH, Images.Media.HEIGHT, Images.Media.SIZE, Video.Media.DURATION};
    }

    if (Media.ALL_MEDIA_BUCKET_ID.equals(bucketId)) {
      selection     = isNotPending() + " AND " + Images.Media.MIME_TYPE + " NOT LIKE ?";
      selectionArgs = SqlUtil.buildArgs("%image/svg%");
    }

    int sentMediaQualityCode = SignalStore.settings().getSentMediaQuality().code;

    Cursor cursor;
    if (Build.VERSION.SDK_INT >= 26) {
      android.os.Bundle queryArgs = new android.os.Bundle();
      queryArgs.putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, selection);
      queryArgs.putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs);
      queryArgs.putStringArray(android.content.ContentResolver.QUERY_ARG_SORT_COLUMNS, new String[] { Images.Media.DATE_MODIFIED });
      queryArgs.putInt(android.content.ContentResolver.QUERY_ARG_SORT_DIRECTION, android.content.ContentResolver.QUERY_SORT_DIRECTION_DESCENDING);
      queryArgs.putInt(android.content.ContentResolver.QUERY_ARG_LIMIT, effectiveLimit);
      cursor = context.getContentResolver().query(contentUri, projection, queryArgs, null);
    } else {
      cursor = context.getContentResolver().query(contentUri, projection, selection, selectionArgs, sortBy);
    }

    try (Cursor c = cursor) {
      if (c != null && c.moveToFirst()) {
        int idIdx          = c.getColumnIndexOrThrow(projection[0]);
        int mimeIdx        = c.getColumnIndexOrThrow(Images.Media.MIME_TYPE);
        int dateIdx        = c.getColumnIndexOrThrow(Images.Media.DATE_MODIFIED);
        int orientationIdx = isImage ? c.getColumnIndexOrThrow(Images.Media.ORIENTATION)
                                     : c.getColumnIndex(MediaStore.MediaColumns.ORIENTATION);
        int widthIdx       = c.getColumnIndexOrThrow(Images.Media.WIDTH);
        int heightIdx      = c.getColumnIndexOrThrow(Images.Media.HEIGHT);
        int sizeIdx        = c.getColumnIndexOrThrow(Images.Media.SIZE);
        int durationIdx    = !isImage ? c.getColumnIndexOrThrow(Video.Media.DURATION) : -1;

        do {
          long   rowId       = c.getLong(idIdx);
          Uri    uri         = ContentUris.withAppendedId(contentUri, rowId);
          String mimetype    = c.getString(mimeIdx);
          long   date        = c.getLong(dateIdx);
          int    orientation = orientationIdx != -1 ? c.getInt(orientationIdx) : 0;
          boolean swapped    = orientation == 90 || orientation == 270;
          int    width       = c.getInt(swapped ? heightIdx : widthIdx);
          int    height      = c.getInt(swapped ? widthIdx : heightIdx);
          long   size        = c.getLong(sizeIdx);
          long   duration    = durationIdx != -1 ? c.getInt(durationIdx) : 0;

          media.add(fixMimeType(context, new Media(uri, mimetype, date, width, height, size, duration, false, false, bucketId, null, TransformProperties.forSentMediaQuality(sentMediaQualityCode), null)));
        } while (c.moveToNext() && media.size() < effectiveLimit);
      }
    }

    return media;
  }

  private @NonNull String isNotPending() {
    return Build.VERSION.SDK_INT <= 28 ? Images.Media.DATA + " NOT NULL" : MediaStore.MediaColumns.IS_PENDING + " != 1";
  }

  @WorkerThread
  public List<Media> getPopulatedMedia(@NonNull Context context, @NonNull List<Media> media) {
    return media.stream()
                .map(m -> {
                  try {
                    if (isPopulated(m)) {
                      return m;
                    } else if (PartAuthority.isLocalUri(m.getUri())) {
                      return getLocallyPopulatedMedia(context, m);
                    } else {
                      return getContentResolverPopulatedMedia(context, m);
                    }
                  } catch (IOException e) {
                    return m;
                  }
                })
                .map(m -> fixMimeType(context, m))
                .collect(Collectors.toList());
  }

  @WorkerThread
  public static LinkedHashMap<Media, Media> transformMediaSync(@NonNull Context context,
                                                               @NonNull List<Media> currentMedia,
                                                               @NonNull Map<Media, MediaTransform> modelsToTransform)
  {
    LinkedHashMap<Media, Media> updatedMedia = new LinkedHashMap<>(currentMedia.size());

    for (Media media : currentMedia) {
      MediaTransform transformer = modelsToTransform.get(media);
      if (transformer != null) {
        updatedMedia.put(media, transformer.transform(context, media));
      } else {
        updatedMedia.put(media, media);
      }
    }
    return updatedMedia;
  }

  @WorkerThread
  private Optional<Media> getMostRecentItem(@NonNull Context context) {
    List<Media> media = getMediaInBucket(context, Media.ALL_MEDIA_BUCKET_ID, Images.Media.EXTERNAL_CONTENT_URI, true);
    return media.size() > 0 ? Optional.of(media.get(0)) : Optional.empty();
  }

  @SuppressWarnings("SuspiciousNameCombination")
  private String getWidthColumn(int orientation) {
    if (orientation == 0 || orientation == 180) return Images.Media.WIDTH;
    else                                        return Images.Media.HEIGHT;
  }

  @SuppressWarnings("SuspiciousNameCombination")
  private String getHeightColumn(int orientation) {
    if (orientation == 0 || orientation == 180) return Images.Media.HEIGHT;
    else                                        return Images.Media.WIDTH;
  }

  private boolean isPopulated(@NonNull Media media) {
    return media.getWidth() > 0 && media.getHeight() > 0 && media.getSize() > 0;
  }

  private Media getLocallyPopulatedMedia(@NonNull Context context, @NonNull Media media) throws IOException {
    int  width  = media.getWidth();
    int  height = media.getHeight();
    long size   = media.getSize();

    if (size <= 0) {
      Optional<Long> optionalSize = Optional.ofNullable(PartAuthority.getAttachmentSize(context, media.getUri()));
      size = optionalSize.isPresent() ? optionalSize.get() : 0;
    }

    if (size <= 0) {
      size = MediaUtil.getMediaSize(context, media.getUri());
    }

    if (width == 0 || height == 0) {
      Pair<Integer, Integer> dimens = MediaUtil.getDimensions(context, media.getContentType(), media.getUri());
      width  = dimens.getFirst();
      height = dimens.getSecond();
    }

    return new Media(media.getUri(), media.getContentType(), media.getDate(), width, height, size, media.getDuration(), media.isBorderless(), media.isVideoGif(), media.getBucketId(), media.getCaption(), null, null);
  }

  private Media getContentResolverPopulatedMedia(@NonNull Context context, @NonNull Media media) throws IOException {
    int  width  = media.getWidth();
    int  height = media.getHeight();
    long size   = media.getSize();

    if (size <= 0) {
      try (Cursor cursor = context.getContentResolver().query(media.getUri(), null, null, null, null)) {
        if (cursor != null && cursor.moveToFirst() && cursor.getColumnIndex(OpenableColumns.SIZE) >= 0) {
          size = cursor.getLong(cursor.getColumnIndexOrThrow(OpenableColumns.SIZE));
        } else {
        }
      }
    }

    if (size <= 0) {
      size = MediaUtil.getMediaSize(context, media.getUri());
    }

    if (width == 0 || height == 0) {
      Pair<Integer, Integer> dimens = MediaUtil.getDimensions(context, media.getContentType(), media.getUri());
      width  = dimens.getFirst();
      height = dimens.getSecond();
    }

    return new Media(media.getUri(), media.getContentType(), media.getDate(), width, height, size, media.getDuration(), media.isBorderless(), media.isVideoGif(), media.getBucketId(), media.getCaption(), null, null);
  }

  @VisibleForTesting
  public static @NonNull Media fixMimeType(@NonNull Context context, @NonNull Media media) {
    if (MediaUtil.isOctetStream(media.getContentType())) {
      Log.w(TAG, "Media has mimetype octet stream");
      String newMimeType = MediaUtil.getMimeType(context, media.getUri());
      if (newMimeType != null && !newMimeType.equals(media.getContentType())) {
        Log.d(TAG, "Changing mime type to '" + newMimeType + "'");
        return media.withMimeType(newMimeType);
      } else if (media.getSize() > 0 && media.getWidth() > 0 && media.getHeight() > 0) {
        boolean likelyVideo = media.getDuration() > 0;
        Log.d(TAG, "Assuming content is " + (likelyVideo ? "a video" : "an image") + ", setting mimetype");
        return media.withMimeType(likelyVideo ? MediaUtil.VIDEO_UNSPECIFIED : MediaUtil.IMAGE_JPEG);
      } else {
        Log.d(TAG, "Unable to fix mimetype");
      }
    }
    return media;
  }

  private static class FolderResult {
    private final String                  cameraBucketId;
    private final Uri                     thumbnail;
    private final long                    thumbnailTimestamp;
    private final Map<String, FolderData> folderData;

    private FolderResult(@Nullable String cameraBucketId,
                         @Nullable Uri thumbnail,
                         long thumbnailTimestamp,
                         @NonNull Map<String, FolderData> folderData)
    {
      this.cameraBucketId     = cameraBucketId;
      this.thumbnail          = thumbnail;
      this.thumbnailTimestamp = thumbnailTimestamp;
      this.folderData         = folderData;
    }

    @Nullable String getCameraBucketId() {
      return cameraBucketId;
    }

    @Nullable Uri getThumbnail() {
      return thumbnail;
    }

    long getThumbnailTimestamp() {
      return thumbnailTimestamp;
    }

    @NonNull Map<String, FolderData> getFolderData() {
      return folderData;
    }
  }

  private static class FolderData {
    private final Uri     contentUri;
    private final String  title;
    private final String  bucketId;
    private final boolean isCamera;

    private int  count;
    private long thumbnailId        = -1;
    private long thumbnailTimestamp = Long.MIN_VALUE;

    private FolderData(Uri contentUri, String title, String bucketId, boolean isCamera) {
      this.contentUri = contentUri;
      this.title      = title;
      this.bucketId   = bucketId;
      this.isCamera   = isCamera;
    }

    Uri getThumbnail() {
      return ContentUris.withAppendedId(contentUri, thumbnailId);
    }

    long getThumbnailTimestamp() {
      return thumbnailTimestamp;
    }

    boolean isCamera() {
      return isCamera;
    }

    String getTitle() {
      return title;
    }

    String getBucketId() {
      return bucketId;
    }

    int getCount() {
      return count;
    }

    void replaceThumbnailIfNewest(long rowId, long timestamp) {
      if (thumbnailId == -1 || timestamp > thumbnailTimestamp) {
        thumbnailId        = rowId;
        thumbnailTimestamp = timestamp;
      }
    }

    void incrementCount() {
      incrementCount(1);
    }

    void incrementCount(int amount) {
      count += amount;
    }
  }

  public interface Callback<E> {
    void onComplete(@NonNull E result);
  }
}
