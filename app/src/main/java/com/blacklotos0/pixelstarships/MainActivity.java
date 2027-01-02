package com.blacklotos0.pixelstarships;

import com.blacklotos0.pixelstarships.core.CrewCatalog;
import com.blacklotos0.pixelstarships.data.crew.CrewCatalogRepository;
import com.blacklotos0.pixelstarships.ui.crew.CrewCatalogController;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import java.io.InputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.IOException;
import org.json.JSONException;
import android.graphics.Typeface;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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

import com.blacklotos0.pixelstarships.core.StrategyAnalyzer;
import com.blacklotos0.pixelstarships.core.AiRuleCatalog;
import com.blacklotos0.pixelstarships.data.ai.AiScriptAnalysisService;
import com.blacklotos0.pixelstarships.ocr.ScreenshotOcrController;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;
import com.googlecode.tesseract.android.TessBaseAPI;

public final class MainActivity extends Activity {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private AppPreferencesStore preferences;
    private GitHubTrainingSync githubTrainingSync;

    private AiEditorController aiEditor;
    private RoomCatalogController roomCatalogController;
    private ShipBuilderController shipBuilderController;
    private PixyShipCatalogRepository pixyShipCatalogRepository;
    private SimulatorController simulatorController;
    private CrewCatalogController officialCrewCatalogController;
    private CrewCatalog officialCrewCatalog;
    private ScreenshotOcrController screenshotOcrController;
    private EditText screenshotJsonInput;
    private TextView extractionSummaryView;
    private BattleHistoryController historyController;
    private TextView resultView;
    private static final int REQUEST_EXPORT_BACKUP = 7101;
    private static final int REQUEST_IMPORT_BACKUP = 7102;
    private static final int REQUEST_IMPORT_SCREENSHOT = 7103;
    private EditText screenshotTextInput;
    private PreferencesBackupManager backupManager;
    private final java.util.Map<String, Integer> fieldIdOccurrences = new java.util.HashMap<>();
    private final java.util.Set<Integer> allocatedFieldIds = new java.util.HashSet<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CompanionApplication app = (CompanionApplication) getApplication();
        try {
            new PreferencesBackupManager(this).recoverInterruptedRestore();
        } catch (Exception failure) {
            showSafeMode("Не удалось откатить прерванное восстановление. Данные могут быть неполными.", this::recreate);
            return;
        }
        if (app.crashLog().needsSafeMode()) {
            showSafeMode("Приложение несколько раз подряд упало при запуске.", this::openMainScreen);
            return;
        }
        openMainScreen();
    }

    private void openMainScreen() {
        View screen = createScreen();
        setContentView(screen);
        screen.postDelayed(((CompanionApplication) getApplication())::markStartupComplete, 5000);
    }

    private void showSafeMode(String reason, Runnable retryAction) {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(16), dp(16), dp(16));
        addText(page, "Безопасный режим. " + reason);
        Button retry = addButton(page, "Попробовать обычный запуск");
        retry.setOnClickListener(view -> retryAction.run());
        TextView report = new TextView(this);
        report.setTextIsSelectable(true);
        report.setText(((CompanionApplication) getApplication()).crashLog().latestReport());
        page.addView(report);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(page);
        setContentView(scroll);
    }

    @Override
    protected void onRestoreInstanceState(Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        if (simulatorController != null) simulatorController.restoreRosterSelectionFromInput();
    }

    @Override
    protected void onDestroy() {
        if (officialCrewCatalogController != null) officialCrewCatalogController.close();
        if (screenshotOcrController != null) screenshotOcrController.close();
        if (simulatorController != null) simulatorController.close();
        executor.shutdown();
        super.onDestroy();
    }

    private View createScreen() {
        fieldIdOccurrences.clear();
        allocatedFieldIds.clear();
        allocatedFieldIds.add(0x00f00001);
        allocatedFieldIds.add(0x00f00002);
        allocatedFieldIds.add(0x00f00003);
        allocatedFieldIds.add(0x00f00004);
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
        aiPage.setId(0x00f00001);
        aiPage.setOrientation(LinearLayout.VERTICAL);
        aiPage.setPadding(0, dp(8), 0, dp(8));
        aiScroll.addView(aiPage);

        ScrollView crewScroll = new ScrollView(this);
        LinearLayout crewPage = new LinearLayout(this);
        crewPage.setId(0x00f00002);
        crewPage.setOrientation(LinearLayout.VERTICAL);
        crewPage.setPadding(0, dp(8), 0, dp(8));
        crewScroll.addView(crewPage);

        ScrollView shipScroll = new ScrollView(this);
        LinearLayout shipPage = new LinearLayout(this);
        shipPage.setId(0x00f00003);
        shipPage.setOrientation(LinearLayout.VERTICAL);
        shipPage.setPadding(0, dp(8), 0, dp(8));
        shipScroll.addView(shipPage);

        ScrollView catalogScroll = new ScrollView(this);
        LinearLayout catalogPage = new LinearLayout(this);
        catalogPage.setId(0x00f00004);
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
        TextView aiReportView = new TextView(this);
        aiEditor = new AiEditorController(this, preferences, message -> {
            if (resultView != null) resultView.setText(message);
            aiReportView.setText("");
            aiReportView.setVisibility(View.GONE);
        });
        roomCatalogController = new RoomCatalogController(this, executor, preferences);
        pixyShipCatalogRepository = new PixyShipCatalogRepository(this, executor);
        shipBuilderController = new ShipBuilderController(this, this, roomCatalogController,
                pixyShipCatalogRepository, preferences, () -> {
                    aiEditor.onProfileChanged();
                    aiReportView.setText("");
                    aiReportView.setVisibility(View.GONE);
                    if (resultView != null) resultView.setText("Профиль изменён. Проверьте сценарий заново.");
                    if (simulatorController != null) simulatorController.onProfileChanged();
                    if (historyController != null) historyController.onProfileChanged();
                });
        historyController = new BattleHistoryController(this, this, preferences,
                () -> aiEditor.currentScriptKey(),
                () -> simulatorController.getSavedRoster(), message -> {
                    if (resultView != null) resultView.setText(message);
                }, this::onTrainingRecordSaved);
        simulatorController = new SimulatorController(this, preferences, historyController, message -> {
            if (resultView != null) resultView.setText(message);
        }, () -> aiEditor.currentScriptKey(), () -> shipBuilderController.currentSnapshot(), () -> aiEditor.currentScriptSnapshot(), () -> aiEditor.availableResearchSnapshot(),
                () -> historyController.getLearningModelSafe(), () -> shipBuilderController.availableShipSnapshots());

        aiPage.addView(aiEditor.createView());
        historyController.addScenarioComparison(aiPage, aiEditor::scenarioDescriptors);
        Button diagnoseButton = addButton(aiPage, "Проверить сценарий ИИ");
        aiReportView.setTextIsSelectable(true);
        aiReportView.setPadding(0, dp(8), 0, dp(8));
        aiReportView.setVisibility(View.GONE);
        aiPage.addView(aiReportView, new LinearLayout.LayoutParams(-1, -2));
        diagnoseButton.setOnClickListener(view -> {
            diagnose(aiReportView);
            aiReportView.setVisibility(View.VISIBLE);
            aiScroll.post(() -> aiScroll.smoothScrollTo(0, Math.max(0, aiReportView.getTop() - dp(8))));
        });

        simulatorController.addCandidateField(crewPage);
        historyController.addCrewField(crewPage);
        simulatorController.addComparisonFields(crewPage);
        simulatorController.addCompareButton(crewPage);
        simulatorController.addBattleControls(crewPage);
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
        addButton(crewPage, "Открыть официальный каталог экипажа").setOnClickListener(view -> openOfficialCrewCatalog());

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
        addText(catalogPage, "Выберите скриншот из галереи. Распознаётся русский текст прямо на устройстве. При первом запуске скачивается русская модель OCR (~3,9 МБ); изображения не отправляются.");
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
        extractionSummaryView = new TextView(this);
        extractionSummaryView.setText("OCR работает локально; после распознавания можно сопоставить текст с каталогом.");
        catalogPage.addView(extractionSummaryView);
        screenshotJsonInput = new EditText(this);
        screenshotJsonInput.setHint("Проверяемые JSON-подсказки (не применяются автоматически)");
        screenshotJsonInput.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        screenshotJsonInput.setMinLines(4);
        screenshotJsonInput.setMaxLines(12);
        catalogPage.addView(screenshotJsonInput, new LinearLayout.LayoutParams(-1, -2));
        addButton(catalogPage, "Сопоставить OCR с каталогом и подготовить JSON").setOnClickListener(view -> ensureScreenshotOcrController().convertToJson());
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
        resultView.setMaxLines(8);
        resultView.setVerticalScrollBarEnabled(true);
        resultView.setMovementMethod(android.text.method.ScrollingMovementMethod.getInstance());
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

    private ScreenshotOcrController ensureScreenshotOcrController() {
        if (screenshotOcrController == null) {
            screenshotOcrController = new ScreenshotOcrController(this, screenshotTextInput, screenshotJsonInput,
                    extractionSummaryView, resultView, aiEditor.conditionEntriesSnapshot(),
                    aiEditor.actionEntriesSnapshot(), () -> officialCrewCatalog);
        }
        return screenshotOcrController;
    }

    private void recognizeRussianScreenshot(Uri uri) {
        ensureScreenshotOcrController().recognize(uri);
    }

    private File ensureRussianOcrModel() throws Exception {
        File root = new File(getFilesDir(), "tesseract");
        File data = new File(root, "tessdata");
        if (!data.exists() && !data.mkdirs()) throw new IOException("Не удалось создать каталог русской модели OCR.");
        File model = new File(data, "rus.traineddata");
        final String expectedSha256 = "e16e5e036cce1d9ec2b00063cf8b54472625b9e14d893a169e2b0dedeb4df225";
        if (model.isFile() && expectedSha256.equals(sha256(model))) return root;
        File temporary = new File(data, "rus.traineddata.download");
        HttpURLConnection connection = (HttpURLConnection) new URL(
                "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/4.1.0/rus.traineddata").openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        connection.setInstanceFollowRedirects(true);
        try {
            connection.connect();
            int length = connection.getContentLength();
            if (length != 3861738) throw new IOException("Неожиданный размер русской модели OCR.");
            try (InputStream input = connection.getInputStream(); FileOutputStream output = new FileOutputStream(temporary)) {
                byte[] buffer = new byte[16384];
                int read;
                long total = 0;
                while ((read = input.read(buffer)) != -1) {
                    total += read;
                    if (total > 5000000) throw new IOException("Размер модели OCR превышает допустимый предел.");
                    output.write(buffer, 0, read);
                }
                output.getFD().sync();
                if (total != 3861738) throw new IOException("Русская модель OCR скачана не полностью.");
            }
        } finally { connection.disconnect(); }
        if (!expectedSha256.equals(sha256(temporary))) {
            temporary.delete();
            throw new IOException("Контрольная сумма русской модели OCR не совпала.");
        }
        if (model.exists() && !model.delete()) throw new IOException("Не удалось заменить повреждённую модель OCR.");
        if (!temporary.renameTo(model)) throw new IOException("Не удалось сохранить русскую модель OCR.");
        return root;
    }

    private static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new java.io.FileInputStream(file)) {
            byte[] buffer = new byte[16384];
            int read;
            while ((read = input.read(buffer)) != -1) digest.update(buffer, 0, read);
        }
        StringBuilder hex = new StringBuilder();
        for (byte value : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", value & 0xff));
        return hex.toString();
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
            recognizeRussianScreenshot(uri);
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

    private void openOfficialCrewCatalog() {
        if (officialCrewCatalogController != null) {
            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle("Официальный каталог экипажа")
                    .setView(officialCrewCatalogController.createView())
                    .setPositiveButton("Закрыть", null)
                    .create();
            dialog.show();
            return;
        }
        if (resultView != null) resultView.setText("Загружаю локальный каталог экипажа…");
        executor.execute(() -> {
            try {
                CrewCatalog catalog = new CrewCatalogRepository(this).loadLocalOrBundled();
                runOnUiThread(() -> {
                    officialCrewCatalog = catalog;
                    if (isFinishing() || isDestroyed()) return;
                    officialCrewCatalogController = new CrewCatalogController(this, catalog);
                    AlertDialog dialog = new AlertDialog.Builder(this)
                            .setTitle("Официальный каталог экипажа")
                            .setView(officialCrewCatalogController.createView())
                            .setPositiveButton("Закрыть", null)
                            .create();
                    dialog.show();
                });
            } catch (Exception failure) {
                runOnUiThread(() -> {
                    if (resultView != null) resultView.setText("Не удалось открыть каталог экипажа: " + failure.getMessage());
                });
            }
        });
    }

    private void diagnose(TextView reportView) {
        hideKeyboard();
        try {
            String catalogError = aiEditor.getCatalogLoadError();
            if (catalogError != null) throw new IllegalStateException(catalogError);
            AiRuleCatalog catalog = aiEditor.getCatalog();
            JSONArray script = aiEditor.currentScriptSnapshot();
            if (script.length() == 0) {
                reportView.setText("Сценарий пуст. Добавьте команды из встроенного каталога.");
                resultView.setText("Нет команд для анализа.");
                return;
            }
            JSONArray storedHistory = historyController.getHistory();
            AiScriptAnalysisService.AnalysisReport report = new AiScriptAnalysisService().analyze(
                    catalog, script, storedHistory,
                    aiEditor.activeProfileForHistory(), Collections.emptyList(), aiEditor.currentScriptKey());
            int errors = 0;
            int warnings = 0;
            int information = 0;
            for (StrategyAnalyzer.Diagnostic diagnostic : report.getDiagnostics()) {
                if (diagnostic.getSeverity() == StrategyAnalyzer.Severity.ERROR) errors++;
                else if (diagnostic.getSeverity() == StrategyAnalyzer.Severity.WARNING) warnings++;
                else information++;
            }
            com.blacklotos0.pixelstarships.core.BattleHistoryStats.Summary stats = report.getHistoryStats();
            StringBuilder output = new StringBuilder("Проверка сценария ИИ\n")
                    .append("Команд: ").append(script.length())
                    .append(" • Условий: ").append(report.getConditionCount())
                    .append(" • Действий: ").append(report.getActionCount()).append('\n')
                    .append("Ошибок: ").append(errors).append(" • Предупреждений: ").append(warnings)
                    .append(" • Справочных замечаний: ").append(information).append('\n')
                    .append("Поведение и совместимость команд не симулируются; непроверенная семантика отмечена отдельно.\n");
            for (String finding : report.getFindings()) output.append("• ").append(finding).append('\n');
            output.append("\nИстория текущего профиля/сценария: ").append(stats.getWins())
                    .append(" побед, ").append(stats.getLosses()).append(" поражений.");
            reportView.setText(output.toString());
            resultView.setText("Проверка завершена. Ошибок: " + errors + " • Предупреждений: " + warnings);
        } catch (Exception error) {
            reportView.setText("Не удалось выполнить структурный анализ сценария: " + error.getMessage());
            resultView.setText("Не удалось проверить сценарий. Подробности в отчёте.");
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
        field.setId(stableFieldId(page, label));
        field.setSaveEnabled(true);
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

    private int stableFieldId(LinearLayout page, String label) {
        String scope = page.getId() + ":" + label;
        int occurrence = fieldIdOccurrences.getOrDefault(scope, 0);
        fieldIdOccurrences.put(scope, occurrence + 1);
        String key = scope + ":" + occurrence;
        int hash = 0x811c9dc5;
        for (int i = 0; i < key.length(); i++) {
            hash ^= key.charAt(i);
            hash *= 0x01000193;
        }
        int id = hash & 0x00ffffff;
        if (id == 0) id = 1;
        while (!allocatedFieldIds.add(id)) id = id == 0x00ffffff ? 1 : id + 1;
        return id;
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
