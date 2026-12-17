package local.yueban.independent;

import android.content.Context;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.UUID;
import org.json.JSONObject;

/** Publishes a complete, private backup before a user-requested game import. */
final class LibraryBackup {
    static final String DIRECTORY = "library-backup-before-auto-local-v2";
    private LibraryBackup() {}

    static synchronized void ensure(Context context) throws Exception {
        Path files = context.getFilesDir().toPath();
        Path destination = files.resolve(DIRECTORY);
        if (Files.isSymbolicLink(destination)) throw new IOException("备份目录格式异常");
        if (completed(destination)) return;

        Path staging = Files.createTempDirectory(files, DIRECTORY + ".pending-");
        try {
            for (String name : new String[]{MediaLibrary.FILE_NAME, MediaLibrary.FILE_NAME + ".bak",
                    MediaLibrary.FILE_NAME + ".new", "media-metadata-v1"}) {
                Path source = files.resolve(name);
                if (!Files.notExists(source, LinkOption.NOFOLLOW_LINKS)) copy(source, staging.resolve(name));
            }
            Path art=files.resolve("game-metadata-v1");
            if(Files.isDirectory(art,LinkOption.NOFOLLOW_LINKS)){
                Path destinationArt=Files.createDirectory(staging.resolve("game-metadata-v1"));
                try(DirectoryStream<Path> entries=Files.newDirectoryStream(art)){
                    for(Path entry:entries)
                        if(entry.getFileName().toString().matches("local-[a-f0-9]{64}[.]jpg") &&
                                Files.isRegularFile(entry,LinkOption.NOFOLLOW_LINKS))
                            Files.copy(entry,destinationArt.resolve(entry.getFileName()));
                }
            }
            // Derive the view from the exact copies being published, including legacy AtomicFile .bak.
            byte[] catalog = MediaLibrary.readLegacyCatalog(staging);
            Files.write(staging.resolve("catalog.json"), catalog == null ? "[]".getBytes(StandardCharsets.UTF_8) : catalog);
            JSONObject preferences = new JSONObject();
            for (String group : new String[]{"quark_playback", "quark_media", "game_library", "library_sync"}) {
                JSONObject values=new JSONObject();
                for(java.util.Map.Entry<String,?> entry:context.getSharedPreferences(group,0).getAll().entrySet())
                    values.put(entry.getKey(),JSONObject.wrap(group.equals("game_library")
                        ?GameLibrary.backupValue(entry.getKey(),entry.getValue()):entry.getValue()));
                preferences.put(group,values);
            }
            Files.write(staging.resolve("preferences.json"), preferences.toString().getBytes(StandardCharsets.UTF_8));
            JSONObject marker = new JSONObject().put("created", System.currentTimeMillis()).put("version", 78);
            Files.write(staging.resolve("complete.json"), marker.toString().getBytes(StandardCharsets.UTF_8));
            if (!Files.notExists(destination, LinkOption.NOFOLLOW_LINKS)) {
                // An interrupted backup from an older version may contain the only remaining copy.
                Files.move(destination, files.resolve(DIRECTORY + ".incomplete-" + UUID.randomUUID()), StandardCopyOption.ATOMIC_MOVE);
            }
            Files.move(staging, destination, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            if (Files.exists(staging, LinkOption.NOFOLLOW_LINKS)) removeStaging(staging);
        }
    }

    private static boolean completed(Path directory) throws IOException {
        Path marker = directory.resolve("complete.json");
        if (Files.notExists(marker, LinkOption.NOFOLLOW_LINKS)) return false;
        if (!Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) throw new IOException("备份标记不可读");
        try {
            JSONObject complete = new JSONObject(new String(Files.readAllBytes(marker), StandardCharsets.UTF_8));
            return complete.getLong("created") > 0 && complete.getInt("version") > 0
                    && Files.isRegularFile(directory.resolve("preferences.json"), LinkOption.NOFOLLOW_LINKS)
                    && Files.isRegularFile(directory.resolve("catalog.json"), LinkOption.NOFOLLOW_LINKS);
        } catch (org.json.JSONException damaged) {
            return false;
        }
    }

    private static void copy(Path source, Path target) throws IOException {
        if (Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectory(target);
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(source)) {
                for (Path entry : entries) copy(entry, target.resolve(entry.getFileName()));
            }
        } else if (Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
            Files.copy(source, target);
        } else throw new IOException("备份输入不是普通文件或目录");
    }

    private static void removeStaging(Path staging) throws IOException {
        Files.walkFileTree(staging, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path dir, IOException failure) throws IOException {
                if (failure != null) throw failure;
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
