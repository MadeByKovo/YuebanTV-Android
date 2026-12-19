package local.yueban.independent;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.ContextWrapper;
import com.limelight.binding.crypto.AndroidCryptoProvider;
import java.io.File;
import java.math.BigInteger;
import java.nio.file.Files;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.util.Date;
import javax.security.auth.x500.X500Principal;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.x509.X509V3CertificateGenerator;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class SecurityCompatibilityTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void providerHasSecurityFixes() {
        assertEquals("1.87", new BouncyCastleProvider().getVersionStr());
    }

    @Test public void wirelessAdbCertificateApiStillWorks() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        X509V3CertificateGenerator cert = new X509V3CertificateGenerator();
        X500Principal name = new X500Principal("CN=Yueban Local Control");
        cert.setSerialNumber(BigInteger.ONE);
        cert.setIssuerDN(name);
        cert.setSubjectDN(name);
        cert.setPublicKey(pair.getPublic());
        cert.setNotBefore(new Date(System.currentTimeMillis() - 60000));
        cert.setNotAfter(new Date(System.currentTimeMillis() + 3600000));
        cert.setSignatureAlgorithm("SHA256WithRSAEncryption");
        X509Certificate identity = cert.generate(pair.getPrivate());
        identity.verify(pair.getPublic());
        assertEquals(name, identity.getSubjectX500Principal());
    }

    @Test public void streamingIdentitySurvivesRestart() throws Exception {
        File dir = temp.newFolder();
        Context context = new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override public File getFilesDir() { return dir; }
        };
        AndroidCryptoProvider first = new AndroidCryptoProvider(context);
        X509Certificate identity = first.getClientCertificate();
        assertNotNull(identity);
        identity.verify(identity.getPublicKey());
        byte[] pem = Files.readAllBytes(new File(dir, "client.crt").toPath());
        AndroidCryptoProvider reopened = new AndroidCryptoProvider(context);
        assertArrayEquals(pem, reopened.getPemEncodedClientCertificate());
        assertEquals(identity, reopened.getClientCertificate());
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(reopened.getClientPrivateKey());
        signature.update(pem);
        byte[] signed = signature.sign();
        signature.initVerify(identity);
        signature.update(pem);
        assertTrue(signature.verify(signed));
    }
}
