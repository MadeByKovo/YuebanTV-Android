package local.yueban.independent;

import android.content.Context;
import android.content.ContextWrapper;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class LegacyCatalogBackupTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private Path files, base, backup;
    private Context context;
    private final String original = "[ { \"id\":\"s\",\"kind\":\"series\",\"title\":\"fixture\","
            + "\"futureField\":true,\"episodes\":[{\"id\":\"e\",\"kind\":\"episode\",\"title\":\"fixture E\"}]} ]\n";

    @Before public void prepare() throws Exception {
        files = temp.newFolder().toPath();
        base = files.resolve(MediaLibrary.FILE_NAME);
        backup = files.resolve(LibraryBackup.DIRECTORY);
        context = new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override public File getFilesDir() { return files.toFile(); }
        };
    }
    private void put(Path path, String value) throws Exception { Files.write(path, value.getBytes(StandardCharsets.UTF_8)); }
    private String read(Path path) throws Exception { return new String(Files.readAllBytes(path), StandardCharsets.UTF_8); }

    @Test public void absentCatalogIgnoresOldSeedPreference() throws Exception {
        context.getSharedPreferences("media_sources",0).edit().putBoolean("legacy_seed",true).commit();
        assertNull(MediaLibrary.readLegacyCatalog(files));
        LibraryBackup.ensure(context);
        assertFalse(Files.exists(base));
        assertEquals("[]",read(backup.resolve("catalog.json")));
        assertTrue(context.getSharedPreferences("media_sources",0).getBoolean("legacy_seed",false));
    }

    @Test public void arbitraryUnknownFieldsAndHistoryArePreservedByteForByte() throws Exception {
        put(base, original);
        context.getSharedPreferences("quark_playback",0).edit().putLong("e:position",123L).commit();
        context.getSharedPreferences("quark_media",0).edit().putString("recent","[\"episode:e\"]").commit();
        Path meta = Files.createDirectory(files.resolve("media-metadata-v1")).resolve("fixture");
        put(meta,"synthetic");
        LibraryBackup.ensure(context);
        assertEquals(original,read(base));
        assertEquals(original,read(backup.resolve(MediaLibrary.FILE_NAME)));
        assertEquals(original,read(backup.resolve("catalog.json")));
        assertEquals("synthetic",read(backup.resolve("media-metadata-v1/fixture")));
        JSONObject prefs = new JSONObject(read(backup.resolve("preferences.json")));
        assertEquals(123L,prefs.getJSONObject("quark_playback").getLong("e:position"));
        assertEquals("[\"episode:e\"]",prefs.getJSONObject("quark_media").getString("recent"));
        assertEquals(123L,context.getSharedPreferences("quark_playback",0).getLong("e:position",-1));
    }

    @Test public void malformedOrTruncatedCatalogCannotPublishEmptyBackupAndRetryWorks() throws Exception {
        for (String bad : new String[]{"", "[", "[1]", "[] trailing"}) {
            put(base,bad);
            assertThrows(Exception.class,()->LibraryBackup.ensure(context));
            assertEquals(bad,read(base));
            assertFalse(Files.exists(backup.resolve("complete.json")));
        }
        put(base,original);
        LibraryBackup.ensure(context);
        assertEquals(original,read(backup.resolve("catalog.json")));
    }

    @Test public void pendingOnlyIsNotEmptyAndLegacyAtomicBackupIsReadWithoutRestoringIt() throws Exception {
        Path pending=files.resolve(MediaLibrary.FILE_NAME+".new");
        Path previous=files.resolve(MediaLibrary.FILE_NAME+".bak");
        put(pending,"unfinished");
        assertThrows(Exception.class,()->LibraryBackup.ensure(context));
        assertEquals("unfinished",read(pending));
        put(base,"[]");
        put(previous,original);
        LibraryBackup.ensure(context);
        assertEquals(original,read(backup.resolve("catalog.json")));
        assertEquals("[]",read(base));
        assertEquals(original,read(previous));
        assertEquals("unfinished",read(pending));
        assertEquals("unfinished",read(backup.resolve(pending.getFileName())));
    }

    @Test public void aRetryKeepsEvidenceFromAnEarlierIncompleteBackup() throws Exception {
        Files.createDirectory(backup);
        put(backup.resolve("complete.json"),"{");
        put(backup.resolve("old"),"earlier");
        put(base,original);
        LibraryBackup.ensure(context);
        assertEquals(original,read(backup.resolve("catalog.json")));
        try (java.util.stream.Stream<Path> entries=Files.list(files)) {
            Path retained=entries.filter(p->p.getFileName().toString().startsWith(LibraryBackup.DIRECTORY+".incomplete-")).findFirst().get();
            assertEquals("earlier",read(retained.resolve("old")));
        }
    }

    @Test public void subsequentAndConcurrentBackupsKeepFirstCompletedSnapshot() throws Exception {
        put(base,original);
        ExecutorService pool=Executors.newFixedThreadPool(3);
        try {
            CountDownLatch start=new CountDownLatch(1);
            Callable<Void> call=()->{ start.await(); LibraryBackup.ensure(context); return null; };
            Future<Void> a=pool.submit(call), b=pool.submit(call), c=pool.submit(call);
            start.countDown();
            a.get(10,TimeUnit.SECONDS); b.get(10,TimeUnit.SECONDS); c.get(10,TimeUnit.SECONDS);
        } finally { pool.shutdownNow(); }
        String marker=read(backup.resolve("complete.json"));
        put(base,"[]");
        LibraryBackup.ensure(context);
        assertEquals(original,read(backup.resolve("catalog.json")));
        assertEquals(marker,read(backup.resolve("complete.json")));
        try (java.util.stream.Stream<Path> entries=Files.list(files)) {
            assertFalse(entries.anyMatch(p->p.getFileName().toString().startsWith(LibraryBackup.DIRECTORY+".")));
        }
    }

    @Test public void mergeKeepsExistingMetadataDuringPartialDiscovery() throws Exception {
        JSONArray earlier=new JSONArray(original);
        JSONArray incoming=new JSONArray("[{\"id\":\"s\",\"kind\":\"series\",\"title\":\"later\",\"episodes\":[]}]");
        JSONObject merged=MediaLibrary.merge(earlier,incoming).getJSONObject(0);
        assertEquals("fixture",merged.getString("title"));
        assertTrue(merged.getBoolean("futureField"));
        assertEquals(1,merged.getJSONArray("episodes").length());
    }
}
