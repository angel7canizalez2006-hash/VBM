
package com.example.V.B.M;

import android.content.Context;

import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.facedetector.FaceDetector;
import com.google.mediapipe.tasks.vision.facedetector.FaceDetectorResult;

public class FaceDetectorHelper {

    private FaceDetector faceDetector;

    public FaceDetectorHelper(Context context) {
        try {
            BaseOptions baseOptions = BaseOptions.builder()
                    .setModelAssetPath("blaze_face_short_range.tflite")
                    .build();

            FaceDetector.FaceDetectorOptions options =
                    FaceDetector.FaceDetectorOptions.builder()
                            .setBaseOptions(baseOptions)
                            .setRunningMode(RunningMode.IMAGE)
                            .build();

            faceDetector = FaceDetector.createFromOptions(context, options);

        } catch (Exception e) {
            throw new RuntimeException(
                    "No se pudo inicializar el detector facial", e
            );
        }
    }

    public FaceDetectorResult detect(
            com.google.mediapipe.framework.image.MPImage image
    ) {
        if (faceDetector == null) {
            return null;
        }

        return faceDetector.detect(image);
    }

    public void close() {
        if (faceDetector != null) {
            faceDetector.close();
            faceDetector = null;
        }
    }
}
