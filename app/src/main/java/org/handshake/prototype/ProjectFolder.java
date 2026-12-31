package org.handshake.prototype;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;

final class ProjectFolder {
    private ProjectFolder() { }

    private static SharedPreferences preferences(Context context) {
        // Preserve the folder selected in the original MainActivity.getPreferences().
        return context.getSharedPreferences("MainActivity", Context.MODE_PRIVATE);
    }

    static Uri get(Context context) {
        String saved = preferences(context).getString("folder", null);
        return saved == null ? null : Uri.parse(saved);
    }

    static void remember(Context context, Intent data) throws SecurityException {
        Uri uri = data.getData();
        int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        if (uri == null || !DocumentsContract.isTreeUri(uri)
                || flags != (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
            throw new SecurityException("Choose a folder that allows saving files.");
        context.getContentResolver().takePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        preferences(context).edit().putString("folder", uri.toString()).apply();
    }

    static boolean writable(Context context, Uri folder) {
        if (folder == null) return false;
        for (UriPermission permission : context.getContentResolver().getPersistedUriPermissions())
            if (folder.equals(permission.getUri()) && permission.isWritePermission() && permission.isReadPermission()) return true;
        return false;
    }

    static Intent picker(Context context) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        Uri folder = get(context);
        if (folder != null) intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, folder);
        return intent;
    }

    static String name(Context context, Uri folder) {
        if (folder == null) return "No project folder chosen";
        try {
            Uri document = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder));
            try (Cursor cursor = context.getContentResolver().query(document,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, (Bundle) null, null)) {
                if (cursor != null && cursor.moveToFirst()) return cursor.getString(0);
            }
        } catch (Exception ignored) { }
        return folder.getLastPathSegment();
    }
}
