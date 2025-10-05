package vn.edu.usth.cam_study.ui;

import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import vn.edu.usth.cam_study.databinding.FragmentTranslationBinding;
import vn.edu.usth.cam_study.model.DetectionResult;
import vn.edu.usth.cam_study.network.AzureTranslatorService;
import vn.edu.usth.cam_study.tts.TTSManager;

public class TranslationFragment extends Fragment {

    private FragmentTranslationBinding binding;

    private DetectionResult detectionResult;
    private TTSManager ttsManager;
    private AzureTranslatorService azureTranslatorService;

    private Map<String, String> supportedLanguages;

    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Bundle bundle = getArguments();
        if (bundle == null) {
            throw new IllegalArgumentException("Arguments are required");
        }
        bundle.setClassLoader(DetectionResult.class.getClassLoader());

        if (Build.VERSION.SDK_INT >= 33) {
            detectionResult = bundle.getParcelable("detectionResult", DetectionResult.class);
        } else {
            detectionResult = bundle.getParcelable("detectionResult");
        }
        if (detectionResult == null) {
            throw new IllegalArgumentException("Detection result is required");
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentTranslationBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view,
                              @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        initializeServices();
        setupUI();
        displayDetectionResult();
        loadSupportedLanguages();
    }

    private void initializeServices() {
        try {
            azureTranslatorService = new AzureTranslatorService();
            ttsManager = new TTSManager(requireContext());
            ttsManager.initialize(initialized -> {
                if (!initialized) {
                    Toast.makeText(requireContext(), "TTS initialization failed", Toast.LENGTH_SHORT).show();
                }
            });
        } catch (IllegalStateException e) {
            // Azure key not configured
            Toast.makeText(requireContext(),
                    "Azure Translator not configured: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
            binding.translateButton.setEnabled(false);
            binding.detectLanguageButton.setEnabled(false);
        }
    }

    private void setupUI() {
        binding.translateButton.setOnClickListener(v -> translateText());
        binding.speakButton.setOnClickListener(v -> speakTranslatedText());
        binding.detectLanguageButton.setOnClickListener(v -> detectLanguage());
    }

    private void loadSupportedLanguages() {
        if (azureTranslatorService == null) return;

        binding.progressBar.setVisibility(View.VISIBLE);
        bg.execute(() -> {
            try {
                Map<String, String> langs = azureTranslatorService.getSupportedLanguages();
                supportedLanguages = langs;
                main.post(this::setupLanguageSpinner);
            } catch (Exception e) {
                main.post(() ->
                        Toast.makeText(requireContext(),
                                "Failed to load languages: " + e.getMessage(),
                                Toast.LENGTH_SHORT).show()
                );
            } finally {
                main.post(() -> binding.progressBar.setVisibility(View.GONE));
            }
        });
    }

    private void setupLanguageSpinner() {
        if (supportedLanguages == null) return;

        List<String> languageNames = new ArrayList<>(supportedLanguages.keySet());
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_spinner_item,
                languageNames
        );
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.languageSpinner.setAdapter(adapter);

        // Set default to Vietnamese if available
        int vietnameseIndex = languageNames.indexOf("Vietnamese");
        if (vietnameseIndex >= 0) {
            binding.languageSpinner.setSelection(vietnameseIndex);
        }
    }

    private void displayDetectionResult() {
        String percent = String.format(Locale.getDefault(), "%.2f", detectionResult.getConfidence() * 100f);
        binding.detectedObjectText.setText("Detected: " + detectionResult.getLabel() + " (" + percent + "%)");
        binding.originalText.setText(detectionResult.getLabel());
    }

    private void detectLanguage() {
        if (azureTranslatorService == null) return;

        String text = binding.originalText.getText().toString().trim();
        if (text.isEmpty()) {
            Toast.makeText(requireContext(), "Please enter text to detect language", Toast.LENGTH_SHORT).show();
            return;
        }

        binding.detectLanguageButton.setEnabled(false);
        binding.progressBar.setVisibility(View.VISIBLE);

        bg.execute(() -> {
            try {
                // Auto-detect: from = "" (empty), translate to "en"
                AzureTranslatorService.TranslationResponse resp =
                        azureTranslatorService.translate(text, "", "en");

                main.post(() -> {
                    if (resp.detectedLanguage != null && supportedLanguages != null) {
                        String code = resp.detectedLanguage;
                        String name = null;
                        for (Map.Entry<String, String> e : supportedLanguages.entrySet()) {
                            if (e.getValue().equals(code)) {
                                name = e.getKey();
                                break;
                            }
                        }
                        binding.detectedLanguageText.setText("Detected: " + (name != null ? name : code));
                        binding.detectedLanguageText.setVisibility(View.VISIBLE);
                    }
                });
            } catch (Exception e) {
                main.post(() ->
                        Toast.makeText(requireContext(),
                                "Language detection failed: " + e.getMessage(),
                                Toast.LENGTH_SHORT).show()
                );
            } finally {
                main.post(() -> {
                    binding.detectLanguageButton.setEnabled(true);
                    binding.progressBar.setVisibility(View.GONE);
                });
            }
        });
    }

    private void translateText() {
        if (azureTranslatorService == null) return;

        String originalText = binding.originalText.getText().toString().trim();
        if (originalText.isEmpty()) {
            Toast.makeText(requireContext(), "Please enter text to translate", Toast.LENGTH_SHORT).show();
            return;
        }

        String selectedLanguage = (String) binding.languageSpinner.getSelectedItem();
        String targetLanguageCode = "vi";
        if (supportedLanguages != null && selectedLanguage != null) {
            String code = supportedLanguages.get(selectedLanguage);
            if (code != null) targetLanguageCode = code;
        }

        binding.translateButton.setEnabled(false);
        binding.progressBar.setVisibility(View.VISIBLE);

        String finalTargetLanguageCode = targetLanguageCode;
        bg.execute(() -> {
            try {
                // Bản gốc code dùng "en" làm from — giữ nguyên
                AzureTranslatorService.TranslationResponse resp =
                        azureTranslatorService.translate(originalText, "en", finalTargetLanguageCode);

                main.post(() -> {
                    binding.translatedText.setText(resp.translatedText);
                    binding.speakButton.setVisibility(View.VISIBLE);

                    if (resp.detectedLanguage != null && supportedLanguages != null) {
                        String code = resp.detectedLanguage;
                        String name = null;
                        for (Map.Entry<String, String> e : supportedLanguages.entrySet()) {
                            if (e.getValue().equals(code)) {
                                name = e.getKey();
                                break;
                            }
                        }
                        binding.detectedLanguageText.setText("Detected source: " + (name != null ? name : code));
                        binding.detectedLanguageText.setVisibility(View.VISIBLE);
                    }
                });
            } catch (Exception e) {
                main.post(() ->
                        Toast.makeText(requireContext(),
                                e.getMessage() != null ? e.getMessage() : "Translation failed",
                                Toast.LENGTH_LONG).show()
                );
            } finally {
                main.post(() -> {
                    binding.translateButton.setEnabled(true);
                    binding.progressBar.setVisibility(View.GONE);
                });
            }
        });
    }

    private void speakTranslatedText() {
        String text = binding.translatedText.getText().toString();
        if (!text.isEmpty()) {
            String selectedLanguage = (String) binding.languageSpinner.getSelectedItem();
            String languageCode = "en";
            if (supportedLanguages != null && selectedLanguage != null) {
                String code = supportedLanguages.get(selectedLanguage);
                if (code != null) languageCode = code;
            }
            if (ttsManager != null) {
                ttsManager.speak(text, languageCode);
            }
        } else {
            Toast.makeText(requireContext(), "No text to speak", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (ttsManager != null) {
            ttsManager.shutdown();
        }
        bg.shutdown();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
