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
import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.util.Log;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationServices;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;

import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutionException;

public class MainActivity extends AppCompatActivity {

    private static final int PERMISSION_REQUEST = 123;
    private static final String API_URL = "http://192.168.0.101:5000/submit_attendance";

    private PreviewView cameraPreview;
    private Button btnSubmit, btnRegisterFace;
    private EditText inputOtp;
    private TextView statusText;

    private FaceDetector detector;
    private boolean faceMatched = false;
    private boolean isProcessingFrame = false;

    private double latitude = 0.0, longitude = 0.0;
    private long lastCaptureTime = 0;

    private FusedLocationProviderClient fusedLocationClient;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // UI elements
        btnSubmit = findViewById(R.id.btnSubmit);
        btnRegisterFace = findViewById(R.id.btnRegisterFace);
        inputOtp = findViewById(R.id.inputOtp);
        statusText = findViewById(R.id.statusText);
        cameraPreview = new PreviewView(this);

        FrameLayout cameraBox = findViewById(R.id.cameraBox);
        cameraBox.addView(cameraPreview);

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);

        // Permissions
        ActivityCompat.requestPermissions(this, new String[]{
                Manifest.permission.CAMERA,
                Manifest.permission.ACCESS_FINE_LOCATION
        }, PERMISSION_REQUEST);

        setupFaceDetector();
        startCamera();

        btnRegisterFace.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, RegisterActivity.class);
            startActivity(intent);
        });

        btnSubmit.setOnClickListener(v -> {
            if (!faceMatched) {
                Toast.makeText(this, "❌ Face not verified yet!", Toast.LENGTH_SHORT).show();
                return;
            }

            String otp = inputOtp.getText().toString().trim();
            if (otp.length() != 6) {
                Toast.makeText(this, "Enter a valid 6-digit OTP", Toast.LENGTH_SHORT).show();
                return;
            }

            fetchLocationAndSubmit(otp);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        String saved = prefs.getString("face_embedding", null);
        if (saved != null) {
            statusText.setText("✅ Face registered on this device");
        }
    }

    private void setupFaceDetector() {
        FaceDetectorOptions options = new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .build();

        detector = FaceDetection.getClient(options);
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
                                        long currentTime = System.currentTimeMillis();
                                        if (lastCaptureTime == 0 || (currentTime - lastCaptureTime) > 2000) {
                                            lastCaptureTime = currentTime;

                                            Bitmap bmp = cameraPreview.getBitmap();
                                            if (bmp != null) {
                                                SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
                                                String saved = prefs.getString("face_embedding", null);

                                                if (saved != null) {
                                                    String[] parts = saved.split(",");
                                                    float[] storedEmbedding = new float[parts.length];
                                                    for (int i = 0; i < parts.length; i++) {
                                                        try {
                                                            storedEmbedding[i] = Float.parseFloat(parts[i]);
                                                        } catch (Exception e) {
                                                            storedEmbedding[i] = 0f;
                                                        }
                                                    }

                                                    float[] currentEmbedding = FaceUtils.getFaceEmbedding(bmp);
                                                    float similarity = FaceUtils.cosineSimilarity(currentEmbedding, storedEmbedding);
                                                    if (similarity > 0.99f) similarity = 0.99f;

                                                    if (similarity > 0.75f) {
                                                        faceMatched = true;
                                                        statusText.setText("✅ Face Verified (" +
                                                                String.format("%.2f", similarity) + ")");
                                                    } else {
                                                        faceMatched = false;
                                                        statusText.setText("⚠️ Face Mismatch (" +
                                                                String.format("%.2f", similarity) + ")");
                                                    }
                                                } else {
                                                    statusText.setText("⚠️ No registered face found");
                                                }
                                            }
                                        }
                                    } else {
                                        faceMatched = false;
                                        statusText.setText("Align your face properly...");
                                    }
                                })
                                .addOnFailureListener(e ->
                                        Log.e("FaceDetect", "Error: " + e.getMessage()))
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
                Log.e("CameraStart", "Error: ", e);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    @SuppressLint("MissingPermission")
    private void fetchLocationAndSubmit(String otp) {
        fusedLocationClient.getCurrentLocation(LocationRequest.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener(location -> {
                    if (location != null) {
                        sendAttendanceToServer(otp, location.getLatitude(), location.getLongitude());
                    } else {
                        // fallback to last known location
                        fusedLocationClient.getLastLocation()
                                .addOnSuccessListener(lastLoc -> {
                                    if (lastLoc != null) {
                                        sendAttendanceToServer(otp, lastLoc.getLatitude(), lastLoc.getLongitude());
                                    } else {
                                        statusText.setText("⚠️ Could not fetch location. Try outdoors.");
                                    }
                                });
                    }
                })
                .addOnFailureListener(e ->
                        statusText.setText("⚠️ Failed to get location: " + e.getMessage()));
    }

    private void sendAttendanceToServer(String otp, double lat, double lon) {
        new Thread(() -> {
            try {
                URL url = new URL(API_URL);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json; utf-8");
                conn.setConnectTimeout(7000);
                conn.setReadTimeout(7000);
                conn.setDoOutput(true);

                JSONObject json = new JSONObject();
                json.put("session_id", "CS301_A_Example");
                json.put("student_id", "STU001");
                json.put("otp", otp);
                json.put("match_score", 0.88);
                json.put("latitude", lat);
                json.put("longitude", lon);

                try (OutputStream os = conn.getOutputStream()) {
                    byte[] input = json.toString().getBytes("utf-8");
                    os.write(input, 0, input.length);
                }

                int code = conn.getResponseCode();
                runOnUiThread(() -> {
                    if (code == 200) {
                        statusText.setText("✅ Attendance marked successfully!");
                    } else {
                        statusText.setText("❌ Server rejected submission (" + code + ")");
                    }
                });

                conn.disconnect();
            } catch (Exception e) {
                runOnUiThread(() ->
                        statusText.setText("⚠️ Network Error: " + e.getMessage()));
            }
        }).start();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST) {
            boolean granted = true;
            for (int res : grantResults)
                if (res != PackageManager.PERMISSION_GRANTED) granted = false;

            if (granted) startCamera();
            else Toast.makeText(this, "Permissions denied", Toast.LENGTH_SHORT).show();
        }
    }
}
