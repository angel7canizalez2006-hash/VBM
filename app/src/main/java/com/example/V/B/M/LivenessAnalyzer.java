package com.example.V.B.M;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;

public class LivenessAnalyzer implements ImageAnalysis.Analyzer {


    private int frameCount = 0;
    private SecureStorageManager storageManager;
    public interface LivenessCallback {
        void onLivenessVerified(ImageProxy image);
        void onLivenessFailed();
    }

    private final LivenessCallback callback;

    public LivenessAnalyzer(Context context, LivenessCallback callback) {
        this.callback = callback;
        this.storageManager = new SecureStorageManager(context);
    }

    @Override
    public void analyze(@NonNull ImageProxy image) {
        frameCount++;
        // Procesamos 1 de cada 3 fotogramas para mitigar consumo de batería y CPU
        if (frameCount % 3 != 0) {
            image.close();
            return;
        }

        // Aquí se integrará la lógica de MediaPipe para calcular el EAR.
        // Por ahora, simulamos una verificación exitosa para continuar el flujo.
        boolean isLivenessPassed = true;

        if (isLivenessPassed) {
            callback.onLivenessVerified(image);
        } else {
            image.close();
            callback.onLivenessFailed();
        }
    }
}