package org.handshake.prototype;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;

public class ReceiveActivity extends Activity {
    private static final int PICK_PROJECT = 10;
    private ImportQueue queue;
    private TextView status, destination, pending;
    private Button save, discard;
    private final Runnable observer = this::refresh;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        queue = ImportQueue.get(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL); layout.setPadding(24, 32, 24, 32);
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.addView(layout); setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom()); return insets;
        });
        label(layout, "Receive in Handshake").setTextSize(24);
        status = label(layout, ""); destination = label(layout, "");
        button(layout, "Choose project folder", () -> {
            try { startActivityForResult(ProjectFolder.picker(this), PICK_PROJECT); }
            catch (ActivityNotFoundException error) { status.setText("No folder picker is available on this device."); }
        });
        pending = label(layout, "");
        save = button(layout, "Save copies to this project", () -> {
            Uri folder = ProjectFolder.get(this);
            if (!ProjectFolder.writable(this, folder)) {
                status.setText("Choose the project folder again and allow access so Handshake can save copies there."); return;
            }
            queue.saveTo(folder); refresh();
        });
        discard = button(layout, "Discard pending copies", () -> new AlertDialog.Builder(this)
                .setMessage("Discard the pending copies in Handshake? Original files remain unchanged.")
                .setNegativeButton("Keep", null).setPositiveButton("Discard", (dialog, which) -> queue.discard()).show());
        button(layout, "Back to Handshake", () -> {
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)); finish();
        });
        if (state == null) accept(getIntent());
    }

    @Override protected void onStart() { super.onStart(); queue.observe(observer); }
    @Override protected void onStop() { queue.stopObserving(observer); super.onStop(); }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent); accept(intent); }

    private void accept(Intent intent) {
        try {
            IncomingShare share = IncomingShare.read(intent);
            if (!share.files.isEmpty() || share.text != null) queue.receive(share);
        } catch (RuntimeException error) { queue.message = "The sending app did not provide a readable file. Share the actual file again."; }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_PROJECT || result != RESULT_OK || data == null) return;
        try { ProjectFolder.remember(this, data); refresh(); }
        catch (Exception error) { status.setText("Folder access was not granted. Choose a writable project folder and allow access."); }
    }

    private void refresh() {
        if (status == null) return;
        List<ImportQueue.Item> items = queue.snapshot(); Uri folder = ProjectFolder.get(this);
        status.setText(queue.busy() ? "Copying files…" : queue.message);
        destination.setText("Save into: " + ProjectFolder.name(this, folder)
                + (folder != null && !ProjectFolder.writable(this, folder) ? "\nChoose this folder again to allow saving." : ""));
        StringBuilder text = new StringBuilder(items.size() + " pending " + (items.size() == 1 ? "file" : "files"));
        for (ImportQueue.Item item : items) text.append("\n• ").append(item.name);
        pending.setText(text); save.setEnabled(!items.isEmpty() && !queue.busy()); discard.setEnabled(!items.isEmpty() && !queue.busy());
    }

    private TextView label(LinearLayout parent, String text) {
        TextView view = new TextView(this); view.setText(text); view.setTextSize(17); view.setPadding(0, 12, 0, 12); parent.addView(view); return view;
    }

    private Button button(LinearLayout parent, String text, Runnable action) {
        Button button = new Button(this); button.setText(text); button.setOnClickListener(view -> action.run()); parent.addView(button); return button;
    }
}
