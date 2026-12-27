package local.yueban.independent;

import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

/** Opt in only when exercising the retained poster template and its actual views. */
@Implements(value = PosterDesktop.class, isInAndroidSdk = false)
public final class VisiblePosterDesktop {
    @Implementation protected static boolean available() { return true; }
}
