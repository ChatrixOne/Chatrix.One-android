package eu.siacs.conversations.ui.chatrix;

import java.io.File;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Assert;
import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Phone test 2026-12-17: in Bulgarian "Запазване в контактите" was squeezed into four lines next
 * to "Добавяне на контакт". The buttons now sit in a wrapping Flow, so in any language (or with a
 * big font) the second button moves to its own line. Unit tests cannot inflate app layouts, so
 * this test checks the layout file itself.
 */
public class ButtonBoxTest {

    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
    private static final String APP = "http://schemas.android.com/apk/res-auto";
    private static final String[] BUTTONS = {"add_contact_button", "add_address_book"};

    @Test
    public void contactButtonsWrapInsteadOfSqueezing() throws Exception {
        final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        final Document layout =
                factory.newDocumentBuilder()
                        .parse(new File("src/main/res/layout/activity_contact_details.xml"));

        final Element box = byId(layout, "button_box");
        Assert.assertNotNull("button_box missing", box);
        Assert.assertEquals(
                "androidx.constraintlayout.widget.ConstraintLayout", box.getTagName());
        Assert.assertEquals(
                "the Flow needs the full width to know when to wrap",
                "match_parent",
                box.getAttributeNS(ANDROID, "layout_width"));

        Element flow = null;
        for (Node n = box.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element
                    && ((Element) n)
                            .getTagName()
                            .equals("androidx.constraintlayout.helper.widget.Flow")) {
                Assert.assertNull("one Flow only", flow);
                flow = (Element) n;
            }
        }
        Assert.assertNotNull("Flow missing", flow);
        final String wrap = flow.getAttributeNS(APP, "flow_wrapMode");
        Assert.assertTrue(
                "Flow must wrap, was '" + wrap + "'",
                wrap.equals("chain") || wrap.equals("aligned"));
        Assert.assertEquals("0dp", flow.getAttributeNS(ANDROID, "layout_width"));
        Assert.assertEquals(
                String.join(",", BUTTONS), flow.getAttributeNS(APP, "constraint_referenced_ids"));

        for (final String id : BUTTONS) {
            final Element button = byId(layout, id);
            Assert.assertNotNull(id + " missing", button);
            Assert.assertSame(id + " outside the box", box, button.getParentNode());
            Assert.assertEquals(
                    id + " must keep its text width",
                    "wrap_content",
                    button.getAttributeNS(ANDROID, "layout_width"));
            Assert.assertEquals(
                    id + ": no fixed line limit, a very long text may wrap on its own line",
                    "",
                    button.getAttributeNS(ANDROID, "maxLines"));
        }
    }

    private static Element byId(final Document layout, final String id) {
        final NodeList all = layout.getElementsByTagName("*");
        for (int i = 0; i < all.getLength(); ++i) {
            final Element e = (Element) all.item(i);
            if (("@+id/" + id).equals(e.getAttributeNS(ANDROID, "id"))) {
                return e;
            }
        }
        return null;
    }
}
