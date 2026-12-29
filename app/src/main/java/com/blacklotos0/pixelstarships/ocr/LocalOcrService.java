package com.blacklotos0.pixelstarships.ocr;

import android.content.ContentResolver;
import android.content.res.AssetFileDescriptor;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import com.googlecode.tesseract.android.TessBaseAPI;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/** On-device OCR. The selected image is never uploaded. */
public final class LocalOcrService implements AutoCloseable {
    private static final String LANGUAGES = "eng+rus";
    private static final int MAX_DIMENSION = 3200;
    private static final long MAX_PIXELS = 12_000_000L;
    private static final long MAX_IMAGE_BYTES = 32L * 1024L * 1024L;
    private static final String ENG_SHA256 = "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2";
    private static final String RUS_SHA256 = "e16e5e036cce1d9ec2b00063cf8b54472625b9e14d893a169e2b0dedeb4df225";
    private static final String ENG_URL = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/4.1.0/eng.traineddata";
    private static final String RUS_URL = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/4.1.0/rus.traineddata";
    private static final int MAX_MODEL_BYTES = 5 * 1024 * 1024;

    private final Context context;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private TessBaseAPI tess;
    private volatile boolean closed;

    public LocalOcrService(Context context) {
        if (context == null) throw new IllegalArgumentException("Context is required");
        this.context = context.getApplicationContext();
    }

    public void recognize(Uri uri, Callback callback) {
        if (uri == null || callback == null) throw new IllegalArgumentException("Image URI and callback are required");
        if (closed) {
            postError(callback, "Локальный OCR-сервис закрыт.");
            return;
        }
        try {
            executor.execute(() -> {
                Bitmap bitmap = null;
                try {
                    ensureInitialized();
                    bitmap = decodeBitmap(uri);
                    int width = bitmap.getWidth();
                    int height = bitmap.getHeight();
                    tess.setImage(bitmap);
                    bitmap.recycle();
                    bitmap = null;
                    String text = tess.getUTF8Text();
                    int confidence = tess.meanConfidence();
                    if (text == null || text.trim().isEmpty()) {
                        postError(callback, "Tesseract не распознал текст. Попробуйте более чёткий скриншот.");
                        return;
                    }
                    postSuccess(callback, new OcrResult(text.trim(), confidence, width, height));
                } catch (Exception error) {
                    String message = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
                    postError(callback, "Локальное распознавание не удалось: " + message);
                } finally {
                    if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
                }
            });
        } catch (RejectedExecutionException error) {
            postError(callback, "Локальный OCR-сервис занят или закрыт.");
        }
    }

    private void ensureInitialized() throws Exception {
        if (tess != null) return;
        File base = new File(context.getFilesDir(), "tesseract");
        File tessdata = new File(base, "tessdata");
        if (!tessdata.exists() && !tessdata.mkdirs()) throw new IOException("Не удалось создать каталог Tesseract");
        downloadVerifiedModel(ENG_URL, new File(tessdata, "eng.traineddata"), ENG_SHA256);
        downloadVerifiedModel(RUS_URL, new File(tessdata, "rus.traineddata"), RUS_SHA256);
        TessBaseAPI api = new TessBaseAPI();
        boolean initialized = false;
        try {
            initialized = api.init(base.getAbsolutePath() + File.separator, LANGUAGES);
            if (!initialized) throw new IOException("Tesseract не загрузил модели eng+rus");
            api.setVariable("user_defined_dpi", "300");
            api.setVariable("preserve_interword_spaces", "1");
            tess = api;
        } finally {
            if (!initialized) api.recycle();
        }
    }

    private void downloadVerifiedModel(String sourceUrl, File target, String expectedHash) throws Exception {
        if (target.isFile() && expectedHash.equals(sha256(target))) return;
        URL url = new URL(sourceUrl);
        if (!"https".equalsIgnoreCase(url.getProtocol())
                || !"raw.githubusercontent.com".equalsIgnoreCase(url.getHost())) {
            throw new IOException("Недопустимый источник языковой модели Tesseract");
        }
        File temp = new File(target.getParentFile(), target.getName() + ".tmp");
        if (temp.exists() && !temp.delete()) throw new IOException("Не удалось удалить временную модель");
        HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        connection.setRequestMethod("GET");
        try {
            int status = connection.getResponseCode();
            if (status != HttpsURLConnection.HTTP_OK) {
                throw new IOException("Не удалось скачать языковую модель Tesseract (HTTP " + status + ")");
            }
            long declaredLength = connection.getContentLengthLong();
            if (declaredLength > MAX_MODEL_BYTES) throw new IOException("Языковая модель превышает допустимый размер");
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long total = 0;
            try (InputStream in = connection.getInputStream(); FileOutputStream out = new FileOutputStream(temp)) {
                byte[] buffer = new byte[64 * 1024];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    total += count;
                    if (total > MAX_MODEL_BYTES) throw new IOException("Языковая модель превышает допустимый размер");
                    digest.update(buffer, 0, count);
                    out.write(buffer, 0, count);
                }
                out.getFD().sync();
            }
            StringBuilder actualHash = new StringBuilder();
            for (byte value : digest.digest()) actualHash.append(String.format(Locale.ROOT, "%02x", value & 255));
            if (!expectedHash.contentEquals(actualHash)) {
                throw new IOException("SHA-256 языковой модели не совпадает; файл отклонён");
            }
            if (target.exists() && !target.delete()) throw new IOException("Не удалось заменить языковую модель");
            if (!temp.renameTo(target)) throw new IOException("Не удалось сохранить языковую модель");
        } catch (Exception error) {
            temp.delete();
            throw error;
        } finally {
            connection.disconnect();
        }
    }

    private static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = in.read(buffer)) != -1) digest.update(buffer, 0, count);
        }
        StringBuilder result = new StringBuilder();
        for (byte value : digest.digest()) result.append(String.format(Locale.ROOT, "%02x", value & 255));
        return result.toString();
    }

    private Bitmap decodeBitmap(Uri uri) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        try (AssetFileDescriptor descriptor = resolver.openAssetFileDescriptor(uri, "r")) {
            if (descriptor != null && descriptor.getLength() > MAX_IMAGE_BYTES) {
                throw new IOException("Размер изображения превышает ограничение 32 МБ");
            }
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) throw new IOException("Не удалось открыть изображение");
            BitmapFactory.decodeStream(in, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IOException("Файл не является изображением");
        int sample = 1;
        while (bounds.outWidth / sample > MAX_DIMENSION || bounds.outHeight / sample > MAX_DIMENSION
                || ((long) bounds.outWidth / sample) * ((long) bounds.outHeight / sample) > MAX_PIXELS) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) throw new IOException("Не удалось повторно открыть изображение");
            Bitmap bitmap = BitmapFactory.decodeStream(in, null, options);
            if (bitmap == null) throw new IOException("Не удалось декодировать изображение");
            return bitmap;
        }
    }

    private void postSuccess(Callback callback, OcrResult result) {
        mainHandler.post(() -> callback.onSuccess(result));
    }

    private void postError(Callback callback, String message) {
        mainHandler.post(() -> callback.onError(message));
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        try {
            executor.execute(() -> {
                if (tess != null) {
                    tess.recycle();
                    tess = null;
                }
            });
            executor.shutdown();
        } catch (RejectedExecutionException ignored) {
            executor.shutdownNow();
        }
    }

    public interface Callback {
        void onSuccess(OcrResult result);
        void onError(String message);
    }

    public static final class OcrResult {
        private final String text;
        private final int confidence;
        private final int width;
        private final int height;
        OcrResult(String text, int confidence, int width, int height) {
            this.text = text; this.confidence = confidence; this.width = width; this.height = height;
        }
        public String getText() { return text; }
        public int getConfidence() { return confidence; }
        public int getWidth() { return width; }
        public int getHeight() { return height; }
        public String getLanguage() { return LANGUAGES; }
    }
}
