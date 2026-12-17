package local.yueban.independent;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

/** Device-bound credentials. Never falls back to plaintext when the key is unavailable. */
final class SourceSecrets {
 private static final String ALIAS="flipbox.media.webdav.v1";
 private static synchronized SecretKey key()throws Exception{KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);if(store.containsAlias(ALIAS))return (SecretKey)store.getKey(ALIAS,null);KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");generator.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());return generator.generateKey();}
 static JSONObject seal(JSONObject config)throws Exception{JSONObject copy=new JSONObject(config.toString());String plain=new JSONObject().put("user",copy.optString("user")).put("password",copy.optString("password")).toString();copy.remove("user");copy.remove("password");copy.put("credential",encrypt(key(),plain,copy.getString("id")));return copy;}
 static JSONObject open(JSONObject config)throws Exception{JSONObject copy=new JSONObject(config.toString());if(copy.has("credential")){JSONObject secret=new JSONObject(decrypt(key(),copy.getJSONObject("credential"),copy.getString("id")));copy.put("user",secret.getString("user"));copy.put("password",secret.getString("password"));copy.remove("credential");}return copy;}
 static JSONObject encrypt(SecretKey key,String plain,String id)throws Exception{Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key);cipher.updateAAD(id.getBytes(StandardCharsets.UTF_8));return new JSONObject().put("iv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP)).put("data",Base64.encodeToString(cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP));}
 static String decrypt(SecretKey key,JSONObject secret,String id)throws Exception{Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Base64.decode(secret.getString("iv"),Base64.NO_WRAP)));cipher.updateAAD(id.getBytes(StandardCharsets.UTF_8));return new String(cipher.doFinal(Base64.decode(secret.getString("data"),Base64.NO_WRAP)),StandardCharsets.UTF_8);}
}
