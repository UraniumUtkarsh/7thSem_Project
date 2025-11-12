package com.utkarshpandey.smartattendance.studentattendance;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import android.Manifest;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.util.Log;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;

import java.util.concurrent.ExecutionException;

public class RegisterActivity extends AppCompatActivity {

    private static final int CAMERA_PERMISSION_CODE = 200;

    private PreviewView cameraPreview;
    private TextView registerStatus;
    private Button btnRegisterFaceSubmit;

    private FaceDetector detector;
    private boolean faceDetected = false;
    private boolean isProcessingFrame = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);

        registerStatus = findViewById(R.id.registerStatus);
        btnRegisterFaceSubmit = findViewById(R.id.btnRegisterFaceSubmit);
        cameraPreview = new PreviewView(this);

        FrameLayout registerCameraBox = findViewById(R.id.registerCameraBox);
        registerCameraBox.addView(cameraPreview);

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.CAMERA},
                    CAMERA_PERMISSION_CODE
            );
        } else {
            initializeFaceDetection();
        }

        btnRegisterFaceSubmit.setOnClickListener(v -> {
            if (!faceDetected) {
                Toast.makeText(this, "❌ No face detected yet!", Toast.LENGTH_SHORT).show();
                return;
            }

            Bitmap bmp = cameraPreview.getBitmap();
            if (bmp == null) {
                Toast.makeText(this, "⚠️ Could not capture frame", Toast.LENGTH_SHORT).show();
                return;
            }

            float[] embedding = FaceUtils.getFaceEmbedding(bmp);
            saveEmbedding(embedding);

            Toast.makeText(this, "✅ Face Registered Successfully", Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    private void initializeFaceDetection() {
        FaceDetectorOptions options = new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .enableTracking()
                .build();

        detector = FaceDetection.getClient(options);
        startCamera();
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture =
                ProcessCameraProvider.getInstance(this);

        cameraProviderFuture.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider = cameraProviderFuture.get();

                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(cameraPreview.getSurfaceProvider());

                ImageAnalysis imageAnalysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();

                imageAnalysis.setAnalyzer(ContextCompat.getMainExecutor(this), imageProxy -> {
                    if (isProcessingFrame) {
                        imageProxy.close();
                        return;
                    }
                    isProcessingFrame = true;

                    try {
                        if (imageProxy.getImage() == null) {
                            imageProxy.close();
                            isProcessingFrame = false;
                            return;
                        }

                        InputImage img = InputImage.fromMediaImage(
                                imageProxy.getImage(),
                                imageProxy.getImageInfo().getRotationDegrees());

                        detector.process(img)
                                .addOnSuccessListener(faces -> {
                                    if (!faces.isEmpty()) {
                                        registerStatus.setText("✅ Face Detected");
                                        faceDetected = true;
                                    } else {
                                        registerStatus.setText("Align your face properly...");
                                        faceDetected = false;
                                    }
                                })
                                .addOnFailureListener(e -> Log.e("RegisterActivity", "Detection error: " + e.getMessage()))
                                .addOnCompleteListener(task -> {
                                    imageProxy.close();
                                    isProcessingFrame = false;
                                });

                    } catch (Exception e) {
                        imageProxy.close();
                        isProcessingFrame = false;
                    }
                });

                CameraSelector cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA;
                cameraProvider.unbindAll();
                cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageAnalysis);

            } catch (ExecutionException | InterruptedException e) {
                e.printStackTrace();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void saveEmbedding(float[] embedding) {
        if (embedding == null) return;
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        StringBuilder sb = new StringBuilder();
        for (float f : embedding) sb.append(f).append(",");
        prefs.edit().putString("face_embedding", sb.toString()).apply();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == CAMERA_PERMISSION_CODE &&
                grantResults.length > 0 &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            initializeFaceDetection();
        } else {
            Toast.makeText(this, "Camera permission denied", Toast.LENGTH_SHORT).show();
        }
    }
}
