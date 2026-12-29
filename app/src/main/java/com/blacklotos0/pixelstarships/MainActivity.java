package com.blacklotos0.pixelstarships;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.IOException;
import org.json.JSONException;
import android.graphics.Typeface;
import android.text.InputType;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import com.blacklotos0.pixelstarships.core.StrategyAnalyzer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private AppPreferencesStore preferences;
    private GitHubTrainingSync githubTrainingSync;

    private AiEditorController aiEditor;
    private RoomCatalogController roomCatalogController;
    private ShipBuilderController shipBuilderController;
    private PixyShipCatalogRepository pixyShipCatalogRepository;
    private SimulatorController simulatorController;
    private BattleHistoryController historyController;
    private TextView resultView;
    private static final int REQUEST_EXPORT_BACKUP = 7101;
    private static final int REQUEST_IMPORT_BACKUP = 7102;
    private static final int REQUEST_IMPORT_SCREENSHOT = 7103;
    private EditText screenshotTextInput;
    private PreferencesBackupManager backupManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(createScreen());
    }

    @Override
    protected void onDestroy() {
        executor.shutdown();
        super.onDestroy();
    }

    private View createScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(12);
        root.setPadding(padding, padding, padding, padding);

        TextView title = new TextView(this);
        title.setText("Pixel Starships — помощник");
        title.setTextSize(23);
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title);
        addText(root, "Офлайн-каталоги, анализ ИИ и приближённый симулятор боёв.");

        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(tabBar);
        FrameLayout content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        ScrollView aiScroll = new ScrollView(this);
        LinearLayout aiPage = new LinearLayout(this);
        aiPage.setOrientation(LinearLayout.VERTICAL);
        aiPage.setPadding(0, dp(8), 0, dp(8));
        aiScroll.addView(aiPage);

        ScrollView crewScroll = new ScrollView(this);
        LinearLayout crewPage = new LinearLayout(this);
        crewPage.setOrientation(LinearLayout.VERTICAL);
        crewPage.setPadding(0, dp(8), 0, dp(8));
        crewScroll.addView(crewPage);

        ScrollView shipScroll = new ScrollView(this);
        LinearLayout shipPage = new LinearLayout(this);
        shipPage.setOrientation(LinearLayout.VERTICAL);
        shipPage.setPadding(0, dp(8), 0, dp(8));
        shipScroll.addView(shipPage);

        ScrollView catalogScroll = new ScrollView(this);
        LinearLayout catalogPage = new LinearLayout(this);
        catalogPage.setOrientation(LinearLayout.VERTICAL);
        catalogPage.setPadding(0, dp(8), 0, dp(8));
        catalogScroll.addView(catalogPage);

        content.addView(aiScroll, new FrameLayout.LayoutParams(-1, -1));
        content.addView(crewScroll, new FrameLayout.LayoutParams(-1, -1));
        content.addView(shipScroll, new FrameLayout.LayoutParams(-1, -1));
        content.addView(catalogScroll, new FrameLayout.LayoutParams(-1, -1));
        crewScroll.setVisibility(View.GONE);
        shipScroll.setVisibility(View.GONE);
        catalogScroll.setVisibility(View.GONE);

        preferences = new AppPreferencesStore(this);
        githubTrainingSync = new GitHubTrainingSync(this);
        executor.execute(() -> {
            try { if (githubTrainingSync.hasToken() && githubTrainingSync.pendingCount() > 0) githubTrainingSync.syncPending(); }
            catch (Exception ignored) { /* Keep the durable outbox for the next retry. */ }
        });
        backupManager = new PreferencesBackupManager(this);
        aiEditor = new AiEditorController(this, preferences, message -> {
            if (resultView != null) resultView.setText(message);
        });
        roomCatalogController = new RoomCatalogController(this, executor, preferences);
        pixyShipCatalogRepository = new PixyShipCatalogRepository(this, executor);
        shipBuilderController = new ShipBuilderController(this, this, roomCatalogController,
                pixyShipCatalogRepository, preferences, () -> {
                    aiEditor.onProfileChanged();
                    if (simulatorController != null) simulatorController.onProfileChanged();
                });
        historyController = new BattleHistoryController(this, this, preferences,
                () -> aiEditor.currentScriptKey(),
                () -> simulatorController.getCandidates(), message -> {
                    if (resultView != null) resultView.setText(message);
                }, this::onTrainingRecordSaved);
        simulatorController = new SimulatorController(this, preferences, historyController, message -> {
            if (resultView != null) resultView.setText(message);
        }, () -> aiEditor.currentScriptKey());

        aiPage.addView(aiEditor.createView());
        historyController.addScenarioComparison(aiPage, aiEditor::scenarioDescriptors);
        Button diagnoseButton = addButton(aiPage, "Проверить сценарий ИИ");
        diagnoseButton.setOnClickListener(view -> diagnose());

        simulatorController.addCandidateField(crewPage);
        historyController.addCrewField(crewPage);
        simulatorController.addComparisonFields(crewPage);
        simulatorController.addCompareButton(crewPage);
        addButton(crewPage, "Загрузить гипотезы из GitHub и проверить симулятор").setOnClickListener(view -> {
            if (resultView != null) resultView.setText("Загружаю отчёт анализа из GitHub…");
            executor.execute(() -> {
                try {
                    JSONObject report = new TrainingAnalysisClient().fetchLatest();
                    runOnUiThread(() -> simulatorController.runTrainingHypotheses(report, aiEditor.currentScriptKey(), executor));
                } catch (Exception error) {
                    runOnUiThread(() -> { if (resultView != null) resultView.setText("Не удалось загрузить гипотезы GitHub: " + error.getMessage()); });
                }
            });
        });
        historyController.addTrainingControls(crewPage);

        addText(shipPage, "Конструктор сохраняет корабли отдельно в профилях. Черновик восстанавливается автоматически.");
        Button shipBuilderButton = addButton(shipPage, "Открыть конструктор корабля");
        shipBuilderButton.setOnClickListener(view -> shipBuilderController.openShipBuilder());

        Button roomCatalogButton = addButton(catalogPage, "Открыть каталог отсеков");
        roomCatalogButton.setOnClickListener(view -> roomCatalogController.openRoomCatalog());
        addHeading(catalogPage, "Резервная копия данных");
        addText(catalogPage, "Экспортируйте файл перед переустановкой или переносом приложения на другое устройство.");
        Button exportBackup = addButton(catalogPage, "Экспорт резервной копии");
        exportBackup.setOnClickListener(view -> {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, "pixel-starships-companion-backup.json");
            startActivityForResult(intent, REQUEST_EXPORT_BACKUP);
        });
        Button importBackup = addButton(catalogPage, "Импорт резервной копии");
        importBackup.setOnClickListener(view -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            startActivityForResult(intent, REQUEST_IMPORT_BACKUP);
        });
        addHeading(catalogPage, "GitHub — сбор обучающих примеров");
        addText(catalogPage, "Показательные результаты боёв будут отправляться в публичный репозиторий BlackLotos0/Pixel-Starships-AI-Companion, в training-data/battles. Неожиданные результаты отбираются по расхождению прогноза и факта; также учитываются оценки 1 и 5. Заметки и название профиля не публикуются.");
        EditText githubTokenInput = addField(catalogPage, "GitHub Personal Access Token (Contents: Read and write только для этого репозитория)", "", false);
        githubTokenInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        addButton(catalogPage, "Защитить и сохранить токен на телефоне").setOnClickListener(view -> {
            String token = githubTokenInput.getText().toString().trim();
            executor.execute(() -> {
                try {
                    githubTrainingSync.saveToken(token);
                    runOnUiThread(() -> { githubTokenInput.setText(""); if (resultView != null) resultView.setText("Токен зашифрован Android Keystore и сохранён только на этом устройстве."); });
                } catch (Exception error) {
                    runOnUiThread(() -> { if (resultView != null) resultView.setText("Не удалось сохранить токен: " + error.getMessage()); });
                }
            });
        });
        addButton(catalogPage, "Синхронизировать очередь с GitHub").setOnClickListener(view -> executor.execute(() -> {
            try {
                String message = githubTrainingSync.syncPending();
                runOnUiThread(() -> { if (resultView != null) resultView.setText(message); });
            } catch (Exception error) {
                runOnUiThread(() -> { if (resultView != null) resultView.setText("Синхронизация не выполнена; записи останутся в очереди. " + error.getMessage()); });
            }
        }));
        addText(catalogPage, "Токен не входит в резервную копию приложения и не записывается в репозиторий. Для публичного репозитория загруженные записи будут видны всем.");

        addHeading(catalogPage, "Распознавание текста со скриншота");
        addText(catalogPage, "Выберите скриншот из галереи. Текст распознаётся на устройстве; изображение никуда не отправляется. После распознавания можно передать подходящие значения экипажа и параметров боя в симулятор.");
        addButton(catalogPage, "Выбрать скриншот и распознать текст").setOnClickListener(view -> {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            picker.addCategory(Intent.CATEGORY_OPENABLE);
            picker.setType("image/*");
            startActivityForResult(picker, REQUEST_IMPORT_SCREENSHOT);
        });
        screenshotTextInput = new EditText(this);
        screenshotTextInput.setHint("Распознанный текст появится здесь — его можно исправить вручную");
        screenshotTextInput.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        screenshotTextInput.setMinLines(5);
        screenshotTextInput.setMaxLines(14);
        screenshotTextInput.setSingleLine(false);
        catalogPage.addView(screenshotTextInput, new LinearLayout.LayoutParams(-1, -2));
        addButton(catalogPage, "Передать данные в симулятор").setOnClickListener(view -> {
            String message = simulatorController.importScreenshotText(screenshotTextInput.getText().toString());
            if (resultView != null) resultView.setText(message);
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        });
        addButton(catalogPage, "Скопировать распознанный текст").setOnClickListener(view -> {
            String text = screenshotTextInput.getText().toString();
            if (text.trim().isEmpty()) { Toast.makeText(this, "Сначала распознайте скриншот.", Toast.LENGTH_SHORT).show(); return; }
            android.content.ClipboardManager clipboard = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Pixel Starships OCR", text));
            Toast.makeText(this, "Текст скопирован.", Toast.LENGTH_SHORT).show();
        });
        addButton(catalogPage, "Отправить распознанный текст").setOnClickListener(view -> {
            String text = screenshotTextInput.getText().toString().trim();
            if (text.isEmpty()) { Toast.makeText(this, "Нет текста для отправки.", Toast.LENGTH_SHORT).show(); return; }
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/plain");
            share.putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(share, "Отправить распознанный текст"));
        });

        Button aiTab = addTabButton(tabBar, "ИИ");
        Button crewTab = addTabButton(tabBar, "Экипаж");
        Button shipTab = addTabButton(tabBar, "Корабль");
        Button catalogTab = addTabButton(tabBar, "Каталог");
        aiTab.setOnClickListener(view -> showTab(aiScroll, crewScroll, shipScroll, catalogScroll, 0));
        crewTab.setOnClickListener(view -> showTab(aiScroll, crewScroll, shipScroll, catalogScroll, 1));
        shipTab.setOnClickListener(view -> showTab(aiScroll, crewScroll, shipScroll, catalogScroll, 2));
        catalogTab.setOnClickListener(view -> showTab(aiScroll, crewScroll, shipScroll, catalogScroll, 3));

        resultView = new TextView(this);
        resultView.setTextSize(14);
        resultView.setPadding(0, dp(8), 0, dp(8));
        root.addView(resultView);
        return root;
    }

    private Button addTabButton(LinearLayout parent, String title) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        parent.addView(button, new LinearLayout.LayoutParams(0, -2, 1f));
        return button;
    }

    private void showTab(View ai, View crew, View ship, View catalog, int selected) {
        ai.setVisibility(selected == 0 ? View.VISIBLE : View.GONE);
        crew.setVisibility(selected == 1 ? View.VISIBLE : View.GONE);
        ship.setVisibility(selected == 2 ? View.VISIBLE : View.GONE);
        catalog.setVisibility(selected == 3 ? View.VISIBLE : View.GONE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQUEST_EXPORT_BACKUP) {
            try (OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
                if (output == null) throw new IOException("Не удалось открыть файл для записи.");
                backupManager.writeBackup(output);
                if (resultView != null) resultView.setText("Резервная копия создана. Сохраните файл в безопасном месте.");
            } catch (IOException | JSONException error) {
                if (resultView != null) resultView.setText("Ошибка экспорта: " + error.getMessage());
            }
        } else if (requestCode == REQUEST_IMPORT_SCREENSHOT) {
            if (resultView != null) resultView.setText("Распознаю текст на устройстве…");
            try {
                InputImage image = InputImage.fromFilePath(this, uri);
                TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                recognizer.process(image)
                        .addOnSuccessListener(result -> {
                            String recognized = result.getText();
                            if (screenshotTextInput != null) screenshotTextInput.setText(recognized);
                            if (resultView != null) resultView.setText(recognized.trim().isEmpty()
                                    ? "Текст не найден. Попробуйте скриншот с более чётким текстом."
                                    : "Распознавание завершено. Проверьте результат и исправьте возможные ошибки OCR.");
                            recognizer.close();
                        })
                        .addOnFailureListener(error -> {
                            if (resultView != null) resultView.setText("Не удалось распознать изображение: " + error.getMessage());
                            recognizer.close();
                        });
            } catch (Exception error) {
                if (resultView != null) resultView.setText("Не удалось открыть изображение: " + error.getMessage());
            }
        } else if (requestCode == REQUEST_IMPORT_BACKUP) {
            new AlertDialog.Builder(this)
                    .setTitle("Восстановить резервную копию?")
                    .setMessage("Текущие данные приложения будут заменены данными из выбранного файла. Перед продолжением убедитесь, что у вас есть актуальная копия.")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Восстановить", (dialog, which) -> {
                        try (InputStream input = getContentResolver().openInputStream(uri)) {
                            if (input == null) throw new IOException("Не удалось открыть файл.");
                            backupManager.restoreBackup(input);
                            recreate();
                        } catch (IOException | JSONException error) {
                            new AlertDialog.Builder(this).setTitle("Ошибка импорта")
                                    .setMessage(error.getMessage()).setPositiveButton("OK", null).show();
                        }
                    }).show();
        }
    }

    private void onTrainingRecordSaved(JSONObject record) {
        executor.execute(() -> {
            try {
                boolean queued = githubTrainingSync.enqueue(record);
                if (queued && githubTrainingSync.hasToken()) {
                    String message = githubTrainingSync.syncPending();
                    runOnUiThread(() -> { if (resultView != null) resultView.setText("Показательный бой добавлен в очередь. " + message); });
                } else if (queued) {
                    runOnUiThread(() -> { if (resultView != null) resultView.setText("Показательный бой сохранён в локальную очередь. Добавьте GitHub-токен и запустите синхронизацию."); });
                }
            } catch (Exception error) {
                runOnUiThread(() -> { if (resultView != null) resultView.setText("Не удалось подготовить синхронизацию; локальная история боя сохранена. " + error.getMessage()); });
            }
        });
    }

    private void diagnose() {
        hideKeyboard();
        try {
            List<StrategyAnalyzer.Rule> rules = aiEditor.getRules();
            JSONArray storedHistory = historyController.getHistory();
            List<StrategyAnalyzer.BattleRecord> history = new ArrayList<>();
            for (int i = 0; i < storedHistory.length(); i++) {
                JSONObject item = storedHistory.optJSONObject(i);
                if (item != null) history.add(new StrategyAnalyzer.BattleRecord(
                        item.optString("rules"), item.optBoolean("won")));
            }
            String legacyKey = aiEditor.activeScenarioIdForHistory().equals("default") ? null
                    : StrategyAnalyzer.legacyNamedScenarioKey(aiEditor.activeProfileForHistory(),
                            aiEditor.activeScenarioIdForHistory());
            StrategyAnalyzer.AnalysisResult result = new StrategyAnalyzer(aiEditor.getCatalog())
                    .analyze(rules, history, aiEditor.currentScriptKey(), legacyKey);
            StringBuilder output = new StringBuilder("Проверка:\n")
                    .append("Команд: ").append(result.getCommandCount())
                    .append(" из каталога (").append(result.getConditionCount()).append(" условий, ")
                    .append(result.getActionCount()).append(" действий).\n")
                    .append("Коды C/A — индексы каталога, не игровые ID. Совместимость команд не доказана.\n");
            for (String finding : result.getFindings()) output.append("• ").append(finding).append('\n');
            output.append("\nДля этих же правил в истории: ").append(result.getWins())
                    .append(" побед, ").append(result.getLosses()).append(" поражений.");
            resultView.setText(output.toString());
        } catch (org.json.JSONException error) {
            resultView.setText("Не удалось прочитать локальную историю боёв: " + error.getMessage());
        }
    }

                                                                                                                                                                                    EditText addField(LinearLayout page, String label, String value) {
        return addField(page, label, value, false);
    }

    EditText addField(LinearLayout page, String label, String value, boolean numeric) {
        TextView caption = new TextView(this);
        caption.setText(label);
        caption.setTextSize(14);
        caption.setPadding(0, dp(12), 0, dp(3));
        page.addView(caption);
        EditText field = new EditText(this);
        field.setText(value);
        field.setSingleLine(!label.startsWith("Команды ИИ")
                && !label.startsWith("Кандидаты"));
        if (numeric) {
            field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        } else if (label.startsWith("Команды ИИ")
                || label.startsWith("Кандидаты")) {
            field.setMinLines(2);
            field.setGravity(android.view.Gravity.TOP);
        }
        page.addView(field);
        return field;
    }

    Button addButton(LinearLayout page, String title) {
        Button button = new Button(this);
        button.setText(title);
        page.addView(button);
        return button;
    }

    void addHeading(LinearLayout page, String text) {
        TextView heading = new TextView(this);
        heading.setText(text);
        heading.setTextSize(18);
        heading.setTypeface(null, Typeface.BOLD);
        heading.setPadding(0, dp(18), 0, dp(6));
        page.addView(heading);
    }

    private void addText(LinearLayout page, String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setPadding(0, dp(8), 0, dp(8));
        page.addView(view);
    }

    int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    void hideKeyboard() {
        View focused = getCurrentFocus();
        if (focused != null) {
            ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(focused.getWindowToken(), 0);
            focused.clearFocus();
        }
    }
}
