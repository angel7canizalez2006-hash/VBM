
package com.example.V.B.M;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import java.io.IOException;
import java.security.GeneralSecurityException;

public class SecureStorageManager {

    private SharedPreferences sharedPreferences;

    private static final String PREF_NAME = "secure_prefs";

    // Datos del usuario
    private static final String USER_NAME_KEY = "user_name";
    private static final String USER_ID_KEY = "user_id";

    // Tres muestras biométricas
    private static final String EMBEDDING_1 = "embedding_1";
    private static final String EMBEDDING_2 = "embedding_2";
    private static final String EMBEDDING_3 = "embedding_3";

    // Consentimiento informado
    private static final String CONSENT_KEY = "biometric_consent";
    private static final String CONSENT_DATE_KEY = "consent_date";

    public SecureStorageManager(Context context) {

        try {
            MasterKey masterKey = new MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build();

            sharedPreferences = EncryptedSharedPreferences.create(
                    context,
                    PREF_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            );

        } catch (GeneralSecurityException | IOException e) {
            e.printStackTrace();
            sharedPreferences = null;
        }
    }

    public boolean isReady() {
        return sharedPreferences != null;
    }

    // =====================================
    // DATOS DEL USUARIO
    // =====================================

    public boolean saveUserData(String userName, String userId) {

        if (!isReady() || userName == null || userId == null
                || userName.trim().isEmpty()
                || userId.trim().isEmpty()) {
            return false;
        }

        return sharedPreferences.edit()
                .putString(USER_NAME_KEY, userName.trim())
                .putString(USER_ID_KEY, userId.trim())
                .commit();
    }

    public String getUserName() {
        return isReady()
                ? sharedPreferences.getString(USER_NAME_KEY, null)
                : null;
    }

    public String getUserId() {
        return isReady()
                ? sharedPreferences.getString(USER_ID_KEY, null)
                : null;
    }

    // =====================================
    // ALMACENAMIENTO DE TRES EMBEDDINGS
    // =====================================

    public boolean saveEmbeddings(float[][] embeddings) {

        if (!isReady() || embeddings == null
                || embeddings.length != 3) {
            return false;
        }

        String[] keys = {
                EMBEDDING_1,
                EMBEDDING_2,
                EMBEDDING_3
        };

        SharedPreferences.Editor editor = sharedPreferences.edit();

        for (int i = 0; i < 3; i++) {

            if (embeddings[i] == null || embeddings[i].length == 0) {
                return false;
            }

            StringBuilder data = new StringBuilder();

            for (int j = 0; j < embeddings[i].length; j++) {

                float value = embeddings[i][j];

                if (Float.isNaN(value) || Float.isInfinite(value)) {
                    return false;
                }

                if (j > 0) {
                    data.append(",");
                }

                data.append(value);
            }

            editor.putString(keys[i], data.toString());
        }

        return editor.commit();
    }

    public float[][] getEmbeddings() {

        if (!isReady()) {
            return null;
        }

        String[] keys = {
                EMBEDDING_1,
                EMBEDDING_2,
                EMBEDDING_3
        };

        float[][] embeddings = new float[3][];

        for (int i = 0; i < 3; i++) {

            String data = sharedPreferences.getString(keys[i], null);

            if (data == null || data.isEmpty()) {
                return null;
            }

            try {

                String[] parts = data.split(",");
                embeddings[i] = new float[parts.length];

                for (int j = 0; j < parts.length; j++) {

                    float value = Float.parseFloat(parts[j]);

                    if (Float.isNaN(value) || Float.isInfinite(value)) {
                        return null;
                    }

                    embeddings[i][j] = value;
                }

            } catch (NumberFormatException e) {
                return null;
            }
        }

        if (embeddings[0].length != embeddings[1].length
                || embeddings[1].length != embeddings[2].length) {
            return null;
        }

        return embeddings;
    }

    public boolean hasStoredEmbeddings() {
        return getEmbeddings() != null;
    }

    // =====================================
    // CONSENTIMIENTO INFORMADO
    // =====================================

    public boolean saveConsent(boolean accepted) {

        if (!isReady()) {
            return false;
        }

        SharedPreferences.Editor editor = sharedPreferences.edit();

        editor.putBoolean(CONSENT_KEY, accepted);

        if (accepted) {
            editor.putLong(
                    CONSENT_DATE_KEY,
                    System.currentTimeMillis()
            );
        } else {
            editor.remove(CONSENT_DATE_KEY);
        }

        return editor.commit();
    }

    public boolean hasConsent() {
        return isReady()
                && sharedPreferences.getBoolean(CONSENT_KEY, false);
    }

    public long getConsentDate() {
        return isReady()
                ? sharedPreferences.getLong(CONSENT_DATE_KEY, 0)
                : 0;
    }

    // =====================================
    // COMPATIBILIDAD CON EL CÓDIGO ANTERIOR
    // =====================================

    public void saveEmbedding(float[] embedding) {

        if (embedding == null) {
            return;
        }

        saveEmbeddings(new float[][]{
                embedding,
                embedding,
                embedding
        });
    }

    public float[] getStoredEmbedding() {

        float[][] embeddings = getEmbeddings();

        return embeddings == null ? null : embeddings[0];
    }

    public boolean hasStoredEmbedding() {
        return getStoredEmbedding() != null;
    }

    public void deleteEmbedding() {
        if (isReady()) {
            sharedPreferences.edit()
                    .remove(EMBEDDING_1)
                    .remove(EMBEDDING_2)
                    .remove(EMBEDDING_3)
                    .commit();
        }
    }

    // =====================================
    // ELIMINACIÓN COMPLETA DE INFORMACIÓN
    // =====================================

    public boolean deleteAllData() {

        if (!isReady()) {
            return false;
        }

        return sharedPreferences.edit()
                .clear()
                .commit();
    }
}
