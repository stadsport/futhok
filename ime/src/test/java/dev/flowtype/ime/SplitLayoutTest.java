package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Checks the geometry of FlowType's split layout (src/flowlayout/res). In every split row each
 * key lies wholly in the left half (0-40% of the width) or the right half (60-100%), the gap
 * between the halves is at least 20%, both halves have keys, and the row fits in 100%.
 */
public class SplitLayoutTest {
    private static final String NS = "http://schemas.android.com/apk/res-auto";
    private static final double LEFT_LIMIT = 40.0;
    private static final double RIGHT_LIMIT = 60.0;
    private static final double MIN_GAP = 20.0;
    private static final double EPS = 0.001;
    private static final File UPSTREAM_XML = new File("../third_party/latinime/java/res/xml");

    /** An included file: FlowType's own, or else upstream's. */
    private static File plain(final String name) {
        final File own = new File("src/flowlayout/res/xml", name);
        return own.exists() ? own : new File(UPSTREAM_XML, name);
    }

    @Test
    public void portraitLetters() throws Exception {
        assertEquals(4, checkFiles("xml-sw600dp", "rows_qwerty.xml", "row_qwerty4.xml"));
    }

    @Test
    public void landscapeLetters() throws Exception {
        assertEquals(4, checkFiles("xml-sw600dp-land", "rows_qwerty.xml", "row_qwerty4.xml"));
    }

    /** A phone on its side, or a handheld console: the same halves as on the wide screens. */
    @Test
    public void aPhoneOnItsSide() throws Exception {
        assertEquals(4, checkFiles("xml-land", "rows_qwerty.xml", "row_qwerty4.xml"));
        assertEquals(4, checkFiles("xml-land", "rows_spanish.xml", "row_qwerty4.xml"));
        assertEquals(4, checkFiles("xml-land", "rows_symbols.xml"));
        assertEquals(4, checkFiles("xml-land", "rows_symbols_shift.xml"));
        assertEquals(1, checkFiles("xml-land", "row_flow_numbers.xml"));
        for (final String file : new String[] {"rows_qwerty.xml", "rows_spanish.xml", "row_qwerty4.xml",
                "rows_symbols.xml", "rows_symbols_shift.xml", "row_flow_numbers.xml"}) {
            final String wide = new File("src/flowlayout/res/xml-sw600dp-land", file).exists()
                    ? "xml-sw600dp-land" : "xml-sw600dp";
            assertEquals(file + " has the wide screens' split", splitCases(wide, file), splitCases("xml-land", file));
            // And not their regular layout, which has keys the phone's doesn't.
            assertTrue(file, !text("xml-land", file).contains("9.0%p\" />\n                <Key\n                    latin:keyStyle=\"deleteKeyStyle\"\n                    latin:keyWidth=\"fillRight\" />\n            </default>"));
        }
        assertTrue("upright it is the phone's own", !new File("src/flowlayout/res/xml/rows_qwerty.xml").exists());
    }

    private static String text(final String folder, final String file) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(
                new File("src/flowlayout/res/" + folder, file).toPath()), "UTF-8");
    }

    /** The split cases of a file, as written. */
    private static List<String> splitCases(final String folder, final String file) throws Exception {
        final String xml = text(folder, file);
        final List<String> out = new ArrayList<>();
        int at = 0;
        while ((at = xml.indexOf("latin:isSplitLayout=\"true\"", at)) >= 0) {
            // Up to the default that goes with it: the next one at the case's own depth.
            int depth = 1, i = at;
            while (depth > 0) {
                final int open = xml.indexOf("<case", i), close = xml.indexOf("</case>", i);
                if (open >= 0 && open < close) {
                    depth++;
                    i = open + 5;
                } else {
                    depth--;
                    i = close + 7;
                }
            }
            out.add(xml.substring(at, i));
            at = i;
        }
        return out;
    }

    @Test
    public void spanishLetters() throws Exception {
        assertEquals(4, checkFiles("xml-sw600dp", "rows_spanish.xml", "row_qwerty4.xml"));
        assertEquals(4, checkFiles("xml-sw600dp-land", "rows_spanish.xml", "row_qwerty4.xml"));
    }

    /** ñ is in the right half's middle row, and the top row is where English has it. */
    @Test
    public void spanishHasItsOwnLetter() throws Exception {
        final String xml = new String(java.nio.file.Files.readAllBytes(
                new File("src/flowlayout/res/xml-sw600dp/rows_spanish.xml").toPath()), "UTF-8");
        assertTrue(xml.contains("keyspec_spanish_row2_10"));
        assertEquals(splitRowKeys("rows_qwerty.xml"), splitRowKeys("rows_spanish.xml"));
    }

    @Test
    public void numberRowLinesUpWithTheLetters() throws Exception {
        for (final String folder : new String[] {"xml", "xml-sw600dp"}) {
            final NodeList keys = parse(new File("src/flowlayout/res/" + folder + "/row_flow_numbers.xml"))
                    .getElementsByTagName("Key");
            for (int i = 0; i < keys.getLength(); i++) {
                assertEquals("!text/keyspec_symbols_" + "1234567890".charAt(i % 10),
                        ((Element) keys.item(i)).getAttributeNS(NS, "keySpec"));
            }
            assertEquals(folder, folder.equals("xml") ? 10 : 20, keys.getLength());
        }
        assertEquals(splitRowKeys("rows_qwerty.xml"), splitRowKeys("row_flow_numbers.xml"));
    }

    /** Where the keys of a file's first split row are. */
    private List<String> splitRowKeys(final String file) throws Exception {
        final Element root = parse(new File("src/flowlayout/res/xml-sw600dp/" + file));
        final NodeList cases = root.getElementsByTagName("case");
        final List<double[]> keys = new ArrayList<>();
        layOut(file, children((Element) cases.item(0)), 0, 0, keys);
        final List<String> out = new ArrayList<>();
        for (final double[] k : keys) out.add(String.format("%.2f-%.2f", k[0], k[1]));
        assertEquals(file, 10, out.size());
        return out;
    }

    /** A bare "%" in a list of popup keys is a placeholder, and the key goes missing. */
    @Test
    public void passwordFieldsGetAllTenSymbols() throws Exception {
        for (final String file : new String[] {"key_password_symbol.xml", "key_emoji.xml"}) {
            final NodeList keys = parse(new File("src/flowlayout/res/xml/" + file)).getElementsByTagName("Key");
            int found = 0;
            for (int i = 0; i < keys.getLength(); i++) {
                final Element key = (Element) keys.item(i);
                if (!key.getAttributeNS(NS, "keySpec").equals("!")) continue;
                found++;
                assertEquals("!fixedColumnOrder!5,@,#,$,\\\\%,&,*,-,_,+,\\?", key.getAttributeNS(NS, "moreKeys"));
            }
            assertEquals(file, 1, found);
        }
    }

    @Test
    public void symbols() throws Exception {
        assertEquals(4, checkFiles("xml-sw600dp", "rows_symbols.xml"));
    }

    @Test
    public void moreSymbols() throws Exception {
        assertEquals(4, checkFiles("xml-sw600dp", "rows_symbols_shift.xml"));
    }

    @Test
    public void symbolsMiddleRowSitsWhereTheLettersDo() throws Exception {
        // The letters: half a key in on the left, and on the right from 60.4%, where the second g is.
        for (final String file : new String[] {"rows_symbols.xml", "rows_symbols_shift.xml"}) {
            final Element root = parse(new File("src/flowlayout/res/xml-sw600dp/" + file));
            final NodeList cases = root.getElementsByTagName("case");
            Element middle = null;
            for (int i = 0; i < cases.getLength() && middle == null; i++) {
                final Element c = (Element) cases.item(i);
                if (!"true".equals(c.getAttributeNS(NS, "isSplitLayout"))) continue;
                int row = 0;
                for (final Element child : children(c)) {
                    if (child.getTagName().equals("Row") && row++ == 1) middle = child;
                }
            }
            final NodeList spacers = middle.getElementsByTagName("Spacer");
            assertEquals(file, 2, spacers.getLength());
            assertEquals(file, 3.6, percent(((Element) spacers.item(0)).getAttributeNS(NS, "keyWidth")), EPS);
            // 3.6 + five keys of 7.2 + 20.8 = 60.4
            assertEquals(file, 20.8, percent(((Element) spacers.item(1)).getAttributeNS(NS, "keyWidth")), EPS);
        }
    }

    @Test
    public void rightHalfRepeatsGAndV() throws Exception {
        final Element root = parse(new File("src/flowlayout/res/xml-sw600dp/rows_qwerty.xml"));
        int g = 0, v = 0;
        final NodeList keys = root.getElementsByTagName("Key");
        for (int i = 0; i < keys.getLength(); i++) {
            final String spec = ((Element) keys.item(i)).getAttributeNS(NS, "keySpec");
            if (spec.equals("g")) g++;
            if (spec.equals("v")) v++;
        }
        assertEquals("extra g keys", 1, g);
        assertEquals("extra v keys", 1, v);
    }

    /** Checks every split row in the files and returns how many there were. */
    private int checkFiles(final String folder, final String... files) throws Exception {
        int rows = 0;
        for (final String file : files) {
            final Element root = parse(new File("src/flowlayout/res/" + folder + "/" + file));
            final NodeList cases = root.getElementsByTagName("case");
            for (int i = 0; i < cases.getLength(); i++) {
                final Element c = (Element) cases.item(i);
                if (!"true".equals(c.getAttributeNS(NS, "isSplitLayout"))) continue;
                final List<Element> innerRows = new ArrayList<>();
                for (final Element child : children(c)) {
                    if (child.getTagName().equals("Row")) innerRows.add(child);
                }
                if (innerRows.isEmpty()) {
                    checkRow(folder + "/" + file + " row " + (++rows), c, 0);
                } else {
                    for (final Element r : innerRows) {
                        checkRow(folder + "/" + file + " row " + (++rows), r,
                                percent(r.getAttributeNS(NS, "keyWidth")));
                    }
                }
            }
        }
        return rows;
    }

    /** Lays the row's keys out left to right and checks which half each one falls in. */
    private void checkRow(final String name, final Element row, final double defaultWidth)
            throws Exception {
        final List<double[]> keys = new ArrayList<>();
        final double end = layOut(name, children(row), defaultWidth, 0, keys);
        assertTrue(name + ": row overflows (" + end + "%)", end <= 100 + EPS);
        double leftEnd = 0, rightStart = 100;
        int left = 0, right = 0;
        for (final double[] k : keys) {
            if (k[1] <= LEFT_LIMIT + EPS) {
                left++;
                leftEnd = Math.max(leftEnd, k[1]);
            } else if (k[0] >= RIGHT_LIMIT - EPS) {
                right++;
                rightStart = Math.min(rightStart, k[0]);
            } else {
                throw new AssertionError(name + ": a key spans the gap, " + k[0] + "-" + k[1] + "%");
            }
        }
        assertTrue(name + ": no left half", left > 0);
        assertTrue(name + ": no right half", right > 0);
        assertTrue(name + ": gap " + (rightStart - leftEnd) + "%", rightStart - leftEnd >= MIN_GAP - EPS);
    }

    /** Adds each key's [start, end] to {@code keys}; returns the x after the last item. */
    private double layOut(final String name, final List<Element> items, final double defaultWidth,
            double x, final List<double[]> keys) throws Exception {
        for (final Element item : items) {
            final String tag = item.getTagName();
            if (tag.equals("switch")) {
                // Every branch must lay out the same; check each, record the first.
                Double after = null;
                for (final Element branch : children(item)) {
                    final List<double[]> branchKeys = new ArrayList<>();
                    final double end = layOut(name, children(branch), defaultWidth, x, branchKeys);
                    if (after == null) {
                        after = end;
                        keys.addAll(branchKeys);
                    } else {
                        assertEquals(name + ": switch branches differ", after, end, EPS);
                    }
                }
                x = after;
                continue;
            }
            final String xPos = item.getAttributeNS(NS, "keyXPos");
            if (!xPos.isEmpty()) x = percent(xPos);
            final String w = item.getAttributeNS(NS, "keyWidth");
            final double keyWidth = w.equals("fillRight") ? 100 - x
                    : w.isEmpty() ? defaultWidth : percent(w);
            final int count = tag.equals("include") ? keysIn(item.getAttributeNS(NS, "keyboardLayout")) : 1;
            for (int i = 0; i < count; i++) {
                if (!tag.equals("Spacer")) keys.add(new double[] {x, x + keyWidth});
                x += keyWidth;
            }
        }
        return x;
    }

    /** Number of keys in an included layout file (1 for single-key files). */
    private int keysIn(final String layout) throws Exception {
        final File file = plain(layout.replace("@xml/", "") + ".xml");
        final int keys = parse(file).getElementsByTagName("Key").getLength();
        // key_period and key_emoji hold one key per language variant: count those as one.
        return layout.startsWith("@xml/rowkeys_") || layout.startsWith("@xml/keys_") ? keys : 1;
    }

    private static double percent(final String value) {
        assertTrue("expected a %p width: " + value, value.endsWith("%p"));
        return Double.parseDouble(value.substring(0, value.length() - 2));
    }

    private static List<Element> children(final Element parent) {
        final List<Element> out = new ArrayList<>();
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element) out.add((Element) n);
        }
        return out;
    }

    private static Element parse(final File file) throws Exception {
        final DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        return f.newDocumentBuilder().parse(file).getDocumentElement();
    }
}
