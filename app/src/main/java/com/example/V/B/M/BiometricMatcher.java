
package com.example.V.B.M;

public class BiometricMatcher {

    private static final int EMBEDDING_SIZE = 192;

    // Umbral provisional; no representa una calibración estadística.
    private static final float THRESHOLD = 0.65f;

    private BiometricMatcher() {
        // Evita instanciar esta clase de utilidades.
    }

    public static float getThreshold() {
        return THRESHOLD;
    }

    public static float calculateCosineSimilarity(
            float[] vectorA,
            float[] vectorB) {

        validateVector(vectorA);
        validateVector(vectorB);

        if (vectorA.length != vectorB.length) {
            throw new IllegalArgumentException(
                    "Los embeddings tienen dimensiones diferentes."
            );
        }

        double dotProduct = 0.0;
        double normA = 0.0;
        double normB = 0.0;

        for (int i = 0; i < vectorA.length; i++) {

            dotProduct += (double) vectorA[i] * vectorB[i];

            normA += (double) vectorA[i] * vectorA[i];

            normB += (double) vectorB[i] * vectorB[i];
        }

        if (normA == 0.0 || normB == 0.0) {
            return 0.0f;
        }

        double similarity =
                dotProduct / (Math.sqrt(normA) * Math.sqrt(normB));

        // Evita pequeñas desviaciones numéricas fuera del intervalo.
        similarity = Math.max(-1.0, Math.min(1.0, similarity));

        return (float) similarity;
    }

    public static float calculateBestSimilarity(
            float[] liveVector,
            float[][] storedEmbeddings) {

        validateVector(liveVector);

        if (storedEmbeddings == null
                || storedEmbeddings.length != 3) {

            throw new IllegalArgumentException(
                    "Se requieren exactamente tres embeddings registrados."
            );
        }

        float bestSimilarity = -1.0f;

        for (float[] storedVector : storedEmbeddings) {

            float similarity = calculateCosineSimilarity(
                    liveVector,
                    storedVector
            );

            if (similarity > bestSimilarity) {
                bestSimilarity = similarity;
            }
        }

        return bestSimilarity;
    }

    public static boolean verifyIdentity(
            float[] liveVector,
            float[] storedVector) {

        return calculateCosineSimilarity(
                liveVector,
                storedVector
        ) >= THRESHOLD;
    }

    public static boolean verifyIdentity(
            float[] liveVector,
            float[][] storedEmbeddings) {

        return calculateBestSimilarity(
                liveVector,
                storedEmbeddings
        ) >= THRESHOLD;
    }

    public static boolean isValidVector(float[] vector) {

        if (vector == null || vector.length != EMBEDDING_SIZE) {
            return false;
        }

        for (float value : vector) {

            if (Float.isNaN(value) || Float.isInfinite(value)) {
                return false;
            }
        }

        return true;
    }

    private static void validateVector(float[] vector) {

        if (!isValidVector(vector)) {
            throw new IllegalArgumentException(
                    "El embedding debe contener exactamente "
                            + EMBEDDING_SIZE
                            + " valores numéricos válidos."
            );
        }
    }
}
