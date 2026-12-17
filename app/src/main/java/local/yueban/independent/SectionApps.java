package local.yueban.independent;

import android.content.pm.ApplicationInfo;

final class SectionApps {
    static boolean matchesGame(AppCatalog.Entry entry){
        String pkg=entry.component.getPackageName();
        return entry.category==ApplicationInfo.CATEGORY_GAME || isEmulator(pkg);
    }
    static boolean isEmulator(String pkg){
        if (java.util.Arrays.asList(AdvancedComponentStatus.EMULATORS).contains(pkg)
                || "org.ppsspp.ppssppgold".equals(pkg) || "com.retroarch".equals(pkg)
                || "com.retroarch.ra32".equals(pkg) || "com.swordfish.lemuroid".equals(pkg)) return true;
        return pkg.equals(ClassicGamesSection.PLAYER);
    }
    static boolean matchesMedia(AppCatalog.Entry entry) {
        String pkg = entry.component.getPackageName();
        return entry.category == ApplicationInfo.CATEGORY_VIDEO || entry.category == ApplicationInfo.CATEGORY_AUDIO
                || java.util.Arrays.asList("org.videolan.vlc", "org.xbmc.kodi", "org.jellyfin.androidtv",
                        "org.jellyfin.mobile", "com.plexapp.android", "com.mxtech.videoplayer.ad",
                        "com.mxtech.videoplayer.pro", "com.quark.yun.tv").contains(pkg);
    }
}
