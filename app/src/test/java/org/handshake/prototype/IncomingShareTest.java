package org.handshake.prototype;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.util.ArrayList;
import java.util.Arrays;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class IncomingShareTest {
    private final Uri first = Uri.parse("content://shared.files/first");
    private final Uri second = Uri.parse("content://shared.files/second");

    @Test public void receivesSingleFileWithoutDuplicatingClipData() {
        Intent intent = new Intent(Intent.ACTION_SEND).setType("image/png")
                .putExtra(Intent.EXTRA_STREAM, first);
        intent.setClipData(ClipData.newRawUri("image", first));
        assertEquals(Arrays.asList(first), IncomingShare.read(intent).files);
    }
    @Test public void receivesSeveralFilesAndClipDataFallbackInOrder() {
        Intent intent = new Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*");
        intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, new ArrayList<>(Arrays.asList(first, second)));
        intent.setClipData(ClipData.newRawUri("first", first));
        assertEquals(Arrays.asList(first, second), IncomingShare.read(intent).files);
        intent.removeExtra(Intent.EXTRA_STREAM);
        intent.getClipData().addItem(new ClipData.Item(second));
        assertEquals(Arrays.asList(first, second), IncomingShare.read(intent).files);
    }
    @Test public void receivesTextExactlyWithoutFollowingWebLinks() {
        String text = "Notes\nhttps://example.com/file\n";
        IncomingShare share = IncomingShare.read(new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, text));
        assertEquals(text, share.text);
        assertTrue(share.files.isEmpty());
    }
    @Test public void openWithOnlyAcceptsContentUris() {
        assertEquals(Arrays.asList(first), IncomingShare.read(new Intent(Intent.ACTION_VIEW, first)).files);
        assertTrue(IncomingShare.read(new Intent(Intent.ACTION_VIEW, Uri.parse("file:///data/private"))).files.isEmpty());
        assertTrue(IncomingShare.read(new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))).files.isEmpty());
    }
    @Test public void manifestRegistersSingleMultipleAndOpenWith() {
        assertReceiver(new Intent(Intent.ACTION_SEND).setType("image/png"));
        assertReceiver(new Intent(Intent.ACTION_SEND_MULTIPLE).setType("application/pdf"));
        assertReceiver(new Intent(Intent.ACTION_VIEW).setDataAndType(first, "image/png"));
    }
    private void assertReceiver(Intent intent) {
        Context context = RuntimeEnvironment.getApplication();
        intent.setPackage(context.getPackageName());
        for (ResolveInfo result : context.getPackageManager().queryIntentActivities(intent, 0))
            if (result.activityInfo.name.endsWith(".ReceiveActivity")) return;
        fail("ReceiveActivity was not registered for " + intent);
    }
}
