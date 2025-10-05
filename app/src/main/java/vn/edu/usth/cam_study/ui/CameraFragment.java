package vn.edu.usth.cam_study.ui;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.google.common.util.concurrent.ListenableFuture;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import vn.edu.usth.cam_study.R;
import vn.edu.usth.cam_study.databinding.FragmentCameraBinding;
import vn.edu.usth.cam_study.detection.ObjectDetectorHelper;
import vn.edu.usth.cam_study.model.DetectionResult;

public class CameraFragment extends Fragment implements ObjectDetectorHelper.DetectorListener {

    private FragmentCameraBinding binding;

    private ImageCapture imageCapture;
    private Camera camera;
    private ProcessCameraProvider cameraProvider;
    private CameraSelector cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA;

    private ExecutorService cameraExecutor;
    private ObjectDetectorHelper objectDetectorHelper;

    private final ActivityResultLauncher<String> requestPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (isGranted) {
                    startCamera();
                } else {
                    Toast.makeText(requireContext(), "Camera permission denied", Toast.LENGTH_SHORT).show();
                }
            });

    private final ActivityResultLauncher<PickVisualMediaRequest> pickMedia =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null) {
                    processImageFromGallery(uri);
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentCameraBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        cameraExecutor = Executors.newSingleThreadExecutor();
        objectDetectorHelper = new ObjectDetectorHelper(requireContext(), this);

        setupUI();
        checkCameraPermission();
    }

    private void setupUI() {
        binding.captureButton.setOnClickListener(v -> takePhoto());

        binding.galleryButton.setOnClickListener(v -> {
            PickVisualMediaRequest request = new PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                    .build();
            pickMedia.launch(request);
        });

        binding.switchCameraButton.setOnClickListener(v -> switchCamera());
    }

    private void switchCamera() {
        cameraSelector = (cameraSelector == CameraSelector.DEFAULT_BACK_CAMERA)
                ? CameraSelector.DEFAULT_FRONT_CAMERA
                : CameraSelector.DEFAULT_BACK_CAMERA;
        startCamera();
    }

    private void checkCameraPermission() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture =
                ProcessCameraProvider.getInstance(requireContext());

        cameraProviderFuture.addListener(() -> {
            try {
                cameraProvider = cameraProviderFuture.get();

                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(binding.viewFinder.getSurfaceProvider());

                imageCapture = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build();

                if (cameraProvider != null) {
                    cameraProvider.unbindAll();
                    camera = cameraProvider.bindToLifecycle(
                            this,
                            cameraSelector,
                            preview,
                            imageCapture
                    );
                }
            } catch (Exception exc) {
                Toast.makeText(requireContext(), "Camera initialization failed", Toast.LENGTH_SHORT).show();
            }
        }, ContextCompat.getMainExecutor(requireContext()));
    }

    private void takePhoto() {
        if (imageCapture == null) return;

        File outFile = new File(requireContext().getCacheDir(), "temp_image.jpg");
        ImageCapture.OutputFileOptions outputFileOptions =
                new ImageCapture.OutputFileOptions.Builder(outFile).build();

        imageCapture.takePicture(
                outputFileOptions,
                ContextCompat.getMainExecutor(requireContext()),
                new ImageCapture.OnImageSavedCallback() {
                    @Override
                    public void onError(@NonNull ImageCaptureException exception) {
                        Toast.makeText(requireContext(),
                                "Photo capture failed: " + exception.getMessage(),
                                Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onImageSaved(@NonNull ImageCapture.OutputFileResults outputFileResults) {
                        Bitmap bitmap = BitmapFactory.decodeFile(outFile.getAbsolutePath());
                        if (bitmap != null) {
                            objectDetectorHelper.detect(bitmap);
                        } else {
                            Toast.makeText(requireContext(),
                                    "Failed to load captured image",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                }
        );
    }

    private void processImageFromGallery(@NonNull Uri uri) {
        try {
            InputStream is = requireContext().getContentResolver().openInputStream(uri);
            if (is != null) {
                try (BufferedInputStream bis = new BufferedInputStream(is)) {
                    Bitmap bitmap = BitmapFactory.decodeStream(bis);
                    if (bitmap != null) {
                        objectDetectorHelper.detect(bitmap);
                    } else {
                        Toast.makeText(requireContext(),
                                "Failed to load image from gallery",
                                Toast.LENGTH_SHORT).show();
                    }
                }
            } else {
                Toast.makeText(requireContext(),
                        "Failed to open image stream",
                        Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(requireContext(), "Failed to process image: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    // ObjectDetectorHelper.DetectorListener
    @Override
    public void onResults(@NonNull List<DetectionResult> results) {
        requireActivity().runOnUiThread(() -> {
            if (!results.isEmpty()) {
                DetectionResult best = null;
                float bestConf = -1f;
                for (DetectionResult r : results) {
                    if (r.getConfidence() > bestConf) {
                        bestConf = r.getConfidence();
                        best = r;
                    }
                }
                if (best != null) {
                    Toast.makeText(requireContext(), "Detected: " + best.getLabel(), Toast.LENGTH_SHORT).show();
                    Bundle bundle = new Bundle();
                    bundle.putParcelable("detectionResult", best);
                    NavHostFragment.findNavController(this)
                            .navigate(R.id.action_camera_to_translation, bundle);
                }
            } else {
                Toast.makeText(requireContext(), "No objects detected", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public void onError(@NonNull String error) {
        requireActivity().runOnUiThread(() ->
                Toast.makeText(requireContext(), "Detection error: " + error, Toast.LENGTH_SHORT).show()
        );
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (cameraExecutor != null) {
            cameraExecutor.shutdown();
        }
        if (objectDetectorHelper != null) {
            objectDetectorHelper.clearObjectDetector();
        }
        binding = null;
    }
}
