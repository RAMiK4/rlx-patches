/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.morphe.extension.crimera.settings;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.preference.Preference;
import android.preference.PreferenceGroup;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.crimera.theme.PikoTheme;
import app.rlx.extension.piko.settings.SettingsSlider;

/**
 * RLX: sections and sliders of the settings. In the package of Piko's settings for the look of their rows; the
 * renderer calls it in the places marked RLX.
 */
@SuppressWarnings("deprecation")
final class RlxSettings {
    /** A group with an ID that ends so is shown in the page of its parent, below a header with its title. */
    private static final String SECTION_SUFFIX = "_section";
    /** Room for the order of the children of a section. */
    private static final int SECTION_ORDER = 10_000;

    /** If a slider was changed whose setting needs a restart, which is offered when the page is left. */
    private static boolean restartNeeded;

    private RlxSettings() {
    }

    static boolean isSection(SettingsNode.Group group) {
        return group.id.endsWith(SECTION_SUFFIX);
    }

    /**
     * Adds a header and the settings of a section. If its first setting is a switch, the others are only available
     * while it is on.
     */
    static void addSection(Activity activity, Context context, PreferenceGroup parent, SettingsNode.Group section) {
        final int order = section.order * SECTION_ORDER;
        Preference header = new Header(context);
        header.setTitle(section.title.toString());
        header.setOrder(order);
        parent.addPreference(header);

        String switchKey = null;
        List<Preference> dependents = new ArrayList<>();
        for (SettingsNode child : section.children) {
            if (!child.visible || !(child instanceof SettingsNode.Item item)) continue;
            Preference preference = SettingsRenderer.item(activity, context, item);
            preference.setOrder(order + 1 + child.order);
            parent.addPreference(preference);
            if (switchKey != null) {
                dependents.add(preference);
            } else if (item instanceof SettingsNode.Toggle && dependents.isEmpty()) {
                switchKey = item.id;
            }
        }
        // The switch is found by its key, so it must be on the page before.
        for (Preference dependent : dependents) {
            dependent.setDependency(switchKey);
        }
    }

    /**
     * @return The slider of a text setting, or null if the setting is a text field.
     */
    @Nullable
    static Preference sliderOrNull(Activity activity, Context context, SettingsNode.TextInput item) {
        final String descriptor = item.validatorClassDescriptor;
        if (descriptor == null) return null;
        try {
            return SettingsRenderer.instantiateValidator(activity, descriptor) instanceof SettingsSlider range
                    ? new Slider(activity, context, item, range) : null;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            SettingsLog.exception(() -> "Slider failed: " + item.id, ex);
            return null;
        }
    }

    /**
     * A page of the settings was closed: offers the restart once for all sliders changed there.
     */
    static void onPageClosed(@Nullable Activity activity) {
        if (!restartNeeded || activity == null || activity.isFinishing() || activity.isChangingConfigurations()) return;
        restartNeeded = false;
        activity.getWindow().getDecorView().post(() -> {
            if (!activity.isFinishing() && !activity.isDestroyed()) SettingsRenderer.showRestartDialog(activity);
        });
    }

    private static final class Header extends Preference {
        Header(Context context) {
            super(context);
            setPersistent(false);
            setSelectable(false);
        }

        @Override
        protected View onCreateView(ViewGroup parent) {
            Context context = getContext();
            TextView title = SettingsUi.summaryText(context);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            title.setTypeface(PikoTheme.typeface(context, Typeface.DEFAULT), Typeface.BOLD);
            title.setTextColor(PikoTheme.primaryAccent(context));
            title.setPadding(PikoTheme.dpToPx(context, 24), PikoTheme.dpToPx(context, 20),
                    PikoTheme.dpToPx(context, 24), PikoTheme.dpToPx(context, 4));
            title.setAccessibilityHeading(true);
            title.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return title;
        }

        @Override
        protected void onBindView(View view) {
            ((TextView) view).setText(getTitle());
        }
    }

    /**
     * A setting with a slider below its title. The summary shows the value and is updated while the slider moves;
     * the value is saved when it is released.
     */
    static final class Slider extends Preference {
        private static final String TAG_SLIDER = "rlx_slider";

        private final Activity activity;
        private final SettingsNode.TextInput item;
        private final SettingsSlider range;
        /** Draws the title and the summary as the other rows. */
        private final Preference row;
        private int value;
        /** Offers the restart after every change, for a page that is not left, such as the search results. */
        boolean restartAtOnce;

        private Slider(Activity activity, Context context, SettingsNode.TextInput item, SettingsSlider range) {
            super(context);
            this.activity = activity;
            this.item = item;
            this.range = range;
            row = new PikoPreferenceStyle.Action(context);
            setPersistent(false);
            value = range.parse(item.setting.get());
        }

        @Override
        public CharSequence getSummary() {
            final String text = range.valueText(value);
            final CharSequence summary = super.getSummary();
            return summary == null || summary.length() == 0
                    ? text : new android.text.SpannableStringBuilder(text).append('\n').append(summary);
        }

        private void bindRow(View view) {
            row.setTitle(getTitle());
            row.setSummary(getSummary());
            row.setEnabled(isEnabled());
            row.getView(view, null);
        }

        @Override
        protected View onCreateView(ViewGroup parent) {
            final Context context = getContext();
            LinearLayout root = new LinearLayout(context);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            View text = row.getView(null, root);
            text.setBackground(null);
            root.addView(text, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

            SeekBar slider = new SeekBar(context);
            slider.setTag(TAG_SLIDER);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, PikoTheme.dpToPx(context, 40));
            params.setMarginStart(PikoTheme.dpToPx(context, 8));
            params.setMarginEnd(PikoTheme.dpToPx(context, 8));
            params.bottomMargin = PikoTheme.dpToPx(context, 4);
            root.addView(slider, params);
            return root;
        }

        @Override
        protected void onBindView(View view) {
            final View text = ((ViewGroup) view).getChildAt(0);
            bindRow(text);

            final Context context = getContext();
            SeekBar slider = view.findViewWithTag(TAG_SLIDER);
            // A row is used again for another slider: its listener must not see the value of this one as a change.
            slider.setOnSeekBarChangeListener(null);
            slider.setMax(range.max - range.min);
            slider.setProgress(value - range.min);
            slider.setEnabled(isEnabled());
            slider.setContentDescription(getTitle());
            final ColorStateList color = ColorStateList.valueOf(isEnabled()
                    ? PikoTheme.primaryAccent(context)
                    : PikoTheme.blend(PikoPreferenceStyle.backgroundColor(context),
                            PikoTheme.secondaryText(context), 0.45f));
            slider.setThumbTintList(color);
            slider.setProgressTintList(color);
            slider.setProgressBackgroundTintList(ColorStateList.valueOf(PikoTheme.secondaryText(context)));
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                private boolean tracking;

                @Override
                public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    if (!fromUser) return;
                    value = range.clamp(range.min + progress);
                    bindRow(text);
                    // Keys and accessibility services move the slider without a touch.
                    if (!tracking) save();
                }

                @Override
                public void onStartTrackingTouch(SeekBar bar) {
                    tracking = true;
                }

                @Override
                public void onStopTrackingTouch(SeekBar bar) {
                    tracking = false;
                    save();
                }
            });
        }

        private void save() {
            if (range.parse(item.setting.get()) == value) return;
            item.setting.save(Integer.toString(value));
            if (!item.setting.rebootApp) return;
            if (restartAtOnce) {
                SettingsRenderer.showRestartDialog(activity);
            } else {
                restartNeeded = true;
            }
        }
    }
}
