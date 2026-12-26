package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import org.junit.Test;

/** The settings screen is titled Futhok, not upstream's "Android Keyboard Settings (AOSP)". */
public class AppNameTest {
    @Test
    public void settingsScreenIsTitledFuthok() throws Exception {
        String manifest = new String(Files.readAllBytes(new File("src/main/AndroidManifest.xml").toPath()), "UTF-8");
        assertTrue(manifest.contains("android:label=\"@string/flow_settings_title\""));
        assertTrue(!manifest.contains("@string/english_ime_settings"));

        String strings = new String(Files.readAllBytes(new File("src/main/res/values/flowtype_strings.xml").toPath()), "UTF-8");
        assertTrue(strings.contains(
                "<string name=\"flow_settings_title\" translatable=\"false\">Futhok</string>"));
        assertEquals(1, strings.split("name=\"flow_settings_title\"", -1).length - 1);
    }

    /** The app was called FlowType until 2026-12-23. Only code and stored files still say so. */
    @Test
    public void theOldNameIsNotShownAnywhere() throws Exception {
        for (String file : new String[] {"../app/src/main/res/values/strings.xml",
                "../settings/src/main/res/values/strings.xml", "src/main/res/values/flowtype_strings.xml"}) {
            String xml = new String(Files.readAllBytes(new File(file).toPath()), "UTF-8").replaceAll("(?s)<!--.*?-->", "");
            assertTrue(file, !xml.contains("FlowType"));
        }
    }
}
