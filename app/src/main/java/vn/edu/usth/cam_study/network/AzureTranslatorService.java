package vn.edu.usth.cam_study.network;

import org.json.JSONArray;
import org.json.JSONObject;

import vn.edu.usth.cam_study.BuildConfig;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Map;
import java.util.TreeMap;
import java.util.HashMap;

public class AzureTranslatorService {

    // Lấy từ BuildConfig thay vì hardcode
    private static final String SUBSCRIPTION_KEY = BuildConfig.AZURE_TRANSLATOR_KEY;
    private static final String SUBSCRIPTION_REGION = BuildConfig.AZURE_TRANSLATOR_REGION;
    private static final String ENDPOINT = "https://api.cognitive.microsofttranslator.com";
    private static final String PATH = "/translate";
    private static final String VERSION = "?api-version=3.0";

    public static class TranslationResponse {
        public final String translatedText;
        public final String detectedLanguage;

        public TranslationResponse(String translatedText, String detectedLanguage) {
            this.translatedText = translatedText;
            this.detectedLanguage = detectedLanguage;
        }
    }

    public AzureTranslatorService() {
        // Kiểm tra key có được cấu hình không
        if (isNullOrEmpty(SUBSCRIPTION_KEY) || isNullOrEmpty(SUBSCRIPTION_REGION)) {
            throw new IllegalStateException("Azure Translator key and region must be configured in local.properties");
        }
    }

    /**
     * Đồng bộ. Hãy gọi trên background thread.
     */
    public TranslationResponse translate(String text, String fromLanguage, String toLanguage) throws Exception {
        try {
            String fromParam = isNullOrEmpty(fromLanguage) ? "" : "&from=" + fromLanguage;
            URL url = new URL(ENDPOINT + PATH + VERSION + fromParam + "&to=" + toLanguage);
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();

            // Set headers
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Ocp-Apim-Subscription-Key", SUBSCRIPTION_KEY);
            connection.setRequestProperty("Ocp-Apim-Subscription-Region", SUBSCRIPTION_REGION);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setRequestProperty("Accept", "application/json");
            connection.setDoOutput(true);
            connection.setConnectTimeout(30000);
            connection.setReadTimeout(30000);

            // Create request body
            JSONArray requestBody = new JSONArray()
                    .put(new JSONObject().put("text", text));

            // Send request
            try (OutputStreamWriter writer =
                         new OutputStreamWriter(connection.getOutputStream(), StandardCharsets.UTF_8)) {
                writer.write(requestBody.toString());
                writer.flush();
            }

            int responseCode = connection.getResponseCode();

            if (responseCode == HttpURLConnection.HTTP_OK) {
                String response;
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                    response = readAll(reader);
                }
                return parseTranslationResponse(response);
            } else {
                String errorResponse;
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(connection.getErrorStream(), StandardCharsets.UTF_8))) {
                    errorResponse = readAll(reader);
                } catch (Exception e) {
                    errorResponse = "Unknown error";
                }

                if (responseCode == 401) {
                    throw new Exception("Invalid API key. Please check your Azure subscription key.");
                } else if (responseCode == 403) {
                    throw new Exception("Access denied. Please check your Azure subscription key and region.");
                } else if (responseCode == 429) {
                    throw new Exception("Rate limit exceeded. Please try again later.");
                } else {
                    throw new Exception("Translation failed: HTTP " + responseCode + " - " + errorResponse);
                }
            }
        } catch (Exception e) {
            if (e.getMessage() != null && e.getMessage().contains("Azure")) {
                throw e; // Re-throw Azure-specific errors
            } else {
                throw new Exception("Network error: " + e.getMessage());
            }
        }
    }

    private TranslationResponse parseTranslationResponse(String jsonResponse) throws Exception {
        try {
            JSONArray jsonArray = new JSONArray(jsonResponse);
            JSONObject firstResult = jsonArray.getJSONObject(0);

            JSONArray translations = firstResult.getJSONArray("translations");
            JSONObject firstTranslation = translations.getJSONObject(0);
            String translatedText = firstTranslation.getString("text");

            String detectedLanguage = null;
            if (firstResult.has("detectedLanguage")) {
                detectedLanguage = firstResult.getJSONObject("detectedLanguage").getString("language");
            }

            return new TranslationResponse(translatedText, detectedLanguage);
        } catch (Exception e) {
            throw new Exception("Failed to parse translation response: " + e.getMessage());
        }
    }

    /**
     * Đồng bộ. Hãy gọi trên background thread.
     */
    public Map<String, String> getSupportedLanguages() {
        try {
            URL url = new URL(ENDPOINT + "/languages?api-version=3.0&scope=translation");
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();

            connection.setRequestMethod("GET");
            connection.setRequestProperty("Accept", "application/json");
            connection.setConnectTimeout(30000);
            connection.setReadTimeout(30000);

            String response;
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                response = readAll(reader);
            }

            return parseSupportedLanguages(response);
        } catch (Exception e) {
            // Return default languages if API call fails
            return getDefaultLanguages();
        }
    }

    private Map<String, String> parseSupportedLanguages(String jsonResponse) {
        try {
            JSONObject jsonObject = new JSONObject(jsonResponse);
            JSONObject translation = jsonObject.getJSONObject("translation");
            Map<String, String> languages = new TreeMap<>(); // sort theo key (Tên ngôn ngữ)

            Iterator<String> keys = translation.keys();
            while (keys.hasNext()) {
                String key = keys.next(); // code (vd: "en")
                JSONObject languageInfo = translation.getJSONObject(key);
                String name = languageInfo.getString("name");
                languages.put(name, key);
            }

            return languages; // đã sorted (TreeMap)
        } catch (Exception e) {
            return getDefaultLanguages();
        }
    }

    private Map<String, String> getDefaultLanguages() {
        Map<String, String> map = new HashMap<>();
        map.put("Arabic", "ar");
        map.put("Chinese (Simplified)", "zh");
        map.put("Chinese (Traditional)", "zh-Hant");
        map.put("English", "en");
        map.put("French", "fr");
        map.put("German", "de");
        map.put("Hindi", "hi");
        map.put("Italian", "it");
        map.put("Japanese", "ja");
        map.put("Korean", "ko");
        map.put("Portuguese", "pt");
        map.put("Russian", "ru");
        map.put("Spanish", "es");
        map.put("Thai", "th");
        map.put("Vietnamese", "vi");
        return map;
    }

    // Helpers
    private static String readAll(BufferedReader reader) throws Exception {
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) sb.append(line);
        return sb.toString();
    }

    private static boolean isNullOrEmpty(String s) {
        return s == null || s.isEmpty();
    }
}
