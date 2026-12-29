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
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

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

    private AiEditorController aiEditor;
    private RoomCatalogController roomCatalogController;
    private ShipBuilderController shipBuilderController;
    private PixyShipCatalogRepository pixyShipCatalogRepository;
    private SimulatorController simulatorController;
    private BattleHistoryController historyController;
    private TextView resultView;
    private static final int REQUEST_EXPORT_BACKUP = 7101;
    private static final int REQUEST_IMPORT_BACKUP = 7102;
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
        ScrollView scrollView = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(18);
        page.setPadding(padding, padding, padding, padding);
        scrollView.addView(page);

        TextView title = new TextView(this);
        title.setText("Pixel Starships — помощник");
        title.setTextSize(24);
        title.setTypeface(null, Typeface.BOLD);
        page.addView(title);
        addText(page, "Каталоги команд доступны офлайн. Выбирайте только пункты списка; коды C/A — индексы локального каталога, не игровые ID. Симулятор приближённый и не является точной копией игры.");

        Button exportBackup = addButton(page, "Экспорт резервной копии");
        exportBackup.setOnClickListener(view -> {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, "pixel-starships-companion-backup.json");
            startActivityForResult(intent, REQUEST_EXPORT_BACKUP);
        });
        Button importBackup = addButton(page, "Импорт резервной копии");
        importBackup.setOnClickListener(view -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            startActivityForResult(intent, REQUEST_IMPORT_BACKUP);
        });

        preferences = new AppPreferencesStore(this);
        backupManager = new PreferencesBackupManager(this);
        aiEditor = new AiEditorController(this, preferences, message -> {
            if (resultView != null) resultView.setText(message);
        });
        page.addView(aiEditor.createView());
        roomCatalogController = new RoomCatalogController(this, executor, preferences);
        pixyShipCatalogRepository = new PixyShipCatalogRepository(this, executor);
        shipBuilderController = new ShipBuilderController(this, this, roomCatalogController, pixyShipCatalogRepository, preferences, () -> {
            aiEditor.onProfileChanged();
            if (simulatorController != null) simulatorController.onProfileChanged();
        });
        historyController = new BattleHistoryController(this, this, preferences, () -> aiEditor.currentScriptKey(),
                () -> simulatorController.getCandidates(), message -> {
                    if (resultView != null) resultView.setText(message);
                });
        simulatorController = new SimulatorController(this, preferences, historyController, message -> {
            if (resultView != null) resultView.setText(message);
        });
        simulatorController.addCandidateField(page);
        historyController.addCrewField(page);
        simulatorController.addComparisonFields(page);

        Button diagnoseButton = addButton(page, "Проверить правила ИИ");
        diagnoseButton.setOnClickListener(view -> diagnose());
        simulatorController.addCompareButton(page);

        Button roomCatalogButton = addButton(page, "Открыть каталог всех отсеков");
        roomCatalogButton.setOnClickListener(view -> roomCatalogController.openRoomCatalog());
        Button shipBuilderButton = addButton(page, "Мои корабли — макет и сохранения");
        shipBuilderButton.setOnClickListener(view -> shipBuilderController.openShipBuilder());

        historyController.addTrainingControls(page);


        resultView = new TextView(this);
        resultView.setTextSize(16);
        resultView.setPadding(0, dp(18), 0, dp(20));
        page.addView(resultView);
        return scrollView;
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
        } else if (requestCode == REQUEST_IMPORT_BACKUP) {
            new AlertDialog.Builder(this)
                    .setTitle("Восстановить резервную копию?")
                    .setMessage("Текущие данные приложения будут заменены данными из выбранного файла. Перед продолжением убедитесь, что у вас есть актуальная копия.")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Восстановить", (dialog, which) -> {
                        try (InputStream input = getContentResolver().openInputStream(uri)) {
                            if (input == null) throw new IOException("Не удалось открыть файл.");
                            backupManager.restoreBackup(input);
                            new AlertDialog.Builder(this)
                                    .setMessage("Данные восстановлены. Перезапустите приложение, чтобы все экраны перечитали настройки.")
                                    .setPositiveButton("Понятно", null).show();
                        } catch (IOException | JSONException error) {
                            new AlertDialog.Builder(this).setTitle("Ошибка импорта")
                                    .setMessage(error.getMessage()).setPositiveButton("OK", null).show();
                        }
                    }).show();
        }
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
            StrategyAnalyzer.AnalysisResult result = new StrategyAnalyzer(aiEditor.getCatalog()).analyze(rules, history);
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
