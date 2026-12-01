package dev.bennett.codexmeter;

import android.annotation.SuppressLint;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.util.SizeF;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.RemoteViews;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.appcompat.widget.SeslSeekBar;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import dev.oneuiproject.oneui.widget.CardItemView;
import dev.oneuiproject.oneui.widget.RadioItemView;
import dev.oneuiproject.oneui.widget.RadioItemViewGroup;
import dev.oneuiproject.oneui.widget.RoundedLinearLayout;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

public final class WidgetConfigActivity extends AppCompatActivity {
    private static final String[] PREVIEW_SIZES = {"Current", "Compact", "Wide", "Large"};
    private static final int[] PREVIEW_WIDTHS = {0, 150, 280, 280};
    private static final int[] PREVIEW_HEIGHTS = {0, 100, 110, 200};
    private Spinner accentSpinner;
    private CardItemView accentRow;
    private int appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private boolean dark;
    private Spinner displaySpinner;
    private CardItemView displayRow;
    private Spinner styleSpinner;
    private CardItemView styleRow;
    private SeslSeekBar opacitySlider;
    private Spinner resetTimeSpinner;
    private CardItemView resetTimeRow;
    private SwitchCompat backgroundSwitch;
    private SwitchCompat percentSymbolSwitch;
    private SwitchCompat showUpdatedSwitch;
    private SwitchCompat showRefreshSwitch;
    private View opacityControl;
    private View backgroundRow;
    private FrameLayout previewContainer;
    private int previewSize;
    private boolean previewPinned = true;
    private boolean previewExpanded;
    private final Runnable redrawPreview = this::drawPreview;
    private Bundle widgetSize = new Bundle();
    private Spinner themeSpinner;
    private CardItemView themeRow;
    private TextView metersHint;
    private RecyclerView metersList;
    private MeterAdapter meterAdapter;
    private final List<String> meterOrder = new ArrayList<>();
    private final LinkedHashSet<String> selectedMeters = new LinkedHashSet<>();
    private String tapAction = WidgetOptions.TAP_OPEN_APP;
    private final int tapOpenId = View.generateViewId();
    private final int tapRefreshId = View.generateViewId();

    @Override
    @SuppressLint("RestrictedApi")
    protected void onCreate(Bundle state) {
        Ui.applySelectedTheme(this);
        super.onCreate(state);
        setResult(RESULT_CANCELED);
        this.appWidgetId = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        if (this.appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            Toast.makeText(this, "No widget was selected.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        this.dark = Ui.isDark(this);
        this.previewExpanded = getResources().getConfiguration().screenHeightDp >= 550;
        if (state != null) {
            this.previewSize = state.getInt("preview_size", 0);
            this.previewPinned = state.getBoolean("preview_pinned", true);
            this.previewExpanded = state.getBoolean("preview_expanded", this.previewExpanded);
        }
        try {
            Bundle options = AppWidgetManager.getInstance(this).getAppWidgetOptions(this.appWidgetId);
            if (options != null) {
                this.widgetSize = new Bundle(options);
            }
        } catch (RuntimeException ignored) {
        }
        build();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("preview_size", this.previewSize);
        state.putBoolean("preview_pinned", this.previewPinned);
        state.putBoolean("preview_expanded", this.previewExpanded);
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    private void build() {
        Ui.ConfigPage page = Ui.installConfigPage(this, "Customize widget");
        LinearLayout content = page.content;
        this.previewContainer = page.preview;
        configurePreviewControls(content);

        WidgetOptions saved = AppPreferences.loadWidgetOptions(this, this.appWidgetId);
        this.tapAction = AppPreferences.getWidgetTapAction(this, this.appWidgetId);
        UsageSnapshot snapshot = AppPreferences.loadSnapshot(this);
        loadMeterSelection(saved, snapshot);

        content.addView(Ui.separator(this, "Appearance"));
        RoundedLinearLayout appearanceCard = Ui.seslRowCard(this, this.dark);
        this.backgroundSwitch = new SwitchCompat(this);
        this.backgroundSwitch.setChecked(saved.opacity > 0);
        this.backgroundRow = buildSwitchRow(getString(R.string.widget_background),
                this.backgroundSwitch, false);
        appearanceCard.addView(this.backgroundRow);
        View opacityDivider = new View(this);
        opacityDivider.setBackgroundColor(Ui.divider(this.dark));
        LinearLayout.LayoutParams opacityDividerParams =
                new LinearLayout.LayoutParams(-1, Ui.dp(this, 1));
        opacityDividerParams.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        appearanceCard.addView(opacityDivider, opacityDividerParams);
        this.opacityControl = LayoutInflater.from(this).inflate(
                R.layout.view_widget_opacity, appearanceCard, false);
        this.opacityControl.setTag(opacityDivider);
        appearanceCard.addView(this.opacityControl);
        this.opacitySlider = this.opacityControl.findViewById(R.id.opacity_slider);
        this.opacitySlider.setProgress(WidgetOptions.opacityIndex(saved.opacity));
        this.opacitySlider.setAlpha(0.0f);
        if (this.opacitySlider.getProgressDrawable() != null) {
            this.opacitySlider.getProgressDrawable().setAlpha(0);
        }
        applyBackgroundEnabled(this.backgroundSwitch.isChecked());

        this.themeSpinner = Ui.spinner(this, WidgetOptionCatalog.THEME_LABELS, this.dark);
        this.accentSpinner = Ui.spinner(this, WidgetOptionCatalog.ACCENT_LABELS, this.dark);
        this.styleSpinner = Ui.spinner(this, WidgetOptionCatalog.STYLE_LABELS, this.dark);
        WidgetOptionCatalog.selectString(this.themeSpinner, WidgetOptionCatalog.THEME_VALUES,
                saved.theme);
        WidgetOptionCatalog.selectString(this.accentSpinner, WidgetOptionCatalog.ACCENT_VALUES,
                saved.accent);
        WidgetOptionCatalog.selectString(this.styleSpinner, WidgetOptionCatalog.STYLE_VALUES,
                saved.layoutPreference());
        this.styleRow = addOptionRow(appearanceCard, "Layout", this.styleSpinner,
                WidgetOptionCatalog.STYLE_LABELS, true);
        this.themeRow = addOptionRow(appearanceCard, "Theme", this.themeSpinner,
                WidgetOptionCatalog.THEME_LABELS, true);
        this.accentRow = addOptionRow(appearanceCard, "Accent", this.accentSpinner,
                WidgetOptionCatalog.ACCENT_LABELS, true);
        content.addView(appearanceCard);

        content.addView(Ui.separator(this, "Meters"));
        RoundedLinearLayout metersCard = Ui.seslRowCard(this, this.dark);
        this.metersHint = Ui.text(this, "", 13, Ui.secondaryText(this.dark));
        this.metersHint.setPadding(Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 20),
                Ui.dp(this, 4));
        metersCard.addView(this.metersHint);
        TextView reorderHint = Ui.text(this,
                "Drag handles to choose which meters fill slots first. Empty selected meters "
                        + "keep a blank dash on the widget.",
                12, Ui.secondaryText(this.dark));
        reorderHint.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 8));
        metersCard.addView(reorderHint);
        this.metersList = new RecyclerView(this);
        this.metersList.setLayoutManager(new LinearLayoutManager(this));
        this.metersList.setNestedScrollingEnabled(false);
        this.meterAdapter = new MeterAdapter(snapshot);
        this.metersList.setAdapter(this.meterAdapter);
        ItemTouchHelper touchHelper = new ItemTouchHelper(new MeterReorderCallback());
        touchHelper.attachToRecyclerView(this.metersList);
        this.meterAdapter.touchHelper = touchHelper;
        metersCard.addView(this.metersList, new LinearLayout.LayoutParams(-1, -2));
        content.addView(metersCard);

        content.addView(Ui.separator(this, "Content"));
        RoundedLinearLayout contentCard = Ui.seslRowCard(this, this.dark);
        this.displaySpinner = Ui.spinner(this, WidgetOptionCatalog.DISPLAY_LABELS, this.dark);
        WidgetOptionCatalog.selectString(this.displaySpinner, WidgetOptionCatalog.DISPLAY_VALUES,
                saved.displayMode);
        this.displayRow = addOptionRow(contentCard, "Percentage", this.displaySpinner,
                WidgetOptionCatalog.DISPLAY_LABELS, false);
        View symbolDivider = new View(this);
        symbolDivider.setBackgroundColor(Ui.divider(this.dark));
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(-1, Ui.dp(this, 1));
        dividerParams.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        contentCard.addView(symbolDivider, dividerParams);
        this.percentSymbolSwitch = new SwitchCompat(this);
        this.percentSymbolSwitch.setChecked(saved.showPercentSymbol);
        contentCard.addView(buildSwitchRow("Show % symbol", this.percentSymbolSwitch, false));
        this.resetTimeSpinner = Ui.spinner(this, WidgetOptionCatalog.RESET_TIME_LABELS, this.dark);
        WidgetOptionCatalog.selectString(this.resetTimeSpinner, WidgetOptionCatalog.RESET_TIME_VALUES,
                saved.resetMode);
        this.resetTimeRow = addOptionRow(contentCard, "Reset and expiry format", this.resetTimeSpinner,
                WidgetOptionCatalog.RESET_TIME_LABELS, true);
        this.showRefreshSwitch = new SwitchCompat(this);
        this.showRefreshSwitch.setChecked(saved.showRefresh);
        contentCard.addView(buildSwitchRow("Show refresh button", this.showRefreshSwitch, true));
        this.showUpdatedSwitch = new SwitchCompat(this);
        this.showUpdatedSwitch.setChecked(saved.showUpdated);
        contentCard.addView(buildSwitchRow("Show last updated time", this.showUpdatedSwitch, true));
        content.addView(contentCard);

        content.addView(Ui.separator(this, "Widget tap action"));
        content.addView(buildTapActionCard());

        AdapterView.OnItemSelectedListener selectionListener = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                updateRowSummaries();
                updateMetersHint();
                renderPreview();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        };
        this.styleSpinner.setOnItemSelectedListener(selectionListener);
        this.themeSpinner.setOnItemSelectedListener(selectionListener);
        this.accentSpinner.setOnItemSelectedListener(selectionListener);
        this.displaySpinner.setOnItemSelectedListener(selectionListener);
        this.percentSymbolSwitch.setOnCheckedChangeListener((button, checked) -> renderPreview());
        this.showRefreshSwitch.setOnCheckedChangeListener((button, checked) -> renderPreview());
        this.showUpdatedSwitch.setOnCheckedChangeListener((button, checked) -> renderPreview());
        this.resetTimeSpinner.setOnItemSelectedListener(selectionListener);
        this.backgroundSwitch.setOnCheckedChangeListener((button, checked) -> {
            applyBackgroundEnabled(checked);
            updateSliderVisuals();
            renderPreview();
        });
        this.opacitySlider.setOnSeekBarChangeListener(new SeslSeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeslSeekBar seekBar, int progress, boolean fromUser) {
                updateSliderVisuals();
                renderPreview();
            }

            @Override
            public void onStartTrackingTouch(SeslSeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeslSeekBar seekBar) {
            }
        });
        page.cancel.setOnClickListener(view -> finish());
        page.save.setOnClickListener(view -> save());
        updateSliderVisuals();
        updateRowSummaries();
        updateMetersHint();
        renderPreview();
    }

    private void configurePreviewControls(LinearLayout content) {
        LinearLayout panel = findViewById(R.id.widget_preview_panel);
        FrameLayout dock = findViewById(R.id.widget_preview_dock);
        Button size = findViewById(R.id.widget_preview_size);
        Button pin = findViewById(R.id.widget_preview_pin);
        Button toggle = findViewById(R.id.widget_preview_toggle);
        this.previewContainer.getLayoutParams().height = Ui.dp(this,
                Math.min(210, Math.max(104, getResources().getConfiguration().screenHeightDp / 4)));
        Runnable update = () -> {
            size.setText("Size · " + PREVIEW_SIZES[this.previewSize]);
            pin.setText(this.previewPinned ? "Unpin" : "Pin");
            pin.setContentDescription(this.previewPinned ? "Unpin preview" : "Pin preview");
            toggle.setText(this.previewExpanded ? "Hide" : "Show");
            toggle.setContentDescription(this.previewExpanded ? "Hide preview" : "Show preview");
            this.previewContainer.setVisibility(this.previewExpanded ? View.VISIBLE : View.GONE);
            ViewGroup parent = (ViewGroup) panel.getParent();
            ViewGroup target = this.previewPinned ? dock : content;
            if (parent != target) {
                boolean restoreFocus = pin.isFocused();
                parent.removeView(panel);
                target.addView(panel, 0);
                if (restoreFocus) pin.requestFocus();
            }
            dock.setVisibility(this.previewPinned ? View.VISIBLE : View.GONE);
            renderPreview();
        };
        size.setOnClickListener(view -> OneUiChoiceDialog.show(this, "Preview size", PREVIEW_SIZES,
                this.previewSize, position -> {
                    this.previewSize = position;
                    this.previewExpanded = true;
                    update.run();
                    updateMetersHint();
                }));
        pin.setOnClickListener(view -> {
            this.previewPinned = !this.previewPinned;
            update.run();
        });
        toggle.setOnClickListener(view -> {
            this.previewExpanded = !this.previewExpanded;
            update.run();
        });
        this.previewContainer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) renderPreview();
        });
        update.run();
    }

    private RoundedLinearLayout buildTapActionCard() {
        RoundedLinearLayout card = Ui.seslRowCard(this, this.dark);
        RadioItemViewGroup group = new RadioItemViewGroup(this);
        group.setOrientation(LinearLayout.VERTICAL);
        group.addView(radioRow(this.tapOpenId, "Open Codex Meter", false));
        group.addView(radioRow(this.tapRefreshId, "Refresh usage", true));
        card.addView(group);
        group.check(tapActionId(this.tapAction));
        group.setOnCheckedChangeListener((radioGroup, checkedId) -> {
            if (checkedId == this.tapRefreshId) {
                this.tapAction = WidgetOptions.TAP_REFRESH;
            } else {
                this.tapAction = WidgetOptions.TAP_OPEN_APP;
            }
        });
        return card;
    }

    private LinearLayout buildSwitchRow(String title, SwitchCompat toggle, boolean topDivider) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        if (topDivider) {
            View divider = new View(this);
            divider.setBackgroundColor(Ui.divider(this.dark));
            LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(-1, Ui.dp(this, 1));
            dividerParams.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
            row.addView(divider, dividerParams);
        }
        LinearLayout content = new LinearLayout(this);
        content.setGravity(Gravity.CENTER_VERTICAL);
        content.setMinimumHeight(Ui.dp(this, 64));
        content.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), 0);
        content.addView(Ui.text(this, title, 18, Ui.mainText(this.dark)),
                new LinearLayout.LayoutParams(0, -2, 1));
        content.addView(toggle, new LinearLayout.LayoutParams(-2, -2));
        content.setOnClickListener(view -> toggle.toggle());
        row.addView(content, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private void applyBackgroundEnabled(boolean enabled) {
        if (this.opacityControl == null) {
            return;
        }
        int visibility = enabled ? View.VISIBLE : View.GONE;
        this.opacityControl.setVisibility(visibility);
        Object divider = this.opacityControl.getTag();
        if (divider instanceof View) {
            ((View) divider).setVisibility(visibility);
        }
        if (this.opacitySlider != null) {
            this.opacitySlider.setEnabled(enabled);
        }
    }

    private RadioItemView radioRow(int id, String title, boolean divider) {
        RadioItemView row = new RadioItemView(this);
        row.setId(id);
        row.setTitle(title);
        row.setShowTopDivider(divider);
        return row;
    }

    private int tapActionId(String action) {
        if (WidgetOptions.TAP_REFRESH.equals(action)) {
            return this.tapRefreshId;
        }
        return this.tapOpenId;
    }

    private CardItemView addOptionRow(RoundedLinearLayout card, String title, Spinner spinner,
            String[] labels, boolean divider) {
        CardItemView row = new CardItemView(this);
        row.setTitle(title);
        row.setSummary(labels[Math.max(0, spinner.getSelectedItemPosition())]);
        row.setShowTopDivider(divider);
        row.setShowBottomDivider(false);
        row.setOnClickListener(view -> OneUiChoiceDialog.show(this, title, labels,
                spinner.getSelectedItemPosition(),
                position -> applyPreviewSelection(spinner, position)));
        card.addView(row);
        return row;
    }

    private void applyPreviewSelection(Spinner spinner, int position) {
        spinner.setSelection(position);
        updateRowSummaries();
        updateMetersHint();
        renderPreview();
    }

    private WidgetOptions currentOptions() {
        boolean backgroundOn = this.backgroundSwitch == null || this.backgroundSwitch.isChecked();
        int opacity = backgroundOn
                ? WidgetOptionCatalog.OPACITY_VALUES[Math.max(0, Math.min(
                        WidgetOptionCatalog.OPACITY_VALUES.length - 1,
                        this.opacitySlider.getProgress()))]
                : 0;
        String layout = WidgetOptionCatalog.STYLE_VALUES[
                Math.max(0, this.styleSpinner.getSelectedItemPosition())];
        return new WidgetOptions(layout,
                WidgetOptions.DENSITY_AUTO,
                WidgetOptions.SURFACE_ONE_UI, WidgetOptions.GRAPHIC_AUTO,
                WidgetOptionCatalog.THEME_VALUES[this.themeSpinner.getSelectedItemPosition()],
                WidgetOptionCatalog.ACCENT_VALUES[this.accentSpinner.getSelectedItemPosition()],
                opacity,
                WidgetOptionCatalog.RESET_TIME_VALUES[
                        Math.max(0, this.resetTimeSpinner.getSelectedItemPosition())],
                WidgetOptionCatalog.DISPLAY_VALUES[this.displaySpinner.getSelectedItemPosition()],
                WidgetOptions.METRIC_BOTH,
                false, false, this.showUpdatedSwitch.isChecked(), this.showRefreshSwitch.isChecked(),
                this.selectedMeters.contains(WidgetMeters.RESET_CREDITS), false)
                .withPercentSymbol(this.percentSymbolSwitch == null
                        || this.percentSymbolSwitch.isChecked())
                .withVisibleMeters(WidgetMeters.serialize(orderedSelectedMeters()));
    }

    private void loadMeterSelection(WidgetOptions saved, UsageSnapshot snapshot) {
        List<String> available = WidgetMeters.availableKeys(snapshot);
        List<String> selected = WidgetMeters.resolveVisibleForWidget(
                saved.effectiveVisibleMeters(), available, saved.metricMode);
        this.meterOrder.clear();
        this.selectedMeters.clear();
        for (String key : selected) {
            if (available.contains(key) && !this.meterOrder.contains(key)) {
                this.meterOrder.add(key);
                this.selectedMeters.add(key);
            }
        }
        for (String key : available) {
            if (!this.meterOrder.contains(key)) {
                this.meterOrder.add(key);
            }
        }
        if (this.selectedMeters.isEmpty() && !this.meterOrder.isEmpty()) {
            this.selectedMeters.add(this.meterOrder.get(0));
        }
    }

    private List<String> orderedSelectedMeters() {
        List<String> ordered = new ArrayList<>();
        for (String key : this.meterOrder) {
            if (this.selectedMeters.contains(key)) {
                ordered.add(key);
            }
        }
        return ordered;
    }

    private void lockMeterListScrolling() {
        if (this.metersList != null && this.metersList.getParent() != null) {
            this.metersList.getParent().requestDisallowInterceptTouchEvent(true);
        }
    }

    private final class MeterAdapter extends RecyclerView.Adapter<MeterHolder> {
        ItemTouchHelper touchHelper;
        private final UsageSnapshot snapshot;

        MeterAdapter(UsageSnapshot snapshot) {
            this.snapshot = snapshot;
        }

        @Override
        public MeterHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            LinearLayout row = Ui.horizontal(WidgetConfigActivity.this, Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(WidgetConfigActivity.this, 64));
            row.setPadding(Ui.dp(WidgetConfigActivity.this, 20),
                    Ui.dp(WidgetConfigActivity.this, 8),
                    Ui.dp(WidgetConfigActivity.this, 12),
                    Ui.dp(WidgetConfigActivity.this, 8));
            row.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));

            TextView title = Ui.text(WidgetConfigActivity.this, "", 17.0f,
                    Ui.mainText(WidgetConfigActivity.this.dark));
            row.addView(title, new LinearLayout.LayoutParams(0, -2, 1.0f));

            SwitchCompat toggle = new SwitchCompat(WidgetConfigActivity.this);
            toggle.setContentDescription("Show on widget");
            LinearLayout.LayoutParams toggleParams = new LinearLayout.LayoutParams(-2, -2);
            toggleParams.setMargins(Ui.dp(WidgetConfigActivity.this, 8), 0,
                    Ui.dp(WidgetConfigActivity.this, 4), 0);
            row.addView(toggle, toggleParams);

            ImageView handle = new ImageView(WidgetConfigActivity.this);
            handle.setImageResource(R.drawable.ic_oui_reorder);
            handle.setImageTintList(ColorStateList.valueOf(
                    Ui.secondaryText(WidgetConfigActivity.this.dark)));
            handle.setContentDescription("Reorder");
            int pad = Ui.dp(WidgetConfigActivity.this, 12);
            handle.setPadding(pad, pad, pad, pad);
            row.addView(handle, new LinearLayout.LayoutParams(
                    Ui.dp(WidgetConfigActivity.this, 48),
                    Ui.dp(WidgetConfigActivity.this, 48)));

            MeterHolder holder = new MeterHolder(row, title, toggle, handle);
            bindDragHandle(holder);
            return holder;
        }

        @SuppressLint("ClickableViewAccessibility")
        private void bindDragHandle(MeterHolder holder) {
            holder.handle.setOnTouchListener((view, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN && touchHelper != null) {
                    lockMeterListScrolling();
                    touchHelper.startDrag(holder);
                    return true;
                }
                return false;
            });
        }

        @Override
        public void onBindViewHolder(MeterHolder holder, int position) {
            String key = meterOrder.get(position);
            holder.title.setText(WidgetMeters.configLabel(key, snapshot));
            holder.toggle.setOnCheckedChangeListener(null);
            boolean visible = selectedMeters.contains(key);
            holder.toggle.setChecked(visible);
            applyRowVisibility(holder, visible);
            holder.toggle.setOnCheckedChangeListener((button, checked) -> {
                int pos = holder.getBindingAdapterPosition();
                if (pos < 0 || pos >= meterOrder.size()) {
                    return;
                }
                String rowKey = meterOrder.get(pos);
                if (checked) {
                    selectedMeters.add(rowKey);
                } else {
                    selectedMeters.remove(rowKey);
                    if (selectedMeters.isEmpty()) {
                        selectedMeters.add(rowKey);
                        button.setChecked(true);
                        return;
                    }
                }
                applyRowVisibility(holder, button.isChecked());
                updateMetersHint();
                renderPreview();
            });
        }

        private void applyRowVisibility(MeterHolder holder, boolean visible) {
            float alpha = visible ? 1.0f : 0.45f;
            holder.title.setAlpha(alpha);
        }

        @Override
        public int getItemCount() {
            return meterOrder.size();
        }
    }

    private static final class MeterHolder extends RecyclerView.ViewHolder {
        final TextView title;
        final SwitchCompat toggle;
        final ImageView handle;

        MeterHolder(View row, TextView title, SwitchCompat toggle, ImageView handle) {
            super(row);
            this.title = title;
            this.toggle = toggle;
            this.handle = handle;
        }
    }

    private final class MeterReorderCallback extends ItemTouchHelper.Callback {
        @Override
        public int getMovementFlags(RecyclerView recyclerView, RecyclerView.ViewHolder holder) {
            return makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
        }

        @Override
        public boolean isLongPressDragEnabled() {
            return true;
        }

        @Override
        public boolean onMove(RecyclerView recyclerView, RecyclerView.ViewHolder from,
                RecyclerView.ViewHolder to) {
            int fromPosition = from.getBindingAdapterPosition();
            int toPosition = to.getBindingAdapterPosition();
            if (fromPosition < 0 || toPosition < 0) {
                return false;
            }
            if (fromPosition < toPosition) {
                for (int i = fromPosition; i < toPosition; i++) {
                    Collections.swap(meterOrder, i, i + 1);
                }
            } else {
                for (int i = fromPosition; i > toPosition; i--) {
                    Collections.swap(meterOrder, i, i - 1);
                }
            }
            recyclerView.getAdapter().notifyItemMoved(fromPosition, toPosition);
            updateMetersHint();
            renderPreview();
            return true;
        }

        @Override
        public void onSelectedChanged(RecyclerView.ViewHolder holder, int actionState) {
            super.onSelectedChanged(holder, actionState);
            if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && holder != null) {
                lockMeterListScrolling();
                holder.itemView.setAlpha(0.85f);
                holder.itemView.setElevation(Ui.dp(holder.itemView.getContext(), 4));
            }
        }

        @Override
        public void clearView(RecyclerView recyclerView, RecyclerView.ViewHolder holder) {
            super.clearView(recyclerView, holder);
            holder.itemView.setAlpha(1.0f);
            holder.itemView.setElevation(0.0f);
            updateMetersHint();
            renderPreview();
        }

        @Override
        public void onSwiped(RecyclerView.ViewHolder holder, int direction) {
        }
    }

    private void updateRowSummaries() {
        if (this.themeRow == null) {
            return;
        }
        if (this.styleRow != null) {
            this.styleRow.setSummary(WidgetOptionCatalog.STYLE_LABELS[
                    this.styleSpinner.getSelectedItemPosition()]);
        }
        this.themeRow.setSummary(WidgetOptionCatalog.THEME_LABELS[
                this.themeSpinner.getSelectedItemPosition()]);
        this.accentRow.setSummary(WidgetOptionCatalog.ACCENT_LABELS[
                this.accentSpinner.getSelectedItemPosition()]);
        this.displayRow.setSummary(WidgetOptionCatalog.DISPLAY_LABELS[
                this.displaySpinner.getSelectedItemPosition()]);
        this.resetTimeRow.setSummary(WidgetOptionCatalog.RESET_TIME_LABELS[
                this.resetTimeSpinner.getSelectedItemPosition()]);
    }

    private void updateMetersHint() {
        if (this.metersHint == null) {
            return;
        }
        WidgetOptions options = currentOptions();
        Bundle bounds = previewBounds();
        int height = bounds.getInt("appWidgetMinHeight", 100);
        int width = bounds.getInt("appWidgetMinWidth", 220);
        int rows = bounds.getInt("semAppWidgetRowSpan", 0);
        int columns = bounds.getInt("semAppWidgetColumnSpan", 0);
        String visual = WidgetMeters.resolveHomeVisualStyle(options.layoutPreference(),
                options.singleMetric(), rows, columns, height, width);
        int capacity = WidgetMeters.slotCapacity(visual, height);
        int selected = this.selectedMeters.size();
        String message = PREVIEW_SIZES[this.previewSize] + " preview shows up to " + capacity + " meter"
                + (capacity == 1 ? "" : "s") + ".";
        if (selected > capacity) {
            message += " " + (selected - capacity) + " extra selection"
                    + (selected - capacity == 1 ? " is" : "s are")
                    + " saved and appear when the widget is larger.";
        }
        this.metersHint.setText(message);
    }

    private void renderPreview() {
        if (this.previewContainer == null) return;
        this.previewContainer.removeCallbacks(this.redrawPreview);
        if (this.previewExpanded) this.previewContainer.post(this.redrawPreview);
    }

    private void drawPreview() {
        if (this.opacitySlider == null || !this.previewExpanded
                || this.previewContainer.getWidth() == 0 || this.previewContainer.getHeight() == 0) return;
        try {
            Bundle latestSize = AppWidgetManager.getInstance(this)
                    .getAppWidgetOptions(this.appWidgetId);
            if (latestSize != null && !latestSize.isEmpty()) {
                this.widgetSize = new Bundle(latestSize);
            }
            WidgetOptions options = currentOptions();
            Bundle bounds = previewBounds();
            RemoteViews remote = WidgetRenderer.buildPreview(this, this.appWidgetId, options,
                    bounds);
            FrameLayout surface = new FrameLayout(this);
            surface.setClipToOutline(true);
            GradientDrawable background = new GradientDrawable();
            boolean previewDark = WidgetOptions.THEME_DARK.equals(options.theme)
                    || (!WidgetOptions.THEME_LIGHT.equals(options.theme) && this.dark);
            int alpha = Math.round(options.opacity * 2.55f);
            background.setColor(previewDark ? Color.argb(alpha, 0, 0, 0)
                    : Color.argb(alpha, 255, 255, 255));
            background.setCornerRadius(Ui.dp(this, 28.0f));
            surface.setBackground(background);
            // Use the application inflater so AppCompat does not substitute its ImageView;
            // RemoteViews reflection is intentionally restricted to framework widgets.
            View widget = remote.apply(getApplicationContext(), surface);
            disablePreviewActions(widget);
            surface.addView(widget, new FrameLayout.LayoutParams(-1, -1));

            int inset = Ui.dp(this, 8.0f);
            int maxWidth = Math.max(1, this.previewContainer.getWidth() - (2 * inset));
            int maxHeight = Math.max(1, this.previewContainer.getHeight() - (2 * inset));
            int width = Ui.dp(this, bounds.getInt("appWidgetMinWidth", 220));
            int height = Ui.dp(this, bounds.getInt("appWidgetMinHeight", 100));
            float scale = Math.min(1f, Math.min(maxWidth / (float) width, maxHeight / (float) height));
            surface.setScaleX(scale);
            surface.setScaleY(scale);
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, height,
                    Gravity.CENTER);
            this.previewContainer.removeAllViews();
            ImageView backdrop = new ImageView(this);
            backdrop.setImageResource(R.drawable.codex_meter_icon_bg);
            backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
            backdrop.setContentDescription(null);
            this.previewContainer.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));
            this.previewContainer.addView(surface, params);
        } catch (RuntimeException exception) {
            Log.w("CodexMeterPreview", "Unable to render widget preview", exception);
        }
    }

    private static void disablePreviewActions(View view) {
        view.setClickable(false);
        view.setLongClickable(false);
        view.setFocusable(false);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                disablePreviewActions(group.getChildAt(i));
            }
        }
    }

    private Bundle previewBounds() {
        Bundle bounds = new Bundle();
        int width = PREVIEW_WIDTHS[this.previewSize];
        int height = PREVIEW_HEIGHTS[this.previewSize];
        if (this.previewSize == 0) {
            width = WidgetRenderer.currentWidth(this, this.widgetSize);
            height = WidgetRenderer.currentHeight(this, this.widgetSize);
            SizeF hostSize = closestHostSize(width, height);
            if (hostSize != null) {
                width = (int) hostSize.getWidth();
                height = (int) hostSize.getHeight();
            } else {
                bounds.putInt("semAppWidgetColumnSpan", this.widgetSize.getInt("semAppWidgetColumnSpan"));
                bounds.putInt("semAppWidgetRowSpan", this.widgetSize.getInt("semAppWidgetRowSpan"));
            }
        }
        width = width > 0 ? width : 220;
        height = height > 0 ? height : 100;
        bounds.putInt("appWidgetMinWidth", width);
        bounds.putInt("appWidgetMinHeight", height);
        bounds.putInt("appWidgetMaxWidth", width);
        bounds.putInt("appWidgetMaxHeight", height);
        return bounds;
    }

    @SuppressWarnings("deprecation")
    private SizeF closestHostSize(int width, int height) {
        if (Build.VERSION.SDK_INT < 31) return null;
        List<SizeF> hostSizes = this.widgetSize.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES);
        if (hostSizes == null || hostSizes.size() > 8) return null;
        SizeF closest = null;
        float distance = Float.MAX_VALUE;
        for (SizeF size : hostSizes) {
            if (size == null || size.getWidth() <= 0 || size.getHeight() <= 0) continue;
            float difference = Math.abs(size.getWidth() - width) + Math.abs(size.getHeight() - height);
            if (difference < distance) {
                closest = size;
                distance = difference;
            }
        }
        return closest;
    }

    private void updateSliderVisuals() {
        if (this.opacityControl == null || this.opacitySlider == null
                || this.opacityControl.getVisibility() != View.VISIBLE) {
            return;
        }
        int[] ticks = {R.id.opacity_tick_0, R.id.opacity_tick_1, R.id.opacity_tick_2, R.id.opacity_tick_3};
        int level = Math.max(0, Math.min(ticks.length - 1, this.opacitySlider.getProgress()));
        String opacityLabel = "Opacity · " + WidgetOptionCatalog.OPACITY_VALUES[level] + "%";
        ((TextView) this.opacityControl.findViewById(R.id.opacity_label)).setText(opacityLabel);
        this.opacitySlider.setContentDescription(opacityLabel);
        for (int i = 0; i < ticks.length; i++) {
            this.opacityControl.findViewById(ticks[i]).setAlpha(i == level ? 0.0f : 1.0f);
        }
        View thumb = this.opacityControl.findViewById(R.id.opacity_thumb_visual);
        android.graphics.drawable.GradientDrawable thumbBackground =
                new android.graphics.drawable.GradientDrawable();
        thumbBackground.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        thumbBackground.setColor(dark ? 0xFF1F1F22 : 0xFFFCFCFF);
        thumbBackground.setStroke(Ui.dp(this, 2), Ui.accent(this, dark));
        thumb.setBackground(thumbBackground);
        thumb.post(() -> {
            View tick = this.opacityControl.findViewById(ticks[level]);
            thumb.setTranslationX(tick.getX() + (tick.getWidth() / 2.0f)
                    - (thumb.getWidth() / 2.0f));
        });
    }

    private void save() {
        AppPreferences.saveWidgetOptions(this, this.appWidgetId, currentOptions());
        AppPreferences.saveWidgetTapAction(this, this.appWidgetId, this.tapAction);
        WidgetRenderer.update(this, AppWidgetManager.getInstance(this), this.appWidgetId);
        setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                this.appWidgetId));
        Toast.makeText(this, "Widget updated.", Toast.LENGTH_SHORT).show();
        finish();
    }
}
