package network.vonix.trimmy.trim;

import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SnbtParserTest {
    @SuppressWarnings("unchecked")
    @Test
    public void parsesCompoundsListsNumbersAndTypedArrays() {
        final Object parsed = new SnbtParser(
                "{ name: \"hello\\nworld\", n: 42, big: 1234567890123L, f: 1.5f, flag: true, "
                        + "arr: [I; 1, 2, 3], list: [ {x: -1, z: 2}, {x: 3, z: 4} ], 'quoted key': \"v\" }").parse();
        final Map<String, Object> root = (Map<String, Object>) parsed;
        assertEquals("hello\nworld", root.get("name"));
        assertEquals(42L, root.get("n"));
        assertEquals(1234567890123L, root.get("big"));
        assertEquals(1.5D, (Double) root.get("f"), 0.0001);
        assertEquals(Boolean.TRUE, root.get("flag"));
        assertEquals(List.of(1, 2, 3), root.get("arr"));
        final List<Object> list = (List<Object>) root.get("list");
        assertEquals(2, list.size());
        assertEquals(-1L, ((Map<String, Object>) list.get(0)).get("x"));
        assertEquals("v", root.get("quoted key"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsTrailingContent() {
        new SnbtParser("{a: 1} garbage").parse();
    }

    @Test
    public void parsesTypedLongArray() {
        final Object parsed = new SnbtParser("{data: [L; 1L, 2L, 3L]}").parse();
        final List<Object> data = (List<Object>) ((Map<String, Object>) parsed).get("data");
        assertEquals(3, data.size());
        assertTrue(data.contains(2L));
    }
}
