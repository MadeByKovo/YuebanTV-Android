package local.yueban.independent;

import android.content.Context;
import android.net.Uri;

import java.io.File;

/** Legacy cache identity only. Old queued work must never resume a transfer. */
@Deprecated
final class ClassicCompanionDownload {
    private static final String HASH = "f97df78cdeaa28b2bd9292b3578afd9fda4b2c955e2f8397ed014bd71a0393be";
    static volatile boolean running;
    static volatile String error;
    private static File directory(Context context) {
        return new File(context.getFilesDir(), "advanced-components");
    }
    static File apk(Context context) {
        return new File(directory(context), HASH + ".apk");
    }
    private ClassicCompanionDownload() {}
    static void start(Context context, Uri source) {
        throw new UnsupportedOperationException("Third-party downloads are disabled");
    }
}
