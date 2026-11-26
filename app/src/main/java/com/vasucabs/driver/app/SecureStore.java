package com.vasucabs.driver.app;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import org.json.JSONObject;
import java.io.*;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

public final class SecureStore {
    private static final Object LOCK = new Object();
    private final AtomicFile file;
    private static final String ALIAS = "vasu-driver-state-v1";
    public SecureStore(Context context) { file = new AtomicFile(new File(context.getFilesDir(), "partner-state.enc")); }
    private SecretKey key() throws Exception {
        KeyStore keys = KeyStore.getInstance("AndroidKeyStore"); keys.load(null);
        if (keys.containsAlias(ALIAS)) return ((KeyStore.SecretKeyEntry) keys.getEntry(ALIAS, null)).getSecretKey();
        KeyGenerator generator = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }
    public JSONObject read() {
        synchronized (LOCK) {
            if (!file.getBaseFile().exists() && !new File(file.getBaseFile().getPath()+".bak").exists()) return new JSONObject();
            try (DataInputStream input = new DataInputStream(file.openRead())) {
                int size = input.readInt(); if (size != 12) throw new IOException("Invalid encrypted state");
                byte[] iv = new byte[size]; input.readFully(iv); byte[] data = readFully(input);
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
                return new JSONObject(new String(cipher.doFinal(data), java.nio.charset.StandardCharsets.UTF_8));
            } catch (Exception ex) { throw new IllegalStateException("Saved trip data could not be opened. Do not clear app data during a trip.", ex); }
        }
    }
    public void write(JSONObject value) {
        synchronized (LOCK) {
            FileOutputStream output = null;
            try {
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, key());
                byte[] data = cipher.doFinal(value.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                output = file.startWrite(); DataOutputStream stream = new DataOutputStream(output);
                stream.writeInt(cipher.getIV().length); stream.write(cipher.getIV()); stream.write(data); stream.flush(); file.finishWrite(output);
            } catch (Exception ex) { if (output != null) file.failWrite(output); throw new IllegalStateException("Trip data could not be saved. Free storage and try again.", ex); }
        }
    }
    public void update(java.util.function.Consumer<JSONObject> mutation) { synchronized (LOCK) { JSONObject state = read(); mutation.accept(state); write(state); } }
    public static byte[] readFully(InputStream input) throws IOException {
        ByteArrayOutputStream output=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int count;
        while((count=input.read(buffer))!=-1) {output.write(buffer,0,count);if(output.size()>20*1024*1024)throw new IOException("Response is too large");}
        return output.toByteArray();
    }
    public static void put(JSONObject object, String key, Object value) { try { object.put(key,value); } catch (org.json.JSONException ex) { throw new IllegalArgumentException(ex); } }
}
