package com.blacklotos0.pixelstarships.ui.crew;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.blacklotos0.pixelstarships.core.CrewCatalog;
import com.blacklotos0.pixelstarships.core.CrewDesign;
import com.blacklotos0.pixelstarships.core.CrewFile;
import com.blacklotos0.pixelstarships.core.CrewPart;
import com.blacklotos0.pixelstarships.core.CrewSprite;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Future;

/** Lazy, disk-cached loader for official character-part sprite sheets. */
public final class CrewPortraitLoader implements AutoCloseable {
    private static final String TAG = "CrewPortraitLoader";
    private static final int CONNECT_TIMEOUT_MS = 12000;
    private static final int READ_TIMEOUT_MS = 20000;
    private static final long MAX_SPRITE_BYTES = 20L * 1024L * 1024L;
    private static final int DISPLAY_SCALE = 3;

    private final Context appContext;
    private final CrewCatalog catalog;
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(1),new ThreadPoolExecutor.DiscardOldestPolicy());
    private Future<?> pending;
    private volatile long generation;
    private volatile boolean closed;
    private static final long MAX_CROP_PIXELS=1024L*1024L;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public CrewPortraitLoader(Context context, CrewCatalog catalog) {
        if (context == null || catalog == null) throw new IllegalArgumentException("Context and crew catalog are required");
        this.appContext = context.getApplicationContext();
        this.catalog = catalog;
    }

    public synchronized void loadParts(CrewDesign design, Callback callback) {
        if (design == null || callback == null) throw new IllegalArgumentException("Crew design and callback are required");
        if(closed)return;
        final long request=++generation;
        if(pending!=null)pending.cancel(true);
        executor.getQueue().clear();
        pending=executor.submit(() -> {
            List<LoadedPart> loaded = new ArrayList<>();
            List<String> errors = new ArrayList<>();
            for (CrewPart part : design.getParts()) {
                if(closed || request!=generation || Thread.currentThread().isInterrupted())break;
                String spriteId = part.getStandardSpriteId();
                if (spriteId == null || spriteId.isEmpty() || "0".equals(spriteId)) continue;
                CrewSprite sprite = catalog.getSprite(spriteId);
                if (sprite == null) {
                    errors.add("Нет метаданных спрайта " + spriteId);
                    continue;
                }
                CrewFile file = catalog.getFile(sprite.getImageFileId());
                if (file == null) {
                    errors.add("Нет файла изображения " + sprite.getImageFileId());
                    continue;
                }
                try {
                    Bitmap bitmap = loadCrop(sprite, file);
                    if (bitmap != null) loaded.add(new LoadedPart(part.getType(), bitmap, sprite.getWidth(), sprite.getHeight()));
                    else errors.add("Не удалось вырезать спрайт " + spriteId);
                } catch (Exception error) {
                    Log.w(TAG, "Unable to load crew sprite " + spriteId, error);
                    errors.add(error.getMessage() == null ? "Ошибка загрузки изображения" : error.getMessage());
                }
            }
            if(closed || request!=generation || Thread.currentThread().isInterrupted()){
                recycle(loaded);return;
            }
            mainHandler.post(() -> {
                if(closed || request!=generation){recycle(loaded);return;}
                callback.onLoaded(loaded, errors);
            });
        });
    }

    private static void recycle(List<LoadedPart> parts) {
        for(LoadedPart part:parts)if(!part.bitmap.isRecycled())part.bitmap.recycle();
    }
    private Bitmap loadCrop(CrewSprite sprite, CrewFile file) throws Exception {
        if(sprite.getWidth()<1||sprite.getHeight()<1||(long)sprite.getWidth()*sprite.getHeight()>MAX_CROP_PIXELS)
            throw new IllegalArgumentException("Размер спрайта превышает предел");
        File sheet = cachedFile(file.getAwsFilename());
        if (!sheet.isFile() || sheet.length() == 0) download(sprite.getImageUrl(), sheet);
        BitmapRegionDecoder decoder = null;
        try (FileInputStream input = new FileInputStream(sheet)) {
            decoder = BitmapRegionDecoder.newInstance(input, false);
            if (decoder == null) throw new IllegalStateException("Unsupported sprite sheet: " + file.getFilename());
            Rect region = new Rect(sprite.getX(), sprite.getY(),
                    sprite.getX() + sprite.getWidth(), sprite.getY() + sprite.getHeight());
            if (region.right > decoder.getWidth() || region.bottom > decoder.getHeight()) {
                throw new IllegalArgumentException("Sprite crop is outside image bounds: " + sprite.getId());
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return decoder.decodeRegion(region, options);
        } finally {
            if (decoder != null) decoder.recycle();
        }
    }

    private File cachedFile(String awsFilename) throws Exception {
        String safeName = awsFilename.replace('\\', '/');
        if (safeName.startsWith("/") || safeName.contains("../") || safeName.contains("..\\")) {
            throw new IllegalArgumentException("Unsafe official asset filename");
        }
        String fileVersion = catalog.getMetadata().get("fileVersion");
        String cacheVersion = fileVersion == null ? "unknown" : fileVersion.replaceAll("[^0-9A-Za-z_-]", "_");
        File directory = new File(new File(appContext.getFilesDir(), "crew-sprite-cache"), cacheVersion);
        if (!directory.exists() && !directory.mkdirs()) throw new IllegalStateException("Cannot create sprite cache directory");
        File root = directory.getCanonicalFile();
        File target = new File(root, safeName).getCanonicalFile();
        if (!target.getPath().startsWith(root.getPath() + File.separator)) {
            throw new IllegalArgumentException("Sprite filename escapes the cache directory");
        }
        File parent = target.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) throw new IllegalStateException("Cannot create sprite cache subdirectory");
        return target;
    }

    private void download(String imageUrl, File destination) throws Exception {
        if (destination.isFile() && destination.length() > 0) return;
        if (imageUrl == null || !imageUrl.startsWith("https://pixelstarships.s3.amazonaws.com/")) {
            throw new IllegalArgumentException("Refusing non-official sprite URL");
        }
        File temporary = File.createTempFile("sprite-", ".tmp", destination.getParentFile());
        HttpURLConnection connection = (HttpURLConnection) new URL(imageUrl).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestProperty("Accept", "image/png,image/webp,image/jpeg");
        connection.setRequestProperty("User-Agent", "PixelStarshipsAICompanion/1.0");
        try {
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) throw new IllegalStateException("Sprite server returned HTTP " + status);
            String contentType = connection.getContentType();
            if (contentType == null || !contentType.toLowerCase(java.util.Locale.ROOT).startsWith("image/")) {
                throw new IllegalStateException("Sprite server returned a non-image response");
            }
            long contentLength = connection.getContentLengthLong();
            if (contentLength > MAX_SPRITE_BYTES) throw new IllegalStateException("Sprite image exceeds the cache size limit");
            long total = 0;
            try (InputStream input = connection.getInputStream(); FileOutputStream output = new FileOutputStream(temporary, false)) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > MAX_SPRITE_BYTES) throw new IllegalStateException("Sprite image exceeds the cache size limit");
                    output.write(buffer, 0, count);
                }
                output.getFD().sync();
            }
            if (total == 0) throw new IllegalStateException("Sprite server returned an empty image");
            try {
                java.nio.file.Files.move(temporary.toPath(), destination.toPath(),
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                java.nio.file.Files.move(temporary.toPath(), destination.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception error) {
            temporary.delete();
            throw error;
        } finally {
            connection.disconnect();
        }
    }

    @Override
    public synchronized void close() {
        closed=true;generation++;
        if(pending!=null)pending.cancel(true);
        executor.getQueue().clear();
        executor.shutdownNow();
    }

    public static int getDisplayScale() { return DISPLAY_SCALE; }

    public interface Callback {
        void onLoaded(List<LoadedPart> parts, List<String> errors);
    }

    public static final class LoadedPart {
        private final String type;
        private final Bitmap bitmap;
        private final int sourceWidth;
        private final int sourceHeight;

        LoadedPart(String type, Bitmap bitmap, int sourceWidth, int sourceHeight) {
            this.type = type; this.bitmap = bitmap; this.sourceWidth = sourceWidth; this.sourceHeight = sourceHeight;
        }
        public String getType() { return type; }
        public Bitmap getBitmap() { return bitmap; }
        public int getSourceWidth() { return sourceWidth; }
        public int getSourceHeight() { return sourceHeight; }
    }
}
