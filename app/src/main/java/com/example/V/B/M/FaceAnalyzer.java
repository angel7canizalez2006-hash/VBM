
package com.example.V.B.M;

import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;

import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.components.containers.Detection;
import com.google.mediapipe.tasks.vision.facedetector.FaceDetectorResult;

import java.nio.ByteBuffer;

public class FaceAnalyzer implements ImageAnalysis.Analyzer {

    public interface FaceCallback {
        void onFaceDetected(int faceCount, Bitmap faceBitmap);
    }

    private final FaceDetectorHelper detector;
    private final FaceCallback callback;

    public FaceAnalyzer(
            FaceDetectorHelper detector,
            FaceCallback callback
    ) {
        this.detector = detector;
        this.callback = callback;
    }


    @Override
    public void analyze(@NonNull ImageProxy image) {

        Bitmap bitmap = null;
        Bitmap faceBitmap = null;

        try {

            bitmap = imageToBitmap(image);

            int rotation = image.getImageInfo().getRotationDegrees();

            if (rotation != 0) {

                Matrix matrix = new Matrix();
                matrix.postRotate(rotation);

                Bitmap rotated = Bitmap.createBitmap(
                        bitmap,
                        0,
                        0,
                        bitmap.getWidth(),
                        bitmap.getHeight(),
                        matrix,
                        true
                );

                bitmap.recycle();
                bitmap = rotated;
            }

            MPImage mpImage =
                    new BitmapImageBuilder(bitmap).build();

            FaceDetectorResult result =
                    detector.detect(mpImage);

            int faceCount = (result == null)
                    ? 0
                    : result.detections().size();

            if (faceCount == 1) {

                Detection detection = result.detections().get(0);

                RectF boundingBox = detection.boundingBox();

                faceBitmap = cropFace(bitmap, boundingBox);

                callback.onFaceDetected(
                        1,
                        faceBitmap
                );

                faceBitmap = null;

            } else {

                callback.onFaceDetected(faceCount, null);
            }

        } catch (Exception e) {

            e.printStackTrace();

        } finally {

            if (faceBitmap != null && !faceBitmap.isRecycled()) {
                faceBitmap.recycle();
            }

            if (bitmap != null && !bitmap.isRecycled()) {
                bitmap.recycle();
            }

            image.close();
        }
    }

    private Bitmap cropFace(Bitmap source, RectF box) {

        float paddingX = box.width() * 0.20f;
        float paddingY = box.height() * 0.20f;

        int left = Math.max(
                0,
                (int) (box.left - paddingX)
        );

        int top = Math.max(
                0,
                (int) (box.top - paddingY)
        );

        int right = Math.min(
                source.getWidth(),
                (int) (box.right + paddingX)
        );

        int bottom = Math.min(
                source.getHeight(),
                (int) (box.bottom + paddingY)
        );

        int width = right - left;
        int height = bottom - top;

        if (width <= 0 || height <= 0) {
            return null;
        }

        return Bitmap.createBitmap(
                source,
                left,
                top,
                width,
                height
        );
    }

    private Bitmap imageToBitmap(ImageProxy image) {

        int width = image.getWidth();
        int height = image.getHeight();

        ImageProxy.PlaneProxy plane =
                image.getPlanes()[0];

        ByteBuffer buffer = plane.getBuffer();

        int rowStride = plane.getRowStride();
        int pixelStride = plane.getPixelStride();

        Bitmap bitmap = Bitmap.createBitmap(
                width,
                height,
                Bitmap.Config.ARGB_8888
        );

        int[] pixels = new int[width * height];

        for (int y = 0; y < height; y++) {

            for (int x = 0; x < width; x++) {

                int index =
                        y * rowStride + x * pixelStride;

                int r = buffer.get(index) & 0xFF;
                int g = buffer.get(index + 1) & 0xFF;
                int b = buffer.get(index + 2) & 0xFF;
                int a = buffer.get(index + 3) & 0xFF;

                pixels[y * width + x] =
                        android.graphics.Color.argb(a, r, g, b);
            }
        }

        bitmap.setPixels(
                pixels,
                0,
                width,
                0,
                0,
                width,
                height
        );

        return bitmap;
    }
}
