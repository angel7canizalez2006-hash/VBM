
package com.example.V.B.M;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public class LoginActivity extends AppCompatActivity {

    private static final String PREFS = "vbm_auth";
    private static final String KEY_SALT = "password_salt";
    private static final String KEY_HASH = "password_hash";
    private static final String KEY_ATTEMPTS = "failed_attempts";
    private static final String KEY_LOCK_UNTIL = "lock_until";

    private static final int MAX_ATTEMPTS = 5;
    private static final long LOCK_DURATION = 60_000L;
    private static final int ITERATIONS = 120_000;
    private static final int KEY_LENGTH = 256;

    private SharedPreferences preferences;

    private EditText passwordInput;
    private EditText confirmInput;
    private TextView title;
    private TextView message;
    private Button actionButton;

    private boolean firstSetup;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        preferences = getSharedPreferences(PREFS, MODE_PRIVATE);

        firstSetup = !preferences.contains(KEY_HASH);

        createInterface();
        updateInterface();
    }

    private void createInterface() {

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(40, 40, 40, 40);
        root.setBackgroundColor(Color.rgb(18, 22, 30));

        title = new TextView(this);
        title.setTextColor(Color.WHITE);
        title.setTextSize(28);
        title.setGravity(Gravity.CENTER);
        title.setText("VBM");

        message = new TextView(this);
        message.setTextColor(Color.LTGRAY);
        message.setTextSize(16);
        message.setGravity(Gravity.CENTER);
        message.setPadding(0, 20, 0, 25);

        passwordInput = new EditText(this);
        passwordInput.setSingleLine(true);
        passwordInput.setTextColor(Color.WHITE);
        passwordInput.setHintTextColor(Color.GRAY);
        passwordInput.setHint("Contraseña");
        passwordInput.setInputType(
                InputType.TYPE_CLASS_TEXT |
                        InputType.TYPE_TEXT_VARIATION_PASSWORD
        );

        confirmInput = new EditText(this);
        confirmInput.setSingleLine(true);
        confirmInput.setTextColor(Color.WHITE);
        confirmInput.setHintTextColor(Color.GRAY);
        confirmInput.setHint("Confirmar contraseña");
        confirmInput.setInputType(
                InputType.TYPE_CLASS_TEXT |
                        InputType.TYPE_TEXT_VARIATION_PASSWORD
        );

        actionButton = new Button(this);
        actionButton.setTextSize(16);

        LinearLayout.LayoutParams fieldParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        fieldParams.setMargins(0, 12, 0, 12);

        root.addView(title, fieldParams);
        root.addView(message, fieldParams);
        root.addView(passwordInput, fieldParams);
        root.addView(confirmInput, fieldParams);
        root.addView(actionButton, fieldParams);

        setContentView(root);

        actionButton.setOnClickListener(v -> handleAuthentication());
    }

    private void updateInterface() {

        firstSetup = !preferences.contains(KEY_HASH);

        if (firstSetup) {
            title.setText("Configurar VBM");
            message.setText(
                    "Crea una contraseña para proteger el acceso a la aplicación."
            );
            confirmInput.setVisibility(android.view.View.VISIBLE);
            actionButton.setText("Crear contraseña");
        } else {
            title.setText("Iniciar sesión");
            message.setText(
                    "Introduce tu contraseña para acceder al sistema biométrico."
            );
            confirmInput.setVisibility(android.view.View.GONE);
            actionButton.setText("Ingresar");
        }
    }

    private void handleAuthentication() {

        String password = passwordInput.getText().toString();

        if (password.isEmpty()) {
            passwordInput.setError("Introduce una contraseña");
            return;
        }

        if (firstSetup) {
            createPassword(password);
        } else {
            authenticate(password);
        }
    }

    private void createPassword(String password) {

        String confirmation = confirmInput.getText().toString();

        if (password.length() < 8) {
            passwordInput.setError(
                    "La contraseña debe tener al menos 8 caracteres"
            );
            return;
        }

        if (!password.equals(confirmation)) {
            confirmInput.setError("Las contraseñas no coinciden");
            return;
        }

        try {
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);

            byte[] hash = derivePassword(password, salt);

            boolean saved = preferences.edit()
                    .putString(KEY_SALT, android.util.Base64.encodeToString(
                            salt, android.util.Base64.NO_WRAP))
                    .putString(KEY_HASH, android.util.Base64.encodeToString(
                            hash, android.util.Base64.NO_WRAP))
                    .putInt(KEY_ATTEMPTS, 0)
                    .putLong(KEY_LOCK_UNTIL, 0)
                    .commit();

            if (!saved) {
                message.setText("No se pudo guardar la contraseña.");
                return;
            }

            openMainActivity();

        } catch (Exception e) {
            message.setText("Error al configurar la contraseña.");
        }
    }

    private void authenticate(String password) {

        long lockUntil = preferences.getLong(KEY_LOCK_UNTIL, 0);
        long currentTime = System.currentTimeMillis();

        if (currentTime < lockUntil) {
            long remaining = (lockUntil - currentTime + 999) / 1000;
            message.setText(
                    "Acceso bloqueado. Intenta nuevamente en "
                            + remaining + " segundos."
            );
            return;
        }

        try {
            String savedSalt = preferences.getString(KEY_SALT, null);
            String savedHash = preferences.getString(KEY_HASH, null);

            if (savedSalt == null || savedHash == null) {
                message.setText("No se encontraron las credenciales.");
                return;
            }

            byte[] salt = android.util.Base64.decode(
                    savedSalt, android.util.Base64.DEFAULT
            );

            byte[] expectedHash = android.util.Base64.decode(
                    savedHash, android.util.Base64.DEFAULT
            );

            byte[] enteredHash = derivePassword(password, salt);

            if (MessageDigest.isEqual(expectedHash, enteredHash)) {

                preferences.edit()
                        .putInt(KEY_ATTEMPTS, 0)
                        .putLong(KEY_LOCK_UNTIL, 0)
                        .apply();

                openMainActivity();

            } else {

                int attempts = preferences.getInt(KEY_ATTEMPTS, 0) + 1;

                if (attempts >= MAX_ATTEMPTS) {

                    preferences.edit()
                            .putInt(KEY_ATTEMPTS, 0)
                            .putLong(
                                    KEY_LOCK_UNTIL,
                                    currentTime + LOCK_DURATION
                            )
                            .apply();

                    message.setText(
                            "Has alcanzado 5 intentos fallidos. "
                                    + "Acceso bloqueado durante 60 segundos."
                    );

                } else {

                    preferences.edit()
                            .putInt(KEY_ATTEMPTS, attempts)
                            .apply();

                    message.setText(
                            "Contraseña incorrecta. Intentos restantes: "
                                    + (MAX_ATTEMPTS - attempts)
                    );
                }

                passwordInput.setText("");
            }

        } catch (Exception e) {
            message.setText("No se pudo verificar la contraseña.");
        }
    }

    private byte[] derivePassword(String password, byte[] salt)
            throws Exception {

        PBEKeySpec spec = new PBEKeySpec(
                password.toCharArray(),
                salt,
                ITERATIONS,
                KEY_LENGTH
        );

        try {
            SecretKeyFactory factory =
                    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");

            return factory.generateSecret(spec).getEncoded();

        } finally {
            spec.clearPassword();
        }
    }

    private void openMainActivity() {

        Intent intent = new Intent(this, MainActivity.class);
        startActivity(intent);
        finish();
    }
}
