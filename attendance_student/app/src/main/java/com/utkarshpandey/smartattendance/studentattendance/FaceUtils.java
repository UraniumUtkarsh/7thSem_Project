package com.utkarshpandey.smartattendance.studentattendance;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.util.Log;

import java.util.Random;

public class FaceUtils {

    private static final int EMBEDDING_SIZE = 64;  // lightweight feature size

    /**
     * Generate a pseudo-embedding for a detected face.
     * Instead of using a heavy ML model, we approximate based on pixel intensity and contrast.
     * This gives stable enough values for on-device face consistency checks.
     */
    public static float[] getFaceEmbedding(Bitmap bmp) {
        try {
            // Resize to a small fixed size for consistent processing
            Bitmap resized = Bitmap.createScaledBitmap(bmp, 64, 64, true);

            float[] embedding = new float[EMBEDDING_SIZE];
            int width = resized.getWidth();
            int height = resized.getHeight();

            // Calculate normalized brightness variation block-wise
            for (int i = 0; i < EMBEDDING_SIZE; i++) {
                int x = (i % 8) * (width / 8);
                int y = (i / 8) * (height / 8);

                float sum = 0f;
                int count = 0;

                for (int dx = 0; dx < width / 8; dx++) {
                    for (int dy = 0; dy < height / 8; dy++) {
                        int px = resized.getPixel(x + dx, y + dy);
                        float brightness = (Color.red(px) + Color.green(px) + Color.blue(px)) / 3f / 255f;
                        sum += brightness;
                        count++;
                    }
                }

                float avg = (count > 0) ? sum / count : 0;
                embedding[i] = avg;
            }

            normalize(embedding);

            // Add small random noise to reduce 1.0 perfect matches
            Random r = new Random();
            for (int i = 0; i < EMBEDDING_SIZE; i++) {
                embedding[i] += (r.nextFloat() - 0.5f) * 0.02f; // +/- 0.01 variation
            }

            normalize(embedding);
            resized.recycle();

            return embedding;

        } catch (Exception e) {
            Log.e("FaceUtils", "Embedding error: " + e.getMessage());
            return new float[EMBEDDING_SIZE];
        }
    }

    /**
     * Compute cosine similarity between two embeddings.
     * Value ranges from 0.0 (completely different) to 1.0 (perfect match).
     */
    public static float cosineSimilarity(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return 0f;

        float dot = 0f;
        float magA = 0f;
        float magB = 0f;

        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            magA += a[i] * a[i];
            magB += b[i] * b[i];
        }

        if (magA == 0f || magB == 0f) return 0f;
        return dot / ((float) Math.sqrt(magA) * (float) Math.sqrt(magB));
    }

    /**
     * Normalize vector to unit length.
     */
    private static void normalize(float[] v) {
        float sumSq = 0f;
        for (float f : v) sumSq += f * f;
        float norm = (float) Math.sqrt(sumSq);
        if (norm == 0f) return;
        for (int i = 0; i < v.length; i++) v[i] /= norm;
    }
}
