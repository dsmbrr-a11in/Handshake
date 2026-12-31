package org.handshake.prototype;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Bundle;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.util.AtomicFile;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

final class ImportQueue {
    static final long FILE_LIMIT = 100L * 1024 * 1024;
    static final long QUEUE_LIMIT = 250L * 1024 * 1024;
    static final int COUNT_LIMIT = 50;
    private static ImportQueue instance;
    private final Context context;
    private final File directory;
    private final AtomicFile manifest;
    private final ArrayList<Item> items = new ArrayList<>();
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicInteger work = new AtomicInteger();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Runnable observer;
    volatile String message = "Shared files wait here until you choose a project and tap Save.";

    static synchronized ImportQueue get(Context context) {
        if (instance == null) instance = new ImportQueue(context);
        return instance;
    }

    ImportQueue(Context context) {
        this.context = context.getApplicationContext();
        directory = new File(context.getFilesDir(), "incoming");
        directory.mkdirs();
        manifest = new AtomicFile(new File(directory, "queue.json"));
        try {
            if (manifest.getBaseFile().exists()) {
                JSONArray array = new JSONArray(new String(manifest.readFully(), StandardCharsets.UTF_8));
                for (int n = 0; n < array.length(); n++) {
                    JSONObject item = array.getJSONObject(n);
                    String id = item.getString("id");
                    if (!id.matches("[a-f0-9-]{36}")) throw new IOException("Invalid pending-file record.");
                    File file = new File(directory, id);
                    if (file.isFile()) items.add(new Item(id, ImportFiles.safeName(item.getString("name")), item.getString("mime")));
                }
            }
        } catch (Exception error) {
            message = "Pending files could not be restored. Share them again; originals are unchanged.";
        }
    }

    static final class Item {
        final String id, name, mime;
        Item(String id, String name, String mime) { this.id = id; this.name = name; this.mime = mime; }
    }

    synchronized List<Item> snapshot() { return new ArrayList<>(items); }
    boolean busy() { return work.get() > 0; }
    void observe(Runnable callback) { observer = callback; callback.run(); }
    void stopObserving(Runnable callback) { if (observer == callback) observer = null; }
    private void publish() { main.post(() -> { if (observer != null) observer.run(); }); }

    private Future<?> submit(Runnable task) {
        work.incrementAndGet(); publish();
        return worker.submit(() -> {
            try { task.run(); }
            finally { work.decrementAndGet(); publish(); }
        });
    }

    Future<?> receive(IncomingShare share) {
        return submit(() -> {
            int received = 0;
            ArrayList<String> errors = new ArrayList<>();
            if (share.files.size() > COUNT_LIMIT) { message = "Share up to 50 files at a time."; return; }
            for (Uri uri : share.files) {
                try {
                    String name = "Shared-file";
                    try (Cursor cursor = context.getContentResolver().query(uri,
                            new String[]{OpenableColumns.DISPLAY_NAME}, (Bundle) null, null)) {
                        if (cursor != null && cursor.moveToFirst()) name = cursor.getString(0);
                    } catch (Exception metadataUnavailable) { /* The stream may still be readable. */ }
                    String mime = context.getContentResolver().getType(uri);
                    if (mime == null) mime = share.mime;
                    try (InputStream input = context.getContentResolver().openInputStream(uri)) { stage(input, name, mime); }
                    received++;
                } catch (Exception error) { errors.add(describe(error)); }
            }
            if (share.files.isEmpty() && share.text != null && !share.text.isEmpty()) {
                try (InputStream input = new ByteArrayInputStream(share.text.getBytes(StandardCharsets.UTF_8))) {
                    stage(input, "Shared-note.txt", "text/plain"); received++;
                } catch (Exception error) { errors.add(describe(error)); }
            }
            message = received + " shared " + (received == 1 ? "file is" : "files are") + " ready to save."
                    + (errors.isEmpty() ? "" : "\nSome files could not be received: " + errors.get(0));
            if (received == 0 && errors.isEmpty()) message = "No readable file or text was shared. Use Share on the actual file.";
        });
    }

    private void stage(InputStream input, String name, String mime) throws Exception {
        long remaining = QUEUE_LIMIT;
        synchronized (this) {
            if (items.size() >= COUNT_LIMIT) throw new IOException("Save or discard the pending files before sharing more.");
            for (Item item : items) remaining -= new File(directory, item.id).length();
        }
        Item item = new Item(UUID.randomUUID().toString(), ImportFiles.safeName(name),
                mime == null || mime.contains("*") ? "application/octet-stream" : mime);
        File file = new File(directory, item.id);
        boolean complete = false;
        try {
            try (OutputStream output = new FileOutputStream(file)) { ImportFiles.copy(input, output, Math.min(FILE_LIMIT, remaining)); }
            synchronized (this) {
                items.add(item);
                try { persist(); } catch (Exception error) { items.remove(item); throw error; }
            }
            complete = true;
        } finally { if (!complete) file.delete(); }
    }

    Future<?> saveTo(Uri folder) {
        return submit(() -> {
            ArrayList<String> saved = new ArrayList<>();
            String errorMessage = null;
            for (Item item : snapshot()) {
                Uri destination = null;
                boolean written = false;
                try {
                    ContentResolver resolver = context.getContentResolver();
                    String parentId = DocumentsContract.getTreeDocumentId(folder);
                    Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, parentId);
                    Set<String> existing = new HashSet<>();
                    try (Cursor cursor = resolver.query(children,
                            new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, (Bundle) null, null)) {
                        if (cursor == null) throw new IOException("The project folder could not be checked.");
                        while (cursor.moveToNext()) existing.add(cursor.getString(0));
                    }
                    String name = ImportFiles.uniqueName(item.name, existing);
                    Uri parent = DocumentsContract.buildDocumentUriUsingTree(folder, parentId);
                    destination = DocumentsContract.createDocument(resolver, parent, item.mime, name);
                    if (destination == null) throw new IOException("The project folder does not allow creating files.");
                    try (InputStream input = new FileInputStream(new File(directory, item.id));
                         OutputStream output = resolver.openOutputStream(destination, "w")) { ImportFiles.copy(input, output, FILE_LIMIT); }
                    written = true;
                    synchronized (this) {
                        items.remove(item);
                        try { persist(); } catch (Exception error) { items.add(item); throw error; }
                    }
                    new File(directory, item.id).delete();
                    saved.add(name);
                } catch (Exception error) {
                    errorMessage = describe(error);
                    if (destination != null && !written) {
                        try { DocumentsContract.deleteDocument(context.getContentResolver(), destination); }
                        catch (Exception cleanup) { errorMessage += " A partial new file may remain in the project folder."; }
                    }
                    break;
                }
            }
            message = "Saved " + saved.size() + (saved.size() == 1 ? " file" : " files")
                    + " to " + ProjectFolder.name(context, folder) + "."
                    + (saved.isEmpty() ? "" : "\n" + String.join("\n", saved))
                    + (errorMessage == null ? "\nOriginal files were preserved." : "\n" + errorMessage + "\nUnfinished files remain here for retry.");
        });
    }

    Future<?> discard() {
        return submit(() -> {
            try {
                List<Item> old = snapshot();
                synchronized (this) {
                    items.clear();
                    try { persist(); } catch (Exception error) { items.addAll(old); throw error; }
                }
                for (Item item : old) new File(directory, item.id).delete();
                message = "Pending copies discarded. Original files were preserved.";
            } catch (Exception error) { message = describe(error); }
        });
    }

    private synchronized void persist() throws Exception {
        JSONArray array = new JSONArray();
        for (Item item : items) array.put(new JSONObject().put("id", item.id).put("name", item.name).put("mime", item.mime));
        FileOutputStream output = null;
        try {
            output = manifest.startWrite();
            output.write(array.toString().getBytes(StandardCharsets.UTF_8)); manifest.finishWrite(output);
        } catch (Exception error) { if (output != null) manifest.failWrite(output); throw error; }
    }

    private static String describe(Exception error) {
        if (error instanceof SecurityException) return "Folder or shared-file access expired. Choose the project folder again, or share the file again.";
        return error.getMessage() == null ? "The file could not be copied." : error.getMessage();
    }
}
