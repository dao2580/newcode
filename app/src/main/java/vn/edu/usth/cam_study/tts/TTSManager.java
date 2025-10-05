package vn.edu.usth.cam_study.tts;

import android.content.Context;
import android.os.Build;
import android.speech.tts.TextToSpeech;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Locale;
import java.util.UUID;

public class TTSManager {

    public interface InitCallback {
        void onInit(boolean success);
    }

    private final Context context;
    @Nullable
    private TextToSpeech textToSpeech;
    private boolean isInitialized = false;

    public TTSManager(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    public void initialize(@NonNull final InitCallback onInitListener) {
        textToSpeech = new TextToSpeech(context, status -> {
            isInitialized = (status == TextToSpeech.SUCCESS);
            if (isInitialized && textToSpeech != null) {
                textToSpeech.setLanguage(Locale.US);
            }
            onInitListener.onInit(isInitialized);
        });
    }

    /**
     * @param text Nội dung cần đọc
     * @param language Mã ngôn ngữ (ví dụ: "en","vi","es","fr","de","ja","ko","zh")
     */
    public void speak(@NonNull String text, @NonNull String language) {
        if (!isInitialized || textToSpeech == null) return;

        Locale locale = mapLanguageCodeToLocale(language);
        textToSpeech.setLanguage(locale);

        // Dùng utteranceId duy nhất để theo dõi (nếu cần)
        String utteranceId = UUID.randomUUID().toString();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            textToSpeech.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId);
        } else {
            // API cũ (hiếm gặp), giữ tương thích
            @SuppressWarnings("deprecation")
            HashMap<String, String> params = new HashMap<>();
            params.put(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId);
            // noinspection deprecation
            textToSpeech.speak(text, TextToSpeech.QUEUE_FLUSH, params);
        }
    }

    public void stop() {
        if (textToSpeech != null) {
            textToSpeech.stop();
        }
    }

    public void shutdown() {
        if (textToSpeech != null) {
            textToSpeech.shutdown();
            textToSpeech = null;
            isInitialized = false;
        }
    }

    // --- Helpers ---

    private static Locale mapLanguageCodeToLocale(@NonNull String code) {
        switch (code) {
            case "vi": return new Locale("vi", "VN");
            case "es": return new Locale("es", "ES");
            case "fr": return new Locale("fr", "FR");
            case "de": return new Locale("de", "DE");
            case "ja": return new Locale("ja", "JP");
            case "ko": return new Locale("ko", "KR");
            case "zh": return new Locale("zh", "CN"); // bạn có thể dùng zh-TW tùy nhu cầu
            default:   return Locale.US;
        }
    }
}
