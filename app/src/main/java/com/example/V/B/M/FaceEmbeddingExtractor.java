
package com.example.V.B.M;

import android.content.Context;
import android.graphics.Bitmap;

import org.tensorflow.lite.Interpreter;
import org.tensorflow.lite.support.common.FileUtil;

import java.io.IOException;
import java.nio.MappedByteBuffer;
import java.util.Arrays;

public class FaceEmbeddingExtractor {

    private static final String MODEL_PATH = "mobilefacenet.tflite";

    private static final int INPUT_SIZE = 112;
    private static final int EMBEDDING_SIZE = 192;

    private Interpreter tfliteInterpreter;
    private String initializationError;

    public FaceEmbeddingExtractor(Context context) {

        try {

            MappedByteBuffer model =
                    FileUtil.loadMappedFile(context, MODEL_PATH);

            Interpreter.Options options =
                    new Interpreter.Options();

            tfliteInterpreter =
                    new Interpreter(model, options);

            int[] inputShape =
                    tfliteInterpreter.getInputTensor(0).shape();

            int[] outputShape =
                    tfliteInterpreter.getOutputTensor(0).shape();

            android.util.Log.i(
                    "VBM_MODEL",
                    "Entrada: " + Arrays.toString(inputShape)
            );

            android.util.Log.i(
                    "VBM_MODEL",
                    "Tipo entrada: " +
                            tfliteInterpreter.getInputTensor(0).dataType()
            );

            android.util.Log.i(
                    "VBM_MODEL",
                    "Salida: " + Arrays.toString(outputShape)
            );

            android.util.Log.i(
                    "VBM_MODEL",
                    "Tipo salida: " +
                            tfliteInterpreter.getOutputTensor(0).dataType()
            );

            if (!Arrays.equals(
                    inputShape,
                    new int[]{1, 112, 112, 3}
            )) {
                throw new IllegalStateException(
                        "Dimensiones de entrada incompatibles: " +
                                Arrays.toString(inputShape)
                );
            }

            if (!Arrays.equals(
                    outputShape,
                    new int[]{1, 192}
            )) {
                throw new IllegalStateException(
                        "Dimensiones de salida incompatibles: " +
                                Arrays.toString(outputShape)
                );
            }

            if (tfliteInterpreter.getInputTensor(0).dataType()
                    != org.tensorflow.lite.DataType.FLOAT32) {
                throw new IllegalStateException(
                        "El modelo no utiliza entrada FLOAT32."
                );
            }

            if (tfliteInterpreter.getOutputTensor(0).dataType()
                    != org.tensorflow.lite.DataType.FLOAT32) {
                throw new IllegalStateException(
                        "El modelo no utiliza salida FLOAT32."
                );
            }

            android.util.Log.i(
                    "VBM_MODEL",
                    "MobileFaceNet inicializado correctamente."
            );

        } catch (Exception e) {

            initializationError = e.getMessage();

            android.util.Log.e(
                    "VBM_MODEL",
                    "Error al cargar MobileFaceNet",
                    e
            );

            if (tfliteInterpreter != null) {
                tfliteInterpreter.close();
                tfliteInterpreter = null;
            }
        }
    }

    public boolean isReady() {
        return tfliteInterpreter != null;
    }

    public String getInitializationError() {
        return initializationError;
    }

    public float[] extractEmbedding(Bitmap faceBitmap) {

        if (!isReady()) {
            throw new IllegalStateException(
                    "MobileFaceNet no está inicializado."
            );
        }

        if (faceBitmap == null || faceBitmap.isRecycled()) {
            throw new IllegalArgumentException(
                    "La imagen facial no es válida."
            );
        }

        // Recorte cuadrado centrado, conservando proporciones.

        int originalWidth = faceBitmap.getWidth();
        int originalHeight = faceBitmap.getHeight();

        int squareSize = Math.min(
                originalWidth,
                originalHeight
        );

        int cropX = (originalWidth - squareSize) / 2;
        int cropY = (originalHeight - squareSize) / 2;

        Bitmap squareBitmap = Bitmap.createBitmap(
                faceBitmap,
                cropX,
                cropY,
                squareSize,
                squareSize
        );

        Bitmap resizedBitmap = Bitmap.createScaledBitmap(
                squareBitmap,
                INPUT_SIZE,
                INPUT_SIZE,
                true
        );

        float[][][][] input =
                new float[1][INPUT_SIZE][INPUT_SIZE][3];

        int[] pixels = new int[INPUT_SIZE * INPUT_SIZE];

        resizedBitmap.getPixels(
                pixels,
                0,
                INPUT_SIZE,
                0,
                0,
                INPUT_SIZE,
                INPUT_SIZE
        );

        int index = 0;

        for (int y = 0; y < INPUT_SIZE; y++) {

            for (int x = 0; x < INPUT_SIZE; x++) {

                int pixel = pixels[index++];

                int red = (pixel >> 16) & 0xFF;
                int green = (pixel >> 8) & 0xFF;
                int blue = pixel & 0xFF;

                input[0][y][x][0] =
                        (red - 128.0f) / 128.0f;

                input[0][y][x][1] =
                        (green - 128.0f) / 128.0f;

                input[0][y][x][2] =
                        (blue - 128.0f) / 128.0f;
            }
        }

        float[][] output =
                new float[1][EMBEDDING_SIZE];

        try {

            tfliteInterpreter.run(input, output);

        } finally {

            if (resizedBitmap != squareBitmap
                    && resizedBitmap != faceBitmap) {
                resizedBitmap.recycle();
            }

            if (squareBitmap != faceBitmap
                    && !squareBitmap.isRecycled()) {
                squareBitmap.recycle();
            }
        }

        float[] embedding = output[0];

        // Normalización L2 del vector.

        double norm = 0.0;

        for (float value : embedding) {

            if (Float.isNaN(value) || Float.isInfinite(value)) {
                throw new IllegalStateException(
                        "El modelo generó valores inválidos."
                );
            }

            norm += value * value;
        }

        norm = Math.sqrt(norm);

        if (norm == 0.0) {
            throw new IllegalStateException(
                    "El embedding generado es nulo."
            );
        }

        for (int i = 0; i < embedding.length; i++) {
            embedding[i] /= (float) norm;
        }

        return embedding;
    }

    public void close() {

        if (tfliteInterpreter != null) {
            tfliteInterpreter.close();
            tfliteInterpreter = null;
        }
    }
}
