package com.blacklotos0.pixelstarships.ui.crew;

import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import com.blacklotos0.pixelstarships.core.CrewCatalog;
import com.blacklotos0.pixelstarships.core.CrewCollection;
import com.blacklotos0.pixelstarships.core.CrewDesign;
import com.blacklotos0.pixelstarships.core.CrewStat;
import com.blacklotos0.pixelstarships.core.CrewStatAnalyzer;
import com.blacklotos0.pixelstarships.data.crew.CrewCatalogRepository;
import com.blacklotos0.pixelstarships.data.crew.CrewCatalogSyncService;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Owns the official crew catalog screen and its filtering/selection state. */
public final class CrewCatalogController implements AutoCloseable {
    private final Context context;
    private CrewCatalog catalog;
    private final CrewStatAnalyzer analyzer = new CrewStatAnalyzer();
    private CrewPortraitLoader portraitLoader;
    private final CrewCatalogRepository repository;
    private final CrewCatalogSyncService syncService;
    private final List<CrewDesign> filtered = new ArrayList<>();
    private final List<CrewDesign> selectedForComparison = new ArrayList<>(2);

    private EditText searchInput;
    private Spinner raritySpinner;
    private Spinner collectionSpinner;
    private Spinner statSpinner;
    private TextView sourceView;
    private TextView syncStatus;
    private Button updateButton;
    private TextView countView;
    private TextView detailView;
    private TextView comparisonView;
    private TextView portraitStatus;
    private LinearLayout portraitParts;
    private Button compareButton,addToRoster,individualAi;
    private final java.util.function.Consumer<CrewDesign> rosterSelection,aiSelection;
    private CrewListAdapter adapter;
    private CrewDesign currentSelection;
    private volatile boolean closed;
    private final android.os.Handler filterHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable pendingFilter=() -> { if(!closed) refreshList(); };

    private final List<String> rarityValues = new ArrayList<>();
    private final List<CollectionOption> collectionOptions = new ArrayList<>();

    public CrewCatalogController(Context context, CrewCatalog catalog) {this(context,catalog,null,null);}
    public CrewCatalogController(Context context, CrewCatalog catalog,java.util.function.Consumer<CrewDesign> rosterSelection) {this(context,catalog,rosterSelection,null);}
    public CrewCatalogController(Context context, CrewCatalog catalog,java.util.function.Consumer<CrewDesign> rosterSelection,java.util.function.Consumer<CrewDesign> aiSelection) {
        if (context == null || catalog == null) throw new IllegalArgumentException("Context and crew catalog are required");
        this.context = context;
        this.catalog = catalog;
        this.rosterSelection = rosterSelection;this.aiSelection=aiSelection;
        this.repository = new CrewCatalogRepository(context);
        this.portraitLoader = new CrewPortraitLoader(context, catalog);
        this.syncService = new CrewCatalogSyncService(context, repository);
        buildFilterValues();
    }

    public View createView() {
        android.widget.ScrollView scroll=new android.widget.ScrollView(context);
        LinearLayout root = new LinearLayout(context);
        scroll.addView(root);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, dp(10), 0, dp(12));

        sourceView = text(catalogSummary());
        root.addView(sourceView);
        searchInput = new EditText(context);
        searchInput.setSingleLine(true);
        searchInput.setHint("Поиск по имени или описанию");
        searchInput.setContentDescription("Поиск экипажа");
        root.addView(searchInput, matchWrap());

        Button filterButton=new Button(context);filterButton.setText("Фильтры и обновление");
        root.addView(filterButton,matchWrap());
        LinearLayout filters=new LinearLayout(context);filters.setOrientation(LinearLayout.VERTICAL);
        filters.setVisibility(View.GONE);root.addView(filters);
        filterButton.setOnClickListener(v->filters.setVisibility(filters.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));
        syncStatus = text("Автопроверка обновлений запускается в фоне.");
        filters.addView(syncStatus);
        filters.addView(text("Снимок API: " + catalog.getMetadata().get("retrievedAt")));
        updateButton = new Button(context);
        updateButton.setText("Проверить обновления каталога");
        updateButton.setOnClickListener(view -> checkForUpdates(false));
        filters.addView(updateButton, matchWrap());
        Button reference=new Button(context);reference.setText("Pixel Prestige — открыть список на сайте");
        reference.setOnClickListener(v->{try{context.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse("https://pixel-prestige.com/crew-list.php")));}catch(Exception unavailable){syncStatus.setText("Не удалось открыть браузер. Офлайн-каталог остаётся доступен.");}});
        filters.addView(reference,matchWrap());
        raritySpinner = spinner(rarityLabels());
        collectionSpinner = spinner(collectionLabels());
        statSpinner = spinner(statLabels());
        statSpinner.setSelection(1);
        filters.addView(label("Редкость")); filters.addView(raritySpinner,matchWrap());
        filters.addView(label("Коллекция")); filters.addView(collectionSpinner,matchWrap());
        filters.addView(label("Сортировка по характеристике")); filters.addView(statSpinner,matchWrap());

        countView = text("");
        countView.setTypeface(null, Typeface.BOLD);
        root.addView(countView);

        ListView listView = new ListView(context);
        listView.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        listView.setDividerHeight(dp(1));
        listView.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(250)));
        listView.setOnTouchListener((v,event)->{
            int action=event.getActionMasked();
            if(action==android.view.MotionEvent.ACTION_DOWN||action==android.view.MotionEvent.ACTION_MOVE)v.getParent().requestDisallowInterceptTouchEvent(true);
            else if(action==android.view.MotionEvent.ACTION_UP||action==android.view.MotionEvent.ACTION_CANCEL)v.getParent().requestDisallowInterceptTouchEvent(false);
            return false;
        });
        adapter = new CrewListAdapter();
        listView.setAdapter(adapter);
        root.addView(listView);
        listView.setOnItemClickListener((parent, view, position, id) -> selectCurrent(filtered.get(position)));

        addToRoster=new Button(context);addToRoster.setText("Добавить выбранного в мой экипаж");addToRoster.setEnabled(false);
        if(rosterSelection!=null){root.addView(addToRoster,matchWrap());addToRoster.setOnClickListener(v->{if(currentSelection!=null)rosterSelection.accept(currentSelection);});}
        individualAi=new Button(context);individualAi.setText("Индивидуальный ИИ персонажа");individualAi.setEnabled(false);
        if(aiSelection!=null){root.addView(individualAi,matchWrap());individualAi.setOnClickListener(v->{if(currentSelection!=null)aiSelection.accept(currentSelection);});}
        compareButton = new Button(context);
        compareButton.setText("Добавить выбранного в сравнение");
        compareButton.setOnClickListener(view -> toggleComparisonSelection());
        root.addView(compareButton, matchWrap());

        Button clearComparison = new Button(context);
        clearComparison.setText("Очистить выбранную пару");
        clearComparison.setOnClickListener(view -> {
            selectedForComparison.clear();
            renderComparison();
            updateCompareButton();
        });
        root.addView(clearComparison, matchWrap());

        comparisonView = text("Выберите до двух персонажей для сравнения официальных характеристик.");
        root.addView(comparisonView);

        TextView detailHeading = label("Карточка персонажа");
        detailHeading.setTypeface(null, Typeface.BOLD);
        root.addView(detailHeading);
        portraitStatus = text("Изображения загружаются по запросу и сохраняются локально.");
        root.addView(portraitStatus);
        portraitParts = new LinearLayout(context);
        portraitParts.setOrientation(LinearLayout.HORIZONTAL);
        portraitParts.setGravity(android.view.Gravity.CENTER_VERTICAL);
        root.addView(portraitParts);
        detailView = text("Выберите персонажа в списке.");
        root.addView(detailView);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterHandler.removeCallbacks(pendingFilter); filterHandler.postDelayed(pendingFilter, 150);
            }
            @Override public void afterTextChanged(Editable s) { }
        });
        raritySpinner.setOnItemSelectedListener(filterListener());
        collectionSpinner.setOnItemSelectedListener(filterListener());
        statSpinner.setOnItemSelectedListener(filterListener());

        refreshList();
        updateCompareButton();
        checkForUpdates(true);
        return scroll;
    }

    private String catalogSummary() {
        return "Официальный офлайн-каталог: "+catalog.getCharacterCount()+" персонажей, "+catalog.getCollectionCount()+" коллекций. Не все доступны для найма.";
    }

    private void checkForUpdates(boolean automatic) {
        if (closed || updateButton == null) return;
        updateButton.setEnabled(false);
        syncStatus.setText("Проверяю версии официального API…");
        CrewCatalog current = catalog;
        CrewCatalogSyncService.Callback callback = new CrewCatalogSyncService.Callback() {
            @Override public void onComplete(CrewCatalogSyncService.SyncResult result) {
                if (closed) return;
                if (result.isUpdated()) replaceCatalog(result.getCatalog());
                syncStatus.setText(result.getMessage());
                updateButton.setEnabled(true);
            }
            @Override public void onError(String message) {
                if (closed) return;
                syncStatus.setText(message);
                updateButton.setEnabled(true);
            }
        };
        if (automatic) syncService.syncIfStale(current, callback);
        else syncService.checkNow(current, callback);
    }

    private void replaceCatalog(CrewCatalog updated) {
        if (updated == null || closed) return;
        List<String> previousIds = getSelectedCrewIds();
        String previousSelection = currentSelection == null ? null : currentSelection.getId();
        String oldRarity = raritySpinner != null && raritySpinner.getSelectedItemPosition() >= 0
                && raritySpinner.getSelectedItemPosition() < rarityValues.size()
                ? rarityValues.get(raritySpinner.getSelectedItemPosition()) : "";
        String oldCollection = collectionSpinner != null && collectionSpinner.getSelectedItemPosition() >= 0
                && collectionSpinner.getSelectedItemPosition() < collectionOptions.size()
                ? collectionOptions.get(collectionSpinner.getSelectedItemPosition()).id : "";
        if (portraitLoader != null) portraitLoader.close();
        catalog = updated;
        portraitLoader = new CrewPortraitLoader(context, updated);
        selectedForComparison.clear();
        currentSelection = null;
        buildFilterValues();
        if (raritySpinner != null) setSpinnerItems(raritySpinner, rarityLabels());
        if (collectionSpinner != null) setSpinnerItems(collectionSpinner, collectionLabels());
        if (raritySpinner != null) raritySpinner.setSelection(Math.max(0,rarityValues.indexOf(oldRarity)));
        if (collectionSpinner != null) for(int i=0;i<collectionOptions.size();i++)
            if(oldCollection.equals(collectionOptions.get(i).id)){collectionSpinner.setSelection(i);break;}
        for (String id:previousIds) {
            CrewDesign design = catalog.getCharacter(id);
            if (design != null) selectedForComparison.add(design);
        }
        if (sourceView != null) sourceView.setText(catalogSummary());
        if (detailView != null) detailView.setText("Выберите персонажа в списке.");
        if (portraitParts != null) portraitParts.removeAllViews();
        if (portraitStatus != null) portraitStatus.setText("Каталог обновлён. Изображения загружаются по запросу.");
        if(previousSelection!=null) {
            CrewDesign restored=catalog.getCharacter(previousSelection);
            if(restored!=null)selectCurrent(restored);
        }
        refreshList();
        renderComparison();
        updateCompareButton();
    }

    private void buildFilterValues() {
        rarityValues.clear();
        collectionOptions.clear();
        Set<String> rarities = new LinkedHashSet<>();
        for (CrewDesign character : catalog.getCharacters()) if (!character.getRarity().isEmpty()) rarities.add(character.getRarity());
        rarityValues.add("");
        List<String> sortedRarities = new ArrayList<>(rarities);
        Collections.sort(sortedRarities, String.CASE_INSENSITIVE_ORDER);
        rarityValues.addAll(sortedRarities);

        collectionOptions.add(new CollectionOption("", "Все коллекции"));
        collectionOptions.add(new CollectionOption("0", "Без коллекции"));
        List<CrewCollection> collections = new ArrayList<>(catalog.getCollections());
        collections.sort(Comparator.comparing(CrewCollection::getDisplayName, String.CASE_INSENSITIVE_ORDER));
        for (CrewCollection collection : collections) {
            collectionOptions.add(new CollectionOption(collection.getId(), collection.getDisplayName()));
        }
    }

    private AdapterView.OnItemSelectedListener filterListener() {
        return new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) { refreshList(); }
            @Override public void onNothingSelected(AdapterView<?> parent) { refreshList(); }
        };
    }

    private void refreshList() {
        if (adapter == null || closed) return;
        String query = searchInput == null ? "" : searchInput.getText().toString().trim().toLowerCase(Locale.ROOT);
        String rarity = raritySpinner == null || raritySpinner.getSelectedItemPosition() < 0 || raritySpinner.getSelectedItemPosition() >= rarityValues.size()
                ? "" : rarityValues.get(raritySpinner.getSelectedItemPosition());
        String collectionId = collectionSpinner == null || collectionSpinner.getSelectedItemPosition() < 0 || collectionSpinner.getSelectedItemPosition() >= collectionOptions.size()
                ? "" : collectionOptions.get(collectionSpinner.getSelectedItemPosition()).id;
        CrewStat stat = selectedStat();

        List<CrewDesign> matches = new ArrayList<>();
        for (CrewDesign character : catalog.getCharacters()) {
            if (!rarity.isEmpty() && !rarity.equals(character.getRarity())) continue;
            if (!collectionId.isEmpty() && !collectionId.equals(character.getCollectionId())) continue;
            if (!query.isEmpty() && !matchesQuery(character, query)) continue;
            matches.add(character);
        }
        filtered.clear();
        filtered.addAll(analyzer.rankByFinalStat(matches, stat));
        adapter.notifyDataSetChanged();
        countView.setText("Найдено: " + filtered.size() + " / " + catalog.getCharacterCount());
        if (comparisonView != null) renderComparison();
    }

    private boolean matchesQuery(CrewDesign character, String query) {
        if (contains(character.getNameEn(), query)
                || contains(character.getNameRu(), query) || contains(character.getDescriptionEn(), query)
                || contains(character.getDescriptionRu(), query)) return true;
        CrewCollection collection = catalog.getCollection(character.getCollectionId());
        return collection != null && (contains(collection.getNameEn(), query) || contains(collection.getNameRu(), query));
    }

    private static boolean contains(String value, String query) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(query);
    }

    private CrewStat selectedStat() {
        int position = statSpinner == null ? 1 : Math.max(0, statSpinner.getSelectedItemPosition());
        return CrewStat.values()[Math.min(position, CrewStat.values().length - 1)];
    }

    private void selectCurrent(CrewDesign design) {
        currentSelection = design;
        detailView.setText(renderDetails(design));
        loadPortrait(design);
        updateCompareButton();
    }

    private void toggleComparisonSelection() {
        if (currentSelection == null) {
            comparisonView.setText("Сначала выберите персонажа в списке.");
            return;
        }
        int existing = indexOfSelected(currentSelection.getId());
        if (existing >= 0) {
            selectedForComparison.remove(existing);
        } else if (selectedForComparison.size() < 2) {
            selectedForComparison.add(currentSelection);
        } else {
            comparisonView.setText("В паре уже два персонажа. Удалите одного или очистите пару.");
            return;
        }
        renderComparison();
        updateCompareButton();
    }

    private int indexOfSelected(String id) {
        for (int i = 0; i < selectedForComparison.size(); i++) {
            if (selectedForComparison.get(i).getId().equals(id)) return i;
        }
        return -1;
    }

    private void renderComparison() {
        if (selectedForComparison.isEmpty()) {
            comparisonView.setText("Выберите до двух персонажей для сравнения официальных характеристик.");
        } else if (selectedForComparison.size() == 1) {
            comparisonView.setText("Выбран: " + selectedForComparison.get(0).getDisplayName()
                    + ". Добавьте второго персонажа.");
        } else {
            CrewStat stat = selectedStat();
            CrewStatAnalyzer.PairComparison result = analyzer.comparePair(
                    selectedForComparison.get(0), selectedForComparison.get(1), stat);
            comparisonView.setText("Сумма финальной характеристики «" + stat.getDisplayName() + "»: "
                    + format(result.getFirstValue()) + " + " + format(result.getSecondValue())
                    + " = " + format(result.getSum()) + ".\nЭто только арифметическая сумма официальных значений API; "
                    + "она не является формулой скорости отсека или прогнозом боя.");
        }
    }

    private void updateCompareButton() {
        if(addToRoster!=null)addToRoster.setEnabled(currentSelection!=null);
        if(individualAi!=null)individualAi.setEnabled(currentSelection!=null);
        if (compareButton == null) return;
        if (currentSelection == null) compareButton.setText("Добавить выбранного в сравнение");
        else if (indexOfSelected(currentSelection.getId()) >= 0) compareButton.setText("Убрать из сравнения: " + currentSelection.getDisplayName());
        else compareButton.setText("Добавить в сравнение: " + currentSelection.getDisplayName());
    }

    private String renderDetails(CrewDesign design) {
        StringBuilder text = new StringBuilder();
        text.append(design.getDisplayName()).append("\n");
        text.append("Редкость: ").append(emptyAsDash(design.getRarity()))
                .append(" · Раса: ").append(emptyAsDash(design.getRace()))
                .append(" · Пол: ").append(emptyAsDash(design.getGender())).append("\n");
        text.append("Уровень корабля от: ").append(design.getMinShipLevel())
                .append(" · Максимальный уровень персонажа: ").append(design.getMaxLevel()).append("\n\n");
        if (!design.getDisplayDescription().isEmpty()) text.append(design.getDisplayDescription()).append("\n\n");
        text.append("Характеристики: базовая → финальная\n");
        for (CrewStat stat : CrewStat.values()) {
            text.append(stat.getDisplayName()).append(": ")
                    .append(format(design.getBaseStat(stat))).append(" → ")
                    .append(format(design.getFinalStat(stat))).append("\n");
        }
        text.append("\nСпособность: ").append(emptyAsDash(design.getAbility()));
        if (!design.getAbilityArgument().isEmpty() && !"0".equals(design.getAbilityArgument())) {
            text.append(" · аргумент: ").append(design.getAbilityArgument());
        }
        if (!design.getAbilityFinalArgument().isEmpty() && !"0".equals(design.getAbilityFinalArgument())) {
            text.append(" · финальный аргумент: ").append(design.getAbilityFinalArgument());
        }
        CrewCollection collection = catalog.getCollection(design.getCollectionId());
        text.append("\n\nКоллекция: ");
        if (collection == null) {
            text.append("нет");
        } else {
            text.append(collection.getDisplayName());
            if (!collection.getDisplayDescription().isEmpty()) text.append("\n").append(collection.getDisplayDescription());
            appendCollectionField(text, collection, "enhancementType", "Тип бонуса");
            appendCollectionField(text, collection, "minCombo", "Минимум в наборе");
            appendCollectionField(text, collection, "maxCombo", "Максимум в наборе");
            appendCollectionField(text, collection, "baseEnhancementValue", "Базовое значение");
            appendCollectionField(text, collection, "stepEnhancementValue", "Шаг значения");
            appendCollectionField(text, collection, "triggerType", "Тип срабатывания");
            appendCollectionField(text, collection, "baseChance", "Базовый шанс");
            appendCollectionField(text, collection, "cooldownTime", "Перезарядка");
        }
        appendDesignField(text, design, "fireResistance", "Огнестойкость");
        appendDesignField(text, design, "level", "Уровень из записи API");
        appendDesignField(text, design, "trainingCapacity", "Ёмкость обучения");
        appendDesignField(text, design, "maxCount", "Максимальное количество");
        appendDesignField(text, design, "progressionType", "Тип прогрессии");
        appendDesignField(text, design, "runSpeed", "Скорость бега");
        appendDesignField(text, design, "walkingSpeed", "Скорость ходьбы");
        text.append("\n\nОфициальные спрайты: ").append(design.getParts().size()).append(" частей.");
        return text.toString();
    }

    private static void appendDesignField(StringBuilder text, CrewDesign design, String key, String label) {
        String value = design.getSourceField(key);
        if (value != null && !value.isEmpty() && !"0".equals(value)) text.append("\n").append(label).append(": ").append(value);
    }

    private static void appendCollectionField(StringBuilder text, CrewCollection collection, String key, String label) {
        String value = collection.getSourceField(key);
        if (value != null && !value.isEmpty() && !"0".equals(value)) text.append("\n").append(label).append(": ").append(value);
    }

    private void loadPortrait(CrewDesign design) {
        portraitParts.removeAllViews();
        portraitStatus.setText("Загрузка официальных частей спрайта…");
        portraitLoader.loadParts(design, (parts, errors) -> {
            if (closed || currentSelection == null || !currentSelection.getId().equals(design.getId())) {
                for(CrewPortraitLoader.LoadedPart part:parts) if(!part.getBitmap().isRecycled())part.getBitmap().recycle();
                return;
            }
            portraitParts.removeAllViews();
            List<CrewPortraitLoader.LoadedPart> ordered = new ArrayList<>(parts);
            ordered.sort(Comparator.comparingInt(part -> partOrder(part.getType())));
            for (CrewPortraitLoader.LoadedPart part : ordered) {
                ImageView image = new ImageView(context);
                image.setImageBitmap(part.getBitmap());
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                image.setAdjustViewBounds(true);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        dp(part.getSourceWidth() * CrewPortraitLoader.getDisplayScale()),
                        dp(part.getSourceHeight() * CrewPortraitLoader.getDisplayScale()));
                params.setMargins(dp(3), dp(4), dp(3), dp(4));
                portraitParts.addView(image, params);
            }
            if (!parts.isEmpty()) {
                portraitStatus.setText(errors.isEmpty()
                        ? "Официальные части персонажа загружены и сохранены для офлайн-просмотра."
                        : "Часть спрайтов загружена; некоторые элементы недоступны: " + "проверьте соединение или обновите каталог.");
            } else {
                portraitStatus.setText("Изображение пока не сохранено. Подключитесь к сети, чтобы загрузить официальные спрайты.");
            }
        });
    }

    private static int partOrder(String type) {
        if ("Head".equalsIgnoreCase(type)) return 0;
        if ("Body".equalsIgnoreCase(type)) return 1;
        if ("Leg".equalsIgnoreCase(type) || "Legs".equalsIgnoreCase(type)) return 2;
        return 3;
    }

    public List<CrewDesign> getSelectedCrew() {
        return Collections.unmodifiableList(new ArrayList<>(selectedForComparison));
    }

    public List<String> getSelectedCrewIds() {
        List<String> ids = new ArrayList<>();
        for (CrewDesign design : selectedForComparison) ids.add(design.getId());
        return Collections.unmodifiableList(ids);
    }

    public String getSelectedCrewSummary() {
        List<String> names = new ArrayList<>();
        for (CrewDesign design : selectedForComparison) names.add(design.getDisplayName());
        return String.join(" + ", names);
    }

    public void selectCrewIds(List<String> ids) {
        if (ids == null || ids.size() > 2) throw new IllegalArgumentException("Select no more than two official crew IDs");
        selectedForComparison.clear();
        for (String id : ids) {
            CrewDesign design = catalog.getCharacter(id);
            if (design == null) throw new IllegalArgumentException("Character ID not found in official catalog: " + id);
            if (indexOfSelected(id) < 0) selectedForComparison.add(design);
        }
        if (!selectedForComparison.isEmpty()) selectCurrent(selectedForComparison.get(selectedForComparison.size() - 1));
        renderComparison();
        updateCompareButton();
    }

    public CrewCatalog getCatalog() { return catalog; }

    @Override
    public void close() {
        closed = true;
        filterHandler.removeCallbacks(pendingFilter);
        if (portraitLoader != null) portraitLoader.close();
        syncService.close();
    }

    private List<String> rarityLabels() {
        List<String> labels = new ArrayList<>();
        labels.add("Все редкости");
        for (String value : rarityValues) if (!value.isEmpty()) labels.add(value);
        return labels;
    }

    private List<String> collectionLabels() {
        List<String> labels = new ArrayList<>();
        for (CollectionOption option : collectionOptions) labels.add(option.label);
        return labels;
    }

    private List<String> statLabels() {
        List<String> labels = new ArrayList<>();
        for (CrewStat stat : CrewStat.values()) labels.add(stat.getDisplayName());
        return labels;
    }

    private void setSpinnerItems(Spinner spinner, List<String> labels) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
    }

    private Spinner spinner(List<String> labels) {
        Spinner spinner = new Spinner(context);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        return spinner;
    }

    private TextView text(String value) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(14);
        view.setPadding(0, dp(5), 0, dp(5));
        return view;
    }

    private TextView label(String value) {
        TextView view = text(value);
        view.setTypeface(null, Typeface.BOLD);
        return view;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static String format(double value) {
        if (Math.abs(value - Math.rint(value)) < 0.000001) return String.format(Locale.US, "%.0f", value);
        return String.format(Locale.US, "%.2f", value);
    }

    private static String emptyAsDash(String value) { return value == null || value.isEmpty() ? "—" : value; }

    private final class CrewListAdapter extends ArrayAdapter<CrewDesign> {
        CrewListAdapter() { super(context, android.R.layout.simple_list_item_2, android.R.id.text1, filtered); }
        @Override public View getView(int position, View convertView, ViewGroup parent) {
            View view = convertView == null
                    ? android.view.LayoutInflater.from(context).inflate(android.R.layout.simple_list_item_2, parent, false)
                    : convertView;
            CrewDesign design = getItem(position);
            TextView title = view.findViewById(android.R.id.text1);
            TextView subtitle = view.findViewById(android.R.id.text2);
            title.setText(design.getDisplayName());
            CrewCollection collection = catalog.getCollection(design.getCollectionId());
            String collectionName = collection == null ? "без коллекции" : collection.getDisplayName();
            CrewStat stat = selectedStat();
            subtitle.setText(design.getRarity() + " · " + collectionName + " · " + stat.getDisplayName()
                    + " " + format(design.getFinalStat(stat)));
            return view;
        }
    }

    private static final class CollectionOption {
        final String id;
        final String label;
        CollectionOption(String id, String label) { this.id = id; this.label = label; }
    }
}
