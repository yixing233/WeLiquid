package android.content;

import android.database.ContentObserver;
import android.net.Uri;
import java.util.ArrayList;
import java.util.List;

public class ContentResolver {
    public final List<Uri> notified = new ArrayList<>();
    public void notifyChange(Uri uri, ContentObserver observer) { notified.add(uri); }
}
