package vn.edu.usth.cam_study.detection;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import vn.edu.usth.cam_study.model.BoundingBox;
import vn.edu.usth.cam_study.model.DetectionResult;

public class ObjectDetectorHelper {

    private static final String TAG = "ObjectDetectorHelper";

    private final Context context;
    @Nullable
    private final DetectorListener detectorListener;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static class ObjectFeatures {
        public final float relativeHeight; // Tỷ lệ chiều cao so với ảnh
        public final float relativeWidth;  // Tỷ lệ chiều rộng so với ảnh
        public final float complexity;     // Độ phức tạp (0.0-1.0)

        public ObjectFeatures(float relativeHeight, float relativeWidth, float complexity) {
            this.relativeHeight = relativeHeight;
            this.relativeWidth = relativeWidth;
            this.complexity = complexity;
        }
    }

    private final Map<String, ObjectFeatures> objectDataset;

    public ObjectDetectorHelper(@NonNull Context context, @Nullable DetectorListener detectorListener) {
        this.context = context.getApplicationContext();
        this.detectorListener = detectorListener;

        Map<String, ObjectFeatures> map = new HashMap<>();
        // Dataset objects với features (kích thước, tỷ lệ, độ phức tạp)
        map.put("person", new ObjectFeatures(0.6f, 0.3f, 0.8f));  // cao, hẹp, phức tạp
        map.put("car",    new ObjectFeatures(0.4f, 0.7f, 0.6f));  // thấp, rộng, trung bình
        map.put("cat",    new ObjectFeatures(0.3f, 0.4f, 0.7f));  // nhỏ, trung bình, phức tạp
        map.put("dog",    new ObjectFeatures(0.35f,0.45f,0.75f)); // nhỏ-trung bình, phức tạp
        map.put("bird",   new ObjectFeatures(0.2f, 0.2f, 0.6f));  // nhỏ, compact, trung bình
        map.put("chair",  new ObjectFeatures(0.5f, 0.4f, 0.4f));  // trung bình, đơn giản
        map.put("table",  new ObjectFeatures(0.3f, 0.8f, 0.3f));  // thấp, rộng, đơn giản
        map.put("book",   new ObjectFeatures(0.25f,0.35f,0.2f));  // nhỏ, chữ nhật, đơn giản
        map.put("phone",  new ObjectFeatures(0.15f,0.08f,0.5f));  // rất nhỏ, dài, trung bình
        map.put("bottle", new ObjectFeatures(0.4f, 0.15f,0.3f));  // cao, hẹp, đơn giản
        map.put("cup",    new ObjectFeatures(0.2f, 0.2f, 0.4f));  // nhỏ, tròn, đơn giản
        map.put("laptop", new ObjectFeatures(0.3f, 0.6f, 0.7f));  // thấp, rộng, phức tạp
        map.put("clock",  new ObjectFeatures(0.25f,0.25f,0.5f));  // nhỏ, tròn, trung bình
        map.put("apple",  new ObjectFeatures(0.15f,0.15f,0.3f));  // rất nhỏ, tròn, đơn giản
        map.put("banana", new ObjectFeatures(0.2f, 0.05f,0.2f));  // nhỏ, cong, đơn giản

        objectDataset = Collections.unmodifiableMap(map);
    }

    /** Thực thi nhận dạng ở background; trả kết quả về Main thread qua listener. */
    public void detect(@NonNull final Bitmap bitmap) {
        executor.execute(() -> {
            try {
                List<DetectionResult> detectionResults = performDatasetBasedDetection(bitmap);
                mainHandler.post(() -> {
                    if (detectorListener != null) detectorListener.onResults(detectionResults);
                });
            } catch (Exception e) {
                Log.e(TAG, "Detection failed", e);
                mainHandler.post(() -> {
                    if (detectorListener != null) {
                        detectorListener.onError("Detection failed: " + e.getMessage());
                    }
                });
            }
        });
    }

    private List<DetectionResult> performDatasetBasedDetection(@NonNull Bitmap bitmap) {
        List<DetectionResult> results = new ArrayList<>();
        ObjectFeatures imageFeatures = extractImageFeatures(bitmap);

        Map<String, Float> matchScores = new HashMap<>();
        for (Map.Entry<String, ObjectFeatures> entry : objectDataset.entrySet()) {
            float score = calculateMatchScore(imageFeatures, entry.getValue());
            matchScores.put(entry.getKey(), score);
        }

        // Lấy top 3 điểm cao nhất
        List<Map.Entry<String, Float>> sorted = new ArrayList<>(matchScores.entrySet());
        sorted.sort((o1, o2) -> Float.compare(o2.getValue(), o1.getValue()));
        List<Map.Entry<String, Float>> topMatches = sorted.subList(0, Math.min(3, sorted.size()));

        for (Map.Entry<String, Float> e : topMatches) {
            float score = e.getValue();
            if (score > 0.3f) {
                ObjectFeatures of = objectDataset.get(e.getKey());
                results.add(new DetectionResult(
                        e.getKey(),
                        score,
                        generateBoundingBox(bitmap.getWidth(), bitmap.getHeight(), of)
                ));
            }
        }

        // Nếu không có kết quả đạt threshold, trả về tốt nhất (nếu có)
        if (results.isEmpty() && !topMatches.isEmpty()) {
            Map.Entry<String, Float> best = topMatches.get(0);
            ObjectFeatures of = objectDataset.get(best.getKey());
            results.add(new DetectionResult(
                    best.getKey(),
                    best.getValue(),
                    generateBoundingBox(bitmap.getWidth(), bitmap.getHeight(), of)
            ));
        }

        return results;
    }

    private ObjectFeatures extractImageFeatures(@NonNull Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();

        // Tỷ lệ (chỉ tham khảo — không dùng trực tiếp trong scoring gốc)
        float aspectRatio = width / (float) height; // giữ lại nếu bạn muốn dùng thêm

        // Độ phức tạp dựa trên biến đổi pixel
        float complexity = calculateImageComplexity(bitmap);

        // dominant kích thước (như bản Kotlin)
        float dominantHeight = height > width ? 0.7f : 0.4f;
        float dominantWidth  = width  > height ? 0.7f : 0.4f;

        return new ObjectFeatures(dominantHeight, dominantWidth, complexity);
    }

    private float calculateImageComplexity(@NonNull Bitmap bitmap) {
        int sampleSize = Math.min(Math.min(bitmap.getWidth(), bitmap.getHeight()), 100);
        int edgeCount = 0;
        int totalSamples = 0;

        for (int y = 0; y < sampleSize; y += 10) {
            for (int x = 0; x < sampleSize; x += 10) {
                if (x < bitmap.getWidth() - 1 && y < bitmap.getHeight() - 1) {
                    int pixel1 = bitmap.getPixel(x, y);
                    int pixel2 = bitmap.getPixel(x + 1, y);
                    int pixel3 = bitmap.getPixel(x, y + 1);

                    int diff1 = calculatePixelDifference(pixel1, pixel2);
                    int diff2 = calculatePixelDifference(pixel1, pixel3);

                    if (diff1 > 50 || diff2 > 50) {
                        edgeCount++;
                    }
                    totalSamples++;
                }
            }
        }

        if (totalSamples > 0) {
            float v = edgeCount / (float) totalSamples;
            return Math.max(0f, Math.min(1f, v));
        } else {
            return 0.5f;
        }
    }

    private int calculatePixelDifference(int pixel1, int pixel2) {
        int r1 = Color.red(pixel1);
        int g1 = Color.green(pixel1);
        int b1 = Color.blue(pixel1);

        int r2 = Color.red(pixel2);
        int g2 = Color.green(pixel2);
        int b2 = Color.blue(pixel2);

        return Math.abs(r1 - r2) + Math.abs(g1 - g2) + Math.abs(b1 - b2);
    }

    private float calculateMatchScore(@NonNull ObjectFeatures imageFeatures, @NonNull ObjectFeatures objectFeatures) {
        float heightDiff = Math.abs(imageFeatures.relativeHeight - objectFeatures.relativeHeight);
        float widthDiff  = Math.abs(imageFeatures.relativeWidth  - objectFeatures.relativeWidth);
        float complexityDiff = Math.abs(imageFeatures.complexity - objectFeatures.complexity);

        // Weights
        float heightWeight = 0.4f;
        float widthWeight  = 0.4f;
        float complexityWeight = 0.2f;

        float heightScore = (1f - heightDiff) * heightWeight;
        float widthScore  = (1f - widthDiff)  * widthWeight;
        float complexityScore = (1f - complexityDiff) * complexityWeight;

        float sum = heightScore + widthScore + complexityScore;
        return Math.max(0f, Math.min(1f, sum));
    }

    private BoundingBox generateBoundingBox(int imageWidth, int imageHeight, @NonNull ObjectFeatures objectFeatures) {
        float centerX = imageWidth * 0.5f;
        float centerY = imageHeight * 0.5f;

        float boxWidth  = imageWidth  * objectFeatures.relativeWidth;
        float boxHeight = imageHeight * objectFeatures.relativeHeight;

        float left   = Math.max(0f, centerX - boxWidth / 2f);
        float top    = Math.max(0f, centerY - boxHeight / 2f);
        float right  = Math.min((float) imageWidth,  centerX + boxWidth / 2f);
        float bottom = Math.min((float) imageHeight, centerY + boxHeight / 2f);

        return new BoundingBox(left, top, right, bottom);
    }

    /** Gọi khi không dùng nữa để giải phóng tài nguyên. */
    public void clearObjectDetector() {
        executor.shutdown();
        // thêm cleanup khác nếu cần
    }

    public interface DetectorListener {
        @MainThread
        void onResults(@NonNull List<DetectionResult> results);

        @MainThread
        void onError(@NonNull String error);
    }
}
