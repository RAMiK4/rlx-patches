/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.glass;

import static app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle.dp;
import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;
import android.content.res.ColorStateList;
import android.preference.Preference;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.SeekBar;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;

/**
 * A setting with a slider under its title. The summary shows the value and is updated while the slider moves; the
 * value is saved when it is released.
 */
@SuppressWarnings("deprecation")
public final class GlassSliderPreference extends Preference {
    private static final String TAG_SLIDER = "rlx_glass_slider";

    private final GlassSettings.Range setting;
    /** Name of the string with the unit, such as "%1$d dp". */
    private final String unit;
    private int value;

    public GlassSliderPreference(Context context, String title, GlassSettings.Range setting, String unit) {
        super(context);
        this.setting = setting;
        this.unit = unit;
        setKey(setting.key);
        setPersistent(false);
        setTitle(title);
        value = setting.get();
    }

    @Override
    public CharSequence getSummary() {
        final String text = String.format(str(unit), value);
        return value == setting.normal ? String.format(str("piko_rlx_glass_default"), text) : text;
    }

    @Override
    protected View onCreateView(ViewGroup parent) {
        final Context context = getContext();
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(InstagramPreferenceStyle.backgroundColor());
        root.addView(InstagramPreferenceStyle.createPreferenceView(context, InstagramPreferenceStyle.TRAILING_NONE),
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        SeekBar slider = new SeekBar(context);
        slider.setTag(TAG_SLIDER);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 40));
        params.bottomMargin = dp(context, 8);
        root.addView(slider, params);
        return root;
    }

    @Override
    protected void onBindView(View view) {
        final View row = ((ViewGroup) view).getChildAt(0);
        InstagramPreferenceStyle.bindText(this, row);

        SeekBar slider = view.findViewWithTag(TAG_SLIDER);
        // A row is used again for another slider: its listener must not see the value of this one as a change.
        slider.setOnSeekBarChangeListener(null);
        slider.setMax(setting.max - setting.min);
        slider.setProgress(value - setting.min);
        slider.setEnabled(isEnabled());
        slider.setContentDescription(getTitle());
        final int color = isEnabled()
                ? InstagramPreferenceStyle.primaryTextColor()
                : InstagramPreferenceStyle.disabledTextColor();
        slider.setThumbTintList(ColorStateList.valueOf(color));
        slider.setProgressTintList(ColorStateList.valueOf(color));
        slider.setProgressBackgroundTintList(
                ColorStateList.valueOf(InstagramPreferenceStyle.secondaryTextColor()));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean tracking;

            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                value = setting.clamp(setting.min + progress);
                InstagramPreferenceStyle.bindText(GlassSliderPreference.this, row);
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
        if (setting.get() != value) SharedPref.setStringPref(setting.key, Integer.toString(value));
    }
}
