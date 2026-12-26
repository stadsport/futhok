package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

public class KeyboardStyleTest {
    private static final String MF = "src/materialflow/res/";

    @Test
    public void modeFollowsTheSystemOnlyWhenAsked() {
        assertTrue(KeyboardStyle.isLight("light", true));
        assertFalse(KeyboardStyle.isLight("dark", false));
        assertFalse(KeyboardStyle.isLight("black", false));
        assertTrue(KeyboardStyle.isLight("system", false));
        assertFalse(KeyboardStyle.isLight("system", true));
        // Unknown or missing: the default, dark.
        assertFalse(KeyboardStyle.isLight(null, false));
        assertFalse(KeyboardStyle.isLight("purple", false));
    }

    @Test
    public void surfaceIsLightDarkOrBlack() {
        assertEquals("light", KeyboardStyle.surface("light", true));
        assertEquals("dark", KeyboardStyle.surface("dark", false));
        assertEquals("black", KeyboardStyle.surface("black", false));
        assertEquals("light", KeyboardStyle.surface("system", false));
        assertEquals("dark", KeyboardStyle.surface("system", true));
        assertEquals("dark", KeyboardStyle.surface(null, false));
    }

    @Test
    public void unknownValuesFallBackToDefaults() {
        assertEquals("red", KeyboardStyle.accent("magenta"));
        assertEquals("the look before there were themes", "classic", KeyboardStyle.theme(null));
        assertEquals("classic", KeyboardStyle.theme("summer"));
        assertEquals("golden_age", KeyboardStyle.theme("golden_age"));
        assertEquals("teal", KeyboardStyle.accent("teal"));
        assertEquals(KeyboardStyle.FONT_DEFAULT, KeyboardStyle.font("comic_sans"));
        assertEquals("inter", KeyboardStyle.font("inter"));
        assertEquals(100, KeyboardStyle.labelPercent((String) null));
        assertEquals(100, KeyboardStyle.labelPercent("big"));
        assertEquals(120, KeyboardStyle.labelPercent("120"));
        assertEquals(KeyboardStyle.MIN_LABEL_PERCENT, KeyboardStyle.labelPercent("10"));
        assertEquals(KeyboardStyle.MAX_LABEL_PERCENT, KeyboardStyle.labelPercent("400"));
    }

    @Test
    public void bundledFontsAreThereWithTheirLicences() throws Exception {
        int bundled = 0;
        for (String font : KeyboardStyle.FONTS) {
            String asset = KeyboardStyle.fontAsset(font);
            if (asset == null) continue;
            bundled++;
            File f = new File("src/main/assets/" + asset);
            assertTrue(asset, f.isFile() && f.length() > 10_000);
            String family = f.getName().replaceAll("-.*", "");
            File licence = new File(f.getParentFile(), family + "-OFL.txt");
            assertTrue(licence.getPath(), new String(Files.readAllBytes(licence.toPath()))
                    .contains("SIL Open Font License, Version 1.1"));
        }
        assertEquals(5, bundled);
        assertNull(KeyboardStyle.fontAsset("roboto"));
    }

    @Test
    public void settingsListTheSameValuesAsTheCode() throws Exception {
        Map<String, List<String>> arrays = stringArrays(new File("src/main/res/values/flowtype_strings.xml"));
        assertEquals(Arrays.asList(KeyboardStyle.FONTS), arrays.get("flow_key_font_values"));
        assertEquals(Arrays.asList(KeyboardStyle.ACCENTS), arrays.get("flow_accent_values"));
        assertEquals(Arrays.asList("system", "light", "dark", "black"), arrays.get("flow_theme_mode_values"));
        assertEquals(arrays.get("flow_key_font_values").size(), arrays.get("flow_key_font_names").size());
        assertEquals(Arrays.asList(KeyboardStyle.THEMES), arrays.get("flow_theme_values"));
        assertEquals(arrays.get("flow_theme_values").size(), arrays.get("flow_theme_names").size());
        assertEquals(arrays.get("flow_accent_values").size(), arrays.get("flow_accent_names").size());
        assertEquals(arrays.get("flow_label_size_values").size(), arrays.get("flow_label_size_names").size());
        assertTrue(arrays.get("flow_label_size_values").contains("100"));
        for (String v : arrays.get("flow_label_size_values")) {
            assertEquals(Integer.parseInt(v), KeyboardStyle.labelPercent(v));
        }
    }

    @Test
    public void everyAccentHasBothShades() throws Exception {
        Element root = parse(new File(MF + "values/materialflow_overlays.xml"));
        NodeList styles = root.getElementsByTagName("style");
        Map<String, Integer> items = new HashMap<>();
        for (int i = 0; i < styles.getLength(); i++) {
            Element s = (Element) styles.item(i);
            items.put(s.getAttribute("name"), s.getElementsByTagName("item").getLength());
        }
        for (String accent : KeyboardStyle.ACCENTS) {
            String name = Character.toUpperCase(accent.charAt(0)) + accent.substring(1);
            for (String mode : new String[] {"Dark", "Light"}) {
                assertEquals(name + "." + mode, Integer.valueOf(3), items.get("FlowAccent." + name + "." + mode));
            }
        }
        assertNotNull(items.get("FlowSurface.Black"));
    }

    @Test
    public void themeDrawablesUseTheAccentNotAFixedRed() throws Exception {
        File[] files = new File(MF + "drawable").listFiles();
        assertNotNull(files);
        for (File f : files) {
            String xml = new String(Files.readAllBytes(f.toPath())).toUpperCase();
            assertFalse(f.getName() + ": Android can't load a selector with a theme colour as a drawable",
                    xml.contains("ANDROID:DRAWABLE=\"?ATTR"));
            // Shadows are the only fixed colour; the rest comes from the theme.
            assertFalse(f.getName(), xml.replaceAll("#(26|40|1F)000000", "").matches("(?s).*\"#[0-9A-F]{6,8}\".*"));
        }
    }

    /** Each predefined theme's variants: "GoldenAge.Dark" to its colours, without "flow". */
    private static Map<String, Map<String, Integer>> themes() throws Exception {
        Map<String, Map<String, Integer>> out = new HashMap<>();
        NodeList styles = parse(new File(MF + "values/materialflow_flowthemes.xml")).getElementsByTagName("style");
        for (int i = 0; i < styles.getLength(); i++) {
            Element s = (Element) styles.item(i);
            out.put(s.getAttribute("name").substring("FlowTheme.".length()), colours(s));
        }
        return out;
    }

    private static Map<String, Integer> colours(Element style) {
        Map<String, Integer> out = new HashMap<>();
        NodeList items = style.getElementsByTagName("item");
        for (int j = 0; j < items.getLength(); j++) {
            Element item = (Element) items.item(j);
            String value = item.getTextContent().trim();
            if (!value.startsWith("#")) continue;
            out.put(item.getAttribute("name").replaceFirst("^flow", ""), value.length() == 7
                    ? 0xFF000000 | Integer.parseInt(value.substring(1), 16)
                    : (int) Long.parseLong(value.substring(1), 16));
        }
        return out;
    }

    @Test
    public void everyThemeHasEveryColourInBothVariants() throws Exception {
        java.util.Set<String> all = new java.util.TreeSet<>();
        NodeList attrs = parse(new File("src/main/res/values/flowtype_attrs.xml")).getElementsByTagName("attr");
        for (int i = 0; i < attrs.getLength(); i++) {
            Element a = (Element) attrs.item(i);
            if (a.getAttribute("format").equals("color")) all.add(a.getAttribute("name").replaceFirst("^flow", ""));
        }
        java.util.Set<String> variants = new java.util.TreeSet<>();
        for (String theme : KeyboardStyle.THEMES) {
            if (theme.equals(KeyboardStyle.THEME_CLASSIC)) continue;
            StringBuilder name = new StringBuilder();
            for (String word : theme.split("_")) name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            variants.add(name + ".Dark");
            variants.add(name + ".Light");
        }
        Map<String, Map<String, Integer>> themes = themes();
        assertEquals(variants, new java.util.TreeSet<>(themes.keySet()));
        for (String v : variants) assertEquals(v, all, new java.util.TreeSet<>(themes.get(v).keySet()));
        for (String v : variants) {
            assertEquals(v, v.endsWith("Light"), luminance(themes.get(v).get("Keyboard")) > 0.4);
        }
    }

    @Test
    public void themesCanBeRead() throws Exception {
        for (Map.Entry<String, Map<String, Integer>> theme : themes().entrySet()) {
            String name = theme.getKey();
            Map<String, Integer> c = theme.getValue();
            for (String board : new String[] {"Background", "Keyboard", "Card"}) {
                contrast(name, c, "Text", board, 7);
                contrast(name, c, "TextTyped", board, 4.5);
                contrast(name, c, "TextDim", board, 4.5);
            }
            contrast(name, c, "Accent", "Background", 3);
            final Map<String, Integer> red = new java.util.HashMap<>(c);
            red.put("Warning", KeyboardStyle.isLightColor(c.get("Background"))
                    ? KeyboardStyle.WARNING_ON_LIGHT : KeyboardStyle.WARNING_ON_DARK);
            contrast(name, red, "Warning", "Background", 3);
            contrast(name, c, "OnAccent", "Accent", 3.9); // as white on the classic red
            contrast(name, c, "KeyText", "Key", 7);
            contrast(name, c, "KeyTextFn", "KeyFn", 4.5);
            contrast(name, c, "KeyTextDim", "Key", 4.5);
            contrast(name, c, "KeyTextHint", "Key", 2.5); // dim on purpose
            contrast(name, c, "KeyText", "KeyPressed", 4.5);
            contrast(name, c, "KeyText", "KeyAccentSoft", 4.5);
            contrast(name, c, "KeyAccent", "Key", 3);
            contrast(name, c, "KeyAccent", "KeyFn", 3);
            contrast(name, c, "AccentBorder", "KeyFn", 3);
            contrast(name, c, "OnKeyAccent", "KeyAccent", 3.9);
        }
    }

    private static void contrast(String theme, Map<String, Integer> c, String front, String back, double least) {
        double a = luminance(c.get(front)), b = luminance(c.get(back));
        double ratio = (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
        assertTrue(String.format("%s: %s on %s is %.2f, not %.1f", theme, front, back, ratio, least), ratio >= least);
    }

    /** WCAG's relative luminance. */
    private static double luminance(int colour) {
        double[] weights = {0.2126, 0.7152, 0.0722};
        double sum = 0;
        for (int i = 0; i < 3; i++) {
            double x = ((colour >> (16 - 8 * i)) & 0xFF) / 255.0;
            sum += weights[i] * (x <= 0.03928 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4));
        }
        return sum;
    }

    /** The classic theme is Material Flow itself: docs/STYLE.md's table of the keyboard's colours. */
    @Test
    public void classicThemeMatchesTheStyleGuide() throws Exception {
        String style = new String(Files.readAllBytes(new File("../docs/STYLE.md").toPath()));
        Map<String, String> roles = new HashMap<>();
        roles.put("Backdrop", "Keyboard");
        roles.put("Letter key", "Key");
        roles.put("Function key (shift, delete, ?123)", "KeyFn");
        roles.put("Key outline", "KeyBorder");
        roles.put("Key pressed", "KeyPressed");
        roles.put("Accent (highlight, gesture trail)", "Accent");
        roles.put("Action key outline", "AccentBorder");
        roles.put("Key text", "KeyText");
        roles.put("Function key text", "KeyTextFn");
        roles.put("Secondary text (suggestions, space label)", "TextDim");
        NodeList styles = parse(new File(MF + "values/materialflow_themes.xml")).getElementsByTagName("style");
        int checked = 0;
        for (int i = 0; i < styles.getLength(); i++) {
            Element s = (Element) styles.item(i);
            boolean dark = s.getAttribute("name").equals("KeyboardTheme.LXX_Dark");
            if (!dark && !s.getAttribute("name").equals("KeyboardTheme.LXX_Light")) continue;
            Map<String, Integer> c = colours(s);
            for (Map.Entry<String, String> role : roles.entrySet()) {
                String colour = String.format("#%06X", c.get(role.getValue()) & 0xFFFFFF);
                String row = "| " + role.getKey() + " | " + (dark ? "" : "#[0-9A-F]{6} | ") + colour + " |";
                assertTrue(row, java.util.regex.Pattern.compile(
                        row.replaceAll("[|()?]", "\\\\$0")).matcher(style).find());
                checked++;
            }
        }
        assertEquals(2 * roles.size(), checked);
    }

    @Test
    public void blendsLikeAPaintAtThatStrength() {
        assertEquals("the layout editor's selected key in red", 0xFF4A2423, KeyboardStyle.blend(0xFFE53935, 0xFF1E1E1E, 0.22f));
        assertEquals(0xFF102030, KeyboardStyle.blend(0xFFFFFFFF, 0xFF102030, 0f));
        assertEquals(0xFFFFFFFF, KeyboardStyle.blend(0xFFFFFFFF, 0xFF102030, 1f));
    }

    private static Element parse(File f) throws Exception {
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).getDocumentElement();
    }

    private static Map<String, List<String>> stringArrays(File f) throws Exception {
        NodeList arrays = parse(f).getElementsByTagName("string-array");
        Map<String, List<String>> out = new HashMap<>();
        for (int i = 0; i < arrays.getLength(); i++) {
            Element a = (Element) arrays.item(i);
            NodeList items = a.getElementsByTagName("item");
            List<String> values = new ArrayList<>();
            for (int j = 0; j < items.getLength(); j++) values.add(items.item(j).getTextContent().trim());
            out.put(a.getAttribute("name"), values);
        }
        return out;
    }

    /** Labels follow a key's area; the numbers are the Fold7's, with the owner's keyboard sizes. */
    @Test
    public void labelsAreSmallerOnTallNarrowKeys() {
        final float inner = 146 * KeyboardStyle.labelShapeScale(110, 146);
        final float outer = 164 * KeyboardStyle.labelShapeScale(84, 164);
        assertEquals("the inner screen stays as it was", 146f, inner, 0f);
        assertEquals("as much smaller as the square root of the area", Math.sqrt(84 * 164.0 / (110 * 146)), outer / inner, 0.01);
        assertEquals("wide keys keep the theme's size", 1f, KeyboardStyle.labelShapeScale(200, 100), 0f);
        assertEquals(1f, KeyboardStyle.labelShapeScale(0, 100), 0f);
    }
}
