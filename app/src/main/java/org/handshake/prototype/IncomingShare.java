package org.handshake.prototype;

import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Parcelable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

final class IncomingShare {
    final List<Uri> files;
    final String text;
    final String mime;

    IncomingShare(List<Uri> files, String text, String mime) {
        this.files = files; this.text = text; this.mime = mime;
    }

    @SuppressWarnings("deprecation")
    static IncomingShare read(Intent intent) {
        LinkedHashSet<Uri> files = new LinkedHashSet<>();
        if (intent == null) return new IncomingShare(new ArrayList<>(), null, null);
        String action = intent.getAction();
        if (!Intent.ACTION_SEND.equals(action) && !Intent.ACTION_SEND_MULTIPLE.equals(action)
                && !Intent.ACTION_VIEW.equals(action)) return new IncomingShare(new ArrayList<>(), null, null);
        if (Intent.ACTION_VIEW.equals(action)) {
            add(files, intent.getData());
        } else {
            if (Intent.ACTION_SEND_MULTIPLE.equals(action)) {
                ArrayList<Parcelable> streams = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
                if (streams != null) for (Parcelable item : streams) if (item instanceof Uri) add(files, (Uri) item);
            } else {
                Object stream = intent.getParcelableExtra(Intent.EXTRA_STREAM);
                if (stream instanceof Uri) add(files, (Uri) stream);
            }
            ClipData clip = intent.getClipData();
            if (clip != null) for (int n = 0; n < clip.getItemCount(); n++) add(files, clip.getItemAt(n).getUri());
        }
        CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (text == null && files.isEmpty() && intent.getClipData() != null
                && intent.getClipData().getItemCount() > 0) text = intent.getClipData().getItemAt(0).getText();
        return new IncomingShare(new ArrayList<>(files), text == null ? null : text.toString(), intent.getType());
    }

    private static void add(LinkedHashSet<Uri> files, Uri uri) {
        if (uri != null && "content".equals(uri.getScheme())) files.add(uri);
    }
}
