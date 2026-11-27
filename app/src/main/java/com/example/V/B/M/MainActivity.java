
package com.example.V.B.M;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.graphics.Bitmap;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AlertDialog;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private PreviewView cameraPreview;
    private TextView tvStatus;

    private Button btnRegister;
    private Button btnVerify;
    private Button btnDelete;
    private Button btnLogout;

    private ExecutorService cameraExecutor;
    private ExecutorService biometricExecutor;

    private FaceDetectorHelper faceDetectorHelper;
    private FaceEmbeddingExtractor embeddingExtractor;
    private SecureStorageManager storageManager;
    private BlinkLivenessHelper blinkHelper;

    private Bitmap latestFaceBitmap;

    private int lastFaceCount = -1;

    private final ArrayList<float[]> registrationEmbeddings =
            new ArrayList<>();

    private volatile boolean blinkChallengeActive = false;
    private volatile boolean processing = false;

    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(),
                    isGranted -> {
                        if (isGranted) {
                            startCamera();
                        } else {
                            tvStatus.setText(
                                    "Se necesita permiso para utilizar la cámara."
                            );
                        }
                    }
            );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        cameraPreview = findViewById(R.id.cameraPreview);
        tvStatus = findViewById(R.id.tvStatus);

        btnRegister = findViewById(R.id.btnRegister);
        btnVerify = findViewById(R.id.btnVerify);
        btnDelete = findViewById(R.id.btnDelete);
        btnLogout = findViewById(R.id.btnLogout);

        cameraExecutor = Executors.newSingleThreadExecutor();
        biometricExecutor = Executors.newSingleThreadExecutor();

        storageManager = new SecureStorageManager(this);

        if (!storageManager.isReady()) {
            tvStatus.setText(
                    "No se pudo inicializar el almacenamiento seguro."
            );
        }

        try {
            embeddingExtractor = new FaceEmbeddingExtractor(this);

            if (!embeddingExtractor.isReady()) {
                tvStatus.setText(
                        "Error al cargar el modelo facial: "
                                + embeddingExtractor.getInitializationError()
                );
            }

        } catch (Exception e) {
            tvStatus.setText("No se pudo inicializar el modelo facial.");
            e.printStackTrace();
        }

        try {
            blinkHelper = new BlinkLivenessHelper(this);

        } catch (Exception e) {
            tvStatus.setText("No se pudo inicializar el detector facial.");
            e.printStackTrace();
        }

        btnRegister.setOnClickListener(v -> requestRegistration());
        btnVerify.setOnClickListener(v -> verifyFace());
        btnDelete.setOnClickListener(v -> deleteFace());
        btnLogout.setOnClickListener(v -> logout());

        checkCameraPermission();
    }

    // CIERRE DE SESIÓN

    private void logout() {

        new AlertDialog.Builder(this)
                .setTitle("Cerrar sesión")
                .setMessage("¿Estás seguro de que deseas salir de tu sesión?")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Cerrar sesión", (dialog, which) -> {

                    blinkChallengeActive = false;
                    processing = false;
                    registrationEmbeddings.clear();

                    Intent intent = new Intent(
                            MainActivity.this,
                            LoginActivity.class
                    );

                    intent.setFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK
                                    | Intent.FLAG_ACTIVITY_CLEAR_TASK
                    );

                    startActivity(intent);
                    finish();
                })
                .show();
    }

    // CÁMARA

    private void checkCameraPermission() {

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED) {

            startCamera();

        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private void startCamera() {

        tvStatus.setText("Iniciando detector facial...");

        ListenableFuture<ProcessCameraProvider> cameraProviderFuture =
                ProcessCameraProvider.getInstance(this);

        cameraProviderFuture.addListener(() -> {

            try {

                ProcessCameraProvider cameraProvider =
                        cameraProviderFuture.get();

                if (faceDetectorHelper == null) {
                    faceDetectorHelper = new FaceDetectorHelper(this);
                }

                Preview preview = new Preview.Builder().build();

                preview.setSurfaceProvider(
                        cameraPreview.getSurfaceProvider()
                );

                ImageAnalysis imageAnalysis =
                        new ImageAnalysis.Builder()
                                .setBackpressureStrategy(
                                        ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                                )
                                .setOutputImageFormat(
                                        ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888
                                )
                                .build();

                imageAnalysis.setAnalyzer(
                        cameraExecutor,
                        new FaceAnalyzer(
                                faceDetectorHelper,
                                (faceCount, faceBitmap) -> {

                                    Bitmap verificationCopy = null;

                                    if (blinkChallengeActive) {

                                        if (faceCount == 1
                                                && faceBitmap != null
                                                && blinkHelper != null) {

                                            BlinkLivenessHelper.BlinkState state =
                                                    blinkHelper.processFrame(faceBitmap);

                                            if (state ==
                                                    BlinkLivenessHelper.BlinkState.BLINK_DETECTED
                                                    && blinkChallengeActive) {

                                                blinkChallengeActive = false;

                                                verificationCopy =
                                                        faceBitmap.copy(
                                                                Bitmap.Config.ARGB_8888,
                                                                false
                                                        );
                                            }

                                        } else if (blinkHelper != null) {
                                            blinkHelper.reset();
                                        }
                                    }

                                    Bitmap finalVerificationCopy =
                                            verificationCopy;

                                    runOnUiThread(() -> {

                                        if (isFinishing() || isDestroyed()) {
                                            if (finalVerificationCopy != null) {
                                                finalVerificationCopy.recycle();
                                            }
                                            return;
                                        }

                                        if (latestFaceBitmap != null
                                                && latestFaceBitmap != faceBitmap) {

                                            if (!latestFaceBitmap.isRecycled()) {
                                                latestFaceBitmap.recycle();
                                            }

                                            latestFaceBitmap = null;
                                        }

                                        if (faceCount == 1 && faceBitmap != null) {
                                            latestFaceBitmap = faceBitmap;
                                        }

                                        if (lastFaceCount != faceCount) {

                                            lastFaceCount = faceCount;

                                            if (faceCount == 0) {
                                                tvStatus.setText(
                                                        "No se detecta ningún rostro."
                                                );

                                            } else if (faceCount == 1) {

                                                if (!blinkChallengeActive
                                                        && finalVerificationCopy == null
                                                        && !processing) {

                                                    tvStatus.setText(
                                                            "Rostro detectado."
                                                    );
                                                }

                                            } else {
                                                tvStatus.setText(
                                                        "Se detectaron varios rostros. Solo puede haber uno."
                                                );
                                            }
                                        }

                                        if (finalVerificationCopy != null) {

                                            tvStatus.setText(
                                                    "Parpadeo detectado. Verificando identidad..."
                                            );

                                            performVerification(
                                                    finalVerificationCopy
                                            );
                                        }
                                    });
                                }
                        )
                );

                CameraSelector cameraSelector =
                        new CameraSelector.Builder()
                                .requireLensFacing(
                                        CameraSelector.LENS_FACING_FRONT
                                )
                                .build();

                cameraProvider.unbindAll();

                cameraProvider.bindToLifecycle(
                        this,
                        cameraSelector,
                        preview,
                        imageAnalysis
                );

            } catch (ExecutionException | InterruptedException e) {

                tvStatus.setText("Error al iniciar la cámara.");
                e.printStackTrace();

                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }

            } catch (Exception e) {

                tvStatus.setText("Error al iniciar el detector facial.");
                e.printStackTrace();
            }

        }, ContextCompat.getMainExecutor(this));
    }

    // REGISTRO

    private void requestRegistration() {

        if (processing || blinkChallengeActive) {
            return;
        }

        if (embeddingExtractor == null || !embeddingExtractor.isReady()) {
            tvStatus.setText("El modelo facial no está disponible.");
            return;
        }

        if (storageManager == null || !storageManager.isReady()) {
            tvStatus.setText("El almacenamiento seguro no está disponible.");
            return;
        }

        String savedName = storageManager.getUserName();
        String savedId = storageManager.getUserId();

        boolean userExists =
                savedName != null && !savedName.trim().isEmpty()
                        && savedId != null && !savedId.trim().isEmpty();

        if (!userExists) {
            showUserDataDialog();
            return;
        }

        if (!storageManager.hasConsent()) {
            showConsentDialog(savedName, savedId);
            return;
        }

        captureRegistrationSample();
    }

    // DATOS DEL USUARIO

    private void showUserDataDialog() {

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(50, 20, 50, 10);

        EditText inputName = new EditText(this);
        inputName.setHint("Nombre completo");
        inputName.setSingleLine(true);

        EditText inputId = new EditText(this);
        inputId.setHint("Número de identificación");
        inputId.setSingleLine(true);
        inputId.setInputType(InputType.TYPE_CLASS_TEXT);

        layout.addView(
                inputName,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                )
        );

        layout.addView(
                inputId,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                )
        );

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Registro de usuario")
                .setMessage(
                        "Ingresa los datos de la persona que realizará el registro biométrico."
                )
                .setView(layout)
                .setNegativeButton("Cancelar", (d, w) ->
                        tvStatus.setText("Registro cancelado.")
                )
                .setPositiveButton("Continuar", null)
                .create();

        dialog.setOnShowListener(d -> {

            Button positiveButton =
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE);

            positiveButton.setOnClickListener(v -> {

                String name = inputName.getText().toString().trim();
                String id = inputId.getText().toString().trim();

                if (name.isEmpty()) {
                    inputName.setError("Ingresa el nombre completo.");
                    return;
                }

                if (id.isEmpty()) {
                    inputId.setError("Ingresa el número de identificación.");
                    return;
                }

                dialog.dismiss();
                showConsentDialog(name, id);
            });
        });

        dialog.show();
    }

    // CONSENTIMIENTO

    private void showConsentDialog(String userName, String userId) {

        String consentMessage =
                "Antes de continuar, debes leer y aceptar lo siguiente:\n\n"
                        + "1. VBM recopilará características biométricas "
                        + "de tu rostro mediante la cámara del dispositivo.\n\n"
                        + "2. Estas características se utilizarán para "
                        + "registrar y verificar tu identidad dentro de la aplicación.\n\n"
                        + "3. Se almacenarán tu nombre, identificación, "
                        + "tres muestras biométricas y la fecha de aceptación "
                        + "del consentimiento.\n\n"
                        + "4. La información se almacenará cifrada "
                        + "en este dispositivo.\n\n"
                        + "5. Puedes solicitar la eliminación de toda "
                        + "la información mediante el botón "
                        + "'Eliminar registro'.\n\n"
                        + "La captura biométrica solo comenzará "
                        + "si aceptas expresamente.";

        new AlertDialog.Builder(this)
                .setTitle("Consentimiento informado")
                .setMessage(consentMessage)
                .setCancelable(false)
                .setNegativeButton("No acepto", (dialog, which) ->
                        tvStatus.setText(
                                "Consentimiento rechazado. No se inició el registro."
                        )
                )
                .setPositiveButton("Acepto", (dialog, which) -> {

                    boolean userSaved =
                            storageManager.saveUserData(userName, userId);

                    boolean consentSaved =
                            userSaved && storageManager.saveConsent(true);

                    if (!consentSaved) {

                        storageManager.deleteAllData();

                        tvStatus.setText(
                                "No se pudieron guardar los datos y el consentimiento."
                        );

                        return;
                    }

                    tvStatus.setText(
                            "Consentimiento aceptado. Iniciando registro facial..."
                    );

                    captureRegistrationSample();
                })
                .show();
    }

    // CAPTURA DE LAS TRES MUESTRAS CON VALIDACIÓN DE POSICIÓN

    private void captureRegistrationSample() {

        if (registrationEmbeddings.size() >= 3) {
            registrationEmbeddings.clear();
        }

        if (processing) {
            return;
        }

        Bitmap faceCopy = getCurrentFaceCopy();

        if (faceCopy == null) {
            tvStatus.setText(
                    "No hay un rostro válido frente a la cámara."
            );
            return;
        }

        if (lastFaceCount != 1) {
            faceCopy.recycle();
            tvStatus.setText(
                    "Debe haber exactamente un rostro frente a la cámara."
            );
            return;
        }

        processing = true;

        int sampleNumber = registrationEmbeddings.size() + 1;

        tvStatus.setText(
                "Validando posición del rostro para la muestra "
                        + sampleNumber + " de 3..."
        );

        biometricExecutor.execute(() -> {

            try {

                BlinkLivenessHelper.HeadPose detectedPose =
                        blinkHelper.detectHeadPose(faceCopy);

                BlinkLivenessHelper.HeadPose requiredPose;

                if (sampleNumber == 1) {
                    requiredPose = BlinkLivenessHelper.HeadPose.FRONT;
                } else if (sampleNumber == 2) {
                    requiredPose = BlinkLivenessHelper.HeadPose.TURNED_LEFT;
                } else {
                    requiredPose = BlinkLivenessHelper.HeadPose.TURNED_RIGHT;
                }

                if (detectedPose != requiredPose) {

                    runOnUiThread(() -> {

                        processing = false;

                        if (detectedPose ==
                                BlinkLivenessHelper.HeadPose.NO_FACE) {

                            tvStatus.setText(
                                    "No se pudo determinar la orientación del rostro. Intenta nuevamente."
                            );

                        } else if (sampleNumber == 1) {

                            tvStatus.setText(
                                    "Para la primera muestra, mira directamente hacia la cámara."
                            );

                        } else if (sampleNumber == 2) {

                            tvStatus.setText(
                                    "Para la segunda muestra, gira la cabeza hacia la izquierda."
                            );

                        } else {

                            tvStatus.setText(
                                    "Para la tercera muestra, gira la cabeza hacia la derecha."
                            );
                        }
                    });

                    return;
                }

                float[] embedding =
                        embeddingExtractor.extractEmbedding(faceCopy);

                if (embedding == null || embedding.length == 0) {

                    runOnUiThread(() -> {
                        processing = false;
                        tvStatus.setText(
                                "No se pudo procesar el rostro."
                        );
                    });

                    return;
                }

                runOnUiThread(() -> {

                    registrationEmbeddings.add(embedding);
                    processing = false;

                    if (registrationEmbeddings.size() == 1) {

                        tvStatus.setText(
                                "Primera muestra registrada. Ahora gira la cabeza hacia la izquierda y pulsa Registrar rostro."
                        );

                    } else if (registrationEmbeddings.size() == 2) {

                        tvStatus.setText(
                                "Segunda muestra registrada. Ahora gira la cabeza hacia la derecha y pulsa Registrar rostro."
                        );

                    } else {

                        float[][] samples = registrationEmbeddings.toArray(
                                new float[registrationEmbeddings.size()][]
                        );

                        boolean saved = storageManager.saveEmbeddings(samples);

                        registrationEmbeddings.clear();

                        if (saved) {
                            tvStatus.setText(
                                    "Las tres muestras faciales fueron registradas correctamente."
                            );
                        } else {
                            tvStatus.setText(
                                    "No se pudieron guardar las muestras faciales."
                            );
                        }
                    }
                });

            } catch (Exception e) {

                runOnUiThread(() -> {
                    processing = false;
                    tvStatus.setText(
                            "Error al validar o procesar la muestra facial."
                    );
                });

                e.printStackTrace();

            } finally {
                if (!faceCopy.isRecycled()) {
                    faceCopy.recycle();
                }
            }
        });
    }

    // VERIFICACIÓN Y PARPADEO

    private void verifyFace() {

        if (processing || blinkChallengeActive) {
            return;
        }

        if (embeddingExtractor == null || !embeddingExtractor.isReady()) {
            tvStatus.setText("El modelo facial no está disponible.");
            return;
        }

        if (blinkHelper == null) {
            tvStatus.setText("El detector de parpadeo no está disponible.");
            return;
        }

        if (!storageManager.hasConsent()
                || storageManager.getUserId() == null
                || !storageManager.hasStoredEmbeddings()) {

            tvStatus.setText(
                    "No existe un registro biométrico válido."
            );
            return;
        }

        if (latestFaceBitmap == null
                || latestFaceBitmap.isRecycled()
                || lastFaceCount != 1) {

            tvStatus.setText(
                    "Coloca un solo rostro frente a la cámara."
            );
            return;
        }

        processing = true;

        blinkHelper.reset();
        blinkChallengeActive = true;

        tvStatus.setText(
                "Prueba de vida: parpadea para verificar tu identidad."
        );
    }

    // COMPARACIÓN BIOMÉTRICA

    private void performVerification(Bitmap faceCopy) {

        biometricExecutor.execute(() -> {

            try {

                float[] liveEmbedding =
                        embeddingExtractor.extractEmbedding(faceCopy);

                float[][] storedEmbeddings =
                        storageManager.getEmbeddings();

                if (liveEmbedding == null
                        || storedEmbeddings == null
                        || storedEmbeddings.length != 3) {

                    runOnUiThread(() -> {
                        processing = false;
                        tvStatus.setText(
                                "No se pudieron recuperar las muestras registradas."
                        );
                    });

                    return;
                }

                float similarity =
                        BiometricMatcher.calculateBestSimilarity(
                                liveEmbedding,
                                storedEmbeddings
                        );

                boolean verified =
                        BiometricMatcher.verifyIdentity(
                                liveEmbedding,
                                storedEmbeddings
                        );

                runOnUiThread(() -> {

                    processing = false;

                    if (verified) {

                        tvStatus.setText(
                                "Prueba de vida superada. Rostro verificado. Similitud: "
                                        + String.format("%.2f", similarity * 100)
                                        + "%"
                        );

                    } else {

                        tvStatus.setText(
                                "Prueba de vida superada, pero rostro no verificado. Similitud: "
                                        + String.format("%.2f", similarity * 100)
                                        + "%"
                        );
                    }
                });

            } catch (Exception e) {

                runOnUiThread(() -> {
                    processing = false;
                    tvStatus.setText(
                            "Error durante la verificación facial."
                    );
                });

                e.printStackTrace();

            } finally {
                faceCopy.recycle();
            }
        });
    }

    // ELIMINACIÓN DE DATOS

    private void deleteFace() {

        if (processing || blinkChallengeActive) {
            tvStatus.setText(
                    "Espera a que termine el proceso actual."
            );
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("Eliminar toda la información")
                .setMessage(
                        "Esta acción eliminará permanentemente:\n\n"
                                + "• Nombre del usuario.\n"
                                + "• Número de identificación.\n"
                                + "• Las tres muestras faciales.\n"
                                + "• El consentimiento biométrico.\n"
                                + "• La fecha de aceptación.\n\n"
                                + "¿Deseas continuar?"
                )
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Eliminar todo", (dialog, which) -> {

                    registrationEmbeddings.clear();

                    boolean deleted = storageManager.deleteAllData();

                    if (deleted) {
                        tvStatus.setText(
                                "Toda la información del usuario fue eliminada."
                        );
                    } else {
                        tvStatus.setText(
                                "No se pudo eliminar toda la información."
                        );
                    }
                })
                .show();
    }

    // UTILIDADES

    private Bitmap getCurrentFaceCopy() {

        if (latestFaceBitmap == null
                || latestFaceBitmap.isRecycled()) {
            return null;
        }

        return latestFaceBitmap.copy(
                Bitmap.Config.ARGB_8888,
                false
        );
    }

    // LIBERACIÓN DE RECURSOS

    @Override
    protected void onDestroy() {
        super.onDestroy();

        blinkChallengeActive = false;

        if (cameraExecutor != null) {
            cameraExecutor.shutdown();
        }

        if (biometricExecutor != null) {
            biometricExecutor.shutdown();
        }

        if (faceDetectorHelper != null) {
            faceDetectorHelper.close();
        }

        if (blinkHelper != null) {
            blinkHelper.close();
        }

        if (embeddingExtractor != null) {
            embeddingExtractor.close();
        }

        if (latestFaceBitmap != null
                && !latestFaceBitmap.isRecycled()) {

            latestFaceBitmap.recycle();
            latestFaceBitmap = null;
        }
    }
}
