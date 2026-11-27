
package com.example.V.B.M;

import android.content.Context;
import android.graphics.Bitmap;

import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;

import java.util.List;

public class BlinkLivenessHelper {

    public enum BlinkState {
        NO_FACE,
        WAITING_FOR_OPEN,
        WAITING_FOR_CLOSE,
        WAITING_FOR_REOPEN,
        BLINK_DETECTED
    }

    public enum HeadPose {
        NO_FACE,
        FRONT,
        TURNED_LEFT,
        TURNED_RIGHT
    }

    private FaceLandmarker faceLandmarker;

    private BlinkState currentState = BlinkState.WAITING_FOR_OPEN;

    private int closedFrames = 0;
    private int openFrames = 0;

    private static final float CLOSED_THRESHOLD = 0.18f;
    private static final float OPEN_THRESHOLD = 0.23f;

    private static final int REQUIRED_CLOSED_FRAMES = 2;
    private static final int REQUIRED_OPEN_FRAMES = 2;

    // Umbral inicial de orientación facial.
    private static final float HEAD_POSE_THRESHOLD = 0.12f;

    public BlinkLivenessHelper(Context context) {

        try {
            BaseOptions baseOptions = BaseOptions.builder()
                    .setModelAssetPath("face_landmarker.task")
                    .build();

            FaceLandmarker.FaceLandmarkerOptions options =
                    FaceLandmarker.FaceLandmarkerOptions.builder()
                            .setBaseOptions(baseOptions)
                            .setRunningMode(RunningMode.IMAGE)
                            .setNumFaces(1)
                            .build();

            faceLandmarker =
                    FaceLandmarker.createFromOptions(context, options);

        } catch (Exception e) {
            throw new RuntimeException(
                    "No se pudo inicializar Face Landmarker", e
            );
        }
    }

    // DETECCIÓN DE PARPADEO

    public synchronized BlinkState processFrame(Bitmap bitmap) {

        if (faceLandmarker == null
                || bitmap == null
                || bitmap.isRecycled()) {
            return BlinkState.NO_FACE;
        }

        try {
            MPImage image = new BitmapImageBuilder(bitmap).build();

            FaceLandmarkerResult result =
                    faceLandmarker.detect(image);

            List<List<NormalizedLandmark>> faces =
                    result.faceLandmarks();

            if (faces == null || faces.size() != 1) {
                reset();
                return BlinkState.NO_FACE;
            }

            List<NormalizedLandmark> landmarks = faces.get(0);

            if (landmarks.size() < 468) {
                reset();
                return BlinkState.NO_FACE;
            }

            float leftEAR = calculateEAR(
                    landmarks, 362, 385, 387, 263, 373, 380
            );

            float rightEAR = calculateEAR(
                    landmarks, 33, 160, 158, 133, 153, 144
            );

            float averageEAR = (leftEAR + rightEAR) / 2.0f;

            return updateBlinkState(averageEAR);

        } catch (Exception e) {
            e.printStackTrace();
            return BlinkState.NO_FACE;
        }
    }

    // DETECCIÓN DE ORIENTACIÓN DEL ROSTRO

    public synchronized HeadPose detectHeadPose(Bitmap bitmap) {

        if (faceLandmarker == null
                || bitmap == null
                || bitmap.isRecycled()) {
            return HeadPose.NO_FACE;
        }

        try {
            MPImage image = new BitmapImageBuilder(bitmap).build();

            FaceLandmarkerResult result =
                    faceLandmarker.detect(image);

            List<List<NormalizedLandmark>> faces =
                    result.faceLandmarks();

            if (faces == null || faces.size() != 1) {
                return HeadPose.NO_FACE;
            }

            List<NormalizedLandmark> landmarks = faces.get(0);

            if (landmarks.size() <= 454) {
                return HeadPose.NO_FACE;
            }

            // Punto central de la nariz.
            NormalizedLandmark nose = landmarks.get(1);

            // Extremos izquierdo y derecho de la cara.
            NormalizedLandmark leftFace = landmarks.get(234);
            NormalizedLandmark rightFace = landmarks.get(454);

            float faceCenterX =
                    (leftFace.x() + rightFace.x()) / 2.0f;

            float faceWidth =
                    Math.abs(rightFace.x() - leftFace.x());

            if (faceWidth < 0.001f) {
                return HeadPose.NO_FACE;
            }

            // Desplazamiento relativo de la nariz.
            float displacement =
                    (nose.x() - faceCenterX) / faceWidth;

            if (displacement > HEAD_POSE_THRESHOLD) {
                return HeadPose.TURNED_RIGHT;
            }

            if (displacement < -HEAD_POSE_THRESHOLD) {
                return HeadPose.TURNED_LEFT;
            }

            return HeadPose.FRONT;

        } catch (Exception e) {
            e.printStackTrace();
            return HeadPose.NO_FACE;
        }
    }

    private float calculateEAR(
            List<NormalizedLandmark> landmarks,
            int p1,
            int p2,
            int p3,
            int p4,
            int p5,
            int p6
    ) {

        NormalizedLandmark point1 = landmarks.get(p1);
        NormalizedLandmark point2 = landmarks.get(p2);
        NormalizedLandmark point3 = landmarks.get(p3);
        NormalizedLandmark point4 = landmarks.get(p4);
        NormalizedLandmark point5 = landmarks.get(p5);
        NormalizedLandmark point6 = landmarks.get(p6);

        float vertical1 = distance(point2, point6);
        float vertical2 = distance(point3, point5);
        float horizontal = distance(point1, point4);

        if (horizontal == 0) {
            return 0;
        }

        return (vertical1 + vertical2) / (2.0f * horizontal);
    }

    private float distance(
            NormalizedLandmark pointA,
            NormalizedLandmark pointB
    ) {

        float dx = pointA.x() - pointB.x();
        float dy = pointA.y() - pointB.y();

        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private BlinkState updateBlinkState(float ear) {

        switch (currentState) {

            case WAITING_FOR_OPEN:

                if (ear > OPEN_THRESHOLD) {
                    openFrames++;

                    if (openFrames >= REQUIRED_OPEN_FRAMES) {
                        currentState = BlinkState.WAITING_FOR_CLOSE;
                        openFrames = 0;
                    }
                } else {
                    openFrames = 0;
                }

                break;

            case WAITING_FOR_CLOSE:

                if (ear < CLOSED_THRESHOLD) {
                    closedFrames++;

                    if (closedFrames >= REQUIRED_CLOSED_FRAMES) {
                        currentState = BlinkState.WAITING_FOR_REOPEN;
                        closedFrames = 0;
                    }
                } else {
                    closedFrames = 0;
                }

                break;

            case WAITING_FOR_REOPEN:

                if (ear > OPEN_THRESHOLD) {
                    openFrames++;

                    if (openFrames >= REQUIRED_OPEN_FRAMES) {
                        currentState = BlinkState.BLINK_DETECTED;
                        return BlinkState.BLINK_DETECTED;
                    }
                } else {
                    openFrames = 0;
                }

                break;

            case BLINK_DETECTED:
                return BlinkState.BLINK_DETECTED;
        }

        return currentState;
    }

    public synchronized void reset() {

        currentState = BlinkState.WAITING_FOR_OPEN;

        closedFrames = 0;
        openFrames = 0;
    }

    public void close() {

        if (faceLandmarker != null) {
            faceLandmarker.close();
            faceLandmarker = null;
        }
    }
}
