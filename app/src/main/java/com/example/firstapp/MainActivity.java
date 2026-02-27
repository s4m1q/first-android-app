package com.example.firstapp;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.NestedScrollView;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "WeatherApp";

    private EditText etFilter;
    private TextView tvClearFilter;
    private RadioGroup rgForecastPeriod;
    private Button btnOpen;
    private LinearLayout layoutUrlPreview;
    private LinearLayout layoutSelectedCity;
    private TextView tvUrlPreview;
    private TextView tvSelectedCityName;
    private TextView tvSelectedCityLabel;
    private TextView tvClearCity;
    private ListView lvCities;
    private TextView tvSearchHint;
    private NestedScrollView scrollView;

    private CityResult selectedCity = null;

    private final List<CityResult> allCities   = new ArrayList<>();
    private final List<CityResult> shownCities = new ArrayList<>();
    private boolean dbLoaded = false;

    private final Handler debounceHandler = new Handler(Looper.getMainLooper());
    private Runnable debounceRunnable;

    private final android.os.HandlerThread bgThread =
            new android.os.HandlerThread("SearchThread");
    private Handler bgHandler;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private CityAdapter cityAdapter;

    // Lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        initViews();

        bgThread.start();
        bgHandler = new Handler(bgThread.getLooper());

        showHint("Загрузка базы городов...");
        bgHandler.post(this::loadDatabase);

        setupCityList();
        setupFilter();
        setupButtons();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        debounceHandler.removeCallbacksAndMessages(null);
        bgThread.quit();
    }

    // инициализация

    private void initViews() {
        etFilter = findViewById(R.id.etFilter);
        tvClearFilter = findViewById(R.id.tvClearFilter);
        rgForecastPeriod = findViewById(R.id.rgForecastPeriod);
        btnOpen = findViewById(R.id.btnOpen);
        layoutUrlPreview = findViewById(R.id.layoutUrlPreview);
        layoutSelectedCity = findViewById(R.id.layoutSelectedCity);
        tvUrlPreview = findViewById(R.id.tvUrlPreview);
        tvSelectedCityName = findViewById(R.id.tvSelectedCityName);
        tvSelectedCityLabel = findViewById(R.id.tvSelectedCityLabel);
        tvClearCity = findViewById(R.id.tvClearCity);
        lvCities = findViewById(R.id.lvCities);
        tvSearchHint = findViewById(R.id.tvSearchHint);
        scrollView = findViewById(R.id.scrollView);

        cityAdapter = new CityAdapter(this, shownCities);
        lvCities.setAdapter(cityAdapter);
        btnOpen.setEnabled(false);
        btnOpen.setAlpha(0.5f);
    }

    // data

    private void loadDatabase() {
        try {
            InputStream is = null;
            int resId = getResources().getIdentifier("gism_data", "raw", getPackageName());
            if (resId != 0) {
                is = getResources().openRawResource(resId);
                Log.d(TAG, "Opened from res/raw/");
            }
            if (is == null) {
                is = getAssets().open("gism_data.xml");
                Log.d(TAG, "Opened from assets/");
            }

            XmlPullParserFactory factory = XmlPullParserFactory.newInstance();
            factory.setNamespaceAware(false);
            XmlPullParser parser = factory.newPullParser();
            parser.setInput(is, "windows-1251");

            List<CityResult> loaded = new ArrayList<>();
            int eventType = parser.getEventType();

            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG && "t".equals(parser.getName())) {
                    String slug      = parser.getAttributeValue(null, "n");
                    String idStr     = parser.getAttributeValue(null, "i");
                    String ruName    = parser.getAttributeValue(null, "r");
                    String ruCountry = parser.getAttributeValue(null, "l");

                    if (slug != null && idStr != null) {
                        try {
                            int id = Integer.parseInt(idStr.trim());
                            String displayName = !TextUtils.isEmpty(ruName) ? ruName : slug;
                            String fullLabel   = TextUtils.isEmpty(ruCountry)
                                    ? displayName : displayName + ", " + ruCountry;
                            loaded.add(new CityResult(displayName, fullLabel, slug, id));
                        } catch (NumberFormatException e) {
                            Log.w(TAG, "Bad id: " + idStr);
                        }
                    }
                }
                eventType = parser.next();
            }
            is.close();

            synchronized (allCities) {
                allCities.clear();
                allCities.addAll(loaded);
                dbLoaded = true;
            }

            Log.d(TAG, "DB loaded: " + loaded.size() + " cities");
            mainHandler.post(() -> {
                hideHint();
                showCities(loaded);
            });

        } catch (Exception e) {
            Log.e(TAG, "loadDatabase error", e);
            mainHandler.post(() -> showHint("Ошибка загрузки: " + e.getMessage()));
        }
    }

    // города

    private void setupCityList() {
        lvCities.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= shownCities.size()) return;
            selectedCity = shownCities.get(position);

            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(etFilter.getWindowToken(), 0);
            etFilter.clearFocus();

            tvSelectedCityName.setText(selectedCity.displayName);
            tvSelectedCityLabel.setText(selectedCity.fullLabel);
            layoutSelectedCity.setVisibility(View.VISIBLE);

            refreshUrlPreview();
            btnOpen.setEnabled(true);
            btnOpen.setAlpha(1.0f);

            scrollView.post(() ->
                    scrollView.smoothScrollTo(0, scrollView.getChildAt(0).getHeight()));
        });
    }

    // поиск

    private void setupFilter() {
        etFilter.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int i, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int i, int b, int c) {}

            @Override
            public void afterTextChanged(Editable s) {
                String query = s.toString().trim();
                tvClearFilter.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);

                if (debounceRunnable != null)
                    debounceHandler.removeCallbacks(debounceRunnable);

                debounceRunnable = () -> applyFilter(query);
                debounceHandler.postDelayed(debounceRunnable, 200);
            }
        });

        tvClearFilter.setOnClickListener(v -> {
            etFilter.setText("");
            etFilter.clearFocus();
        });
    }

    private void applyFilter(String query) {
        if (!dbLoaded) return;

        bgHandler.post(() -> {
            List<CityResult> filtered;
            synchronized (allCities) {
                if (query.isEmpty()) {
                    filtered = new ArrayList<>(allCities);
                } else {
                    String qRu = query.toLowerCase(new Locale("ru"));
                    String qEn = query.toLowerCase(Locale.ENGLISH);
                    List<CityResult> starts   = new ArrayList<>();
                    List<CityResult> contains = new ArrayList<>();
                    for (CityResult city : allCities) {
                        String nameRu = city.displayName.toLowerCase(new Locale("ru"));
                        String nameEn = city.slug.toLowerCase(Locale.ENGLISH);
                        if (nameRu.startsWith(qRu) || nameEn.startsWith(qEn))
                            starts.add(city);
                        else if (nameRu.contains(qRu) || nameEn.contains(qEn))
                            contains.add(city);
                    }
                    filtered = new ArrayList<>();
                    filtered.addAll(starts);
                    filtered.addAll(contains);
                }
            }

            final List<CityResult> result = filtered;
            mainHandler.post(() -> showCities(result));
        });
    }

    private void showCities(List<CityResult> cities) {
        shownCities.clear();
        shownCities.addAll(cities);
        cityAdapter.notifyDataSetChanged();
        lvCities.setVisibility(View.VISIBLE);
        if (cities.isEmpty()) showHint("Ничего не найдено.");
        else hideHint();
    }

    // ссылка Gismeteo

    private String buildGismeteoUrl() {
        if (selectedCity == null) return "";
        return "https://www.gismeteo.ru/weather-" + selectedCity.slug + "-" + selectedCity.id + "/" + getSelectedPeriodSuffix();
    }

    private String getSelectedPeriodSuffix() {
        int id = rgForecastPeriod.getCheckedRadioButtonId();
        if (id == R.id.rbNow) return "now/";
        if (id == R.id.rbTomorrow) return "tomorrow/";
        if (id == R.id.rb3Days) return "3-days/";
        if (id == R.id.rb10Days) return "10-days/";
        if (id == R.id.rb2Weeks) return "2-weeks/";
        if (id == R.id.rbMonth) return "month/";
        return "";
    }

    private String getPeriodLabel() {
        int id = rgForecastPeriod.getCheckedRadioButtonId();
        if (id == R.id.rbNow) return "Сейчас";
        if (id == R.id.rbTomorrow) return "Завтра";
        if (id == R.id.rb3Days) return "3 дня";
        if (id == R.id.rb10Days) return "10 дней";
        if (id == R.id.rb2Weeks) return "2 недели";
        if (id == R.id.rbMonth) return "Месяц";
        return "Сегодня";
    }

    // кнопки

    private void setupButtons() {
        btnOpen.setOnClickListener(v -> openInBrowser());

        tvClearCity.setOnClickListener(v -> {
            selectedCity = null;
            layoutSelectedCity.setVisibility(View.GONE);
            layoutUrlPreview.setVisibility(View.GONE);
            btnOpen.setEnabled(false);
            btnOpen.setAlpha(0.5f);
            scrollView.smoothScrollTo(0, 0);
        });

        rgForecastPeriod.setOnCheckedChangeListener((group, checkedId) -> {
            if (selectedCity != null) refreshUrlPreview();
        });
    }

    private void openInBrowser() {
        if (selectedCity == null) {
            Toast.makeText(this, "Выберите город из списка", Toast.LENGTH_SHORT).show();
            return;
        }
        String url = buildGismeteoUrl();
        Log.d(TAG, "Opening: " + url);
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(Intent.createChooser(intent, "Открыть в браузере"));
        } catch (Exception e) {
            Log.e(TAG, "openInBrowser error", e);
            Toast.makeText(this, "Не удалось открыть браузер", Toast.LENGTH_LONG).show();
        }
    }

    // UI

    private void refreshUrlPreview() {
        if (selectedCity == null) return;
        tvUrlPreview.setText("Город: " + selectedCity.fullLabel + "\n" + "Период: " + getPeriodLabel() + "\n\n" + buildGismeteoUrl());
        layoutUrlPreview.setVisibility(View.VISIBLE);
    }

    private void showHint(String text) {
        tvSearchHint.setText(text);
        tvSearchHint.setVisibility(View.VISIBLE);
    }

    private void hideHint() {
        tvSearchHint.setVisibility(View.GONE);
    }
}