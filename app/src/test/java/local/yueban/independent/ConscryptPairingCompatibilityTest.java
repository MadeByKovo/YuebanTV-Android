package local.yueban.independent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;
import org.junit.Before;
import org.junit.After;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.security.Provider;
import java.util.Properties;
import javax.net.ssl.SSLSocket;
import org.junit.Test;

public class ConscryptPairingCompatibilityTest {
    private Path classes;
    private URLClassLoader loader;

    @Before public void loadAndroidRuntimeArtifact() throws Exception {
        String artifact = System.getProperty("yueban.test.conscryptAar");
        assertNotNull("Expected the Android app runtime AAR", artifact);
        try (ZipFile aar = new ZipFile(artifact);
             InputStream jar = aar.getInputStream(aar.getEntry("classes.jar"))) {
            classes = Files.createTempFile("rc1-conscrypt-test-", ".jar");
            Files.copy(jar, classes, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        loader = new URLClassLoader(new URL[]{classes.toUri().toURL()}, ClassLoader.getSystemClassLoader().getParent());
    }

    @After public void closeAndroidArtifact() throws Exception {
        if (loader != null) loader.close();
        if (classes != null) Files.deleteIfExists(classes);
    }

    @Test
    public void androidArtifactUsesAuditedBoringSslRevision() throws Exception {
        Properties properties = new Properties();
        try (InputStream input = loader.getResourceAsStream("org/conscrypt/conscrypt.properties")) {
            assertNotNull(input);
            properties.load(input);
        }
        assertEquals("2", properties.getProperty("org.conscrypt.version.major"));
        assertEquals("5", properties.getProperty("org.conscrypt.version.minor"));
        assertEquals("3", properties.getProperty("org.conscrypt.version.patch"));
        assertEquals("49f0329110a1d93a5febc2bceceedc655d995420",
                properties.getProperty("org.conscrypt.boringssl.version"));
    }

    @Test
    public void pairingReflectionResolvesProviderAndSocketExporter() throws Exception {
        Class<?> provider = Class.forName("org.conscrypt.OpenSSLProvider", false, loader);
        assertTrue(Provider.class.isAssignableFrom(provider));
        assertTrue(Modifier.isPublic(provider.getConstructor().getModifiers()));
        Class<?> api = Class.forName("org.conscrypt.Conscrypt", false, loader);
        Method export = api.getMethod("exportKeyingMaterial", SSLSocket.class,
                String.class, byte[].class, int.class);
        assertTrue(Modifier.isStatic(export.getModifiers()));
        assertEquals(byte[].class, export.getReturnType());
    }
}
