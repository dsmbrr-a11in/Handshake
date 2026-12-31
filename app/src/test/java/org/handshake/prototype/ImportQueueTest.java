package org.handshake.prototype;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsProvider;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;
import java.io.File;
import java.io.FileNotFoundException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ImportQueueTest {
    private Context context;
    private ImportQueue queue;
    private TestDocuments provider;
    private final Uri tree = DocumentsContract.buildTreeDocumentUri(TestDocuments.AUTH, "project");

    @Before public void setup() throws Exception {
        context = RuntimeEnvironment.getApplication();
        File incoming = new File(context.getFilesDir(), "incoming");
        File[] old = incoming.listFiles();
        if (old != null) for (File file : old) file.delete();
        provider = new TestDocuments();
        ProviderInfo info = new ProviderInfo();
        info.authority = TestDocuments.AUTH;
        info.exported = true; info.grantUriPermissions = true;
        info.readPermission = info.writePermission = "android.permission.MANAGE_DOCUMENTS";
        provider.attachInfo(context, info);
        ShadowContentResolver.registerProviderInternal(TestDocuments.AUTH, provider);
        queue = new ImportQueue(context);
    }

    @After public void cleanup() throws Exception {
        queue.discard().get(10, TimeUnit.SECONDS);
        queue.worker.shutdownNow();
    }

    private void receive(Uri source) throws Exception {
        queue.receive(IncomingShare.read(new Intent(Intent.ACTION_SEND).setType("image/png")
                .putExtra(Intent.EXTRA_STREAM, source))).get(10, TimeUnit.SECONDS);
    }

    @Test public void stagingDoesNotWriteToTheProject() throws Exception {
        receive(provider.source("picture.png", "new image"));
        assertEquals(1, queue.snapshot().size());
        assertEquals(0, provider.projectFiles());
    }
    @Test public void duplicateImportPreservesTheOriginalAndSource() throws Exception {
        provider.existing("picture.png", "original");
        Uri source = provider.source("picture.png", "new image");
        receive(source);
        queue.saveTo(tree).get(10, TimeUnit.SECONDS);
        assertTrue(queue.message, queue.snapshot().isEmpty());
        assertEquals("original", provider.read("project/picture.png"));
        assertEquals("new image", provider.read("project/picture (Handshake 2).png"));
        assertEquals("new image", provider.read(DocumentsContract.getDocumentId(source)));
        assertTrue(queue.snapshot().isEmpty());
        assertTrue(queue.message.contains("Saved 1 file"));
    }
    @Test public void failedWriteRemovesPartialCopyAndKeepsPendingForRetry() throws Exception {
        receive(provider.source("picture.png", "new image"));
        provider.failWrites = true;
        queue.saveTo(tree).get(10, TimeUnit.SECONDS);
        assertEquals(0, provider.projectFiles());
        assertEquals(1, queue.snapshot().size());
        provider.failWrites = false;
        queue.saveTo(tree).get(10, TimeUnit.SECONDS);
        assertTrue(queue.message, queue.snapshot().isEmpty());
        assertEquals("new image", provider.read("project/picture.png"));
        assertTrue(queue.snapshot().isEmpty());
    }
    @Test public void pendingFilesRestoreAfterProcessRestart() throws Exception {
        receive(provider.source("picture.png", "saved privately"));
        ImportQueue restored = new ImportQueue(context);
        assertEquals("picture.png", restored.snapshot().get(0).name);
        restored.saveTo(tree).get(10, TimeUnit.SECONDS);
        assertEquals("saved privately", provider.read("project/picture.png"));
        restored.worker.shutdownNow();
    }
    @Test public void textIsSavedVerbatimAsANote() throws Exception {
        String text = "line one\nline two\n";
        queue.receive(new IncomingShare(Collections.emptyList(), text, "text/plain")).get(10, TimeUnit.SECONDS);
        queue.saveTo(tree).get(10, TimeUnit.SECONDS);
        assertTrue(queue.message, queue.snapshot().isEmpty());
        assertEquals(text, provider.read("project/Shared-note.txt"));
    }
    @Test public void discardOnlyRemovesPrivatePendingCopies() throws Exception {
        provider.existing("original.txt", "keep me");
        Uri source = provider.source("picture.png", "keep source");
        receive(source);
        queue.discard().get(10, TimeUnit.SECONDS);
        assertEquals("keep me", provider.read("project/original.txt"));
        assertEquals("keep source", provider.read(DocumentsContract.getDocumentId(source)));
        assertTrue(queue.snapshot().isEmpty());
        ImportQueue restored = new ImportQueue(context);
        assertTrue(restored.snapshot().isEmpty());
        restored.worker.shutdownNow();
    }
    @Test public void legacyFolderSelectionIsPreservedAndPickerRequestsWrite() {
        context.getSharedPreferences("MainActivity", 0).edit().putString("folder", tree.toString()).commit();
        assertEquals(tree, ProjectFolder.get(context));
        assertNotEquals(0, ProjectFolder.picker(context).getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        assertFalse(ProjectFolder.writable(context, tree));
    }

    public static class TestDocuments extends DocumentsProvider {
        static final String AUTH = "org.handshake.test.documents";
        private final Map<String, File> files = new LinkedHashMap<>();
        private final Map<String, String> names = new LinkedHashMap<>();
        boolean failWrites;
        private File directory;
        @Override public boolean onCreate() { directory = new File(getContext().getFilesDir(), "provider"); directory.mkdirs(); return true; }
        private void put(String id, String name, String text) throws Exception {
            File file = File.createTempFile("document", ".bin", directory);
            Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
            files.put(id, file); names.put(id, name);
        }
        Uri source(String name, String text) throws Exception {
            String id = "source" + files.size(); put(id, name, text);
            return DocumentsContract.buildDocumentUri(AUTH, id);
        }
        void existing(String name, String text) throws Exception { put("project/" + name, name, text); }
        String read(String id) throws Exception { return new String(Files.readAllBytes(files.get(id).toPath()), StandardCharsets.UTF_8); }
        int projectFiles() { int count = 0; for (String id : files.keySet()) if (id.startsWith("project/")) count++; return count; }
        private MatrixCursor cursor(String[] projection) {
            return new MatrixCursor(projection == null ? new String[]{"document_id", "_display_name", "mime_type", "flags", "_size"} : projection);
        }
        private void row(MatrixCursor cursor, String id) {
            MatrixCursor.RowBuilder row = cursor.newRow();
            for (String column : cursor.getColumnNames()) {
                switch (column) {
                    case "document_id": row.add(id); break;
                    case "_display_name": row.add(id.equals("project") ? "Handshake Test" : names.get(id)); break;
                    case "mime_type": row.add(id.equals("project") ? DocumentsContract.Document.MIME_TYPE_DIR : "image/png"); break;
                    case "flags": row.add(0); break;
                    case "_size": row.add(files.containsKey(id) ? files.get(id).length() : 0); break;
                    default: row.add(null);
                }
            }
        }
        @Override public Cursor queryRoots(String[] projection) { return new MatrixCursor(new String[]{"root_id"}); }
        @Override public Cursor queryDocument(String id, String[] projection) { MatrixCursor cursor = cursor(projection); row(cursor, id); return cursor; }
        @Override public Cursor queryChildDocuments(String parent, String[] projection, String sortOrder) {
            MatrixCursor cursor = cursor(projection);
            for (String id : files.keySet()) if (id.startsWith(parent + "/")) row(cursor, id);
            return cursor;
        }
        @Override public boolean isChildDocument(String parent, String child) { return child.startsWith(parent + "/"); }
        @Override public String createDocument(String parent, String mime, String name) throws FileNotFoundException {
            String id = parent + "/" + name;
            if (files.containsKey(id)) throw new FileNotFoundException("Existing file would be overwritten");
            try { put(id, name, ""); return id; }
            catch (Exception error) { throw new FileNotFoundException(error.getMessage()); }
        }
        @Override public void deleteDocument(String id) { files.remove(id).delete(); names.remove(id); }
        @Override public ParcelFileDescriptor openDocument(String id, String mode, CancellationSignal signal) throws FileNotFoundException {
            if (mode.contains("w") && failWrites) throw new FileNotFoundException("Simulated destination failure");
            return ParcelFileDescriptor.open(files.get(id), ParcelFileDescriptor.parseMode(mode));
        }
    }
}
