package org.handshake.prototype;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import static org.junit.Assert.*;

public class ImportFilesTest {
    @Test public void duplicateKeepsExtensionAndSkipsUsedNames() throws Exception {
        assertEquals("image (Handshake 3).png", ImportFiles.uniqueName("image.png",
                new HashSet<>(Arrays.asList("image.png", "image (Handshake 2).png"))));
    }
    @Test public void emptyAndTraversalNamesCannotEscapeFolder() {
        assertEquals("Shared-file", ImportFiles.safeName(".."));
        assertEquals(".._private_file.txt", ImportFiles.safeName("../private\\file.txt"));
        assertFalse(ImportFiles.safeName("hello\nworld").contains("\n"));
    }
    @Test public void longNamesKeepTheirExtension() {
        StringBuilder name = new StringBuilder();
        for (int n = 0; n < 150; n++) name.append('a');
        String result = ImportFiles.safeName(name + ".pdf");
        assertEquals(120, result.length());
        assertTrue(result.endsWith(".pdf"));
    }
    @Test public void copyingPreservesEveryByte() throws Exception {
        byte[] data = new byte[100000];
        for (int n = 0; n < data.length; n++) data[n] = (byte) n;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertEquals(data.length, ImportFiles.copy(new ByteArrayInputStream(data), output, data.length));
        assertArrayEquals(data, output.toByteArray());
    }
    @Test public void tooLargeInputFailsWithoutWritingPastLimit() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try {
            ImportFiles.copy(new ByteArrayInputStream(new byte[8]), output, 7);
            fail("Expected size limit");
        } catch (IOException expected) { assertTrue(output.size() <= 7); }
    }
    @Test public void emptyFileIsValid() throws Exception {
        assertEquals(0, ImportFiles.copy(new ByteArrayInputStream(new byte[0]), new ByteArrayOutputStream(), 0));
    }
}
