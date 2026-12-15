package com.cropguard.app;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;

import org.tensorflow.lite.Interpreter;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.List;

public class Classifier {

    private static final String MODEL_FILE = "cropguard_model_dynamic.tflite";
    private static final String LABEL_FILE = "labels.txt";
    private static final int IMG_SIZE = 224;   // model expects 224x224
    private static final int NUM_CHANNELS = 3; // RGB

    private Interpreter interpreter;
    private final List<String> labels = new ArrayList<>();

    // One shared instance: the model is loaded once per app process,
    // not again on every screen that needs it.
    private static Classifier instance;

    public static synchronized Classifier getInstance(Context context) throws IOException {
        if (instance == null) {
            instance = new Classifier(context.getApplicationContext());
        }
        return instance;
    }

    private Classifier(Context context) throws IOException {
        Interpreter.Options options = new Interpreter.Options();
        options.setNumThreads(4);
        interpreter = new Interpreter(loadModelFile(context), options);
        loadLabels(context);
    }

    // Load the .tflite model from assets into memory
    private MappedByteBuffer loadModelFile(Context context) throws IOException {
        AssetFileDescriptor fd = context.getAssets().openFd(MODEL_FILE);
        FileInputStream is = new FileInputStream(fd.getFileDescriptor());
        FileChannel channel = is.getChannel();
        long startOffset = fd.getStartOffset();
        long declaredLength = fd.getDeclaredLength();
        return channel.map(FileChannel.MapMode.READ_ONLY, startOffset, declaredLength);
    }

    // Read labels.txt (one class per line, in model output order)
    private void loadLabels(Context context) throws IOException {
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(context.getAssets().open(LABEL_FILE)));
        String line;
        while ((line = reader.readLine()) != null) {
            if (!line.trim().isEmpty()) labels.add(line.trim());
        }
        reader.close();
    }

    // Convert a bitmap into the exact tensor the model expects
    private ByteBuffer preprocess(Bitmap bitmap) {
        Bitmap resized = Bitmap.createScaledBitmap(bitmap, IMG_SIZE, IMG_SIZE, true);

        // 4 bytes per float * pixels * channels
        ByteBuffer buffer = ByteBuffer.allocateDirect(4 * IMG_SIZE * IMG_SIZE * NUM_CHANNELS);
        buffer.order(ByteOrder.nativeOrder());

        int[] pixels = new int[IMG_SIZE * IMG_SIZE];
        resized.getPixels(pixels, 0, IMG_SIZE, 0, 0, IMG_SIZE, IMG_SIZE);

        for (int pixel : pixels) {
            // Extract R, G, B (0-255) and feed as RAW values — NO division by 255.
            // EfficientNet normalizes internally; this MUST match training.
            float r = (pixel >> 16) & 0xFF;
            float g = (pixel >> 8) & 0xFF;
            float b = pixel & 0xFF;
            buffer.putFloat(r);
            buffer.putFloat(g);
            buffer.putFloat(b);
        }
        return buffer;
    }

    // Run inference over all classes and return the top result
    public Result classify(Bitmap bitmap) {
        return classify(bitmap, null);
    }

    // Run inference, considering only the classes of the crop the farmer chose
    // (labels are prefixed "maize_", "cassava_", "cashew_"). The model's softmax
    // covers all 17 classes, so the chosen crop's scores are renormalized to sum to 1.
    // Pass null to consider every class.
    public synchronized Result classify(Bitmap bitmap, String crop) {
        ByteBuffer input = preprocess(bitmap);
        float[][] output = new float[1][labels.size()];
        interpreter.run(input, output);
        float[] scores = output[0];

        String prefix = crop == null ? null : crop.toLowerCase() + "_";
        float total = 0f;
        for (int i = 0; i < labels.size(); i++) {
            if (prefix == null || labels.get(i).startsWith(prefix)) total += scores[i];
        }
        if (prefix != null && total <= 0f) {
            // Unknown crop name: fall back to all classes
            prefix = null;
            total = 1f;
        }

        int bestIdx = -1;
        float bestScore = -1f;
        for (int i = 0; i < labels.size(); i++) {
            if (prefix != null && !labels.get(i).startsWith(prefix)) continue;
            float s = prefix == null ? scores[i] : scores[i] / total;
            if (s > bestScore) {
                bestScore = s;
                bestIdx = i;
            }
        }
        // cropMass is how much of the model's belief fell on the chosen crop at all;
        // a low value suggests the photo may not be of that crop.
        return new Result(labels.get(bestIdx), bestScore, scores, prefix == null ? 1f : total);
    }

    public List<String> getLabels() {
        return labels;
    }

    // Simple holder for a prediction
    public static class Result {
        public final String label;
        public final float confidence;
        public final float[] allScores;
        public final float cropMass;

        public Result(String label, float confidence, float[] allScores, float cropMass) {
            this.label = label;
            this.confidence = confidence;
            this.allScores = allScores;
            this.cropMass = cropMass;
        }
    }

    // Get the model's score for a SPECIFIC class index, given a bitmap
    public synchronized float scoreForClass(Bitmap bitmap, int classIndex) {
        ByteBuffer input = preprocess(bitmap);
        float[][] output = new float[1][labels.size()];
        interpreter.run(input, output);
        return output[0][classIndex];
    }

    // Occlusion heatmap: returns a gridSize x gridSize array of "importance"
    // (how much covering each cell drops the target class's confidence)
    public float[][] occlusionHeatmap(Bitmap bitmap, int classIndex, int gridSize) {
        Bitmap base = Bitmap.createScaledBitmap(bitmap, 224, 224, true);
        float baseScore = scoreForClass(base, classIndex);

        float[][] importance = new float[gridSize][gridSize];
        int cell = 224 / gridSize;

        for (int gy = 0; gy < gridSize; gy++) {
            for (int gx = 0; gx < gridSize; gx++) {
                // Copy the base image and grey out one cell
                Bitmap occluded = base.copy(Bitmap.Config.ARGB_8888, true);
                for (int y = gy * cell; y < (gy + 1) * cell && y < 224; y++) {
                    for (int x = gx * cell; x < (gx + 1) * cell && x < 224; x++) {
                        occluded.setPixel(x, y, 0xFF808080); // grey patch
                    }
                }
                float occScore = scoreForClass(occluded, classIndex);
                // Bigger drop = this region mattered more
                importance[gy][gx] = Math.max(0f, baseScore - occScore);
                occluded.recycle();
            }
        }
        return importance;
    }
}