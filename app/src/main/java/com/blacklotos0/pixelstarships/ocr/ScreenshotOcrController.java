package com.blacklotos0.pixelstarships.ocr;

import android.content.Context;
import android.net.Uri;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;

import com.blacklotos0.pixelstarships.core.CrewCatalog;
import org.json.JSONObject;
import java.util.Map;
import java.util.function.Supplier;

/** Owns local screenshot OCR and conservative catalogue matching, separate from Activity UI flow. */
public final class ScreenshotOcrController implements AutoCloseable {
    private final Context context;
    private final LocalOcrService localOcrService;
    private final EditText rawTextInput;
    private final EditText extractedFieldsInput;
    private final TextView extractionSummaryView;
    private final TextView resultView;
    private final Map<String, JSONObject> conditionEntries;
    private final Map<String, JSONObject> actionEntries;
    private final Supplier<CrewCatalog> crewCatalogSupplier;
    private volatile boolean closed;

    /** Backwards-compatible single-field constructor. */
    public ScreenshotOcrController(Context context, EditText extractedFieldsInput,
                                   TextView extractionSummaryView, TextView resultView,
                                   Map<String, JSONObject> conditionEntries,
                                   Map<String, JSONObject> actionEntries,
                                   Supplier<CrewCatalog> crewCatalogSupplier) {
        this(context, extractedFieldsInput, extractedFieldsInput, extractionSummaryView, resultView,
                conditionEntries, actionEntries, crewCatalogSupplier);
    }

    /** Separate raw OCR and JSON review fields so simulator import keeps its expected plain-text input. */
    public ScreenshotOcrController(Context context, EditText rawTextInput, EditText extractedFieldsInput,
                                   TextView extractionSummaryView, TextView resultView,
                                   Map<String, JSONObject> conditionEntries,
                                   Map<String, JSONObject> actionEntries,
                                   Supplier<CrewCatalog> crewCatalogSupplier) {
        if (context == null || rawTextInput == null || extractedFieldsInput == null
                || extractionSummaryView == null || resultView == null
                || conditionEntries == null || actionEntries == null) {
            throw new IllegalArgumentException("OCR controller dependencies are required.");
        }
        this.context = context.getApplicationContext();
        this.localOcrService = new LocalOcrService(context);
        this.rawTextInput = rawTextInput;
        this.extractedFieldsInput = extractedFieldsInput;
        this.extractionSummaryView = extractionSummaryView;
        this.resultView = resultView;
        this.conditionEntries = conditionEntries;
        this.actionEntries = actionEntries;
        this.crewCatalogSupplier = crewCatalogSupplier;
    }

    public void recognize(Uri imageUri) {
        extractionSummaryView.setText("Подготовка локального Tesseract OCR и языковых моделей eng+rus…");
        rawTextInput.setText("");
        extractedFieldsInput.setText("");
        resultView.setText("Распознавание выполняется на устройстве. Не закрывайте приложение.");
        localOcrService.recognize(imageUri, new LocalOcrService.Callback() {
            @Override public void onSuccess(LocalOcrService.OcrResult result) {
                if (closed) return;
                rawTextInput.setText(result.getText());
                extractionSummaryView.setText("Локальный Tesseract OCR (" + result.getLanguage() + "), уверенность "
                        + result.getConfidence() + "%, изображение " + result.getWidth() + "×" + result.getHeight()
                        + ". Текст пока не сопоставлен с командами — нажмите «Сопоставить OCR с каталогом».");
                resultView.setText("Текст извлечён локально. Проверьте его и выполните сопоставление с каталогом.");
            }
            @Override public void onError(String message) {
                if (closed) return;
                extractionSummaryView.setText(message);
                resultView.setText(message);
            }
        });
    }

    public void convertToJson() {
        InputMethodManager manager = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (manager != null) manager.hideSoftInputFromWindow(rawTextInput.getWindowToken(), 0);
        String rawText = rawTextInput.getText().toString();
        if (rawText.trim().isEmpty()) { resultView.setText("Сначала распознайте или вставьте текст."); return; }
        try {
            CrewCatalog crewCatalog = crewCatalogSupplier == null ? null : crewCatalogSupplier.get();
            ScreenshotTextParser.ParseResult parsed = new ScreenshotTextParser().parse(
                    rawText, conditionEntries, actionEntries, crewCatalog);
            extractedFieldsInput.setText(parsed.getFields().toString(2));
            StringBuilder summary = new StringBuilder("Точные совпадения с каталогом: команд ")
                    .append(parsed.getCommandCount()).append(", персонажей ")
                    .append(parsed.getCrewCount()).append(", результат боя ")
                    .append(parsed.getBattleResult()).append('.');
            for (String warning : parsed.getWarnings()) summary.append("\n• ").append(warning);
            summary.append("\n\nЭто предварительные OCR-подсказки. Проверьте JSON перед применением.");
            extractionSummaryView.setText(summary.toString());
            resultView.setText("Сопоставление завершено. Ничего не применено автоматически — проверьте и подтвердите данные.");
        } catch (IllegalArgumentException error) {
            resultView.setText("Не удалось сопоставить OCR с каталогом: " + error.getMessage());
        } catch (org.json.JSONException error) {
            resultView.setText("Не удалось сформировать JSON из OCR: " + error.getMessage());
        }
    }

    public String getText() { return rawTextInput.getText().toString(); }
    @Override public void close() { closed = true; localOcrService.close(); }
}
