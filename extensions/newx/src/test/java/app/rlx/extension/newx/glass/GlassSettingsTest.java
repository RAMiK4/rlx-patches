/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.newx.glass;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.rlx.extension.piko.settings.SettingsSlider;

public class GlassSettingsTest {
    private static final GlassSettings.Range[] RANGES = {
            GlassSettings.NAVIGATION_BLUR, GlassSettings.NAVIGATION_TINT, GlassSettings.NAVIGATION_HEIGHT,
            GlassSettings.NAVIGATION_GAP, GlassSettings.MENU_BLUR, GlassSettings.MENU_TINT,
    };

    @Test
    public void valuesAreCorrected() {
        SettingsSlider blur = GlassSettings.MENU_BLUR;
        assertEquals(12, blur.parse(" 12 "));
        assertEquals(40, blur.parse("900"));
        assertEquals(0, blur.parse("-5"));
        assertEquals(30, blur.parse("x"));
        assertEquals(30, blur.parse(null));
        assertNull(blur.errorMessage("x"));
    }

    /** The patches repeat the ID and the default value of each slider and name its class. */
    @Test
    public void patchesMatchTheRanges() throws Exception {
        String patches = read("app/crimera/patches/newx/misc/featureflags/GlassNavigationBarPatch.kt")
                + read("app/rlx/patches/newx/glassmenus/GlassMenusPatch.kt");
        Matcher sliders = Pattern.compile("glassSlider\\(\\s*id = \"([^\"]+)\",\\s*title = \"[^\"]+\",\\s*"
                + "order = \\d+,\\s*defaultValue = (\\d+),\\s*range = \"(\\w+)\"").matcher(patches);
        int count = 0;
        while (sliders.find()) {
            count++;
            // As the settings make it from the descriptor.
            GlassSettings.Range range = (GlassSettings.Range) Class
                    .forName(GlassSettings.class.getName() + "$" + sliders.group(3))
                    .getDeclaredConstructor().newInstance();
            assertEquals(range.id, sliders.group(1));
            assertEquals(range.id, range.normal, Integer.parseInt(sliders.group(2)));
        }
        assertEquals(RANGES.length, count);
    }

    private static String read(String path) throws Exception {
        File root = new File("").getAbsoluteFile();
        while (root != null && !new File(root, "apps/x").isDirectory()) root = root.getParentFile();
        assertNotNull(root);
        File file = new File(root, "apps/x/src/main/kotlin/" + path);
        assertTrue(file.toString(), file.isFile());
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }
}
